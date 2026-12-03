import hashlib
import uuid
from datetime import timedelta
from unittest.mock import patch

from django.utils import timezone
from rest_framework.test import APITestCase

from apps.core.tests.factories import create_operator_account
from apps.events.models import Event, EventType
from apps.operators.models import OperatorMembership
from apps.subscriptions.models import FREE_TRIAL_PLAN, Subscription
from apps.subscriptions.offline import _read_grant
from apps.videos.models import Video


class OfflineAccessTests(APITestCase):
    def grant(self, installation_id=None):
        return self.client.post(
            "/api/v1/subscription/offline-access/",
            {"installation_id": str(installation_id or uuid.uuid4())},
            format="json",
        )

    def make_event(self, operator):
        return Event.objects.create(
            operator=operator,
            event_type=EventType.objects.get(code="party"),
            name="Cabina de prueba",
            event_date=timezone.now(),
            status=Event.Status.ACTIVE,
        )

    def upload(self, event, grant, captured_at=None, slot=None, video_id=None):
        video_id = video_id or uuid.uuid4()
        body = {
            "video_uuid": str(video_id),
            "event_uuid": str(event.id),
            "original_filename": "prueba.mp4",
            "size_bytes": 100,
            "sha256": hashlib.sha256(b"test").hexdigest(),
            "mime_type": "video/mp4",
            "capture_grant": grant,
            "captured_at": (captured_at or timezone.now()).isoformat(),
        }
        if slot:
            body["trial_slot"] = slot
        return self.client.post("/api/v1/uploads/", body, format="json", HTTP_IDEMPOTENCY_KEY=str(video_id))

    def test_registration_creates_one_free_trial_and_three_device_bound_slots(self):
        email = "prueba-offline@example.com"
        response = self.client.post("/api/v1/auth/register/", {
            "email": email, "first_name": "Demo", "operator_name": "Cabina demo",
            "password": "demo-offline-strong", "confirm_password": "demo-offline-strong",
        }, format="json")
        self.assertEqual(response.status_code, 201)
        membership = OperatorMembership.objects.get(user__email=email)
        operator = membership.operator
        self.assertEqual(operator.subscriptions.count(), 1)
        subscription = operator.subscriptions.get()
        self.assertEqual(subscription.plan.code, FREE_TRIAL_PLAN)
        self.assertEqual(subscription.status, Subscription.Status.TRIAL)
        self.assertIsNone(subscription.expires_at)

        self.client.force_authenticate(membership.user)
        installation_id = uuid.uuid4()
        first = self.grant(installation_id)
        self.assertEqual(first.status_code, 200)
        first_grant = first.data["grant"]
        claims = _read_grant(first_grant)
        self.assertEqual(len(claims["slots"]), 3)
        self.assertEqual(_read_grant(self.grant().data["grant"])["slots"], [])
        self.assertEqual(_read_grant(self.grant(installation_id).data["grant"])["slots"], claims["slots"])

        event = self.make_event(operator)
        self.assertEqual(self.upload(event, first_grant).status_code, 403)
        first_video_id = uuid.uuid4()
        self.assertEqual(self.upload(event, first_grant, slot=claims["slots"][0], video_id=first_video_id).status_code, 201)
        self.assertEqual(self.upload(event, first_grant, slot=claims["slots"][0], video_id=first_video_id).status_code, 200)
        for slot in claims["slots"][1:]:
            self.assertEqual(self.upload(event, first_grant, slot=slot).status_code, 201)
        fourth = self.upload(event, first_grant, slot=claims["slots"][0])
        self.assertEqual(fourth.status_code, 403)
        self.assertEqual(fourth.data["error"]["code"], "TRIAL_SLOT_USED")
        self.assertEqual(Video.objects.filter(operator=operator, trial_watermark=True).count(), 3)
        self.assertEqual(_read_grant(self.grant(installation_id).data["grant"])["trial_used"], 3)

    def test_signed_grant_uses_seven_days_or_the_earlier_plan_expiry(self):
        user, _, _, subscription = create_operator_account("offline")
        self.client.force_authenticate(user)
        subscription.expires_at = timezone.now() + timedelta(days=3)
        subscription.save(update_fields=("expires_at",))
        claims = _read_grant(self.grant().data["grant"])
        self.assertEqual(claims["until"], int(subscription.expires_at.timestamp()))
        subscription.expires_at = timezone.now() + timedelta(days=20)
        subscription.save(update_fields=("expires_at",))
        claims = _read_grant(self.grant().data["grant"])
        self.assertEqual(claims["until"] - claims["issued"], 7 * 24 * 3600)

    def test_paid_capture_can_sync_during_grace_but_requires_a_valid_grant(self):
        user, operator, _, subscription = create_operator_account("grace")
        self.client.force_authenticate(user)
        now = timezone.now()
        subscription.expires_at = now + timedelta(hours=1)
        subscription.save(update_fields=("expires_at",))
        grant = self.grant().data["grant"]
        captured = timezone.now()
        event = self.make_event(operator)
        with patch("django.utils.timezone.now", return_value=now + timedelta(days=1)):
            self.assertEqual(self.upload(event, grant, captured).status_code, 201)
            self.assertEqual(self.upload(event, grant, now + timedelta(hours=2)).status_code, 403)
            self.assertEqual(self.upload(event, grant + "!", now).status_code, 403)
        with patch("django.utils.timezone.now", return_value=now + timedelta(days=9)):
            self.assertEqual(self.upload(event, grant, now).status_code, 403)
