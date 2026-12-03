from rest_framework import serializers

from apps.operators.services import membership_for_user

from .models import Event, EventType, ReservedVideoToken
from .public_links import public_event_url, public_video_url
from .services import DEFAULT_TOKEN_POOL_SIZE, create_event


class EventTypeSerializer(serializers.ModelSerializer):
    class Meta:
        model = EventType
        fields = ("id", "code", "name", "icon")


class OverlayElementSerializer(serializers.Serializer):
    id = serializers.RegexField(r"^[A-Za-z0-9_-]{1,64}$")
    type = serializers.ChoiceField(choices=("TEXT", "STICKER"))
    content = serializers.CharField(max_length=120, allow_blank=True, default="")
    asset = serializers.RegexField(r"^[A-Za-z0-9_.-]{0,96}$", allow_blank=True, default="")
    font = serializers.RegexField(r"^[A-Za-z0-9_.-]{1,96}$", default="amelina_script.ttf")
    font_size = serializers.FloatField(min_value=20, max_value=640, default=64)
    color = serializers.RegexField(r"^#[0-9A-Fa-f]{6}$", default="#FFFFFF")
    alignment = serializers.ChoiceField(choices=("LEFT", "CENTER", "RIGHT"), default="CENTER")
    x = serializers.FloatField(min_value=0, max_value=1, default=0.5)
    y = serializers.FloatField(min_value=0, max_value=1, default=0.5)
    scale = serializers.FloatField(min_value=0.2, max_value=4, default=1)
    rotation = serializers.FloatField(min_value=-180, max_value=180, default=0)
    z_index = serializers.IntegerField(min_value=0, max_value=100, default=1)
    # Estilo del editor (opcionales: los diseños guardados antes se ven igual que siempre).
    opacity = serializers.FloatField(min_value=0.1, max_value=1, default=1)
    flip_x = serializers.BooleanField(default=False)
    stroke_width = serializers.FloatField(min_value=0, max_value=0.2, default=0)
    stroke_color = serializers.RegexField(r"^#[0-9A-Fa-f]{6}$", default="#000000")
    shadow = serializers.BooleanField(default=False)
    background_color = serializers.RegexField(r"^(#[0-9A-Fa-f]{6})?$", allow_blank=True, default="")
    letter_spacing = serializers.FloatField(min_value=-0.1, max_value=0.5, default=0)

    def validate_content(self, value):
        if value.count("\n") > 2:
            raise serializers.ValidationError("El texto admite hasta 3 renglones.")
        return value

    def validate(self, attrs):
        if attrs["type"] == "STICKER" and not attrs["asset"]:
            raise serializers.ValidationError({"asset": "Selecciona un sticker."})
        return attrs


class OverlayTemplateSerializer(serializers.Serializer):
    aspect_ratio = serializers.ChoiceField(choices=("9:16", "16:9", "1:1"), default="9:16")
    frame_asset = serializers.RegexField(r"^(NONE|[A-Za-z0-9_.-]{1,96})$", default="NONE")
    elements = OverlayElementSerializer(many=True, default=list)

    def validate_elements(self, value):
        if len(value) > 24:
            raise serializers.ValidationError("El diseño admite hasta 24 elementos.")
        ids = [element["id"] for element in value]
        if len(ids) != len(set(ids)):
            raise serializers.ValidationError("Los elementos deben tener identificadores únicos.")
        return value


class SpeedSegmentSerializer(serializers.Serializer):
    order = serializers.IntegerField(min_value=0, max_value=7)
    speed = serializers.FloatField(min_value=0.25, max_value=2.0)
    start_ratio = serializers.FloatField(min_value=0.0, max_value=1.0)
    end_ratio = serializers.FloatField(min_value=0.0, max_value=1.0)

    def validate(self, attrs):
        if attrs["end_ratio"] <= attrs["start_ratio"]:
            raise serializers.ValidationError("El final debe ser posterior al inicio.")
        return attrs


