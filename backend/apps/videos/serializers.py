from rest_framework import serializers

from apps.events.public_links import public_video_url

from .models import Video


class VideoSerializer(serializers.ModelSerializer):
    public_token = serializers.CharField(read_only=True)
    public_url = serializers.SerializerMethodField()

    class Meta:
        model = Video
        fields = (
            "id",
            "event_id",
            "original_filename",
            "size_bytes",
            "expected_size_bytes",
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
