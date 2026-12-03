from datetime import timedelta

from django.contrib.auth import get_user_model
from django.urls import reverse
from django.utils import timezone
from rest_framework.test import APITestCase

from apps.core.tests.factories import create_operator_account
from apps.subscriptions.models import Plan, Subscription
from apps.subscriptions.providers import ManualSubscriptionProvider


class SubscriptionApiTests(APITestCase):
    def test_returns_only_authenticated_operator_subscription(self):
        user_a, operator_a, plan_a, _ = create_operator_account("subscription-a")
        _, _, plan_b, _ = create_operator_account("subscription-b")
        self.client.force_authenticate(user_a)

        response = self.client.get("/api/v1/subscription/")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["plan"]["code"], plan_a.code)
        self.assertNotEqual(response.data["plan"]["code"], plan_b.code)
        self.assertTrue(response.data["grants_access"])

    def test_expired_subscription_is_reported_without_access(self):
        user, _, _, subscription = create_operator_account("expired")
        subscription.expires_at = timezone.now() - timedelta(seconds=1)
        subscription.save(update_fields=("expires_at",))
        self.client.force_authenticate(user)

        response = self.client.get("/api/v1/subscription/")

        self.assertEqual(response.status_code, 200)
        self.assertFalse(response.data["grants_access"])

    def test_inactive_plan_does_not_grant_access(self):
        user, _, plan, _ = create_operator_account("inactive-plan")
        plan.is_active = False
        plan.save(update_fields=("is_active",))
        self.client.force_authenticate(user)

        response = self.client.get("/api/v1/subscription/")

        self.assertEqual(response.status_code, 200)
        self.assertFalse(response.data["grants_access"])

    def test_manual_provider_replaces_current_subscription(self):
        _, operator, plan, previous = create_operator_account("manual-provider")

        replacement = ManualSubscriptionProvider().assign(
            operator=operator,
            plan=plan,
            starts_at=timezone.now(),
            expires_at=timezone.now() + timedelta(days=60),
        )

        previous.refresh_from_db()
        self.assertFalse(previous.is_current)
        self.assertTrue(replacement.is_current)
        self.assertEqual(
            Subscription.objects.filter(operator=operator, is_current=True).count(), 1
        )

    def test_legacy_dictionary_features_are_returned_as_text_list(self):
        user, _, plan, _ = create_operator_account("legacy-features")
        plan.features = {"galeria_qr": True, "oculta": False}
        plan.save(update_fields=("features",))
        self.client.force_authenticate(user)
        response = self.client.get("/api/v1/subscription/")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["plan"]["features"], ["galeria qr"])

    def test_admin_can_replace_trial_with_paid_plan_after_transfer(self):
        _, operator, _, previous = create_operator_account("admin-paid-plan")
        plan = Plan.objects.get(code="essential-360")
        admin = get_user_model().objects.create_superuser("sales-admin@example.com", "admin-plan-password")
        self.client.force_login(admin)
        response = self.client.post(reverse("admin:subscriptions_subscription_add"), {
            "operator": str(operator.id), "plan": str(plan.id), "status": "ACTIVE",
            "provider": "MANUAL", "starts_at_0": "2026-12-03", "starts_at_1": "10:00:00",
            "expires_at_0": "", "expires_at_1": "", "is_current": "on", "provider_reference": "comprobante123",
        })
        self.assertEqual(response.status_code, 302, getattr(response, "context", None))
        previous.refresh_from_db()
        self.assertFalse(previous.is_current)
        active = Subscription.objects.get(operator=operator, is_current=True)
        self.assertEqual(active.plan, plan)
        self.assertEqual(active.expires_at - active.starts_at, timedelta(days=30))