class EventSettingsSerializer(serializers.Serializer):
    capture_mode = serializers.ChoiceField(choices=("360", "photo"), default="360")
    resolution = serializers.ChoiceField(choices=("720p", "1080p", "4K"))
    camera_id = serializers.CharField(max_length=180)
    bitrate_mode = serializers.ChoiceField(
        choices=("AUTOMATIC", "LOW", "MEDIUM", "HIGH", "MAXIMUM", "ADVANCED"),
        default="AUTOMATIC",
    )
    bitrate = serializers.IntegerField(min_value=500_000, max_value=100_000_000, required=False)
    # Cuadros por segundo de la grabación (60 hace la cámara lenta más fluida).
    frame_rate = serializers.ChoiceField(choices=(24, 30, 60), default=30)
    duration_seconds = serializers.IntegerField(min_value=3, max_value=30)
    countdown_seconds = serializers.IntegerField(min_value=0, max_value=5, default=3)
    orientation = serializers.ChoiceField(choices=("PORTRAIT", "LANDSCAPE"))
    effect_mode = serializers.ChoiceField(
        choices=("NORMAL", "SLOW_MOTION", "REVERSE", "BOOMERANG", "NORMAL_SLOW_REVERSE"), default="NORMAL"
    )
    speed_factor = serializers.FloatField(min_value=0.25, max_value=2.0, default=1.0)
    speed_effect = serializers.CharField(max_length=40, default="normal")
    speed_segments = SpeedSegmentSerializer(many=True, default=list)
    overlay_text = serializers.CharField(
        max_length=80, allow_blank=True, required=False, default=""
    )
    overlay_x = serializers.FloatField(min_value=-1.0, max_value=1.0, default=0.0)
    overlay_y = serializers.FloatField(min_value=-1.0, max_value=1.0, default=-0.82)
    overlay_scale = serializers.FloatField(min_value=0.1, max_value=1.0, default=0.55)
    overlay_opacity = serializers.FloatField(min_value=0.1, max_value=1.0, default=0.92)
    overlay_font = serializers.ChoiceField(
        choices=("SANS", "SERIF", "MONOSPACE"), default="SANS"
    )
    overlay_color = serializers.RegexField(
        regex=r"^#[0-9A-Fa-f]{6}$", default="#FFFFFF"
    )
    sticker = serializers.ChoiceField(
        choices=("NONE", "HEARTS", "STARS", "CELEBRATION", "RINGS"), default="NONE"
    )
    sticker_x = serializers.FloatField(min_value=-1.0, max_value=1.0, default=0.72)
    sticker_y = serializers.FloatField(min_value=-1.0, max_value=1.0, default=0.72)
    sticker_scale = serializers.FloatField(min_value=0.1, max_value=1.0, default=0.35)
    frame_style = serializers.ChoiceField(
        choices=("NONE", "CLASSIC_WHITE", "GOLD", "NEON"), default="NONE"
    )
    design = OverlayTemplateSerializer(required=False, default=dict)
    overlay_asset_id = serializers.RegexField(
        regex=r"^[a-f0-9]{64}$", allow_blank=True, required=False, default=""
    )
    cover_asset_id = serializers.RegexField(
        regex=r"^[a-f0-9]{64}$", allow_blank=True, required=False, default=""
    )
    final_asset_id = serializers.RegexField(
        regex=r"^[a-f0-9]{64}$", allow_blank=True, required=False, default=""
    )
    overlay_image_x = serializers.FloatField(min_value=-1.0, max_value=1.0, default=0.72)
    overlay_image_y = serializers.FloatField(min_value=-1.0, max_value=1.0, default=-0.72)
    overlay_image_scale = serializers.FloatField(min_value=0.05, max_value=1.0, default=0.22)
    overlay_image_opacity = serializers.FloatField(min_value=0.1, max_value=1.0, default=0.92)
    audio_asset_id = serializers.RegexField(
        regex=r"^[a-f0-9]{64}$", allow_blank=True, required=False, default=""
    )
    audio_name = serializers.CharField(max_length=100, allow_blank=True, required=False, default="")
    audio_music_volume = serializers.FloatField(min_value=0.0, max_value=1.0, required=False, default=0.7)
    audio_mic_volume = serializers.FloatField(min_value=0.0, max_value=1.0, required=False, default=0.85)
    audio_start_seconds = serializers.FloatField(min_value=0.0, max_value=3600.0, required=False, default=0.0)
    audio_end_seconds = serializers.FloatField(min_value=0.0, max_value=3600.0, required=False, default=0.0)
    audio_fade_in_seconds = serializers.FloatField(min_value=0.0, max_value=5.0, required=False, default=0.5)
    audio_fade_out_seconds = serializers.FloatField(min_value=0.0, max_value=5.0, required=False, default=0.8)
    boomerang_enabled = serializers.BooleanField(required=False, default=False)
    motion_sensor_enabled = serializers.BooleanField(required=False, default=False)

    def validate(self, attrs):
        if attrs["bitrate_mode"] == "ADVANCED" and "bitrate" not in attrs:
            raise serializers.ValidationError(
                {"bitrate": "Es obligatorio en el modo avanzado."}
            )
        if attrs["bitrate_mode"] != "ADVANCED":
            attrs.pop("bitrate", None)
        if attrs["effect_mode"] == "SLOW_MOTION" and attrs["speed_factor"] >= 1.0:
            raise serializers.ValidationError(
                {"speed_factor": "Debe ser menor que 1 para cámara lenta."}
            )
        segments = attrs.get("speed_segments") or []
        if segments:
            ordered = sorted(segments, key=lambda item: item["order"])
            if len(ordered) > 8 or ordered[0]["start_ratio"] != 0.0 or ordered[-1]["end_ratio"] != 1.0:
                raise serializers.ValidationError({"speed_segments": "Los segmentos deben cubrir todo el video."})
            if any(abs(left["end_ratio"] - right["start_ratio"]) > 0.0001 for left, right in zip(ordered, ordered[1:])):
                raise serializers.ValidationError({"speed_segments": "Los segmentos no pueden tener espacios."})
        if attrs.get("audio_end_seconds", 0) and attrs["audio_end_seconds"] <= attrs.get("audio_start_seconds", 0):
            raise serializers.ValidationError({"audio_end_seconds": "El final debe ser posterior al inicio."})
        return attrs


