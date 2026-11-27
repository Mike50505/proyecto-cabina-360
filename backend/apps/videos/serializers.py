from rest_framework import serializers

from apps.events.public_links import public_video_url

from .models import Video


class VideoSerializer(serializers.ModelSerializer):
    public_token = serializers.CharField(read_only=True)
    public_url = serializers.SerializerMethodField()
    received_bytes = serializers.SerializerMethodField()

    class Meta:
        model = Video
        fields = (
            "id",
            "event_id",
            "original_filename",
            "size_bytes",
            "expected_size_bytes",
            "received_bytes",
            "mime_type",
            "duration_ms",
            "checksum_sha256",
            "status",
            "public_token",
            "public_url",
            "uploaded_at",
            "expires_at",
            "created_at",
            "updated_at",
        )

    def get_public_url(self, obj):
        return public_video_url(obj.public_token, self.context.get("request"))

    def get_received_bytes(self, obj):
        sessions = getattr(obj, "kiosk_upload_sessions", None)
        if sessions is not None:
            latest = sessions[0] if sessions else None
        else:
            latest = obj.upload_sessions.order_by("-created_at").first()
        if latest is None:
            return obj.size_bytes or 0
        return latest.received_bytes
