import hashlib
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import skipUnless

from django.contrib.auth import get_user_model
from django.core.files.uploadedfile import SimpleUploadedFile
from django.test import override_settings
from django.urls import reverse
from PIL import Image
from rest_framework.test import APITestCase

from apps.core.models import DesignAsset, SalesSettings
from apps.core.tests.factories import create_operator_account
from apps.subscriptions.models import Plan


class CatalogAdminTests(APITestCase):
    def setUp(self):
        self.directory = TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        override = override_settings(MEDIA_ROOT=Path(self.directory.name))
        override.enable()
        self.addCleanup(override.disable)
        self.admin = get_user_model().objects.create_superuser(
            "catalog-admin@example.com", "catalog-test-password"
        )

    def upload(self, kind, name, contents, mime):
        return self.client.post(reverse("admin:core_designasset_add"), {
            "title": name, "category": "Eventos", "kind": kind, "is_active": "on",
            "file": SimpleUploadedFile(name, contents, content_type=mime),
        })

    def test_admin_uploads_and_archives_a_downloadable_frame(self):
        image = Image.new("RGBA", (16, 16))
        image.putpixel((0, 0), (255, 255, 255, 255))
        output = BytesIO()
        image.save(output, "PNG")
        contents = output.getvalue()

        self.client.force_login(self.admin)
        response = self.upload("FRAME", "marco.png", contents, "image/png")
        self.assertEqual(response.status_code, 302, getattr(response, "context", None))
        asset = DesignAsset.objects.get()
        self.assertEqual(asset.sha256, hashlib.sha256(contents).hexdigest())

        self.client.logout()
        self.assertEqual(self.client.get("/api/v1/design-catalog/").status_code, 401)
        user, *_ = create_operator_account("design-catalog")
        self.client.force_authenticate(user)
        listing = self.client.get("/api/v1/design-catalog/")
        self.assertEqual(listing.data[0]["filename"], asset.filename)
        self.assertEqual(listing.data[0]["category"], "Eventos")
        download = self.client.get(f"/api/v1/design-catalog/{asset.id}/")
        self.assertEqual(download.headers["X-Asset-SHA256"], asset.sha256)
        self.assertEqual(b"".join(download.streaming_content), contents)

        DesignAsset.objects.filter(pk=asset.id).update(is_active=False)
        self.assertEqual(self.client.get("/api/v1/design-catalog/").data, [])
        archived = self.client.get(f"/api/v1/design-catalog/{asset.id}/")
        self.assertEqual(archived.status_code, 200)
        self.assertEqual(b"".join(archived.streaming_content), contents)

    def test_admin_rejects_invalid_files_and_opaque_frames_but_accepts_stickers(self):
        self.client.force_login(self.admin)
        self.assertEqual(self.upload("FRAME", "falso.png", b"not an image", "image/png").status_code, 200)
        self.assertEqual(self.upload("FONT", "falsa.ttf", b"not a font", "font/ttf").status_code, 200)

        output = BytesIO()
        Image.new("RGB", (16, 16), "white").save(output, "PNG")
        self.assertEqual(self.upload("FRAME", "opaco.png", output.getvalue(), "image/png").status_code, 200)
        self.assertFalse(DesignAsset.objects.exists())
        self.assertEqual(self.upload("STICKER", "sticker.png", output.getvalue(), "image/png").status_code, 302)

    @skipUnless(Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf").is_file(), "Requiere la fuente de prueba.")
    def test_admin_accepts_a_valid_font(self):
        self.client.force_login(self.admin)
        data = Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf").read_bytes()
        self.assertEqual(self.upload("FONT", "Fuente.ttf", data, "font/ttf").status_code, 302)
        self.assertEqual(DesignAsset.objects.get().mime_type, "font/ttf")

    def test_store_uses_admin_whatsapp_and_only_exposes_active_sales_plans(self):
        SalesSettings.objects.create(pk=1, whatsapp="+525512345678")
        user, *_ = create_operator_account("store")
        self.client.force_authenticate(user)
        response = self.client.get("/api/v1/store/")
        self.assertEqual(response.data["whatsapp"], "525512345678")
        self.assertEqual([plan["name"] for plan in response.data["plans"]], ["Esencial 360", "Pro 360"])
        self.assertEqual([plan["price"] for plan in response.data["plans"]], ["299.00", "699.00"])
        Plan.objects.filter(code="essential-360").update(is_active=False)
        self.assertEqual(len(self.client.get("/api/v1/store/").data["plans"]), 1)
