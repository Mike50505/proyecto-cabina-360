import logging
import math
import uuid
from datetime import timedelta
from pathlib import PurePath

from django.conf import settings
from django.db import transaction
from django.db.models import Sum
from django.utils import timezone
from rest_framework.exceptions import NotFound, ValidationError

from apps.core.exceptions import Conflict, UnprocessableEntity, VerificationInProgress
from apps.events.models import Event, ReservedVideoToken
from apps.operators.models import Operator
from apps.storage.capacity import ensure_storage_capacity
from apps.storage.exceptions import StorageValidationError
from apps.storage.service import StorageService
from apps.subscriptions.offline import authorize_new_video
from apps.subscriptions.services import current_subscription, storage_usage_bytes
from apps.videos.models import Video

from .models import UploadPart, UploadSession

logger = logging.getLogger(__name__)

# Una verificación sin avance durante este tiempo se considera interrumpida y se reanuda.
STALE_VERIFICATION = timedelta(minutes=10)
# Estados terminales que se reactivan si el cliente reintenta con la misma clave.
RETRYABLE_STATUSES = (
    UploadSession.Status.EXPIRED,
    UploadSession.Status.ABORTED,
    UploadSession.Status.FAILED,
)
_UNAVAILABLE_EVENT_STATUSES = {
    Event.Status.EXPIRED,
    Event.Status.PENDING_DELETE,
    Event.Status.DELETED,
}


def _safe_filename(value: str) -> str:
    filename = PurePath(value.replace("\\", "/")).name.strip()
    return filename[:255] or "video.mp4"


def _reserved_storage_bytes(size_bytes: int, processing_config: dict) -> int:
    mode = processing_config.get("effect_mode", "NORMAL")
    if mode == "BOOMERANG":
        return size_bytes * 3
    if mode == "NORMAL_SLOW_REVERSE":
        return size_bytes * 4
    if mode == "REVERSE":
        return size_bytes * 2
    return size_bytes


def _new_expiry():
    return timezone.now() + timedelta(hours=settings.UPLOAD_SESSION_HOURS)


def _revive_session(session: UploadSession) -> UploadSession:
    """Reactiva una sesión expirada/abortada/fallida para la misma subida.

    Antes, un teléfono que pasaba más de 48 h sin red recibía siempre la sesión
    EXPIRED (misma Idempotency-Key) y el video quedaba atascado para siempre.
    """
    video = Video.objects.select_for_update().select_related("event").get(pk=session.video_id)
    if video.status in {Video.Status.UPLOADED, Video.Status.PROCESSING, Video.Status.READY}:
        raise Conflict("El video ya fue subido.", code="video_already_uploaded")
    if video.status in {Video.Status.EXPIRED, Video.Status.PENDING_DELETE, Video.Status.DELETED}:
        raise Conflict("El video ya no acepta subidas.", code="video_unavailable")
    if video.event.status in _UNAVAILABLE_EVENT_STATUSES:
        raise Conflict("El evento ya no acepta videos.", code="event_unavailable")
    if video.upload_sessions.filter(status__in=UploadSession.ACTIVE_STATUSES).exclude(pk=session.pk).exists():
        raise Conflict("El video ya tiene una sesión activa.", code="upload_already_active")
    ensure_storage_capacity(session.expected_size_bytes * 2)

    part_keys = list(session.parts.values_list("storage_key", flat=True))
    session.parts.all().delete()
    session.status = UploadSession.Status.CREATED
    session.received_bytes = 0
    session.error_code = ""
    session.completed_at = None
    session.expires_at = _new_expiry()
    session.save(update_fields=("status", "received_bytes", "error_code", "completed_at", "expires_at", "updated_at"))
    video.status = Video.Status.PENDING_UPLOAD
    video.save(update_fields=("status", "updated_at"))
    transaction.on_commit(lambda: _delete_part_files(part_keys))
    logger.info("upload_session_revived", extra={"metadata": {"upload_id": str(session.id)}})
    return session


