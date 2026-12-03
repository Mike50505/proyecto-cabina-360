import uuid

from django.db import models

from apps.events.models import Event, ReservedVideoToken
from apps.operators.models import Operator


class Video(models.Model):
    trial_watermark = models.BooleanField(default=False)
    class Status(models.TextChoices):
        PENDING_UPLOAD = "PENDING_UPLOAD", "Pendiente de subida"
        UPLOADING = "UPLOADING", "Subiendo"
        VERIFYING = "VERIFYING", "Verificando"
        UPLOADED = "UPLOADED", "Subido"
        PROCESSING = "PROCESSING", "Procesando"
        READY = "READY", "Disponible"
        FAILED = "FAILED", "Fallido"
        CORRUPT = "CORRUPT", "Corrupto"
        EXPIRED = "EXPIRED", "Expirado"
        PENDING_DELETE = "PENDING_DELETE", "Pendiente de eliminación"
        DELETED = "DELETED", "Eliminado"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    operator = models.ForeignKey(Operator, on_delete=models.PROTECT, related_name="videos", verbose_name="operador")
    event = models.ForeignKey(Event, on_delete=models.PROTECT, related_name="videos", verbose_name="evento")
    token_reservation = models.OneToOneField(
        ReservedVideoToken,
        on_delete=models.PROTECT,
        related_name="video",
        verbose_name="enlace de video",
    )
    original_filename = models.CharField(max_length=255, verbose_name="nombre original")
    storage_backend = models.CharField(max_length=30, default="local", verbose_name="almacenamiento")
    storage_key = models.CharField(max_length=500, blank=True, verbose_name="archivo")
    original_storage_key = models.CharField(max_length=500, blank=True, verbose_name="archivo original")
    thumbnail_storage_key = models.CharField(max_length=500, blank=True, verbose_name="miniatura")
    expected_size_bytes = models.PositiveBigIntegerField(verbose_name="tamaño esperado (bytes)")
    size_bytes = models.PositiveBigIntegerField(null=True, blank=True, verbose_name="tamaño (bytes)")
    mime_type = models.CharField(max_length=100, verbose_name="tipo")
    duration_ms = models.PositiveIntegerField(null=True, blank=True, verbose_name="duración (ms)")
    expected_sha256 = models.CharField(max_length=64, verbose_name="SHA-256 esperado")
    checksum_sha256 = models.CharField(max_length=64, blank=True, verbose_name="SHA-256")
    processing_config = models.JSONField(default=dict, verbose_name="efectos")
    status = models.CharField(
        max_length=24, choices=Status.choices, default=Status.PENDING_UPLOAD,
        verbose_name="estado",
    )
    uploaded_at = models.DateTimeField(null=True, blank=True, verbose_name="subido")
    expires_at = models.DateTimeField(null=True, blank=True, verbose_name="vence")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creado")
    updated_at = models.DateTimeField(auto_now=True, verbose_name="actualizado")

    class Meta:
        verbose_name = "video"
        verbose_name_plural = "videos"
        ordering = ("-created_at",)
        indexes = [
            models.Index(fields=("operator", "status")),
            models.Index(fields=("event", "created_at")),
            models.Index(fields=("expires_at",)),
        ]

    @property
    def public_token(self) -> str:
        return self.token_reservation.public_token

    def __str__(self) -> str:
        return f"{self.event.name} · {self.id}"


class PublicVideoAccess(models.Model):
    class Action(models.TextChoices):
        VIEW = "VIEW", "Vista"
        STREAM = "STREAM", "Reproducción"
        DOWNLOAD = "DOWNLOAD", "Descarga"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    video = models.ForeignKey(Video, on_delete=models.CASCADE, related_name="public_accesses", verbose_name="video")
    action = models.CharField(max_length=12, choices=Action.choices, verbose_name="acción")
    ip_hash = models.CharField(max_length=64, blank=True, verbose_name="IP (cifrada)")
    user_agent = models.CharField(max_length=255, blank=True, verbose_name="navegador")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="fecha")

    class Meta:
        verbose_name = "acceso a video"
        verbose_name_plural = "accesos a videos"
        ordering = ("-created_at",)
        indexes = [
            models.Index(
                fields=("video", "action", "created_at"),
                name="videos_access_lookup_idx",
            ),
        ]
