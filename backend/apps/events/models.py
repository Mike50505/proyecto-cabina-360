import uuid

from django.db import models

from apps.operators.models import Operator

from .tokens import generate_public_token


class EventType(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    code = models.SlugField(max_length=60, unique=True, verbose_name="código")
    name = models.CharField(max_length=100, verbose_name="nombre")
    icon = models.CharField(max_length=60, blank=True, verbose_name="ícono")
    sort_order = models.PositiveIntegerField(default=0, verbose_name="orden")
    is_active = models.BooleanField(default=True, verbose_name="activo")

    class Meta:
        verbose_name = "tipo de evento"
        verbose_name_plural = "tipos de evento"
        ordering = ("sort_order", "name")

    def __str__(self) -> str:
        return self.name


class Event(models.Model):
    class Status(models.TextChoices):
        DRAFT = "DRAFT", "Borrador"
        ACTIVE = "ACTIVE", "Activo"
        FINISHED = "FINISHED", "Finalizado"
        EXPIRED = "EXPIRED", "Expirado"
        PENDING_DELETE = "PENDING_DELETE", "Pendiente de eliminación"
        DELETED = "DELETED", "Eliminado"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    operator = models.ForeignKey(Operator, on_delete=models.PROTECT, related_name="events", verbose_name="operador")
    event_type = models.ForeignKey(
        EventType, on_delete=models.PROTECT, related_name="events",
        verbose_name="tipo de evento",
    )
    name = models.CharField(max_length=180, verbose_name="nombre")
    description = models.TextField(blank=True, verbose_name="descripción")
    event_date = models.DateTimeField(verbose_name="fecha del evento")
    cover_storage_key = models.CharField(max_length=500, blank=True, verbose_name="portada (archivo)")
    status = models.CharField(max_length=24, choices=Status.choices, default=Status.DRAFT, verbose_name="estado")
    public_token = models.CharField(
        max_length=64, unique=True, default=generate_public_token, editable=False,
        verbose_name="enlace público",
    )
    public_access_enabled = models.BooleanField(default=True, verbose_name="galería pública activa")
    settings = models.JSONField(default=dict, verbose_name="configuración")
    settings_version = models.PositiveIntegerField(default=1, verbose_name="versión de la configuración")
    started_at = models.DateTimeField(null=True, blank=True, verbose_name="iniciado")
    finished_at = models.DateTimeField(null=True, blank=True, verbose_name="finalizado")
    retention_until = models.DateTimeField(null=True, blank=True, verbose_name="se borra el")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creado")
    updated_at = models.DateTimeField(auto_now=True, verbose_name="actualizado")

    class Meta:
        verbose_name = "evento"
        verbose_name_plural = "eventos"
        ordering = ("-event_date", "-created_at")
        indexes = [
            models.Index(fields=("operator", "status")),
            models.Index(fields=("retention_until",)),
        ]

    def __str__(self) -> str:
        return self.name


class ReservedVideoToken(models.Model):
    class Status(models.TextChoices):
        AVAILABLE = "AVAILABLE", "Disponible para asignar"
        ASSIGNED = "ASSIGNED", "Asignado a una grabación"
        READY = "READY", "Video disponible"
        EXPIRED = "EXPIRED", "Expirado"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    event = models.ForeignKey(Event, on_delete=models.CASCADE, related_name="video_tokens", verbose_name="evento")
    public_token = models.CharField(
        max_length=64, unique=True, default=generate_public_token, editable=False,
        verbose_name="enlace público",
    )
    status = models.CharField(
        max_length=20, choices=Status.choices, default=Status.AVAILABLE,
        verbose_name="estado",
    )
    assigned_video_uuid = models.UUIDField(null=True, blank=True, unique=True, verbose_name="video asignado")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creado")
    assigned_at = models.DateTimeField(null=True, blank=True, verbose_name="asignado")

    class Meta:
        verbose_name = "enlace de video"
        verbose_name_plural = "enlaces de video"
        ordering = ("created_at",)
        indexes = [models.Index(fields=("event", "status"))]

    def __str__(self) -> str:
        return f"{self.event.name} · {self.status}"


class EventBrandingAsset(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    event = models.ForeignKey(
        Event, on_delete=models.CASCADE, related_name="branding_assets",
        verbose_name="evento",
    )
    asset_id = models.CharField(max_length=64, verbose_name="ID de imagen")
    storage_key = models.CharField(max_length=500, verbose_name="archivo")
    mime_type = models.CharField(max_length=40, verbose_name="tipo")
    size_bytes = models.PositiveBigIntegerField(verbose_name="tamaño (bytes)")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creada")

    class Meta:
        verbose_name = "imagen del evento"
        verbose_name_plural = "imágenes del evento"
        constraints = (
            models.UniqueConstraint(
                fields=("event", "asset_id"), name="unique_event_branding_asset"
            ),
        )
        ordering = ("created_at",)

    def __str__(self) -> str:
        return f"{self.event.name} · {self.asset_id[:12]}"
