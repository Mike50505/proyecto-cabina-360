import uuid
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

from django.core.cache import cache
from django.test import TestCase, override_settings
from django.utils import timezone

from apps.core.tests.factories import create_operator_account
from apps.events.models import Event, EventType, ReservedVideoToken
from apps.storage.local import LocalStorageProvider
from apps.storage.r2 import R2StorageProvider
from apps.storage.routing import RoutedStorageProvider
from apps.storage.service import StorageService
from apps.storage.tests.fake_s3 import FakeS3Client
from apps.videos.models import PublicVideoAccess, Video


class R2DeliveryTests(TestCase):
    """Con R2 cambia de dónde salen los bytes, nunca quién puede verlos."""

    def setUp(self):
        cache.clear()
        self.temporary = TemporaryDirectory()
        self.bucket = FakeS3Client()
        self.provider = RoutedStorageProvider(
            LocalStorageProvider(Path(self.temporary.name)), R2StorageProvider(self.bucket, "videos")
        )
        self.patcher = patch("apps.storage.service.get_storage_provider", return_value=self.provider)
        self.patcher.start()
        _, operator, _, _ = create_operator_account("r2")
        self.event = Event.objects.create(
            operator=operator,
            event_type=EventType.objects.get(code="party"),
            name="Fiesta R2",
            event_date=timezone.now(),
            status=Event.Status.ACTIVE,
            settings={},
        )
        self.token = ReservedVideoToken.objects.create(event=self.event)

    def tearDown(self):
        self.patcher.stop()
        cache.clear()
        self.temporary.cleanup()

    def make_ready_video(self, *, legacy_local: bool = False):
        content = b"0123456789-video-content-in-r2"
        video_id = uuid.uuid4()
        video_key = StorageService.video_key(self.event.operator_id, self.event.id, video_id)
        thumbnail_key = StorageService.thumbnail_key(self.event.operator_id, self.event.id, video_id)
        writer = self.provider.local if legacy_local else self.provider
        stored = writer.put_stream(video_key, BytesIO(content), expected_size=len(content))
        writer.put_stream(thumbnail_key, BytesIO(b"jpeg"), expected_size=4)
        self.token.status = ReservedVideoToken.Status.READY
        self.token.assigned_video_uuid = video_id
        self.token.save(update_fields=("status", "assigned_video_uuid"))
        video = Video.objects.create(
            id=video_id,
            operator=self.event.operator,
            event=self.event,
            token_reservation=self.token,
            original_filename="mi-video.mp4",
            storage_key=video_key,
            thumbnail_storage_key=thumbnail_key,
            expected_size_bytes=len(content),
            size_bytes=len(content),
            mime_type="video/mp4",
            expected_sha256=stored.sha256,
            checksum_sha256=stored.sha256,
            status=Video.Status.READY,
        )
        return video, content

    @override_settings(STORAGE_BACKEND="r2", MEDIA_DELIVERY="proxy", CADDY_ACCEL_REDIRECT_ENABLED=False)
    def test_proxy_mode_streams_ranges_from_r2_without_exposing_urls(self):
        video, content = self.make_ready_video()
        self.assertIn(("videos", video.storage_key), self.bucket.objects)

        response = self.client.get(f"/v/{self.token.public_token}/stream/", HTTP_RANGE="bytes=4-9")

        self.assertEqual(response.status_code, 206)
        self.assertEqual(b"".join(response.streaming_content), content[4:10])
        self.assertNotIn("Location", response)
        self.assertEqual(video.public_accesses.filter(action=PublicVideoAccess.Action.STREAM).count(), 1)

    @override_settings(STORAGE_BACKEND="r2", MEDIA_DELIVERY="signed", R2_SIGNED_URL_SECONDS=900)
    def test_signed_mode_redirects_only_after_the_event_link_is_validated(self):
        video, _ = self.make_ready_video()

        stream = self.client.get(f"/v/{self.token.public_token}/stream/")
        download = self.client.get(f"/v/{self.token.public_token}/download/")
        thumbnail = self.client.get(f"/v/{self.token.public_token}/thumbnail/")

        self.assertEqual(stream.status_code, 302)
        self.assertTrue(stream["Location"].startswith("https://r2.example/videos/"))
        self.assertIn("X-Amz-Expires=900", stream["Location"])
        self.assertEqual(stream["Cache-Control"], "private, no-store")
        self.assertIn("attachment", download["Location"])
        self.assertEqual(thumbnail.status_code, 302)
        self.assertEqual(video.public_accesses.filter(action=PublicVideoAccess.Action.STREAM).count(), 1)
        self.assertEqual(video.public_accesses.filter(action=PublicVideoAccess.Action.DOWNLOAD).count(), 1)

    @override_settings(STORAGE_BACKEND="r2", MEDIA_DELIVERY="signed")
    def test_signed_mode_never_signs_for_closed_events_or_unknown_links(self):
        self.make_ready_video()
        self.event.status = Event.Status.DELETED
        self.event.save(update_fields=("status",))

        closed = self.client.get(f"/v/{self.token.public_token}/stream/")
        unknown = self.client.get("/v/no-existe-este-token/stream/")

        self.assertEqual(closed.status_code, 404)
        self.assertNotIn("Location", closed)
        self.assertEqual(unknown.status_code, 404)

    @override_settings(STORAGE_BACKEND="r2", MEDIA_DELIVERY="signed")
    def test_videos_still_on_disk_are_served_by_the_server(self):
        _, content = self.make_ready_video(legacy_local=True)

        response = self.client.get(f"/v/{self.token.public_token}/stream/")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(b"".join(response.streaming_content), content)
