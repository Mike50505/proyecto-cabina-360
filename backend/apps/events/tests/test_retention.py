import uuid
from datetime import timedelta
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

from django.test import TestCase, override_settings
from django.utils import timezone

from apps.core.tests.factories import create_operator_account
from apps.storage.service import StorageService, get_storage_provider
from apps.videos.models import Video

from ..models import Event, EventBrandingAsset, EventType, ReservedVideoToken
from ..tasks import delete_expired_events, expire_due_events


class EventRetentionTaskTests(TestCase):
    def setUp(self):
        self.temporary = TemporaryDirectory()
        self.settings_override = override_settings(MEDIA_ROOT=Path(self.temporary.name))
        self.settings_override.enable()
        get_storage_provider.cache_clear()
        _, self.operator, _, _ = create_operator_account("retention")
        self.event = Event.objects.create(
            operator=self.operator,
            event_type=EventType.objects.get(code="party"),
            name="Evento vencido",
            event_date=timezone.now() - timedelta(days=2),
            status=Event.Status.FINISHED,
            settings={},
            finished_at=timezone.now() - timedelta(days=1),
            retention_until=timezone.now() - timedelta(minutes=1),
        )
        self.reservation = ReservedVideoToken.objects.create(
            event=self.event,
            status=ReservedVideoToken.Status.READY,
        )
        video_id = uuid.uuid4()
        self.video_key = StorageService.video_key(self.operator.id, self.event.id, video_id)
        self.thumbnail_key = StorageService.thumbnail_key(
            self.operator.id, self.event.id, video_id
        )
        provider = get_storage_provider()
        stored = provider.put_stream(
            self.video_key, BytesIO(b"video"), expected_size=5
        )
        provider.put_stream(self.thumbnail_key, BytesIO(b"thumb"), expected_size=5)
        self.branding_key = StorageService.branding_asset_key(
            self.operator.id, self.event.id, "a" * 64
        )
        provider.put_stream(self.branding_key, BytesIO(b"brand"), expected_size=5)
        EventBrandingAsset.objects.create(
            event=self.event,
            asset_id="a" * 64,
            storage_key=self.branding_key,
            mime_type="image/png",
            size_bytes=5,
        )
        self.video = Video.objects.create(
            id=video_id,
            operator=self.operator,
            event=self.event,
            token_reservation=self.reservation,
            original_filename="video.mp4",
            storage_key=self.video_key,
            thumbnail_storage_key=self.thumbnail_key,
            expected_size_bytes=stored.size,
            size_bytes=stored.size,
            mime_type="video/mp4",
            expected_sha256=stored.sha256,
            checksum_sha256=stored.sha256,
            status=Video.Status.READY,
        )

    def tearDown(self):
        get_storage_provider.cache_clear()
        self.settings_override.disable()
        self.temporary.cleanup()

    def test_expiration_disables_public_access_and_expires_children(self):
        first = expire_due_events()
        second = expire_due_events()

        self.event.refresh_from_db()
        self.video.refresh_from_db()
        self.reservation.refresh_from_db()
        self.assertEqual((first, second), (1, 0))
        self.assertEqual(self.event.status, Event.Status.EXPIRED)
        self.assertFalse(self.event.public_access_enabled)
        self.assertEqual(self.video.status, Video.Status.EXPIRED)
        self.assertEqual(self.reservation.status, ReservedVideoToken.Status.EXPIRED)

    def test_deletion_removes_media_and_is_idempotent(self):
        expire_due_events()

        first = delete_expired_events()
        second = delete_expired_events()

        self.event.refresh_from_db()
        self.video.refresh_from_db()
        self.assertEqual((first, second), (1, 0))
        self.assertEqual(self.event.status, Event.Status.DELETED)
        self.assertEqual(self.video.status, Video.Status.DELETED)
        self.assertFalse(get_storage_provider().exists(self.video_key))
        self.assertFalse(get_storage_provider().exists(self.thumbnail_key))
        self.assertFalse(get_storage_provider().exists(self.branding_key))
        self.assertFalse(EventBrandingAsset.objects.filter(event=self.event).exists())

    def test_storage_failure_stays_pending_and_succeeds_on_retry(self):
        expire_due_events()
        with patch("apps.videos.services.StorageService.delete_many", side_effect=OSError("disk")):
            first = delete_expired_events()

        self.event.refresh_from_db()
        self.video.refresh_from_db()
        self.assertEqual(first, 0)
        self.assertEqual(self.event.status, Event.Status.PENDING_DELETE)
        self.assertEqual(self.video.status, Video.Status.PENDING_DELETE)

        second = delete_expired_events()
        self.event.refresh_from_db()
        self.assertEqual(second, 1)
        self.assertEqual(self.event.status, Event.Status.DELETED)
