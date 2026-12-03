import logging

from django.conf import settings
from django.contrib.auth import get_user_model
from django.contrib.auth.models import update_last_login
from django.contrib.auth.tokens import default_token_generator
from django.core.exceptions import ValidationError as DjangoValidationError
from django.core.mail import send_mail
from django.db import transaction
from django.http import Http404
from django.shortcuts import render
from django.urls import reverse
from django.utils.encoding import force_bytes, force_str
from django.utils.http import urlsafe_base64_decode, urlsafe_base64_encode
from rest_framework import serializers, status
from rest_framework.exceptions import AuthenticationFailed, Throttled
from rest_framework.permissions import AllowAny, IsAuthenticated
from rest_framework.response import Response
from rest_framework.views import APIView
from rest_framework_simplejwt.exceptions import TokenError
from rest_framework_simplejwt.tokens import RefreshToken
from rest_framework_simplejwt.views import TokenObtainPairView, TokenRefreshView

from apps.core.security import (
    login_locked,
    register_login_failure,
    reset_login_failures,
    revoke_user_sessions,
)
from apps.core.throttles import LoginRateThrottle, RefreshRateThrottle
from apps.events.public_links import public_origin
from apps.operators.models import Operator, OperatorMembership
from apps.operators.services import membership_for_user
from apps.subscriptions.offline import create_free_trial

from .serializers import (
    GoogleLoginSerializer,
    LoginSerializer,
    LogoutSerializer,
    OperatorSummarySerializer,
    PasswordChangeSerializer,
    PasswordResetConfirmSerializer,
    PasswordResetRequestSerializer,
    ProfileUpdateSerializer,
    RefreshSerializer,
    RegistrationSerializer,
    UserSerializer,
)

logger = logging.getLogger(__name__)


def issue_tokens(user, membership) -> dict:
    token = RefreshToken.for_user(user)
    token["operator_id"] = str(membership.operator_id)
    token["role"] = membership.role
    return {"access": str(token.access_token), "refresh": str(token)}


class LoginView(TokenObtainPairView):
    permission_classes = [AllowAny]
    serializer_class = LoginSerializer
    throttle_classes = [LoginRateThrottle]

    def post(self, request, *args, **kwargs):
        email = str(request.data.get("email", "")) if hasattr(request.data, "get") else ""
        # Además del límite por IP: bloqueo por cuenta contra ataques distribuidos.
        if login_locked("api", email):
            raise Throttled(
                wait=settings.LOGIN_FAILURE_WINDOW_SECONDS,
                detail="Demasiados intentos fallidos para esta cuenta. Inténtalo más tarde.",
            )
        try:
            response = super().post(request, *args, **kwargs)
        except AuthenticationFailed:
            register_login_failure("api", email)
            raise
        reset_login_failures("api", email)
        return response

    def handle_exception(self, exc):
        response = super().handle_exception(exc)
        if response.status_code >= 400:
            logger.warning(
                "login_failed",
                extra={"metadata": {"status_code": response.status_code}},
            )
        return response


class RegistrationView(APIView):
    permission_classes = [AllowAny]
    throttle_classes = [LoginRateThrottle]

    def post(self, request):
        serializer = RegistrationSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        data = serializer.validated_data
        with transaction.atomic():
            user = get_user_model().objects.create_user(
                email=data["email"],
                password=data["password"],
                first_name=data["first_name"],
                last_name=data.get("last_name", ""),
            )
            operator = Operator.objects.create(name=data["operator_name"])
            membership = OperatorMembership.objects.create(
                user=user,
                operator=operator,
                role=OperatorMembership.Role.OWNER,
            )
            create_free_trial(operator)
        return Response(
            {"user": UserSerializer(user).data, "operator": OperatorSummarySerializer(membership).data},
            status=status.HTTP_201_CREATED,
        )


class GoogleLoginView(APIView):
    permission_classes = [AllowAny]
    throttle_classes = [LoginRateThrottle]

    def post(self, request):
        serializer = GoogleLoginSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        if not settings.GOOGLE_WEB_CLIENT_ID:
            return Response({"detail": "El inicio con Google aún no está configurado."}, status=503)
        try:
            from google.auth.transport import requests as google_requests
            from google.oauth2 import id_token

            claims = id_token.verify_oauth2_token(
                serializer.validated_data["id_token"],
                google_requests.Request(),
                settings.GOOGLE_WEB_CLIENT_ID,
            )
        except Exception:
            logger.warning("google_login_failed", exc_info=True)
            raise serializers.ValidationError({"id_token": "El token de Google no es válido."})
        email = str(claims.get("email", "")).lower().strip()
        if not email or not claims.get("email_verified"):
            raise serializers.ValidationError({"id_token": "La cuenta de Google no tiene un correo verificado."})
        with transaction.atomic():
            user = get_user_model().objects.select_for_update().filter(email__iexact=email).first()
            if user is None:
                user = get_user_model().objects.create_user(
                    email=email,
                    first_name=str(claims.get("given_name", "Operador")).strip()[:150] or "Operador",
                    last_name=str(claims.get("family_name", "")).strip()[:150],
                    email_verified=True,
                )
                operator = Operator.objects.create(name=f"Operador de {user.first_name}"[:180])
                OperatorMembership.objects.create(user=user, operator=operator, role=OperatorMembership.Role.OWNER)
                create_free_trial(operator)
            else:
                if not user.is_active:
                    raise AuthenticationFailed("La cuenta está desactivada.", code="user_inactive")
                if not user.email_verified:
                    # Nadie había demostrado controlar este correo: si alguien lo registró
                    # con contraseña antes que su dueño, esa contraseña y sus sesiones se anulan.
                    if user.has_usable_password():
                        user.set_unusable_password()
                        revoke_user_sessions(user)
                        logger.warning("unverified_password_account_claimed_by_google")
                    user.email_verified = True
                    user.save(update_fields=("password", "email_verified"))
            membership = membership_for_user(user)
        update_last_login(None, user)
        return Response({
            **issue_tokens(user, membership),
            "user": UserSerializer(user).data,
            "operator": OperatorSummarySerializer(membership).data,
        })


