import uuid

from django.utils import timezone
from rest_framework.test import APITestCase

from apps.core.tests.factories import create_operator_account
from apps.events.models import Event, EventType

from .test_events_api import event_payload


class OfflineEventSyncTests(APITestCase):
    def setUp(self):
        self.user, self.operator, self.plan, _ = create_operator_account("offline-events")
        login = self.client.post("/api/v1/auth/login/", {
            "email": self.user.email, "password": "a-secure-password",
        }, format="json")
        self.assertEqual(login.status_code, 200)
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {login.data['access']}")
        access = self.client.post("/api/v1/subscription/offline-access/", {
            "installation_id": str(uuid.uuid4()),
        }, format="json")
        self.assertEqual(access.status_code, 200)
        event_type = EventType.objects.get(code="party")
        self.payload = event_payload(event_type)
        self.payload.update(
            event_type=event_type.code,
            client_id=str(uuid.uuid4()),
            capture_grant=access.data["grant"],
            recorded_at=timezone.now().isoformat(),
        )

    def publish(self, **overrides):
        return self.client.post("/api/v1/events/sync/", {**self.payload, **overrides}, format="json")

    def test_publish_allocates_one_event_and_qr_despite_repeated_delivery(self):
        self.plan.max_events_per_month = 1
        self.plan.save(update_fields=("max_events_per_month",))
        first = self.publish()
        second = self.publish()
        self.assertEqual(first.status_code, 201, first.data)
        self.assertEqual(second.status_code, 200, second.data)
        self.assertEqual(first.data, second.data)
        self.assertEqual(first.data["id"], self.payload["client_id"])
        self.assertEqual(first.data["status"], "ACTIVE")
        self.assertTrue(first.data["public_url"])
        self.assertEqual(len(first.data["reserved_video_tokens"]), 3)
        self.assertEqual(Event.objects.filter(operator=self.operator).count(), 1)
        rejected = self.publish(client_id=str(uuid.uuid4()))
        self.assertEqual(rejected.data["error"]["code"], "EVENT_LIMIT_REACHED")
        video_id = str(uuid.uuid4())
        upload = self.client.post("/api/v1/uploads/", {
            "event_uuid": first.data["id"],
            "video_uuid": video_id,
            "capture_grant": self.payload["capture_grant"],
            "captured_at": self.payload["recorded_at"],
            "size_bytes": 100,
            "sha256": "a" * 64,
            "mime_type": "video/mp4",
            "original_filename": "offline.mp4",
        }, format="json", HTTP_IDEMPOTENCY_KEY=video_id)
        self.assertEqual(upload.status_code, 201, upload.data)
        self.assertTrue(upload.data["video"]["public_url"])

    def test_invalid_or_other_operator_grant_does_not_publish(self):
        invalid = self.publish(capture_grant=f'{self.payload["capture_grant"]}!')
        self.assertEqual(invalid.status_code, 403)
        other_user, *_ = create_operator_account("offline-events-other")
        self.client.force_authenticate(other_user)
        other_operator = self.publish()
        self.assertEqual(other_operator.status_code, 403)
        self.assertFalse(Event.objects.exists())