@transaction.atomic
def create_upload_session(*, operator: Operator, data: dict, idempotency_key: str):
    operator = Operator.objects.select_for_update().get(pk=operator.pk)
    existing = UploadSession.objects.select_for_update().select_related("video").filter(
        operator=operator, idempotency_key=idempotency_key
    ).first()
    if existing:
        compatible = (
            existing.video_id == data["video_uuid"]
            and existing.video.event_id == data["event_uuid"]
            and existing.video.public_token == data.get("public_video_token", existing.video.public_token)
            and existing.expected_size_bytes == data["size_bytes"]
            and existing.expected_sha256 == data["sha256"]
            and existing.video.mime_type == data["mime_type"]
            and existing.video.duration_ms == data.get("duration_ms")
            and existing.video.original_filename == _safe_filename(data["original_filename"])
            and existing.video.processing_config == data.get("processing_config", {})
        )
        if not compatible:
            raise Conflict(
                "La clave de idempotencia ya se usó con otros datos.",
                code="idempotency_conflict",
            )
        if existing.status in UploadSession.ACTIVE_STATUSES and existing.expires_at <= timezone.now():
            existing.status = UploadSession.Status.EXPIRED
            existing.save(update_fields=("status", "updated_at"))
        if existing.status in RETRYABLE_STATUSES:
            return _revive_session(existing), False
        return existing, False

    # Durante la composición conviven temporalmente las partes y el MP4 final.
    ensure_storage_capacity(data["size_bytes"] * 2)

    subscription = current_subscription(operator)
    if subscription is None:
        raise ValidationError(
            {"subscription": "No existe una política de almacenamiento."},
            code="subscription_missing",
        )

    event = Event.objects.filter(pk=data["event_uuid"], operator=operator).first()
    if event is None:
        raise NotFound("El evento no existe.", code="event_not_found")
    if event.status in _UNAVAILABLE_EVENT_STATUSES or (
        event.retention_until is not None and event.retention_until <= timezone.now()
    ):
        raise Conflict("El evento ya no acepta videos.", code="event_unavailable")

    video = Video.objects.select_for_update().filter(pk=data["video_uuid"]).first()
    if video and video.operator_id != operator.id:
        raise Conflict("El identificador del video no está disponible.", code="video_conflict")
    trial = authorize_new_video(operator, subscription, data) if video is None else video.trial_watermark
    requested_token = data.get("public_video_token")
    if requested_token:
        token = ReservedVideoToken.objects.select_for_update().filter(public_token=requested_token, event=event).first()
    elif video:
        token = video.token_reservation
    else:
        token = ReservedVideoToken.objects.create(event=event)
    if token is None:
        raise ValidationError(
            {"public_video_token": "El token no pertenece al evento."},
            code="invalid_video_token",
        )
    if token.assigned_video_uuid and token.assigned_video_uuid != data["video_uuid"]:
        raise Conflict("El token ya está asignado.", code="video_token_assigned")

    if video and (
        video.event_id != event.id
        or video.expected_size_bytes != data["size_bytes"]
        or video.expected_sha256 != data["sha256"]
        or video.token_reservation_id != token.id
    ):
        raise Conflict("El video ya existe con otros datos.", code="video_conflict")
    if video and video.status in {Video.Status.UPLOADED, Video.Status.PROCESSING, Video.Status.READY}:
        raise Conflict("El video ya fue subido.", code="video_already_uploaded")

    if video:
        active_session = video.upload_sessions.filter(
            status__in=UploadSession.ACTIVE_STATUSES
        ).first()
        if active_session and active_session.expires_at <= timezone.now():
            active_session.status = UploadSession.Status.EXPIRED
            active_session.save(update_fields=("status", "updated_at"))
            active_session = None
        if active_session:
            raise Conflict(
                "El video ya tiene una sesión activa.", code="upload_already_active"
            )

    if video is None:
        required_bytes = _reserved_storage_bytes(
            data["size_bytes"], data.get("processing_config", {})
        )
        if trial:
            required_bytes = max(required_bytes, data["size_bytes"] * 2)
        if storage_usage_bytes(operator) + required_bytes > subscription.plan.max_storage_bytes:
            raise ValidationError(
                {"size_bytes": "La subida excede el almacenamiento del plan."},
                code="storage_quota_exceeded",
            )
        video = Video.objects.create(
            id=data["video_uuid"],
            operator=operator,
            event=event,
            token_reservation=token,
            original_filename=_safe_filename(data["original_filename"]),
            expected_size_bytes=data["size_bytes"],
            mime_type=data["mime_type"],
            duration_ms=data.get("duration_ms"),
            expected_sha256=data["sha256"],
            processing_config=data.get("processing_config", {}),
            trial_watermark=trial,
            expires_at=event.retention_until,
        )
        token.assigned_video_uuid = video.id
        token.status = ReservedVideoToken.Status.ASSIGNED
        token.assigned_at = timezone.now()
        token.save(update_fields=("assigned_video_uuid", "status", "assigned_at"))

    session = UploadSession.objects.create(
        operator=operator,
        video=video,
        idempotency_key=idempotency_key,
        expected_size_bytes=data["size_bytes"],
        expected_sha256=data["sha256"],
        part_size_bytes=min(settings.UPLOAD_PART_SIZE_BYTES, data["size_bytes"]),
        expires_at=_new_expiry(),
    )
    return session, True


