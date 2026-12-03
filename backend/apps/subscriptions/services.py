from django.db.models import BigIntegerField, Case, ExpressionWrapper, F, IntegerField, Sum, Value, When
from django.utils import timezone
from rest_framework.exceptions import PermissionDenied

from apps.operators.models import Operator

from .models import Subscription


def current_subscription(operator: Operator) -> Subscription | None:
    return (
        Subscription.objects.select_related("plan")
        .filter(operator=operator, is_current=True)
        .first()
    )


def month_start(now=None):
    now = now or timezone.now()
    return now.replace(day=1, hour=0, minute=0, second=0, microsecond=0)


def events_this_month(operator: Operator) -> int:
    """Eventos creados este mes (los borrados cuentan: así lo exige el límite del plan)."""
    return operator.events.filter(created_at__gte=month_start()).count()


def storage_usage_bytes(operator: Operator) -> int:
    """Bytes reservados contra la cuota, calculados en SQL.

    Los efectos temporales reservan original + resultado (reversa ×2, boomerang ×3,
    normal+lento+reversa ×4), igual que al validar una subida nueva.
    """
    from apps.videos.models import Video

    multiplier = Case(
        When(processing_config__effect_mode="BOOMERANG", then=Value(3)),
        When(processing_config__effect_mode="NORMAL_SLOW_REVERSE", then=Value(4)),
        When(processing_config__effect_mode="REVERSE", then=Value(2)),
        When(trial_watermark=True, then=Value(2)),
        default=Value(1),
        output_field=IntegerField(),
    )
    total = operator.videos.exclude(status=Video.Status.DELETED).aggregate(
        total=Sum(ExpressionWrapper(F("expected_size_bytes") * multiplier, output_field=BigIntegerField()))
    )["total"]
    return int(total or 0)


def require_active_subscription(operator: Operator) -> Subscription:
    subscription = current_subscription(operator)
    if subscription is None or not subscription.grants_access:
        raise PermissionDenied(
            "Necesitas una suscripción activa para realizar esta operación.",
            code="subscription_inactive",
        )
    return subscription

