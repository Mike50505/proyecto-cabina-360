import uuid
from datetime import timedelta
from io import BytesIO, StringIO
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

from django.core.management import call_command
from django.test import override_settings
from django.utils import timezone
from rest_framework.test import APITestCase

from apps.core.tests.factories import create_operator_account
from apps.operators.models import OperatorMembership
from apps.storage.service import StorageService, get_storage_provider
from apps.videos.models import Video
from apps.videos.processing import ProcessedVideo
from apps.videos.services import delete_video
from apps.videos.tasks import prepare_public_video

from ..models import Event, EventType, ReservedVideoToken
from ..tasks import delete_expired_events


class StorageMixin:
    def setUp(self):
        self.temporary = TemporaryDirectory()
        self.settings_override = override_settings(MEDIA_ROOT=Path(self.temporary.name))
        self.settings_override.enable()
        get_storage_provider.cache_clear()
        self.owner, self.operator, _, _ = create_operator_account("deletion")
        self.event = Event.objects.create(
            operator=self.operator,
            event_type=EventType.objects.get(code="party"),
            name="Evento",
            event_date=timezone.now(),
            status=Event.Status.ACTIVE,
            settings={},
        )
        self.token = ReservedVideoToken.objects.create(event=self.event, status=ReservedVideoToken.Status.ASSIGNED)
        self.video_id = uuid.uuid4()
        self.video_key = StorageService.video_key(self.operator.id, self.event.id, self.video_id)
        get_storage_provider().put_stream(self.video_key, BytesIO(b"video"), expected_size=5)
        self.video = Video.objects.create(
            id=self.video_id,
            operator=self.operator,
            event=self.event,
            token_reservation=self.token,
            original_filename="v.mp4",
            expected_size_bytes=5,
            size_bytes=5,
            mime_type="video/mp4",
            expected_sha256="0" * 64,
            status=Video.Status.READY,
            storage_key=self.video_key,
            original_storage_key=self.video_key,
        )

    def tearDown(self):
        get_storage_provider.cache_clear()
        self.settings_override.disable()
        self.temporary.cleanup()


class EventDeletionTests(StorageMixin, APITestCase):
    def test_deleting_an_event_purges_its_media(self):
        self.client.force_authenticate(self.owner)
        with self.captureOnCommitCallbacks(execute=False):
            response = self.client.delete(f"/api/v1/events/{self.event.id}/")
        self.event.refresh_from_db()
        self.assertEqual(response.status_code, 204)
        self.assertEqual(self.event.status, Event.Status.PENDING_DELETE)
        self.assertFalse(self.event.public_access_enabled)

        delete_expired_events()

        self.event.refresh_from_db()
        self.video.refresh_from_db()
        self.assertEqual(self.event.status, Event.Status.DELETED)
        self.assertEqual(self.video.status, Video.Status.DELETED)
        self.assertFalse(get_storage_provider().exists(self.video_key))

    def test_purge_command_lists_by_default_and_only_marks_with_apply(self):
        Event.objects.filter(pk=self.event.pk).update(status=Event.Status.DELETED)

        out = StringIO()
        call_command("purge_deleted_events", stdout=out)
        self.event.refresh_from_db()
        self.assertEqual(self.event.status, Event.Status.DELETED)
        self.assertIn("No se modificó nada", out.getvalue())

        call_command("purge_deleted_events", "--apply", stdout=StringIO())
        self.event.refresh_from_db()
        self.assertEqual(self.event.status, Event.Status.PENDING_DELETE)
        self.assertTrue(get_storage_provider().exists(self.video_key))


class OwnerOnlyDeletionTests(StorageMixin, APITestCase):
    def setUp(self):
        super().setUp()
        from django.contrib.auth import get_user_model

        self.employee = get_user_model().objects.create_user("empleado@example.com", "a-secure-password")
        OperatorMembership.objects.create(
            user=self.employee, operator=self.operator, role=OperatorMembership.Role.EMPLOYEE
        )

    def test_employee_cannot_delete_events_or_delivered_videos(self):
        Video.objects.filter(pk=self.video.pk).update(created_at=timezone.now() - timedelta(hours=2))
        self.client.force_authenticate(self.employee)
        event_response = self.client.delete(f"/api/v1/events/{self.event.id}/")
        video_response = self.client.delete(f"/api/v1/videos/{self.video.id}/")

        self.assertEqual(event_response.status_code, 403)
        self.assertEqual(video_response.status_code, 403)
        self.event.refresh_from_db()
        self.video.refresh_from_db()
        self.assertEqual(self.event.status, Event.Status.ACTIVE)
        self.assertEqual(self.video.status, Video.Status.READY)

    @override_settings(VIDEO_RETAKE_WINDOW_SECONDS=1800)
    def test_employee_can_discard_a_fresh_take(self):
        # "Repetir" en la app: la toma ya se subió para mostrar el resultado final con efectos.
        self.client.force_authenticate(self.employee)

        response = self.client.delete(f"/api/v1/videos/{self.video.id}/")

        self.assertEqual(response.status_code, 204)
        self.video.refresh_from_db()
        self.assertNotEqual(self.video.status, Video.Status.READY)

    def test_employee_can_still_read_event_videos(self):
        self.client.force_authenticate(self.employee)
        self.assertEqual(self.client.get(f"/api/v1/events/{self.event.id}/videos/").status_code, 200)


class ProcessingRaceTests(StorageMixin, APITestCase):
    def test_video_deleted_during_processing_is_not_published(self):
        Video.objects.filter(pk=self.video.pk).update(status=Video.Status.UPLOADED)
        processed_key = StorageService.processed_video_key(self.operator.id, self.event.id, self.video_id)
        thumbnail_key = StorageService.thumbnail_key(self.operator.id, self.event.id, self.video_id)

        def process_then_operator_deletes(video):
            provider = get_storage_provider()
            delete_video(Video.objects.get(pk=video.pk))
            # ffmpeg termina después del borrado y escribe sus archivos.
            provider.put_stream(processed_key, BytesIO(b"out"), expected_size=3)
            provider.put_stream(thumbnail_key, BytesIO(b"jpg"), expected_size=3)
            return ProcessedVideo(duration_ms=1000, thumbnail_storage_key=thumbnail_key, storage_key=processed_key, size_bytes=3)

        with patch("apps.videos.tasks.process_video_file", side_effect=process_then_operator_deletes):
            with self.captureOnCommitCallbacks(execute=True):
                result = prepare_public_video.run(str(self.video_id))

        self.video.refresh_from_db()
        self.token.refresh_from_db()
        self.assertEqual(result, Video.Status.DELETED)
        self.assertEqual(self.video.status, Video.Status.DELETED)
        self.assertEqual(self.token.status, ReservedVideoToken.Status.EXPIRED)
        self.assertFalse(get_storage_provider().exists(processed_key))
        self.assertFalse(get_storage_provider().exists(thumbnail_key))
        self.assertEqual(self.client.get(f"/v/{self.token.public_token}/stream/").status_code, 404)