def expected_part_size(session: UploadSession, number: int) -> tuple[int, int]:
    total_parts = math.ceil(session.expected_size_bytes / session.part_size_bytes)
    if number < 0 or number >= total_parts:
        raise ValidationError(
            {"number": "El número de parte está fuera del rango esperado."},
            code="invalid_part_number",
        )
    offset = number * session.part_size_bytes
    size = min(session.part_size_bytes, session.expected_size_bytes - offset)
    return offset, size


def _receiving_problem(session: UploadSession) -> str | None:
    if session.status not in UploadSession.ACTIVE_STATUSES:
        return "not_receiving"
    if session.expires_at <= timezone.now():
        return "expired"
    return None


def _raise_receiving_problem(problem: str):
    if problem == "expired":
        raise Conflict("La sesión expiró.", code="upload_expired")
    raise Conflict("La sesión ya no acepta partes.", code="upload_not_receiving")


def _mark_expired(session_id) -> None:
    UploadSession.objects.filter(pk=session_id, status__in=UploadSession.ACTIVE_STATUSES).update(
        status=UploadSession.Status.EXPIRED, updated_at=timezone.now()
    )


def store_upload_part(
    *, session: UploadSession, number: int, stream, claimed_sha256: str = ""
) -> tuple[UploadPart, bool]:
    """Recibe una parte sin bloquear la base de datos mientras llegan los bytes.

    Antes el stream completo (hasta 8 MB por una red lenta) se leía dentro de un
    select_for_update: dos teléfonos con mala señal bastaban para bloquear el servidor.
    """
    storage = StorageService()
    claimed = claimed_sha256.lower()

    # 1) Validación rápida, sin bloqueo.
    current = UploadSession.objects.get(pk=session.pk)
    problem = _receiving_problem(current)
    if problem:
        if problem == "expired":
            _mark_expired(current.pk)
        _raise_receiving_problem(problem)
    offset, expected_size = expected_part_size(current, number)
    existing = current.parts.filter(number=number).first()
    if existing and storage.provider.exists(existing.storage_key):
        if not claimed or existing.sha256 == claimed:
            return existing, False
        raise Conflict("La parte ya existe con otro checksum.", code="upload_part_conflict")
    ensure_storage_capacity(expected_size)

    # 2) Recepción a un archivo temporal único, fuera de cualquier transacción.
    incoming = storage.incoming_part_key(current.id, uuid.uuid4().hex)
    try:
        stored = storage.provider.put_stream(incoming, stream, expected_size=expected_size)
    except StorageValidationError as exc:
        raise UnprocessableEntity(str(exc), code="invalid_part_size") from exc
    try:
        if claimed and stored.sha256 != claimed:
            raise UnprocessableEntity(
                "El checksum de la parte no coincide.", code="part_checksum_mismatch"
            )

        # 3) Registro con un bloqueo breve.
        problem = None
        with transaction.atomic():
            locked = UploadSession.objects.select_for_update().select_related("video").get(pk=current.pk)
            problem = _receiving_problem(locked)
            if problem is None:
                existing = locked.parts.filter(number=number).first()
                if existing and storage.provider.exists(existing.storage_key):
                    if existing.sha256 != stored.sha256:
                        raise Conflict("La parte ya existe con otro checksum.", code="upload_part_conflict")
                    return existing, False
                if existing:
                    existing.delete()
                key = storage.upload_part_key(locked.id, number)
                storage.provider.move(incoming, key)
                part = UploadPart.objects.create(
                    session=locked,
                    number=number,
                    offset=offset,
                    size_bytes=stored.size,
                    sha256=stored.sha256,
                    storage_key=key,
                )
                locked.received_bytes = locked.parts.aggregate(total=Sum("size_bytes"))["total"] or 0
                locked.status = UploadSession.Status.RECEIVING
                # Vencimiento deslizante: una subida que avanza no caduca a mitad de camino.
                locked.expires_at = max(locked.expires_at, _new_expiry())
                locked.video.status = Video.Status.UPLOADING
                locked.save(update_fields=("received_bytes", "status", "expires_at", "updated_at"))
                locked.video.save(update_fields=("status", "updated_at"))
                return part, True
        if problem == "expired":
            _mark_expired(current.pk)
        _raise_receiving_problem(problem)
    finally:
        if storage.provider.exists(incoming):
            storage.provider.delete(incoming)


