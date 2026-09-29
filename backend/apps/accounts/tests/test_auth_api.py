from django.contrib.auth import get_user_model
from django.core.cache import cache
from rest_framework.test import APITestCase
from unittest.mock import patch

from apps.core.tests.factories import create_operator_account
from apps.core.throttles import LoginRateThrottle


class AuthenticationApiTests(APITestCase):
    def setUp(self):
        cache.clear()
        self.user, self.operator, _, _ = create_operator_account("auth")

    def tearDown(self):
        cache.clear()

    def login(self):
        return self.client.post(
            "/api/v1/auth/login/",
            {"email": self.user.email, "password": "a-secure-password"},
            format="json",
        )

    def test_registration_creates_owner_operator_and_membership(self):
        response = self.client.post(
            "/api/v1/auth/register/",
            {
                "email": "nuevo@example.com",
                "password": "new-secure-password",
                "confirm_password": "new-secure-password",
                "first_name": "Ana",
                "last_name": "López",
                "operator_name": "Cabina Ana",
            },
            format="json",
        )
        self.assertEqual(response.status_code, 201)
        user = get_user_model().objects.get(email="nuevo@example.com")
        self.assertEqual(response.data["user"]["first_name"], "Ana")
        self.assertEqual(response.data["operator"]["name"], "Cabina Ana")
        self.assertTrue(user.operator_memberships.filter(role="OWNER", is_active=True).exists())

    def test_registration_rejects_duplicate_email(self):
        response = self.client.post(
            "/api/v1/auth/register/",
            {"email": self.user.email, "password": "new-secure-password", "confirm_password": "new-secure-password", "first_name": "Ana", "operator_name": "Otra"},
            format="json",
        )
        self.assertEqual(response.status_code, 400)

    def test_registration_rejects_mismatched_passwords(self):
        response = self.client.post(
            "/api/v1/auth/register/",
            {"email": "otro@example.com", "password": "new-secure-password", "confirm_password": "different-password", "first_name": "Ana", "operator_name": "Otra"},
            format="json",
        )
        self.assertEqual(response.status_code, 400)

    def test_login_and_me_include_authenticated_operator(self):
        response = self.login()

        self.assertEqual(response.status_code, 200)
        self.assertIn("access", response.data)
        self.assertIn("refresh", response.data)
        self.assertEqual(response.data["operator"]["id"], str(self.operator.id))

        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {response.data['access']}")
        me = self.client.get("/api/v1/auth/me/")

        self.assertEqual(me.status_code, 200)
        self.assertEqual(me.data["user"]["email"], self.user.email)
        self.assertEqual(me.data["operator"]["id"], str(self.operator.id))

    def test_operator_can_update_own_profile_name(self):
        self.client.force_authenticate(self.user)

        response = self.client.patch(
            "/api/v1/auth/me/",
            {"first_name": "María", "last_name": "López"},
            format="json",
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.data["user"]["first_name"], "María")
        self.assertEqual(response.data["user"]["last_name"], "López")
        self.user.refresh_from_db()
        self.assertEqual(self.user.get_full_name(), "María López")

    def test_profile_update_requires_a_first_name(self):
        self.client.force_authenticate(self.user)

        response = self.client.patch(
            "/api/v1/auth/me/", {"first_name": "   "}, format="json"
        )

        self.assertEqual(response.status_code, 400)

    def test_operator_can_change_password_with_current_password(self):
        self.client.force_authenticate(self.user)

        response = self.client.post(
            "/api/v1/auth/password/",
            {
                "current_password": "a-secure-password",
                "new_password": "another-secure-password",
                "confirm_password": "another-secure-password",
            },
            format="json",
        )

        self.assertEqual(response.status_code, 200)
        self.user.refresh_from_db()
        self.assertTrue(self.user.check_password("another-secure-password"))

    def test_password_change_rejects_wrong_current_password(self):
        self.client.force_authenticate(self.user)

        response = self.client.post(
            "/api/v1/auth/password/",
            {
                "current_password": "incorrecta",
                "new_password": "another-secure-password",
                "confirm_password": "another-secure-password",
            },
            format="json",
        )

        self.assertEqual(response.status_code, 400)

    def test_password_reset_request_has_generic_response(self):
        response = self.client.post(
            "/api/v1/auth/password/reset/",
            {"email": self.user.email},
            format="json",
        )

        self.assertEqual(response.status_code, 200)
        self.assertIn("Si el correo está registrado", response.data["detail"])

    def test_password_reset_confirm_changes_password(self):
        from django.contrib.auth.tokens import default_token_generator
        from django.utils.encoding import force_bytes
        from django.utils.http import urlsafe_base64_encode

        uid = urlsafe_base64_encode(force_bytes(self.user.pk))
        token = default_token_generator.make_token(self.user)
        response = self.client.post(
            f"/api/v1/auth/password/reset/{uid}/{token}/",
            {"new_password": "reset-secure-password", "confirm_password": "reset-secure-password"},
            format="json",
        )

        self.assertEqual(response.status_code, 200)
        self.user.refresh_from_db()
        self.assertTrue(self.user.check_password("reset-secure-password"))

    def test_user_without_operator_cannot_login(self):
        user = get_user_model().objects.create_user(
            "alone@example.com", "a-secure-password"
        )

        response = self.client.post(
            "/api/v1/auth/login/",
            {"email": user.email, "password": "a-secure-password"},
            format="json",
        )

        self.assertEqual(response.status_code, 401)
        self.assertEqual(response.data["error"]["code"], "OPERATOR_INACTIVE")

    def test_refresh_rotates_and_logout_revokes_token(self):
        login = self.login()
        old_refresh = login.data["refresh"]

        rotated = self.client.post(
            "/api/v1/auth/refresh/", {"refresh": old_refresh}, format="json"
        )
        self.assertEqual(rotated.status_code, 200)
        self.assertIn("refresh", rotated.data)

        reused = self.client.post(
            "/api/v1/auth/refresh/", {"refresh": old_refresh}, format="json"
        )
        self.assertEqual(reused.status_code, 401)

        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {rotated.data['access']}")
        logout = self.client.post(
            "/api/v1/auth/logout/",
            {"refresh": rotated.data["refresh"]},
            format="json",
        )
        self.assertEqual(logout.status_code, 204)

        after_logout = self.client.post(
            "/api/v1/auth/refresh/",
            {"refresh": rotated.data["refresh"]},
            format="json",
        )
        self.assertEqual(after_logout.status_code, 401)

    def test_deactivated_operator_blocks_existing_access_token(self):
        login = self.login()
        self.operator.is_active = False
        self.operator.save(update_fields=("is_active",))
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {login.data['access']}")

        response = self.client.get("/api/v1/auth/me/")

        self.assertEqual(response.status_code, 401)

    def test_login_is_rate_limited_by_client_address(self):
        with patch.object(LoginRateThrottle, "rate", "2/minute", create=True):
            for _ in range(2):
                response = self.client.post(
                    "/api/v1/auth/login/",
                    {"email": self.user.email, "password": "incorrecta"},
                    format="json",
                )
                self.assertEqual(response.status_code, 401)

            limited = self.client.post(
                "/api/v1/auth/login/",
                {"email": self.user.email, "password": "incorrecta"},
                format="json",
            )

        self.assertEqual(limited.status_code, 429)
        self.assertEqual(limited.data["error"]["code"], "THROTTLED")
        self.assertIn("Retry-After", limited)
