import uuid

from django.db import models
from django.db.models import Q

from apps.operators.models import Operator
from apps.videos.models import Video


class UploadSession(models.Model):
    class Status(models.TextChoices):
        CREATED = "CREATED", "Creada"
        RECEIVING = "RECEIVING", "Recibiendo"
        VERIFYING = "VERIFYING", "Verificando"
        COMPLETED = "COMPLETED", "Completada"
        FAILED = "FAILED", "Fallida"
        ABORTED = "ABORTED", "Abortada"
        EXPIRED = "EXPIRED", "Expirada"

    ACTIVE_STATUSES = (Status.CREATED, Status.RECEIVING, Status.VERIFYING)

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    operator = models.ForeignKey(
        Operator, on_delete=models.PROTECT, related_name="upload_sessions",
        verbose_name="operador",
    )
    video = models.ForeignKey(
        Video, on_delete=models.PROTECT, related_name="upload_sessions",
        verbose_name="video",
    )
    idempotency_key = models.CharField(max_length=128, verbose_name="clave de idempotencia")
    expected_size_bytes = models.PositiveBigIntegerField(verbose_name="tamaño esperado (bytes)")
    expected_sha256 = models.CharField(max_length=64, verbose_name="SHA-256 esperado")
    part_size_bytes = models.PositiveIntegerField(verbose_name="tamaño de parte (bytes)")
    received_bytes = models.PositiveBigIntegerField(default=0, verbose_name="recibido (bytes)")
    status = models.CharField(
        max_length=20, choices=Status.choices, default=Status.CREATED,
        verbose_name="estado",
    )
    error_code = models.CharField(max_length=80, blank=True, verbose_name="código de error")
    expires_at = models.DateTimeField(verbose_name="vence")
    completed_at = models.DateTimeField(null=True, blank=True, verbose_name="completada")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creada")
    updated_at = models.DateTimeField(auto_now=True, verbose_name="actualizada")

    class Meta:
        verbose_name = "subida"
        verbose_name_plural = "subidas"
        ordering = ("-created_at",)
        constraints = [
            models.UniqueConstraint(
                fields=("operator", "idempotency_key"),
                name="unique_upload_idempotency_key_per_operator",
            ),
            models.UniqueConstraint(
                fields=("video",),
                condition=Q(status__in=("CREATED", "RECEIVING", "VERIFYING")),
                name="unique_active_upload_per_video",
            ),
        ]
        indexes = [models.Index(fields=("status", "expires_at"))]

    def __str__(self) -> str:
        return f"{self.video_id} · {self.status}"


class UploadPart(models.Model):
    id = models.BigAutoField(primary_key=True)
    session = models.ForeignKey(
        UploadSession, on_delete=models.CASCADE, related_name="parts",
        verbose_name="subida",
    )
    number = models.PositiveIntegerField(verbose_name="número")
    offset = models.PositiveBigIntegerField(verbose_name="posición")
    size_bytes = models.PositiveIntegerField(verbose_name="tamaño (bytes)")
    sha256 = models.CharField(max_length=64, verbose_name="SHA-256")
    storage_key = models.CharField(max_length=500, verbose_name="archivo")
    created_at = models.DateTimeField(auto_now_add=True, verbose_name="creada")

    class Meta:
        verbose_name = "parte de subida"
        verbose_name_plural = "partes de subida"
        ordering = ("number",)
        constraints = [
            models.UniqueConstraint(
                fields=("session", "number"), name="unique_part_number_per_upload"
            )
        ]

    def __str__(self) -> str:
        return f"{self.session_id} · {self.number}"

