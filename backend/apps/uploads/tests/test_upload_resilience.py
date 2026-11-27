import hashlib
import uuid
from datetime import timedelta
from pathlib import Path
from tempfile import TemporaryDirectory

from django.test import override_settings
from django.utils import timezone
from rest_framework.test import APITestCase

from apps.core.tests.factories import create_operator_account
from apps.events.models import Event, EventType, ReservedVideoToken
from apps.storage.service import get_storage_provider
from apps.uploads.models import UploadSession
from apps.uploads.tasks import cleanup_expired_upload_sessions
from apps.videos.models import Video


class UploadResilienceTests(APITestCase):
    def setUp(self):
        self.temporary = TemporaryDirectory()
        self.settings_override = override_settings(
            MEDIA_ROOT=Path(self.temporary.name),
            UPLOAD_PART_SIZE_BYTES=8,
            MIN_FREE_STORAGE_BYTES=0,
        )
        self.settings_override.enable()
        get_storage_provider.cache_clear()
        self.user, self.operator, _, _ = create_operator_account("resilience")
        self.event = Event.objects.create(
            operator=self.operator,
            event_type=EventType.objects.get(code="wedding"),
            name="Evento",
            event_date=timezone.now(),
            status=Event.Status.ACTIVE,
            settings={},
        )
        self.reservation = ReservedVideoToken.objects.create(event=self.event)
        self.video_uuid = uuid.uuid4()
        self.content = b"\x00\x00\x00\x18ftypmp42abcdefgh"
        self.client.force_authenticate(self.user)

    def tearDown(self):
        get_storage_provider.cache_clear()
        self.settings_override.disable()
        self.temporary.cleanup()

    def create(self, sha=None, key="android:video"):
        return self.client.post(
            "/api/v1/uploads/",
            {
                "video_uuid": str(self.video_uuid),
                "event_uuid": str(self.event.id),
                "public_video_token": self.reservation.public_token,
                "original_filename": "final.mp4",
                "size_bytes": len(self.content),
                "sha256": sha or hashlib.sha256(self.content).hexdigest(),
                "mime_type": "video/mp4",
                "duration_ms": 8000,
            },
            format="json",
            HTTP_IDEMPOTENCY_KEY=key,
        )

    def upload_all(self, upload_id):
        for number in range(0, len(self.content), 8):
            chunk = self.content[number:number + 8]
            response = self.client.put(
                f"/api/v1/uploads/{upload_id}/parts/{number // 8}/",
                data=chunk,
                content_type="application/octet-stream",
                HTTP_X_PART_SHA256=hashlib.sha256(chunk).hexdigest(),
            )
            self.assertIn(response.status_code, (200, 201))

    def incoming_files(self):
        return [path for path in Path(self.temporary.name).rglob("*") if path.is_file() and "incoming" in path.parts]

    def test_expired_session_is_revived_with_the_same_key(self):
        upload_id = self.create().data["id"]
        self.upload_all(upload_id)
        UploadSession.objects.filter(pk=upload_id).update(expires_at=timezone.now() - timedelta(seconds=1))
        with self.captureOnCommitCallbacks(execute=True):
            cleanup_expired_upload_sessions()

        retried = self.create()

        self.assertEqual(retried.status_code, 200)
        self.assertEqual(retried.data["id"], upload_id)
        self.assertEqual(retried.data["status"], UploadSession.Status.CREATED)
        self.assertEqual(retried.data["received_parts"], [])
        self.upload_all(upload_id)
        with self.captureOnCommitCallbacks(execute=False):
            completed = self.client.post(f"/api/v1/uploads/{upload_id}/complete/")
        self.assertEqual(completed.status_code, 200)
        self.assertEqual(completed.data["status"], UploadSession.Status.COMPLETED)

    def test_checksum_failure_is_persisted_and_retry_is_possible(self):
        upload_id = self.create(sha="0" * 64).data["id"]
        self.upload_all(upload_id)

        response = self.client.post(f"/api/v1/uploads/{upload_id}/complete/")

        self.assertEqual(response.status_code, 422)
        session = UploadSession.objects.select_related("video").get(pk=upload_id)
        self.assertEqual(session.status, UploadSession.Status.FAILED)
        self.assertEqual(session.error_code, "FINAL_CHECKSUM_MISMATCH")
        self.assertEqual(session.video.status, Video.Status.CORRUPT)
        self.assertEqual(self.create(sha="0" * 64).data["status"], UploadSession.Status.CREATED)

    def test_recent_verification_in_progress_returns_retryable_503(self):
        upload_id = self.create().data["id"]
        self.upload_all(upload_id)
        UploadSession.objects.filter(pk=upload_id).update(status=UploadSession.Status.VERIFYING, updated_at=timezone.now())

        response = self.client.post(f"/api/v1/uploads/{upload_id}/complete/")

        self.assertEqual(response.status_code, 503)
        self.assertEqual(response.data["error"]["code"], "UPLOAD_VERIFYING")

    def test_part_checksum_mismatch_and_duplicates_leave_no_temporary_files(self):
        upload_id = self.create().data["id"]
        bad = self.client.put(
            f"/api/v1/uploads/{upload_id}/parts/0/",
            data=self.content[:8],
            content_type="application/octet-stream",
            HTTP_X_PART_SHA256="f" * 64,
        )
        self.upload_all(upload_id)
        self.upload_all(upload_id)

        self.assertEqual(bad.status_code, 422)
        self.assertEqual(self.incoming_files(), [])
        session = UploadSession.objects.get(pk=upload_id)
        self.assertEqual(session.received_bytes, len(self.content))
        self.assertEqual(session.status, UploadSession.Status.RECEIVING)

    def test_activity_extends_session_expiry(self):
        upload_id = self.create().data["id"]
        soon = timezone.now() + timedelta(minutes=5)
        UploadSession.objects.filter(pk=upload_id).update(expires_at=soon)

        self.upload_all(upload_id)

        self.assertGreater(UploadSession.objects.get(pk=upload_id).expires_at, soon + timedelta(hours=1))