def _delete_part_files(keys):
    try:
        StorageService().delete_many(keys)
    except Exception:
        logger.exception("upload_part_cleanup_failed")


def _persist_failure(session_id, error_code: str) -> None:
    with transaction.atomic():
        session = UploadSession.objects.select_for_update().select_related("video").get(pk=session_id)
        session.status = UploadSession.Status.FAILED
        session.error_code = error_code
        session.video.status = Video.Status.CORRUPT
        session.save(update_fields=("status", "error_code", "updated_at"))
        session.video.save(update_fields=("status", "updated_at"))


def complete_upload_session(session: UploadSession) -> UploadSession:
    """Compone y verifica fuera del bloqueo; los fallos ahora sí quedan registrados.

    Antes todo ocurría en una sola transacción: el estado FAILED/CORRUPT se guardaba
    y luego el rollback de la excepción lo deshacía, y el bloqueo duraba lo que
    tardara en leerse un archivo de hasta 512 MB.
    """
    storage = StorageService()
    with transaction.atomic():
        session = UploadSession.objects.select_for_update().select_related(
            "video", "video__event", "video__token_reservation"
        ).get(pk=session.pk)
        if session.status == UploadSession.Status.COMPLETED:
            return session
        if session.status == UploadSession.Status.VERIFYING:
            if session.updated_at > timezone.now() - STALE_VERIFICATION:
                raise VerificationInProgress()
        elif session.status not in UploadSession.ACTIVE_STATUSES:
            raise Conflict("La sesión no puede completarse.", code="upload_not_completable")

        parts = list(session.parts.order_by("number"))
        expected_count = math.ceil(session.expected_size_bytes / session.part_size_bytes)
        if [part.number for part in parts] != list(range(expected_count)):
            raise Conflict("Faltan partes de la subida.", code="upload_parts_missing")
        if sum(part.size_bytes for part in parts) != session.expected_size_bytes:
            raise Conflict("El tamaño recibido está incompleto.", code="upload_size_incomplete")
        ensure_storage_capacity(session.expected_size_bytes)

        session.status = UploadSession.Status.VERIFYING
        session.video.status = Video.Status.VERIFYING
        session.save(update_fields=("status", "updated_at"))
        session.video.save(update_fields=("status", "updated_at"))

    destination_key = storage.video_key(
        session.operator_id, session.video.event_id, session.video_id
    )
    try:
        stored = storage.provider.compose(
            [part.storage_key for part in parts],
            destination_key,
            expected_size=session.expected_size_bytes,
            expected_sha256=session.expected_sha256,
        )
    except StorageValidationError as exc:
        _persist_failure(session.pk, "FINAL_CHECKSUM_MISMATCH")
        raise UnprocessableEntity(str(exc), code="final_checksum_mismatch") from exc
    except Exception:
        # Error de E/S inesperado: se vuelve a un estado reintentable.
        UploadSession.objects.filter(pk=session.pk, status=UploadSession.Status.VERIFYING).update(
            status=UploadSession.Status.RECEIVING, updated_at=timezone.now()
        )
        Video.objects.filter(pk=session.video_id, status=Video.Status.VERIFYING).update(
            status=Video.Status.UPLOADING, updated_at=timezone.now()
        )
        raise

    with storage.provider.open(stored.key) as uploaded_file:
        signature = uploaded_file.read(12)
    if len(signature) < 12 or signature[4:8] != b"ftyp":
        storage.provider.delete(stored.key)
        _persist_failure(session.pk, "INVALID_VIDEO_CONTENT")
        raise UnprocessableEntity(
            "El contenido no corresponde a un MP4 válido.", code="invalid_video_content"
        )

    with transaction.atomic():
        session = UploadSession.objects.select_for_update().select_related(
            "video", "video__event", "video__token_reservation"
        ).get(pk=session.pk)
        if session.status != UploadSession.Status.VERIFYING:
            # Se abortó mientras se verificaba: no se publica el archivo compuesto.
            storage.provider.delete(stored.key)
            raise Conflict("La sesión no puede completarse.", code="upload_not_completable")
        now = timezone.now()
        session.status = UploadSession.Status.COMPLETED
        session.completed_at = now
        session.error_code = ""
        session.video.storage_backend = settings.STORAGE_BACKEND
        session.video.storage_key = stored.key
        session.video.original_storage_key = stored.key
        session.video.size_bytes = stored.size
        session.video.checksum_sha256 = stored.sha256
        session.video.status = Video.Status.UPLOADED
        session.video.uploaded_at = now
        session.save(update_fields=("status", "completed_at", "error_code", "updated_at"))
        session.video.save(
            update_fields=(
                "storage_backend",
                "storage_key",
                "original_storage_key",
                "size_bytes",
                "checksum_sha256",
                "status",
                "uploaded_at",
                "updated_at",
            )
        )
        part_keys = [part.storage_key for part in parts]
        transaction.on_commit(lambda: _delete_part_files(part_keys))
        from apps.videos.tasks import prepare_public_video

        transaction.on_commit(
            lambda: prepare_public_video.delay(str(session.video_id)),
            robust=True,
        )
    logger.info(
        "video_uploaded",
        extra={"metadata": {"video_id": str(session.video_id), "size": stored.size}},
    )
    return session


@transaction.atomic
def abort_upload_session(session: UploadSession) -> UploadSession:
    session = UploadSession.objects.select_for_update().select_related("video").get(
        pk=session.pk
    )
    if session.status == UploadSession.Status.COMPLETED:
        raise Conflict("Una subida completa no puede abortarse.", code="upload_completed")
    if session.status == UploadSession.Status.ABORTED:
        return session
    part_keys = list(session.parts.values_list("storage_key", flat=True))
    session.status = UploadSession.Status.ABORTED
    session.video.status = Video.Status.FAILED
    session.save(update_fields=("status", "updated_at"))
    session.video.save(update_fields=("status", "updated_at"))
    transaction.on_commit(lambda: _delete_part_files(part_keys))
    return session