class RefreshView(TokenRefreshView):
    permission_classes = [AllowAny]
    serializer_class = RefreshSerializer
    throttle_classes = [RefreshRateThrottle]


class LogoutView(APIView):
    permission_classes = [IsAuthenticated]

    def post(self, request):
        serializer = LogoutSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        try:
            RefreshToken(serializer.validated_data["refresh"]).blacklist()
        except TokenError as exc:
            raise serializers.ValidationError(
                {"refresh": "El refresh token no es válido."},
                code="invalid_refresh_token",
            ) from exc
        return Response(status=status.HTTP_204_NO_CONTENT)


class MeView(APIView):
    def get(self, request):
        membership = membership_for_user(request.user)
        return Response(
            {
                "user": UserSerializer(request.user).data,
                "operator": OperatorSummarySerializer(membership).data,
            }
        )

    def patch(self, request):
        serializer = ProfileUpdateSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        request.user.first_name = serializer.validated_data["first_name"]
        request.user.last_name = serializer.validated_data["last_name"]
        request.user.save(update_fields=("first_name", "last_name"))
        membership = membership_for_user(request.user)
        return Response(
            {
                "user": UserSerializer(request.user).data,
                "operator": OperatorSummarySerializer(membership).data,
            }
        )


class PasswordChangeView(APIView):
    def post(self, request):
        serializer = PasswordChangeSerializer(data=request.data, context={"request": request})
        serializer.is_valid(raise_exception=True)
        user = request.user
        user.set_password(serializer.validated_data["new_password"])
        user.save(update_fields=("password",))
        # Cierra las demás sesiones (otro teléfono, una tablet perdida) y entrega
        # tokens nuevos al dispositivo que hizo el cambio para que siga conectado.
        revoke_user_sessions(user)
        return Response({"detail": "Contraseña actualizada.", **issue_tokens(user, membership_for_user(user))})


class PasswordResetRequestView(APIView):
    permission_classes = [AllowAny]
    throttle_classes = [LoginRateThrottle]

    def post(self, request):
        serializer = PasswordResetRequestSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        user = get_user_model().objects.filter(
            email__iexact=serializer.validated_data["email"], is_active=True
        ).first()
        if user and user.operator_memberships.filter(is_active=True).exists():
            uid = urlsafe_base64_encode(force_bytes(user.pk))
            token = default_token_generator.make_token(user)
            # La URL sale de PUBLIC_BASE_URL (no del encabezado Host que envía el cliente).
            reset_url = public_origin(request) + reverse(
                "auth-password-reset-confirm", kwargs={"uid": uid, "token": token}
            )
            try:
                send_mail(
                    "Restablece tu contraseña de bingla360",
                    f"Abre este enlace para crear una contraseña nueva:\n\n{reset_url}\n\nSi no lo solicitaste, ignora este correo.",
                    None,
                    [user.email],
                    fail_silently=True,
                )
            except Exception:
                logger.exception("password_reset_email_failed")
        return Response({"detail": "Si el correo está registrado, recibirás instrucciones."})


class PasswordResetConfirmView(APIView):
    permission_classes = [AllowAny]
    throttle_classes = [LoginRateThrottle]

    def _user(self, uid):
        try:
            user = get_user_model().objects.get(pk=force_str(urlsafe_base64_decode(uid)))
        # Un uid que no es UUID (enlace mal copiado o manipulado) daba 500; ahora 404.
        except (TypeError, ValueError, OverflowError, DjangoValidationError, get_user_model().DoesNotExist) as exc:
            raise Http404 from exc
        return user

    @staticmethod
    def _is_browser_form(request) -> bool:
        return request.content_type.startswith(("application/x-www-form-urlencoded", "multipart/form-data"))

    def get(self, request, uid, token):
        user = self._user(uid)
        if not default_token_generator.check_token(user, token):
            return render(request, "accounts/password_reset_invalid.html", status=410)
        return render(request, "accounts/password_reset_form.html", {"uid": uid, "token": token})

    def post(self, request, uid, token):
        user = self._user(uid)
        browser = self._is_browser_form(request)
        if not default_token_generator.check_token(user, token):
            if browser:
                return render(request, "accounts/password_reset_invalid.html", status=410)
            return Response({"detail": "El enlace ya no es válido."}, status=status.HTTP_410_GONE)
        serializer = PasswordResetConfirmSerializer(data=request.data, context={"user": user})
        if not serializer.is_valid():
            if browser:
                return render(
                    request,
                    "accounts/password_reset_form.html",
                    {"uid": uid, "token": token, "errors": serializer.errors},
                    status=400,
                )
            raise serializers.ValidationError(serializer.errors)
        user.set_password(serializer.validated_data["new_password"])
        # Abrir el enlace del correo demuestra que controla la dirección.
        user.email_verified = True
        user.save(update_fields=("password", "email_verified"))
        revoke_user_sessions(user)
        return render(request, "accounts/password_reset_success.html")
