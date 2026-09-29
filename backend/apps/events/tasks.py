import logging

from celery import shared_task
from django.db import transaction
from django.utils import timezone

from apps.storage.service import StorageService
from apps.videos.models import Video
from apps.videos.services import delete_video

from .models import Event, ReservedVideoToken

logger = logging.getLogger(__name__)


@shared_task(name="apps.events.tasks.expire_due_events")
def expire_due_events(batch_size: int = 100) -> int:
    """Disable public access as soon as an event reaches its retention limit."""
    event_ids = list(
        Event.objects.filter(
            status=Event.Status.FINISHED,
            retention_until__lte=timezone.now(),
        )
        .order_by("retention_until")
        .values_list("id", flat=True)[:batch_size]
    )
    expired = 0
    for event_id in event_ids:
        with transaction.atomic():
            event = (
                Event.objects.select_for_update()
                .filter(
                    pk=event_id,
                    status=Event.Status.FINISHED,
                    retention_until__lte=timezone.now(),
                )
                .first()
            )
            if event is None:
                continue
            now = timezone.now()
            event.status = Event.Status.EXPIRED
            event.public_access_enabled = False
            event.save(update_fields=("status", "public_access_enabled", "updated_at"))
            event.videos.exclude(
                status__in=(Video.Status.DELETED, Video.Status.PENDING_DELETE)
            ).update(status=Video.Status.EXPIRED, updated_at=now)
            event.video_tokens.exclude(status=ReservedVideoToken.Status.EXPIRED).update(
                status=ReservedVideoToken.Status.EXPIRED
            )
            expired += 1
    if expired:
        logger.info("events_expired", extra={"metadata": {"count": expired}})
    return expired


@shared_task(name="apps.events.tasks.delete_expired_events")
def delete_expired_events(batch_size: int = 25) -> int:
    """Delete expired event media; interrupted deletions remain retryable."""
    event_ids = list(
        Event.objects.filter(status__in=(Event.Status.EXPIRED, Event.Status.PENDING_DELETE))
        .order_by("retention_until", "updated_at")
        .values_list("id", flat=True)[:batch_size]
    )
    deleted = 0
    for event_id in event_ids:
        try:
            with transaction.atomic():
                event = Event.objects.select_for_update().get(pk=event_id)
                if event.status == Event.Status.DELETED:
                    continue
                event.status = Event.Status.PENDING_DELETE
                event.public_access_enabled = False
                event.save(update_fields=("status", "public_access_enabled", "updated_at"))

            for video in Video.objects.filter(event_id=event_id).exclude(
                status=Video.Status.DELETED
            ):
                delete_video(video)

            event = Event.objects.get(pk=event_id)
            storage = StorageService()
            storage.delete_many(
                (event.cover_storage_key, *event.branding_assets.values_list("storage_key", flat=True))
            )
            event.branding_assets.all().delete()

            with transaction.atomic():
                event = Event.objects.select_for_update().get(pk=event_id)
                if event.videos.exclude(status=Video.Status.DELETED).exists():
                    continue
                event.status = Event.Status.DELETED
                event.public_access_enabled = False
                event.save(update_fields=("status", "public_access_enabled", "updated_at"))
            deleted += 1
        except Exception:
            logger.exception(
                "expired_event_delete_failed",
                extra={"metadata": {"event_id": str(event_id)}},
            )
    if deleted:
        logger.info("expired_events_deleted", extra={"metadata": {"count": deleted}})
    return deleted
