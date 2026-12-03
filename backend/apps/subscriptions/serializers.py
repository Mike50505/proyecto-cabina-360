from rest_framework import serializers

from .models import Plan, Subscription
from .services import events_this_month, storage_usage_bytes


def usage_for(operator) -> dict:
    return {
        "events_this_month": events_this_month(operator),
        "storage_bytes": storage_usage_bytes(operator),
        "active_devices": operator.devices.filter(is_active=True).count(),
    }


class PlanSerializer(serializers.ModelSerializer):
    features = serializers.SerializerMethodField()

    class Meta:
        model = Plan
        fields = (
            "code",
            "name",
            "price",
            "currency",
            "max_events_per_month",
            "retention_days",
            "max_storage_bytes",
            "max_devices",
            "branding_enabled",
            "features",
            "billing_days",
        )

    def get_features(self, obj):
        if isinstance(obj.features, list):
            return [feature for feature in obj.features if isinstance(feature, str)]
        if isinstance(obj.features, dict):
            return [key.replace("_", " ") for key, enabled in obj.features.items() if enabled]
        return []


class SubscriptionSerializer(serializers.ModelSerializer):
    plan = PlanSerializer(read_only=True)
    grants_access = serializers.BooleanField(read_only=True)
    usage = serializers.SerializerMethodField()

    class Meta:
        model = Subscription
        fields = (
            "id",
            "status",
            "provider",
            "starts_at",
            "expires_at",
            "grants_access",
            "plan",
            "usage",
        )

    def get_usage(self, obj):
        # Antes devolvía siempre 0 en eventos y almacenamiento.
        return usage_for(obj.operator)

