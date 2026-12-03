import json
import shutil
import subprocess
from dataclasses import dataclass
from pathlib import Path
from tempfile import TemporaryDirectory

from django.conf import settings

from apps.storage.service import StorageService
from apps.storage.capacity import ensure_storage_capacity

from .models import Video


class VideoProcessingError(RuntimeError):
    pass


@dataclass(frozen=True)
class ProcessedVideo:
    duration_ms: int
    thumbnail_storage_key: str
    storage_key: str = ""
    size_bytes: int = 0
    checksum_sha256: str = ""


def _run(command: list[str]) -> subprocess.CompletedProcess[str]:
    try:
        return subprocess.run(
            command,
            check=True,
            capture_output=True,
            text=True,
            timeout=10 * 60,
        )
    except (OSError, subprocess.SubprocessError) as exc:
        raise VideoProcessingError("No fue posible analizar el video.") from exc


def _probe(path: Path) -> int:
    result = _run(
        [
            "ffprobe",
            "-v",
            "error",
            "-select_streams",
            "v:0",
            "-show_entries",
            "stream=duration",
            "-of",
            "json",
            str(path),
        ]
    )
    try:
        payload = json.loads(result.stdout)
        streams = payload.get("streams") or []
        if not streams:
            raise ValueError
        duration = float(streams[0]["duration"])
    except (KeyError, TypeError, ValueError, json.JSONDecodeError) as exc:
        raise VideoProcessingError("El archivo no contiene un video reproducible.") from exc
    if duration <= 0:
        raise VideoProcessingError("La duración del video no es válida.")
    return round(duration * 1000)


# "reverse" guarda todos los cuadros sin comprimir en RAM: un 4K de 30 s superaba
# los 10 GB. Se limita el lado mayor a 1920 px (1080p) solo para efectos temporales.
TEMPORAL_MAX_EDGE = 1920
TEMPORAL_SCALE = (
    f"scale='min({TEMPORAL_MAX_EDGE},iw)':'min({TEMPORAL_MAX_EDGE},ih)'"
    ":force_original_aspect_ratio=decrease:force_divisible_by=2"
)


def temporal_effect_command(
    source: Path,
    output: Path,
    mode: str,
    duration_ms: int = 0,
    preserve_audio: bool = False,
    bitrate: int | None = None,
) -> list[str]:
    common = ["ffmpeg", "-v", "error", "-y", "-i", str(source)]
    if mode == "REVERSE":
        filters = ["-vf", f"{TEMPORAL_SCALE},reverse,setpts=PTS-STARTPTS", "-map", "0:v:0"]
    elif mode == "BOOMERANG":
        filters = [
            "-filter_complex",
            f"[0:v]{TEMPORAL_SCALE},split=2[forward][backward];"
            "[backward]reverse,setpts=PTS-STARTPTS[reverse];"
            "[forward][reverse]concat=n=2:v=1:a=0[outv]",
            "-map",
            "[outv]",
        ]
    elif mode == "NORMAL_SLOW_REVERSE":
        half = duration_ms / 2_000
        filters = [
            "-filter_complex",
            f"[0:v]{TEMPORAL_SCALE},split=2[firstsrc][secondsrc];"
            f"[firstsrc]trim=start=0:end={half:.6f},setpts=PTS-STARTPTS[first];"
            f"[secondsrc]trim=start={half:.6f},setpts=2*(PTS-STARTPTS)[slow];"
            "[first][slow]concat=n=2:v=1:a=0[forward];"
            "[forward]split=2[play][backsrc];"
            "[backsrc]reverse,setpts=PTS-STARTPTS[back];"
            "[play][back]concat=n=2:v=1:a=0[outv]",
            "-map",
            "[outv]",
        ]
    else:
        raise VideoProcessingError("El efecto temporal no es compatible.")
    audio_options = (
        # Pad with silence instead of looping. Looping reset the selected song at
        # every temporal-effect section, so a 10 s source restarted in each reverse
        # or slow-motion segment. The video remains the duration-defining stream.
        ["-map", "0:a?", "-af", "apad", "-c:a", "aac", "-shortest"]
        if preserve_audio
        else ["-an"]
    )
    video_bitrate = ["-b:v", str(bitrate)] if bitrate else []
    return common + filters + audio_options + video_bitrate + [
        "-c:v",
        "libx264",
        "-preset",
        "veryfast",
        "-crf",
        "20",
        "-pix_fmt",
        "yuv420p",
        "-movflags",
        "+faststart",
        str(output),
    ]


