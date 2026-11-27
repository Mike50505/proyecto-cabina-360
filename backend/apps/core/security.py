"""Utilidades de seguridad compartidas: IP del cliente, bloqueo por intentos y sesiones."""

import hashlib
import hmac
from functools import wraps

from django.conf import settings
from django.core.cache import cache
from django.http import HttpResponse


def client_ip(request) -> str:
    """IP del cliente respetando el mismo número de proxies de confianza que DRF.

    Solo se lee X-Forwarded-For cuando hay proxies de confianza configurados y,
    en ese caso, se toma la dirección agregada por el último proxy confiable
    (las entradas anteriores las controla el cliente y pueden falsificarse).
    """
    remote = request.META.get("REMOTE_ADDR", "")
    proxies = settings.REST_FRAMEWORK.get("NUM_PROXIES") or 0
    forwarded = request.META.get("HTTP_X_FORWARDED_FOR", "")
    if proxies and forwarded:
        addresses = [item.strip() for item in forwarded.split(",") if item.strip()]
        if addresses:
            return addresses[-min(proxies, len(addresses))]
    return remote


def _failure_key(scope: str, identifier: str) -> str:
    digest = hmac.new(
        settings.SECRET_KEY.encode(), identifier.strip().lower().encode(), hashlib.sha256
    ).hexdigest()[:32]
    return f"auth-failures:{scope}:{digest}"


def login_locked(scope: str, identifier: str) -> bool:
    if not identifier:
        return False
    return cache.get(_failure_key(scope, identifier), 0) >= settings.LOGIN_FAILURE_LIMIT


def register_login_failure(scope: str, identifier: str) -> None:
    if not identifier:
        return
    key = _failure_key(scope, identifier)
    window = settings.LOGIN_FAILURE_WINDOW_SECONDS
    if cache.add(key, 1, window):
        return
    try:
        cache.incr(key)
    except ValueError:
        cache.set(key, 1, window)


def reset_login_failures(scope: str, identifier: str) -> None:
    if identifier:
        cache.delete(_failure_key(scope, identifier))


def locked_response() -> HttpResponse:
    response = HttpResponse(
        "Demasiados intentos fallidos para esta cuenta. Inténtalo más tarde.",
        status=429,
        content_type="text/plain; charset=utf-8",
    )
    response["Retry-After"] = str(settings.LOGIN_FAILURE_WINDOW_SECONDS)
    return response


def protect_admin_login(login_view):
    """Limita por IP y bloquea por cuenta los intentos de acceso al admin de Django."""
    from apps.core.throttles import AdminLoginRateThrottle

    @wraps(login_view)
    def wrapped(request, *args, **kwargs):
        if request.method != "POST":
            return login_view(request, *args, **kwargs)
        throttle = AdminLoginRateThrottle()
        if not throttle.allow_request(request, None):
            response = locked_response()
            wait = throttle.wait()
            if wait is not None:
                response["Retry-After"] = str(max(1, int(wait)))
            return response
        username = request.POST.get("username", "")
        if login_locked("admin", username):
            return locked_response()
        response = login_view(request, *args, **kwargs)
        # El admin responde 302 al autenticar y 200 (formulario con error) al fallar.
        if response.status_code == 302:
            reset_login_failures("admin", username)
        else:
            register_login_failure("admin", username)
        return response

    return wrapped


def revoke_user_sessions(user) -> int:
    """Invalida todos los refresh tokens emitidos a un usuario."""
    from rest_framework_simplejwt.token_blacklist.models import (
        BlacklistedToken,
        OutstandingToken,
    )

    revoked = 0
    for token in OutstandingToken.objects.filter(user=user).exclude(blacklistedtoken__isnull=False):
        BlacklistedToken.objects.get_or_create(token=token)
        revoked += 1
    return revoked
