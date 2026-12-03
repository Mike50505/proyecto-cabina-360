import uuid
from pathlib import Path
from shutil import which
from subprocess import check_output
from tempfile import TemporaryDirectory
from unittest import skipUnless
from unittest.mock import patch

from django.test import TestCase
from django.utils import timezone

from apps.core.tests.factories import create_operator_account
from apps.events.models import Event, EventType, ReservedVideoToken
from apps.storage.local import LocalStorageProvider
from apps.storage.service import StorageService

from ..models import Video
from ..processing import ProcessedVideo, _probe, _run, process_video_file, temporal_effect_command
from ..tasks import enqueue_unprocessed_videos, prepare_public_video


class VideoProcessingTaskTests(TestCase):
    def setUp(self):
        _, operator, _, _ = create_operator_account("processing")
        event = Event.objects.create(
            operator=operator,
            event_type=EventType.objects.get(code="party"),
            name="Evento procesamiento",
            event_date=timezone.now(),
            status=Event.Status.ACTIVE,
            settings={},
        )
        reservation = ReservedVideoToken.objects.create(
            event=event,
            status=ReservedVideoToken.Status.ASSIGNED,
        )
        self.video = Video.objects.create(
            id=uuid.uuid4(),
            operator=operator,
            event=event,
            token_reservation=reservation,
            original_filename="video.mp4",
            storage_key="video.mp4",
            expected_size_bytes=10,
            size_bytes=10,
            mime_type="video/mp4",
            expected_sha256="a" * 64,
            checksum_sha256="a" * 64,
            status=Video.Status.UPLOADED,
        )

    @patch("apps.videos.tasks.process_video_file")
    def test_task_publishes_video_and_token_idempotently(self, process):
        process.return_value = ProcessedVideo(8123, "thumbnails/video.jpg")

        first = prepare_public_video.run(str(self.video.id))
        second = prepare_public_video.run(str(self.video.id))

        self.video.refresh_from_db()
        self.video.token_reservation.refresh_from_db()
        self.assertEqual(first, Video.Status.READY)
        self.assertEqual(second, Video.Status.READY)
        self.assertEqual(self.video.status, Video.Status.READY)
        self.assertEqual(self.video.duration_ms, 8123)
        self.assertEqual(self.video.token_reservation.status, ReservedVideoToken.Status.READY)
        process.assert_called_once()

    @patch("apps.videos.tasks.prepare_public_video.delay")
    def test_recovery_enqueues_uploaded_video(self, delay):
        count = enqueue_unprocessed_videos()

        self.assertEqual(count, 1)
        delay.assert_called_once_with(str(self.video.id))

    def test_reverse_command_reencodes_muted_video(self):
        command = temporal_effect_command(Path("source.mp4"), Path("output.mp4"), "REVERSE")

        video_filter = command[command.index("-vf") + 1]
        self.assertTrue(video_filter.endswith("reverse,setpts=PTS-STARTPTS"))
        self.assertIn("min(1920,iw)", video_filter)
        self.assertIn("-an", command)
        self.assertIn("libx264", command)

    def test_temporal_command_applies_requested_video_bitrate(self):
        command = temporal_effect_command(
            Path("source.mp4"), Path("output.mp4"), "REVERSE", bitrate=8_000_000
        )

        self.assertEqual(command[command.index("-b:v") + 1], "8000000")

    def test_temporal_command_preserves_selected_audio(self):
        command = temporal_effect_command(
            Path("source.mp4"), Path("output.mp4"), "BOOMERANG", preserve_audio=True
        )

        self.assertNotIn("-an", command)
        self.assertIn("0:a?", command)
        self.assertIn("apad", command)
        self.assertNotIn("aloop=loop=-1:size=2147483647", command)
        self.assertIn("-shortest", command)

    def test_boomerang_command_concatenates_forward_and_reverse(self):
        command = temporal_effect_command(Path("source.mp4"), Path("output.mp4"), "BOOMERANG")

        graph = command[command.index("-filter_complex") + 1]
        self.assertIn("reverse", graph)
        self.assertIn("concat=n=2:v=1:a=0", graph)

    def test_composite_command_uses_normal_slow_and_reverse_sections(self):
        command = temporal_effect_command(
            Path("source.mp4"),
            Path("output.mp4"),
            "NORMAL_SLOW_REVERSE",
            duration_ms=8000,
        )

        graph = command[command.index("-filter_complex") + 1]
        self.assertIn("trim=start=0:end=4.000000", graph)
        self.assertIn("trim=start=4.000000,setpts=2*(PTS-STARTPTS)", graph)
        self.assertIn("[first][slow]concat=n=2:v=1:a=0[forward]", graph)
        self.assertIn("reverse,setpts=PTS-STARTPTS", graph)
        self.assertIn("[play][back]concat=n=2:v=1:a=0[outv]", graph)

    @patch("apps.videos.processing._run")
    def test_probe_uses_video_stream_duration_instead_of_longer_audio(self, run):
        run.return_value.stdout = '{"streams": [{"duration": "8.592278"}], "format": {"duration": "148.617292"}}'

        self.assertEqual(_probe(Path("video-with-long-song.mp4")), 8592)

    @skipUnless(which("ffmpeg") and which("ffprobe"), "Requiere FFmpeg y FFprobe.")
    def test_trial_video_publishes_a_watermarked_copy_of_unmarked_source(self):
        self.video.trial_watermark = True
        with TemporaryDirectory() as directory:
            root = Path(directory)
            storage = StorageService(LocalStorageProvider(root))
            source = root / self.video.storage_key
            _run([
                "ffmpeg", "-v", "error", "-f", "lavfi", "-i",
                "color=black:s=320x240:r=12:d=0.5", "-c:v", "libx264", str(source),
            ])
            result = process_video_file(self.video, storage)
            marked = root / result.storage_key
            self.assertNotEqual(marked, source)
            self.assertTrue(storage.provider.exists(result.thumbnail_storage_key))
            frame = check_output([
                "ffmpeg", "-v", "error", "-i", str(marked), "-frames:v", "1",
                "-pix_fmt", "gray", "-f", "rawvideo", "pipe:1",
            ], timeout=30)
            self.assertGreater(sum(pixel > 175 for pixel in frame), 200)
