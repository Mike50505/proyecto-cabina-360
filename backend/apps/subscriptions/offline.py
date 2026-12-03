import base64
import hashlib
import hmac
import json
from datetime import timedelta

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from django.conf import settings
from django.db import transaction
from django.utils import timezone
from rest_framework.exceptions import PermissionDenied

from apps.operators.models import Operator

from .models import FREE_TRIAL_PLAN, TRIAL_VIDEO_LIMIT, Plan, Subscription, TrialSlot
from .services import current_subscription

OFFLINE_PERIOD = timedelta(days=7)
DELIVERY_GRACE = timedelta(days=7)
P256_ORDER = 0xFFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551


def create_free_trial(operator):
    plan, _ = Plan.objects.get_or_create(
        code=FREE_TRIAL_PLAN,
        defaults={
            "name": "Plan de prueba",
            "max_storage_bytes": 3 * 1024**3,
            "features": ["3 videos en total", "Marca de agua", "Galería por QR"],
        },
    )
    Subscription.objects.create(operator=operator, plan=plan, status=Subscription.Status.TRIAL)
    TrialSlot.objects.bulk_create([
        TrialSlot(operator=operator, number=number)
        for number in range(1, TRIAL_VIDEO_LIMIT + 1)
    ])


def _signing_key():
    # La clave de offline se deriva en un dominio distinto al de las sesiones JWT.
    digest = hmac.digest(settings.SECRET_KEY.encode(), b"bingla360-offline-access-v1", hashlib.sha256)
    scalar = int.from_bytes(digest, "big") % (P256_ORDER - 1) + 1
    return ec.derive_private_key(scalar, ec.SECP256R1())


def _encode(value):
    return base64.b64encode(value).decode("ascii")


@transaction.atomic
def issue_offline_access(membership, installation_id):
    operator = Operator.objects.select_for_update().get(pk=membership.operator_id)
    subscription = current_subscription(operator)
    now = timezone.now()
    permitted = bool(subscription and subscription.grants_access)
    expires_at = subscription.expires_at if subscription else None
    deadline = min(now + OFFLINE_PERIOD, expires_at) if permitted and expires_at else now + OFFLINE_PERIOD
    free_trial = bool(subscription and subscription.is_free_trial)
    available_slots = []
    consumed = 0
    if free_trial:
        slots = operator.trial_slots
        if permitted:
            # Un cupo entregado a un dispositivo sin conexión se conserva para ese dispositivo.
            # Entregar el mismo cupo a otro teléfono permitiría grabar dos veces con él.
            slots.filter(installation_id__isnull=True).update(installation_id=installation_id)
            available_slots = [
                str(slot_id) for slot_id in slots.filter(
                    installation_id=installation_id, video_id__isnull=True
                ).order_by("number").values_list("id", flat=True)
            ]
        consumed = slots.filter(video_id__isnull=False).count()

    payload = json.dumps({
        "v": 1,
        "operator": str(operator.id),
        "user": str(membership.user_id),
        "installation": str(installation_id),
        "subscription": str(subscription.id) if subscription else None,
        "issued": int(now.timestamp()),
        "until": int(deadline.timestamp()) if permitted else int(now.timestamp()),
        "plan_end": int(expires_at.timestamp()) if expires_at else None,
        "allowed": permitted,
        "trial": free_trial,
        "slots": available_slots,
        "trial_limit": TRIAL_VIDEO_LIMIT if free_trial else 0,
        "trial_used": consumed,
    }, separators=(",", ":")).encode()
    key = _signing_key()
    signature = key.sign(payload, ec.ECDSA(hashes.SHA256()))
    public_key = key.public_key().public_bytes(
        serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo
    )
    return {
        "grant": f"{_encode(payload)}.{_encode(signature)}",
        "public_key": _encode(public_key),
    }, subscription


def _read_grant(value):
    try:
        encoded_payload, encoded_signature = value.split(".")
        payload = base64.b64decode(encoded_payload, validate=True)
        signature = base64.b64decode(encoded_signature, validate=True)
        _signing_key().public_key().verify(signature, payload, ec.ECDSA(hashes.SHA256()))
        data = json.loads(payload)
        if data["v"] == 1 and data["allowed"]:
            return data
    except (ValueError, KeyError, TypeError, InvalidSignature):
        pass
    raise PermissionDenied("El permiso de grabación no es válido.", code="invalid_capture_grant")


def authorize_offline_action(operator, subscription, grant_value, recorded_at):
    grant = _read_grant(grant_value) if grant_value else None
    now = timezone.now()
    if grant and (
        grant["operator"] != str(operator.id)
        or recorded_at is None
        or not grant["issued"] <= recorded_at.timestamp() < grant["until"]
        or recorded_at > now + timedelta(minutes=1)
    ):
        raise PermissionDenied("La captura no coincide con el permiso offline.", code="invalid_capture_grant")

    if not subscription.grants_access:
        expiry = subscription.expires_at
        if (
            not grant or grant["trial"] or grant["subscription"] != str(subscription.id)
            or expiry is None or subscription.status not in {"ACTIVE", "EXPIRED", "TRIAL"}
            or recorded_at >= expiry or now >= expiry + DELIVERY_GRACE
        ):
            raise PermissionDenied("El plan ya no acepta nuevas entregas.", code="subscription_inactive")
    return grant


def authorize_new_video(operator, subscription, data):
    """Se llama con el operador bloqueado dentro de la transacción de alta del video."""
    grant = authorize_offline_action(operator, subscription, data.get("capture_grant"), data.get("captured_at"))
    slot_id = data.get("trial_slot")
    trial = subscription.is_free_trial or bool(grant and grant["trial"])
    if not trial and not slot_id:
        return False
    if not grant or not grant["trial"] or str(slot_id) not in grant["slots"]:
        raise PermissionDenied("Necesitas un cupo de prueba para esta grabación.", code="trial_slot_required")

    slot = TrialSlot.objects.select_for_update().filter(
        pk=slot_id, operator=operator, installation_id=grant["installation"]
    ).first()
    if slot is None or slot.video_id not in (None, data["video_uuid"]):
        raise PermissionDenied("El cupo de prueba ya fue utilizado.", code="trial_slot_used")
    slot.video_id = data["video_uuid"]
    slot.save(update_fields=("video_id",))
    return True
