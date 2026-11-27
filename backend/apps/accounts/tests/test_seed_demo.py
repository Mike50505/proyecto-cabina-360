import os
from io import StringIO
from unittest.mock import patch

from django.core.management import call_command
from django.test import TestCase, override_settings

from apps.accounts.models import User
from apps.operators.models import OperatorMembership
from apps.subscriptions.models import Subscription


@override_settings(DEBUG=True)
class SeedDemoCommandTests(TestCase):
    def test_command_is_idempotent_and_creates_a_complete_account(self):
        call_command("seed_demo", password="Demo-Password-123")
        call_command("seed_demo", password="Demo-Password-123")

        user = User.objects.get(email="demo@cabina360.local")
        membership = OperatorMembership.objects.get(user=user)
        subscription = Subscription.objects.get(operator=membership.operator, is_current=True)

        self.assertTrue(user.check_password("Demo-Password-123"))
        self.assertEqual(membership.role, OperatorMembership.Role.OWNER)
        self.assertTrue(subscription.grants_access)
        self.assertEqual(User.objects.filter(email=user.email).count(), 1)

    def test_command_generates_a_random_password_when_none_is_given(self):
        with patch.dict("os.environ", {}, clear=False):
            os.environ.pop("DEMO_PASSWORD", None)
            call_command("seed_demo", stdout=StringIO())
        user = User.objects.get(email="demo@cabina360.local")
        self.assertTrue(user.has_usable_password())
        self.assertFalse(user.check_password("Cabina360Demo!"))
