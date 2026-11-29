import uuid

from django.conf import settings
from django.db import models


class Operator(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    name = models.CharField(max_length=180, verbose_name="nombre")
    phone = models.CharField(max_length=30, blank=True, verbose_name="teléfono")
    is_active = models.BooleanField(default=True, verbose_name="activo")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creado")
    updated_at = models.DateTimeField(auto_now=True, verbose_name="actualizado")

    class Meta:
        verbose_name = "operador"
        verbose_name_plural = "operadores"
        ordering = ("name",)

    def __str__(self) -> str:
        return self.name


class OperatorMembership(models.Model):
    class Role(models.TextChoices):
        OWNER = "OWNER", "Propietario"
        EMPLOYEE = "EMPLOYEE", "Empleado"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    operator = models.ForeignKey(
        Operator, on_delete=models.CASCADE, related_name="memberships",
        verbose_name="operador",
    )
    user = models.ForeignKey(
        settings.AUTH_USER_MODEL,
        on_delete=models.CASCADE,
        related_name="operator_memberships",
        verbose_name="usuario",
    )
    role = models.CharField(max_length=20, choices=Role.choices, default=Role.EMPLOYEE, verbose_name="rol")
    is_active = models.BooleanField(default=True, verbose_name="activo")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creado")

    class Meta:
        verbose_name = "miembro del operador"
        verbose_name_plural = "miembros del operador"
        constraints = [
            models.UniqueConstraint(
                fields=("operator", "user"), name="unique_operator_user_membership"
            )
        ]
        ordering = ("created_at",)

    def __str__(self) -> str:
        return f"{self.user.email} · {self.operator.name}"


class Device(models.Model):
    class Platform(models.TextChoices):
        ANDROID = "ANDROID", "Android"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    operator = models.ForeignKey(Operator, on_delete=models.CASCADE, related_name="devices", verbose_name="operador")
    registered_by = models.ForeignKey(
        settings.AUTH_USER_MODEL,
        on_delete=models.PROTECT,
        related_name="registered_devices",
        verbose_name="registrado por",
    )
    installation_id = models.UUIDField(unique=True, verbose_name="ID de instalación")
    name = models.CharField(max_length=120, verbose_name="nombre")
    platform = models.CharField(
        max_length=20, choices=Platform.choices, default=Platform.ANDROID,
        verbose_name="plataforma",
    )
    app_version = models.CharField(max_length=40, blank=True, verbose_name="versión de la app")
    is_active = models.BooleanField(default=True, verbose_name="activo")
    last_seen_at = models.DateTimeField(null=True, blank=True, verbose_name="visto por última vez")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creado")
    updated_at = models.DateTimeField(auto_now=True, verbose_name="actualizado")

    class Meta:
        verbose_name = "dispositivo"
        verbose_name_plural = "dispositivos"
        ordering = ("-last_seen_at", "-created_at")

    def __str__(self) -> str:
        return f"{self.name} · {self.operator.name}"

