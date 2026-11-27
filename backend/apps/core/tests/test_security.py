from django.core.cache import cache
from django.test import Client, RequestFactory, TestCase, override_settings
from rest_framework.test import APITestCase

from apps.core.security import client_ip
from apps.core.tests.factories import create_operator_account


class AnonymousAccessTests(APITestCase):
    def test_private_endpoints_return_401_instead_of_500(self):
        for path in ("/api/v1/auth/me/", "/api/v1/events/", "/api/v1/subscription/", "/api/v1/devices/"):
            with self.subTest(path=path):
                response = self.client.get(path)
                self.assertEqual(response.status_code, 401)


class ClientIpTests(TestCase):
    def setUp(self):
        self.factory = RequestFactory()

    def test_uses_address_added_by_trusted_proxy(self):
        request = self.factory.get("/", HTTP_X_FORWARDED_FOR="6.6.6.6, 203.0.113.9", REMOTE_ADDR="10.0.0.2")
        with override_settings(REST_FRAMEWORK={"NUM_PROXIES": 1}):
            self.assertEqual(client_ip(request), "203.0.113.9")

    def test_ignores_forwarded_header_without_trusted_proxies(self):
        request = self.factory.get("/", HTTP_X_FORWARDED_FOR="6.6.6.6", REMOTE_ADDR="192.0.2.10")
        with override_settings(REST_FRAMEWORK={"NUM_PROXIES": 0}):
            self.assertEqual(client_ip(request), "192.0.2.10")


@override_settings(LOGIN_FAILURE_LIMIT=3, LOGIN_FAILURE_WINDOW_SECONDS=60)
class AccountLockoutTests(APITestCase):
    def setUp(self):
        cache.clear()
        self.user, *_ = create_operator_account("lockout")

    def tearDown(self):
        cache.clear()

    def attempt(self, password, address):
        return self.client.post(
            "/api/v1/auth/login/",
            {"email": self.user.email, "password": password},
            format="json",
            REMOTE_ADDR=address,
        )

    def test_account_is_locked_even_when_attacker_rotates_addresses(self):
        for index in range(3):
            self.assertEqual(self.attempt("incorrecta", f"198.51.100.{index}").status_code, 401)

        locked = self.attempt("a-secure-password", "198.51.100.99")

        self.assertEqual(locked.status_code, 429)
        self.assertEqual(locked.data["error"]["code"], "THROTTLED")

    def test_successful_login_resets_failure_counter(self):
        self.assertEqual(self.attempt("incorrecta", "198.51.100.1").status_code, 401)
        self.assertEqual(self.attempt("incorrecta", "198.51.100.1").status_code, 401)
        self.assertEqual(self.attempt("a-secure-password", "198.51.100.1").status_code, 200)
        self.assertEqual(self.attempt("incorrecta", "198.51.100.1").status_code, 401)
        self.assertEqual(self.attempt("a-secure-password", "198.51.100.1").status_code, 200)


@override_settings(LOGIN_FAILURE_LIMIT=3, LOGIN_FAILURE_WINDOW_SECONDS=60)
class AdminLoginProtectionTests(TestCase):
    def setUp(self):
        cache.clear()
        from django.contrib.auth import get_user_model

        get_user_model().objects.create_superuser("root@example.com", "a-very-secure-admin-password")

    def tearDown(self):
        cache.clear()

    def post(self, password, address):
        client = Client(REMOTE_ADDR=address)
        return client.post("/admin/login/", {"username": "root@example.com", "password": password})

    def test_admin_account_is_locked_after_repeated_failures(self):
        for index in range(3):
            self.assertEqual(self.post("guess", f"203.0.113.{index}").status_code, 200)

        locked = self.post("a-very-secure-admin-password", "203.0.113.50")

        self.assertEqual(locked.status_code, 429)

    def test_correct_admin_password_still_works_before_lockout(self):
        response = self.post("a-very-secure-admin-password", "203.0.113.60")
        self.assertEqual(response.status_code, 302)


class HealthEndpointTests(APITestCase):
    def test_liveness_is_independent_from_disk_capacity(self):
        with override_settings(MIN_FREE_STORAGE_BYTES=10**18):
            live = self.client.get("/api/v1/health/live/")
            ready = self.client.get("/api/v1/health/")
        self.assertEqual(live.status_code, 200)
        self.assertEqual(ready.status_code, 503)

    def test_public_health_does_not_disclose_disk_sizes(self):
        body = self.client.get("/api/v1/health/").json()
        self.assertNotIn("total_bytes", body.get("storage") or {})
        self.assertNotIn("free_bytes", body.get("storage") or {})

    def test_health_endpoints_are_exempt_from_ssl_redirect(self):
        with override_settings(SECURE_SSL_REDIRECT=True, SECURE_REDIRECT_EXEMPT=[r"^api/v1/health/(live/)?$"]):
            client = Client()
            self.assertEqual(client.get("/api/v1/health/live/").status_code, 200)
            self.assertEqual(client.get("/api/v1/auth/me/").status_code, 301)


class ContentSecurityPolicyTests(TestCase):
    def test_public_pages_send_csp_and_load_no_third_party_assets(self):
        response = Client().get("/e/token-inexistente-para-probar-la-cabecera/")
        unavailable = self.client.get("/api/v1/auth/password/reset/MQ/token-invalido/")
        for page in (response, unavailable):
            if page.status_code == 404:
                continue
            self.assertIn("script-src 'self'", page["Content-Security-Policy"])
            self.assertNotContains(page, "fonts.googleapis.com", status_code=page.status_code)
            self.assertNotContains(page, "<script>", status_code=page.status_code)

    def test_admin_is_excluded_from_strict_csp(self):
        response = Client().get("/admin/login/")
        self.assertEqual(response.status_code, 200)
        self.assertNotIn("Content-Security-Policy", response)
