import re

from django.conf import settings
from rest_framework import serializers

from apps.videos.serializers import VideoSerializer

from .models import UploadPart, UploadSession

SHA256_PATTERN = re.compile(r"^[0-9a-fA-F]{64}$")


class UploadProcessingConfigSerializer(serializers.Serializer):
    effect_mode = serializers.ChoiceField(
        choices=("NORMAL", "SLOW_MOTION", "REVERSE", "BOOMERANG", "NORMAL_SLOW_REVERSE"),
        default="NORMAL",
    )
    preserve_audio = serializers.BooleanField(required=False)
    bitrate = serializers.IntegerField(min_value=500_000, max_value=100_000_000, required=False, allow_null=True)


class UploadCreateSerializer(serializers.Serializer):
    video_uuid = serializers.UUIDField()
    event_uuid = serializers.UUIDField()
    public_video_token = serializers.CharField(min_length=32, max_length=64, required=False)
    capture_grant = serializers.CharField(max_length=8192, required=False)
    captured_at = serializers.DateTimeField(required=False)
    trial_slot = serializers.UUIDField(required=False)
    original_filename = serializers.CharField(max_length=500)
    size_bytes = serializers.IntegerField(min_value=1)
    sha256 = serializers.CharField(min_length=64, max_length=64)
    mime_type = serializers.ChoiceField(choices=("video/mp4",))
    duration_ms = serializers.IntegerField(min_value=1, max_value=30 * 60 * 1000, required=False)
    processing_config = UploadProcessingConfigSerializer(required=False, default=dict)

    def validate_size_bytes(self, value):
        if value > settings.MAX_UPLOAD_SIZE_BYTES:
            raise serializers.ValidationError(
                "El archivo supera el máximo permitido.", code="upload_too_large"
            )
        return value

    def validate_sha256(self, value):
        if not SHA256_PATTERN.fullmatch(value):
            raise serializers.ValidationError(
                "Debe ser un SHA-256 hexadecimal.", code="invalid_sha256"
            )
        return value.lower()

    def validate(self, attrs):
        if not attrs.get("public_video_token") and not attrs.get("capture_grant"):
            raise serializers.ValidationError({"public_video_token": "El token del video es obligatorio."})
        mode = attrs.get("processing_config", {}).get("effect_mode", "NORMAL")
        if mode in {"REVERSE", "BOOMERANG", "NORMAL_SLOW_REVERSE"} and attrs.get("duration_ms", 0) > 30_000:
            raise serializers.ValidationError(
                {"duration_ms": "Reversa y boomerang admiten hasta 30 segundos."}
            )
        return attrs


class UploadPartSerializer(serializers.ModelSerializer):
    class Meta:
        model = UploadPart
        fields = ("number", "offset", "size_bytes", "sha256")


class UploadSessionSerializer(serializers.ModelSerializer):
    video = VideoSerializer(read_only=True)
    received_parts = UploadPartSerializer(source="parts", many=True, read_only=True)

    class Meta:
        model = UploadSession
        fields = (
            "id",
            "video",
            "status",
            "expected_size_bytes",
            "part_size_bytes",
            "received_bytes",
            "received_parts",
            "error_code",
            "expires_at",
            "completed_at",
            "created_at",
            "updated_at",
        )
