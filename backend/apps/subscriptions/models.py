import uuid

from django.core.exceptions import ValidationError
from django.db import models
from django.db.models import Q
from django.utils import timezone

from apps.operators.models import Operator

FREE_TRIAL_PLAN = "free-trial"
TRIAL_VIDEO_LIMIT = 3

class Plan(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    code = models.SlugField(max_length=60, unique=True, verbose_name="código")
    name = models.CharField(max_length=100, verbose_name="nombre")
    price = models.DecimalField(max_digits=10, decimal_places=2, default=0, verbose_name="precio")
    currency = models.CharField(max_length=3, default="MXN", verbose_name="moneda")
    max_events_per_month = models.PositiveIntegerField(default=10, verbose_name="eventos por mes")
    retention_days = models.PositiveIntegerField(default=30, verbose_name="días que se guardan los videos")
    max_storage_bytes = models.PositiveBigIntegerField(default=50 * 1024**3, verbose_name="almacenamiento máximo (bytes)")
    max_devices = models.PositiveIntegerField(default=1, verbose_name="dispositivos")
    branding_enabled = models.BooleanField(default=False, verbose_name="logo propio")
    features = models.JSONField(default=dict, blank=True, verbose_name="funciones")
    is_active = models.BooleanField(default=True, verbose_name="activo")
    is_public = models.BooleanField(default=False, verbose_name="mostrar en la tienda")
    billing_days = models.PositiveSmallIntegerField(default=30, verbose_name="días por pago")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creado")
    updated_at = models.DateTimeField(auto_now=True, verbose_name="actualizado")

    class Meta:
        verbose_name = "plan"
        verbose_name_plural = "planes"
        ordering = ("price", "name")

    def __str__(self) -> str:
        return self.name


class Subscription(models.Model):
    class Status(models.TextChoices):
        TRIAL = "TRIAL", "Prueba"
        ACTIVE = "ACTIVE", "Activa"
        PAST_DUE = "PAST_DUE", "Pago pendiente"
        CANCELLED = "CANCELLED", "Cancelada"
        EXPIRED = "EXPIRED", "Expirada"

    class Provider(models.TextChoices):
        MANUAL = "MANUAL", "Manual"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    operator = models.ForeignKey(
        Operator, on_delete=models.PROTECT, related_name="subscriptions",
        verbose_name="operador",
    )
    plan = models.ForeignKey(Plan, on_delete=models.PROTECT, related_name="subscriptions", verbose_name="plan")
    status = models.CharField(max_length=20, choices=Status.choices, default=Status.TRIAL, verbose_name="estado")
    provider = models.CharField(
        max_length=20, choices=Provider.choices, default=Provider.MANUAL,
        verbose_name="forma de pago",
    )
    starts_at = models.DateTimeField(default=timezone.now, verbose_name="inicio")
    expires_at = models.DateTimeField(null=True, blank=True, verbose_name="vence")
    is_current = models.BooleanField(default=True, verbose_name="vigente")
    provider_reference = models.CharField(max_length=180, blank=True, verbose_name="referencia de pago (transferencia)")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creada")
    updated_at = models.DateTimeField(auto_now=True, verbose_name="actualizada")

    class Meta:
        verbose_name = "suscripción"
        verbose_name_plural = "suscripciones"
        ordering = ("-created_at",)
        constraints = [
            models.UniqueConstraint(
                fields=("operator",),
                condition=Q(is_current=True),
                name="unique_current_subscription_per_operator",
            )
        ]

    def clean(self):
        if self.expires_at is None and self.plan_id and not self.is_free_trial:
            raise ValidationError({"expires_at": "Este plan requiere una fecha de vencimiento."})
        if self.expires_at is not None and self.expires_at <= self.starts_at:
            raise ValidationError({"expires_at": "Debe ser posterior al inicio."})

    @property
    def is_free_trial(self) -> bool:
        return self.plan.code == FREE_TRIAL_PLAN

    @property
    def grants_access(self) -> bool:
        now = timezone.now()
        return (
            self.is_current
            and self.status in {self.Status.TRIAL, self.Status.ACTIVE}
            and self.plan.is_active
            and self.starts_at <= now
            and (self.expires_at > now if self.expires_at else self.is_free_trial)
        )

    def __str__(self) -> str:
        return f"{self.operator} · {self.plan} · {self.status}"


class TrialSlot(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    operator = models.ForeignKey(Operator, on_delete=models.CASCADE, related_name="trial_slots")
    number = models.PositiveSmallIntegerField()
    installation_id = models.UUIDField(null=True, blank=True)
    video_id = models.UUIDField(null=True, blank=True, unique=True)

    class Meta:
        constraints = [
            models.UniqueConstraint(fields=("operator", "number"), name="unique_operator_trial_slot"),
            models.CheckConstraint(condition=Q(number__gte=1, number__lte=TRIAL_VIDEO_LIMIT), name="valid_trial_slot_number"),
        ]
