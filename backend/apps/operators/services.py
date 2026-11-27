from rest_framework.exceptions import AuthenticationFailed, NotAuthenticated

from .models import OperatorMembership


def membership_for_user(user) -> OperatorMembership:
    # Sin sesión debe responder 401, no 500 (antes se filtraba un UUID con AnonymousUser).
    if user is None or not getattr(user, "is_authenticated", False):
        raise NotAuthenticated("Inicia sesión para continuar.", code="not_authenticated")
    membership = (
        OperatorMembership.objects.select_related("operator")
        .filter(user=user, is_active=True, operator__is_active=True)
        .order_by("created_at")
        .first()
    )
    if membership is None:
        raise AuthenticationFailed(
            "Tu cuenta no está asociada a un operador activo.",
            code="operator_inactive",
        )
    return membership
