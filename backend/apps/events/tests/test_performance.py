import uuid
from io import BytesIO

from django.core.cache import cache
from rest_framework.test import APITestCase

from apps.subscriptions.services import storage_usage_bytes
from apps.videos.models import PublicVideoAccess, Video

from .test_deletion_and_roles import StorageMixin


class PublicAccessLoggingTests(StorageMixin, APITestCase):
    def setUp(self):
        super().setUp()
        cache.clear()

    def tearDown(self):
        cache.clear()
        super().tearDown()

    def test_many_range_requests_produce_a_single_access_row(self):
        path = f"/v/{self.token.public_token}/stream/"
        for start in range(0, 5):
            response = self.client.get(path, HTTP_RANGE=f"bytes={start}-")
            self.assertEqual(response.status_code, 206)
            b"".join(response.streaming_content)

        self.assertEqual(
            PublicVideoAccess.objects.filter(video=self.video, action=PublicVideoAccess.Action.STREAM).count(),
            1,
        )

    def test_download_is_recorded_separately_from_streaming(self):
        b"".join(self.client.get(f"/v/{self.token.public_token}/stream/").streaming_content)
        b"".join(self.client.get(f"/v/{self.token.public_token}/download/").streaming_content)

        actions = set(PublicVideoAccess.objects.filter(video=self.video).values_list("action", flat=True))
        self.assertEqual(actions, {PublicVideoAccess.Action.STREAM, PublicVideoAccess.Action.DOWNLOAD})


class SubscriptionUsageTests(StorageMixin, APITestCase):
    def test_usage_reports_real_events_and_reserved_storage(self):
        Video.objects.filter(pk=self.video.pk).update(processing_config={"effect_mode": "BOOMERANG"})
        self.client.force_authenticate(self.owner)

        usage = self.client.get("/api/v1/subscription/").data["usage"]

        self.assertEqual(usage["events_this_month"], 1)
        self.assertEqual(usage["storage_bytes"], 5 * 3)
        self.assertEqual(storage_usage_bytes(self.operator), 15)

    def test_deleted_videos_do_not_count_toward_storage(self):
        Video.objects.filter(pk=self.video.pk).update(status=Video.Status.DELETED)
        self.assertEqual(storage_usage_bytes(self.operator), 0)


class GalleryCspTests(StorageMixin, APITestCase):
    def test_gallery_page_has_strict_csp_and_self_hosted_assets(self):
        response = self.client.get(f"/e/{self.event.public_token}/")
        self.assertEqual(response.status_code, 200)
        self.assertIn("default-src 'self'", response["Content-Security-Policy"])
        self.assertContains(response, "/static/css/gallery")
        self.assertNotContains(response, "googleapis")
        video = self.client.get(f"/v/{self.token.public_token}/")
        self.assertContains(video, "/static/js/share.js")
        self.assertNotContains(video, "<script>")