def process_video_file(video: Video, storage: StorageService | None = None) -> ProcessedVideo:
    storage = storage or StorageService()
    source_key = video.original_storage_key or video.storage_key
    if not source_key or not storage.provider.exists(source_key):
        raise VideoProcessingError("El archivo del video no existe.")

    with TemporaryDirectory(prefix="cabina360-video-") as directory:
        source_path = Path(directory) / "source.mp4"
        processed_path = Path(directory) / "processed.mp4"
        thumbnail_path = Path(directory) / "thumbnail.jpg"
        with storage.provider.open(source_key) as source, source_path.open("wb") as target:
            shutil.copyfileobj(source, target, length=1024 * 1024)

        mode = video.processing_config.get("effect_mode", "NORMAL")
        source_duration_ms = _probe(source_path)
        temporal_modes = {"REVERSE", "BOOMERANG", "NORMAL_SLOW_REVERSE"}
        if mode in temporal_modes and source_duration_ms > 30_000:
            raise VideoProcessingError("Reversa y boomerang admiten hasta 30 segundos.")
        media_path = source_path
        output_key = video.storage_key or source_key
        output_size = storage.provider.size(source_key)
        output_sha256 = video.checksum_sha256
        if mode in temporal_modes:
            multiplier = 4 if mode == "NORMAL_SLOW_REVERSE" else 2
            ensure_storage_capacity(source_path.stat().st_size * multiplier)
            _run(
                temporal_effect_command(
                    source_path,
                    processed_path,
                    mode,
                    source_duration_ms,
                    preserve_audio=bool(video.processing_config.get("preserve_audio", False)),
                    bitrate=video.processing_config.get("bitrate"),
                )
            )
            if not processed_path.is_file() or processed_path.stat().st_size == 0:
                raise VideoProcessingError("No fue posible generar el efecto temporal.")
            media_path = processed_path

        if video.trial_watermark:
            marked_path = Path(directory) / "watermarked.mp4"
            ensure_storage_capacity(media_path.stat().st_size * 2)
            _run([
                "ffmpeg", "-v", "error", "-y", "-i", str(media_path),
                "-i", str(Path(settings.BASE_DIR) / "static/img/trial-watermark.png"),
                "-filter_complex_threads", "1",
                "-filter_complex",
                "[1:v][0:v]scale2ref=w=iw*0.8:h=ow/mdar[mark][base];"
                "[base][mark]overlay=(W-w)/2:(H-h)/2[out]",
                "-map", "[out]", "-map", "0:a?", "-c:a", "copy",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                "-pix_fmt", "yuv420p", "-movflags", "+faststart", str(marked_path),
            ])
            media_path = marked_path

        if media_path != source_path:
            output_key = storage.processed_video_key(video.operator_id, video.event_id, video.id)
            with media_path.open("rb") as processed_stream:
                stored = storage.provider.put_stream(
                    output_key,
                    processed_stream,
                    expected_size=media_path.stat().st_size,
                )
            output_size = stored.size
            output_sha256 = stored.sha256

        duration_ms = _probe(media_path) if media_path != source_path else source_duration_ms
        capture_second = min(1.0, max(0.0, duration_ms / 2000))
        _run(
            [
                "ffmpeg",
                "-v",
                "error",
                "-y",
                "-ss",
                f"{capture_second:.3f}",
                "-i",
                str(media_path),
                "-frames:v",
                "1",
                "-vf",
                "scale='min(720,iw)':-2",
                "-q:v",
                "3",
                str(thumbnail_path),
            ]
        )
        if not thumbnail_path.is_file() or thumbnail_path.stat().st_size == 0:
            raise VideoProcessingError("No fue posible generar la miniatura.")

        key = storage.thumbnail_key(video.operator_id, video.event_id, video.id)
        with thumbnail_path.open("rb") as thumbnail:
            storage.provider.put_stream(
                key,
                thumbnail,
                expected_size=thumbnail_path.stat().st_size,
            )
    return ProcessedVideo(
        duration_ms=duration_ms,
        thumbnail_storage_key=key,
        storage_key=output_key,
        size_bytes=output_size,
        checksum_sha256=output_sha256,
    )
