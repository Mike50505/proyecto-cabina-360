import hashlib
import io
from pathlib import Path
from tempfile import TemporaryDirectory

from django.test import SimpleTestCase

from apps.storage.exceptions import InvalidStorageKey, StorageValidationError
from apps.storage.local import LocalStorageProvider
from apps.storage.r2 import R2StorageProvider
from apps.storage.routing import RoutedStorageProvider

from .fake_s3 import FakeS3Client


class R2ProviderTests(SimpleTestCase):
    def setUp(self):
        self.client = FakeS3Client()
        self.provider = R2StorageProvider(self.client, "videos", prefix="prod")

    def test_put_stream_validates_size_and_returns_checksum(self):
        data = b"ftypisom-video" * 100
        stored = self.provider.put_stream("operators/a/v.mp4", io.BytesIO(data), expected_size=len(data))

        self.assertEqual(stored.sha256, hashlib.sha256(data).hexdigest())
        self.assertEqual(self.client.objects[("videos", "prod/operators/a/v.mp4")], data)
        self.assertEqual(self.client.content_types[("videos", "prod/operators/a/v.mp4")], "video/mp4")

    def test_short_or_long_streams_never_stay_in_the_bucket(self):
        with self.assertRaises(StorageValidationError):
            self.provider.put_stream("a/short.mp4", io.BytesIO(b"123"), expected_size=10)
        with self.assertRaises(StorageValidationError):
            self.provider.put_stream("a/long.mp4", io.BytesIO(b"x" * 20), expected_size=10)
        self.assertEqual(self.client.objects, {})

    def test_open_reads_ranges_lazily_for_video_seeking(self):
        data = bytes(range(256)) * 40
        self.provider.put_stream("a/v.mp4", io.BytesIO(data), expected_size=len(data))

        with self.provider.open("a/v.mp4") as stream:
            stream.seek(5000)
            self.assertEqual(stream.read(10), data[5000:5010])
            self.assertEqual(stream.seek(0, io.SEEK_END), len(data))

        self.assertEqual(self.client.ranges, ["bytes=5000-"])
        self.assertEqual(self.provider.size("a/v.mp4"), len(data))

    def test_missing_objects_behave_like_missing_files(self):
        self.assertFalse(self.provider.exists("a/none.mp4"))
        with self.assertRaises(FileNotFoundError):
            self.provider.open("a/none.mp4")
        self.assertFalse(self.provider.delete("a/none.mp4"))

    def test_keys_cannot_escape_the_prefix(self):
        for key in ("../x.mp4", "/abs.mp4", "a/../../b", ""):
            with self.assertRaises(InvalidStorageKey):
                self.provider.put_stream(key, io.BytesIO(b"x"), expected_size=1)

    def test_signed_url_forces_download_name_and_private_cache(self):
        self.provider.put_stream("a/v.mp4", io.BytesIO(b"x"), expected_size=1)
        url = self.provider.signed_url("a/v.mp4", expires=600, content_type="video/mp4", download=True, filename="mi video.mp4")

        self.assertIn("prod/a/v.mp4", url)
        self.assertIn("X-Amz-Expires=600", url)
        self.assertIn("attachment", url)
        self.assertIn("private%2C+no-store", url)


class RoutedProviderTests(SimpleTestCase):
    def setUp(self):
        self.temporary = TemporaryDirectory()
        self.local = LocalStorageProvider(Path(self.temporary.name))
        self.client = FakeS3Client()
        self.remote = R2StorageProvider(self.client, "videos")
        self.provider = RoutedStorageProvider(self.local, self.remote)

    def tearDown(self):
        self.temporary.cleanup()

    def test_upload_parts_stay_on_disk_and_final_video_goes_to_r2(self):
        parts = [b"ftypisom" + b"a" * 100, b"b" * 50]
        keys = []
        for number, part in enumerate(parts):
            key = f"temporary/upload/parts/{number:08d}"
            self.provider.put_stream(key, io.BytesIO(part), expected_size=len(part))
            keys.append(key)
        self.assertEqual(self.client.objects, {})

        whole = b"".join(parts)
        stored = self.provider.compose(
            keys, "operators/o/events/e/videos/v.mp4",
            expected_size=len(whole), expected_sha256=hashlib.sha256(whole).hexdigest(),
        )

        self.assertEqual(stored.size, len(whole))
        self.assertEqual(self.client.objects[("videos", "operators/o/events/e/videos/v.mp4")], whole)
        self.assertTrue(self.local.exists(keys[0]))  # las partes se borran después, como antes

    def test_wrong_checksum_removes_the_composed_object(self):
        self.provider.put_stream("temporary/u/parts/00000000", io.BytesIO(b"abc"), expected_size=3)
        with self.assertRaises(StorageValidationError):
            self.provider.compose(
                ["temporary/u/parts/00000000"], "operators/o/v.mp4", expected_size=3, expected_sha256="0" * 64
            )
        self.assertEqual(self.client.objects, {})

    def test_files_saved_before_r2_are_still_served_and_deleted(self):
        self.local.put_stream("operators/o/old.mp4", io.BytesIO(b"legacy"), expected_size=6)

        self.assertTrue(self.provider.exists("operators/o/old.mp4"))
        self.assertEqual(self.provider.size("operators/o/old.mp4"), 6)
        with self.provider.open("operators/o/old.mp4") as stream:
            self.assertEqual(stream.read(), b"legacy")
        self.assertIsNone(self.provider.signed_url("operators/o/old.mp4", expires=60))
        self.assertTrue(self.provider.delete("operators/o/old.mp4"))
        self.assertFalse(self.local.exists("operators/o/old.mp4"))

    def test_temporary_moves_stay_local(self):
        self.provider.put_stream("temporary/u/incoming/t", io.BytesIO(b"abc"), expected_size=3)
        self.provider.move("temporary/u/incoming/t", "temporary/u/parts/00000000")
        self.assertTrue(self.local.exists("temporary/u/parts/00000000"))
        self.assertEqual(self.client.objects, {})
