from unittest.mock import patch

from django.contrib.auth.tokens import default_token_generator
from django.core import mail
from django.core.cache import cache
from django.test import override_settings
from django.utils.encoding import force_bytes
from django.utils.http import urlsafe_base64_encode
from rest_framework.test import APITestCase

from apps.core.tests.factories import create_operator_account


class SessionRevocationTests(APITestCase):
    def setUp(self):
        cache.clear()
        self.user, *_ = create_operator_account("revoke")

    def tearDown(self):
        cache.clear()

    def login(self):
        response = self.client.post(
            "/api/v1/auth/login/",
            {"email": self.user.email, "password": "a-secure-password"},
            format="json",
        )
        self.assertEqual(response.status_code, 200)
        return response.data

    def refresh(self, token):
        return self.client.post("/api/v1/auth/refresh/", {"refresh": token}, format="json")

    def test_password_change_revokes_other_sessions_and_returns_new_tokens(self):
        other_device = self.login()
        current = self.login()
        self.client.credentials(HTTP_AUTHORIZATION=f"Bearer {current['access']}")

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
        self.client.credentials()
        self.assertEqual(self.refresh(other_device["refresh"]).status_code, 401)
        self.assertEqual(self.refresh(current["refresh"]).status_code, 401)
        self.assertEqual(self.refresh(response.data["refresh"]).status_code, 200)

    def test_password_reset_revokes_sessions_and_verifies_email(self):
        session = self.login()
        self.user.refresh_from_db()  # el login actualiza last_login, que forma parte del token
        uid = urlsafe_base64_encode(force_bytes(self.user.pk))
        token = default_token_generator.make_token(self.user)

        response = self.client.post(
            f"/api/v1/auth/password/reset/{uid}/{token}/",
            {"new_password": "reset-secure-password", "confirm_password": "reset-secure-password"},
            format="json",
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(self.refresh(session["refresh"]).status_code, 401)
        self.user.refresh_from_db()
        self.assertTrue(self.user.email_verified)

    def test_browser_reset_form_shows_errors_as_html(self):
        uid = urlsafe_base64_encode(force_bytes(self.user.pk))
        token = default_token_generator.make_token(self.user)

        response = self.client.post(
            f"/api/v1/auth/password/reset/{uid}/{token}/",
            {"new_password": "12345678", "confirm_password": "87654321"},
        )

        self.assertEqual(response.status_code, 400)
        self.assertIn("text/html", response["Content-Type"])
        self.assertContains(response, "Las contraseñas no coinciden.", status_code=400)

    @override_settings(PUBLIC_URL_FROM_REQUEST=False, PUBLIC_BASE_URL="https://videos.example.com")
    def test_reset_link_ignores_the_host_header(self):
        self.client.post(
            "/api/v1/auth/password/reset/",
            {"email": self.user.email},
            format="json",
            HTTP_HOST="localhost",
        )
        self.assertEqual(len(mail.outbox), 1)
        self.assertIn("https://videos.example.com/api/v1/auth/password/reset/", mail.outbox[0].body)


@override_settings(GOOGLE_WEB_CLIENT_ID="test-client.apps.googleusercontent.com")
class GoogleAccountClaimTests(APITestCase):
    def setUp(self):
        cache.clear()
        # Simula a alguien que registró el correo de otra persona con su propia contraseña.
        self.user, *_ = create_operator_account("claim")

    def tearDown(self):
        cache.clear()

    def google_login(self):
        claims = {"email": self.user.email, "email_verified": True, "given_name": "Dueña"}
        with patch("google.oauth2.id_token.verify_oauth2_token", return_value=claims):
            return self.client.post("/api/v1/auth/google/", {"id_token": "token"}, format="json")

    def test_google_owner_neutralizes_preexisting_password_and_sessions(self):
        attacker_session = self.client.post(
            "/api/v1/auth/login/",
            {"email": self.user.email, "password": "a-secure-password"},
            format="json",
        ).data

        response = self.google_login()

        self.assertEqual(response.status_code, 200)
        self.user.refresh_from_db()
        self.assertTrue(self.user.email_verified)
        self.assertFalse(self.user.has_usable_password())
        refreshed = self.client.post("/api/v1/auth/refresh/", {"refresh": attacker_session["refresh"]}, format="json")
        self.assertEqual(refreshed.status_code, 401)

    def test_verified_account_keeps_its_password(self):
        self.user.email_verified = True
        self.user.save(update_fields=("email_verified",))

        self.assertEqual(self.google_login().status_code, 200)

        self.user.refresh_from_db()
        self.assertTrue(self.user.check_password("a-secure-password"))
