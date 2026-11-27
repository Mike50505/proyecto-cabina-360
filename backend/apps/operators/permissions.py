from datetime import timedelta

from django.conf import settings
from django.utils import timezone
from rest_framework.permissions import BasePermission

from .models import OperatorMembership
from .services import membership_for_user


class IsActiveOperatorMember(BasePermission):
    def has_permission(self, request, view):
        membership_for_user(request.user)
        return True


class IsOperatorOwner(BasePermission):
    """Acciones destructivas (borrar eventos o videos) reservadas al propietario."""

    message = "Solo el propietario de la cuenta puede realizar esta acción."
    code = "owner_required"

    def has_permission(self, request, view):
        return membership_for_user(request.user).role == OperatorMembership.Role.OWNER


class CanDeleteVideo(BasePermission):
    """El propietario borra cualquier video; un empleado solo puede repetir una toma reciente.

    La app sube el video antes de que el operador lo acepte (para mostrar el resultado final
    con efectos), así que "Repetir" necesita borrar esa toma también del servidor.
    """

    message = "Solo el propietario puede borrar videos que no sean una toma recién grabada."
    code = "owner_required"

    def has_object_permission(self, request, view, obj):
        if membership_for_user(request.user).role == OperatorMembership.Role.OWNER:
            return True
        window = timedelta(seconds=settings.VIDEO_RETAKE_WINDOW_SECONDS)
        return obj.created_at >= timezone.now() - window