class ReservedVideoTokenSerializer(serializers.ModelSerializer):
    public_url = serializers.SerializerMethodField()

    class Meta:
        model = ReservedVideoToken
        fields = ("id", "public_token", "public_url", "status")

    def get_public_url(self, obj):
        return public_video_url(obj.public_token, self.context.get("request"))


class EventSerializer(serializers.ModelSerializer):
    event_type = serializers.PrimaryKeyRelatedField(
        queryset=EventType.objects.filter(is_active=True)
    )
    event_type_detail = EventTypeSerializer(source="event_type", read_only=True)
    settings = EventSettingsSerializer()
    public_url = serializers.SerializerMethodField()
    reserved_video_tokens = ReservedVideoTokenSerializer(
        source="video_tokens", many=True, read_only=True
    )
    available_branding_asset_ids = serializers.SerializerMethodField()
    token_pool_size = serializers.IntegerField(
        min_value=1,
        max_value=100,
        default=DEFAULT_TOKEN_POOL_SIZE,
        write_only=True,
    )

    class Meta:
        model = Event
        fields = (
            "id",
            "name",
            "description",
            "event_type",
            "event_type_detail",
            "event_date",
            "status",
            "settings",
            "settings_version",
            "public_token",
            "public_url",
            "public_access_enabled",
            "started_at",
            "finished_at",
            "retention_until",
            "created_at",
            "updated_at",
            "token_pool_size",
            "reserved_video_tokens",
            "available_branding_asset_ids",
        )
        read_only_fields = (
            "status",
            "settings_version",
            "public_token",
            "started_at",
            "finished_at",
            "retention_until",
            "created_at",
            "updated_at",
        )

    def get_public_url(self, obj):
        return public_event_url(obj.public_token, self.context.get("request"))

    def get_available_branding_asset_ids(self, obj):
        return [asset.asset_id for asset in obj.branding_assets.all()]

    def create(self, validated_data):
        token_pool_size = validated_data.pop("token_pool_size")
        membership = membership_for_user(self.context["request"].user)
        return create_event(
            operator=membership.operator,
            validated_data=validated_data,
            token_pool_size=token_pool_size,
        )

    def update(self, instance, validated_data):
        if "settings" in validated_data and validated_data["settings"] != instance.settings:
            instance.settings_version += 1
        return super().update(instance, validated_data)


class EventSummarySerializer(EventSerializer):
    class Meta(EventSerializer.Meta):
        fields = tuple(
            field
            for field in EventSerializer.Meta.fields
            if field not in {"token_pool_size", "reserved_video_tokens"}
        )

class OfflineEventSerializer(serializers.Serializer):
    client_id = serializers.UUIDField()
    capture_grant = serializers.CharField(max_length=8192)
    recorded_at = serializers.DateTimeField()
    name = serializers.CharField(max_length=180)
    description = serializers.CharField(allow_blank=True, default="")
    event_type = serializers.SlugRelatedField(slug_field="code", queryset=EventType.objects.filter(is_active=True))
    event_date = serializers.DateTimeField()
    settings = EventSettingsSerializer()
    token_pool_size = serializers.IntegerField(min_value=1, max_value=100, default=DEFAULT_TOKEN_POOL_SIZE)


class TokenReservationRequestSerializer(serializers.Serializer):
    quantity = serializers.IntegerField(min_value=1, max_value=100)
