from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace
from unittest.mock import patch

from django.test import override_settings
from rest_framework.test import APITestCase


class HealthViewTests(APITestCase):
    def test_health_reports_database_and_storage(self):
        with TemporaryDirectory() as directory, override_settings(
            MEDIA_ROOT=Path(directory), MIN_FREE_STORAGE_BYTES=0
        ):
            response = self.client.get("/api/v1/health/")

        self.assertEqual(response.status_code, 200)
        body = response.json()
        self.assertEqual(body["status"], "ok")
        self.assertEqual(
            body["checks"],
            {"database": True, "storage": True, "storage_capacity": True},
        )
        self.assertTrue(body["storage"]["healthy"])

    @override_settings(METRICS_TOKEN="monitor-secret", MIN_FREE_STORAGE_BYTES=0)
    def test_metrics_require_token_and_report_operational_counts(self):
        hidden = self.client.get("/api/v1/operations/metrics/")
        response = self.client.get(
            "/api/v1/operations/metrics/",
            HTTP_AUTHORIZATION="Bearer monitor-secret",
        )

        self.assertEqual(hidden.status_code, 404)
        self.assertEqual(response.status_code, 200)
        body = response.json()
        self.assertIn("storage", body)
        self.assertIn("active", body["uploads"])
        self.assertIn("failed", body["videos"])

    def test_health_reports_unhealthy_when_disk_reserve_is_exhausted(self):
        disk = SimpleNamespace(total=1_000, used=950, free=50)
        with TemporaryDirectory() as directory, override_settings(
            MEDIA_ROOT=Path(directory), MIN_FREE_STORAGE_BYTES=100
        ), patch("apps.storage.capacity.shutil.disk_usage", return_value=disk):
            response = self.client.get("/api/v1/health/")

        self.assertEqual(response.status_code, 503)
        self.assertFalse(response.json()["checks"]["storage_capacity"])
