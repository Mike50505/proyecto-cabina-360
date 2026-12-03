import hashlib
import re

from django.conf import settings
from django.core.cache import cache
from django.db import transaction
from django.http import FileResponse, HttpResponse, HttpResponseRedirect, StreamingHttpResponse
from django.shortcuts import get_object_or_404, render
from django.utils import timezone
from django.utils.http import content_disposition_header
from rest_framework import status, viewsets
from rest_framework.decorators import action
from rest_framework.exceptions import ValidationError
from rest_framework.parsers import MultiPartParser
from rest_framework.response import Response
from rest_framework.views import APIView

from apps.core.security import client_ip
from apps.core.throttles import (
    EventMutationRateThrottle,
    PublicMediaRateThrottle,
    PublicPageRateThrottle,
    rate_limited,
)
from apps.operators.permissions import IsActiveOperatorMember, IsOperatorOwner
from apps.operators.services import membership_for_user
from apps.subscriptions.permissions import HasActiveSubscription
from apps.storage.service import StorageService
from apps.storage.capacity import ensure_storage_capacity
from apps.videos.models import PublicVideoAccess, Video

from .models import Event, EventBrandingAsset, EventType, ReservedVideoToken
from .serializers import (
    EventSerializer,
    EventSummarySerializer,
    OfflineEventSerializer,
    EventTypeSerializer,
    ReservedVideoTokenSerializer,
    TokenReservationRequestSerializer,
)
from .services import finish_event, reserve_video_tokens, start_event, sync_offline_event


class EventTypeListView(APIView):
    def get(self, request):
        return Response(EventTypeSerializer(EventType.objects.filter(is_active=True), many=True).data)


class EventViewSet(viewsets.ModelViewSet):
    serializer_class = EventSerializer
    lookup_field = "id"

    def get_queryset(self):
        membership = membership_for_user(self.request.user)
        queryset = (
            Event.objects.select_related("event_type")
            .prefetch_related("branding_assets")
            .filter(operator=membership.operator)
        )
        if self.action != "list":
            queryset = queryset.prefetch_related("video_tokens")
        else:
            queryset = queryset.exclude(status__in={Event.Status.PENDING_DELETE, Event.Status.DELETED})
        return queryset

    def get_serializer_class(self):
        if self.action == "list":
            return EventSummarySerializer
        return EventSerializer

    def get_permissions(self):
        permissions = [IsActiveOperatorMember()]
        if self.action in {"create", "update", "partial_update", "start", "reserve_tokens"} or (
            self.action == "branding_asset" and self.request.method == "PUT"
        ):
            permissions.append(HasActiveSubscription())
        if self.action == "destroy":
            permissions.append(IsOperatorOwner())
        return permissions

    def get_throttles(self):
        if self.action in {
            "create",
            "update",
            "partial_update",
            "destroy",
            "start",
            "finish",
            "sync",
            "reserve_tokens",
            "branding_asset",
        }:
            return [EventMutationRateThrottle()]
        return []

    @action(
        detail=True,
        methods=("get", "put"),
        parser_classes=(MultiPartParser,),
        url_path=r"branding/(?P<asset_id>[a-f0-9]{64})",
    )
    def branding_asset(self, request, id=None, asset_id=None):
        event = self.get_object()
        storage = StorageService()
        if request.method == "GET":
            asset = get_object_or_404(
                EventBrandingAsset, event=event, asset_id=asset_id
            )
            if not storage.provider.exists(asset.storage_key):
                return Response(status=status.HTTP_404_NOT_FOUND)
            response = FileResponse(
                storage.provider.open(asset.storage_key), content_type=asset.mime_type
            )
            response["Content-Length"] = str(asset.size_bytes)
            response["Cache-Control"] = "private, max-age=86400"
            response["X-Content-Type-Options"] = "nosniff"
            response["X-Asset-SHA256"] = asset.asset_id
            return response

        configured_assets = {
            event.settings.get("overlay_asset_id", ""),
            event.settings.get("cover_asset_id", ""),
        }
        if asset_id not in configured_assets:
            raise ValidationError(
                {"asset_id": "La imagen no coincide con la configuración vigente."},
                code="branding_asset_mismatch",
            )
        upload = request.FILES.get("file")
        if upload is None:
            raise ValidationError({"file": "Selecciona una imagen."})
        if upload.size < 1 or upload.size > 5 * 1024 * 1024:
            raise ValidationError({"file": "La imagen debe pesar máximo 5 MB."})
        header = upload.read(12)
        upload.seek(0)
        mime_type = _branding_mime_type(header)
        if mime_type is None:
            raise ValidationError({"file": "El archivo debe ser PNG, JPG o WebP."})
        digest = hashlib.sha256()
        for chunk in upload.chunks():
            digest.update(chunk)
        upload.seek(0)
        if digest.hexdigest() != asset_id:
            raise ValidationError(
                {"file": "El checksum del logo no coincide."},
                code="branding_checksum_mismatch",
            )
        ensure_storage_capacity(upload.size)
        storage_key = storage.branding_asset_key(event.operator_id, event.id, asset_id)
        stored = storage.provider.put_stream(
            storage_key, upload, expected_size=upload.size
        )
        asset, _ = EventBrandingAsset.objects.update_or_create(
            event=event,
            asset_id=asset_id,
            defaults={
                "storage_key": stored.key,
                "mime_type": mime_type,
                "size_bytes": stored.size,
            },
        )
        return Response(
            {
                "asset_id": asset.asset_id,
                "mime_type": asset.mime_type,
                "size_bytes": asset.size_bytes,
            },
            status=status.HTTP_201_CREATED,
        )

    def perform_destroy(self, instance):
        # PENDING_DELETE: la galería deja de ser pública al instante y la tarea de
        # retención borra los archivos (antes quedaban en disco para siempre y
        # seguían contando contra la cuota del plan).
        instance.status = Event.Status.PENDING_DELETE
        instance.public_access_enabled = False
        instance.save(update_fields=("status", "public_access_enabled", "updated_at"))
        from .tasks import delete_expired_events

        transaction.on_commit(lambda: delete_expired_events.delay(), robust=True)

    @action(detail=True, methods=("post",))
    def start(self, request, id=None):
        event = start_event(self.get_object())
        return Response(self.get_serializer(event).data)

    @action(detail=False, methods=("post",))
    def sync(self, request):
        serializer = OfflineEventSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        membership = membership_for_user(request.user)
        event, created = sync_offline_event(membership.operator, serializer.validated_data)
        return Response(
            self.get_serializer(event).data,
            status=status.HTTP_201_CREATED if created else status.HTTP_200_OK,
        )

    @action(detail=True, methods=("post",))
    def finish(self, request, id=None):
        event = finish_event(self.get_object())
        return Response(self.get_serializer(event).data)

    @action(detail=True, methods=("post",), url_path="video-tokens/reserve")
    def reserve_tokens(self, request, id=None):
        event = self.get_object()
        serializer = TokenReservationRequestSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        tokens = reserve_video_tokens(event, serializer.validated_data["quantity"])
        return Response(
            ReservedVideoTokenSerializer(
                tokens, many=True, context={"request": request}
            ).data,
            status=status.HTTP_201_CREATED,
        )


def _event_is_public(event: Event) -> bool:
    if not event.public_access_enabled:
        return False
    if event.status in {
        Event.Status.EXPIRED,
        Event.Status.PENDING_DELETE,
        Event.Status.DELETED,
    }:
        return False
    return not event.retention_until or event.retention_until > timezone.now()


def _branding_mime_type(header: bytes) -> str | None:
    if header.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if header.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if len(header) >= 12 and header[:4] == b"RIFF" and header[8:12] == b"WEBP":
        return "image/webp"
    return None


@rate_limited(PublicPageRateThrottle)
def public_event(request, token: str):
    event = get_object_or_404(
        Event.objects.select_related("event_type"),
        public_token=token,
    )
    if not _event_is_public(event):
        return render(request, "public_gallery/unavailable.html", status=410)
    videos = event.videos.filter(status=Video.Status.READY).select_related("token_reservation")
    return render(
        request,
        "public_gallery/event.html",
        {"event": event, "videos": videos, "cover_available": _cover_asset(event) is not None},
    )


def _cover_asset(event: Event):
    asset_id = event.settings.get("cover_asset_id", "")
    if not asset_id:
        return None
    return event.branding_assets.filter(asset_id=asset_id).first()


def _signed_media_redirect(storage, key: str, *, content_type: str, download: bool = False, filename: str | None = None):
    """Con MEDIA_DELIVERY=signed, redirige a una URL temporal de R2.

    Se llama solo después de validar el enlace del evento y el estado del video: decide
    *cómo* llegan los bytes, no *quién* puede verlos. `None` = entregar desde el servidor.
    """
    if settings.MEDIA_DELIVERY != "signed":
        return None
    signer = getattr(storage.provider, "signed_url", None)
    url = signer(
        key,
        expires=settings.R2_SIGNED_URL_SECONDS,
        content_type=content_type,
        download=download,
        filename=filename,
    ) if signer else None
    if not url:
        return None
    response = HttpResponseRedirect(url)
    response["Cache-Control"] = "private, no-store"
    response["Referrer-Policy"] = "no-referrer"
    return response


@rate_limited(PublicMediaRateThrottle)
def public_event_cover(request, token: str):
    event = get_object_or_404(Event.objects.select_related("event_type"), public_token=token)
    if not _event_is_public(event):
        return HttpResponse(status=410)
    asset = _cover_asset(event)
    storage = StorageService()
    if asset is None or not storage.provider.exists(asset.storage_key):
        return HttpResponse(status=404)
    if redirect := _signed_media_redirect(storage, asset.storage_key, content_type=asset.mime_type):
        return redirect
    if settings.CADDY_ACCEL_REDIRECT_ENABLED:
        response = HttpResponse(content_type=asset.mime_type)
        response["X-Accel-Redirect"] = f"/{asset.storage_key}"
    else:
        response = FileResponse(storage.provider.open(asset.storage_key), content_type=asset.mime_type)
    response["Cache-Control"] = "public, max-age=3600"
    response["X-Content-Type-Options"] = "nosniff"
    return response


ACCESS_DEDUP_SECONDS = 10 * 60


def _record_access(request, video: Video, action: str) -> None:
    # La primera entrada de X-Forwarded-For la controla el cliente: se usa la que
    # agregó el último proxy de confianza (misma regla que los límites de DRF).
    address = client_ip(request)
    digest = hashlib.sha256(f"{settings.SECRET_KEY}:{address}".encode()).hexdigest() if address else ""
    # Un reproductor pide decenas de rangos por video: se registra un acceso por
    # visitante, video y acción cada 10 minutos (antes era una fila por petición).
    if not cache.add(f"video-access:{video.pk}:{action}:{digest[:24]}", 1, ACCESS_DEDUP_SECONDS):
        return
    PublicVideoAccess.objects.create(
        video=video,
        action=action,
        ip_hash=digest,
        user_agent=request.META.get("HTTP_USER_AGENT", "")[:255],
    )


@rate_limited(PublicPageRateThrottle)
def public_video(request, token: str):
    reservation = get_object_or_404(
        ReservedVideoToken.objects.select_related("event", "event__event_type"),
        public_token=token,
    )
    if not _event_is_public(reservation.event) or reservation.status == ReservedVideoToken.Status.EXPIRED:
        return render(request, "public_gallery/unavailable.html", status=410)
    video = getattr(reservation, "video", None)
    if video is None or video.status != Video.Status.READY:
        return render(
            request,
            "public_gallery/video_pending.html",
            {"event": reservation.event, "reservation": reservation},
        )
    _record_access(request, video, PublicVideoAccess.Action.VIEW)
    return render(request, "public_gallery/video.html", {"event": reservation.event, "video": video})


@rate_limited(PublicMediaRateThrottle)
def public_thumbnail(request, token: str):
    reservation = get_object_or_404(
        ReservedVideoToken.objects.select_related("event", "video"), public_token=token
    )
    video = getattr(reservation, "video", None)
    if not _event_is_public(reservation.event) or video is None or video.status != Video.Status.READY:
        return HttpResponse(status=404)
    storage = StorageService()
    if not video.thumbnail_storage_key or not storage.provider.exists(video.thumbnail_storage_key):
        return HttpResponse(status=404)
    if redirect := _signed_media_redirect(storage, video.thumbnail_storage_key, content_type="image/jpeg"):
        return redirect
    if settings.CADDY_ACCEL_REDIRECT_ENABLED:
        response = HttpResponse(content_type="image/jpeg")
        response["X-Accel-Redirect"] = f"/{video.thumbnail_storage_key}"
        response["Cache-Control"] = "private, max-age=3600"
        response["X-Content-Type-Options"] = "nosniff"
        return response
    response = FileResponse(storage.provider.open(video.thumbnail_storage_key), content_type="image/jpeg")
    response["Cache-Control"] = "private, max-age=3600"
    response["X-Content-Type-Options"] = "nosniff"
    return response


_RANGE_PATTERN = re.compile(r"bytes=(\d*)-(\d*)$")


def _file_chunks(stream, start: int, length: int, chunk_size: int = 1024 * 1024):
    try:
        stream.seek(start)
        remaining = length
        while remaining:
            block = stream.read(min(chunk_size, remaining))
            if not block:
                break
            remaining -= len(block)
            yield block
    finally:
        stream.close()


def _video_bytes(request, token: str, *, download: bool):
    reservation = get_object_or_404(
        ReservedVideoToken.objects.select_related("event", "video"), public_token=token
    )
    video = getattr(reservation, "video", None)
    storage = StorageService()
    if (
        not _event_is_public(reservation.event)
        or video is None
        or video.status != Video.Status.READY
        or not video.storage_key
        or not storage.provider.exists(video.storage_key)
    ):
        return HttpResponse(status=404)

    redirect = _signed_media_redirect(
        storage,
        video.storage_key,
        content_type=video.mime_type or "video/mp4",
        download=download,
        filename=video.original_filename or f"{video.id}.mp4",
    )
    if redirect:
        _record_access(
            request,
            video,
            PublicVideoAccess.Action.DOWNLOAD if download else PublicVideoAccess.Action.STREAM,
        )
        return redirect

    if settings.CADDY_ACCEL_REDIRECT_ENABLED:
        response = HttpResponse(content_type=video.mime_type or "video/mp4")
        response["X-Accel-Redirect"] = f"/{video.storage_key}"
        response["Cache-Control"] = "private, no-store"
        response["X-Content-Type-Options"] = "nosniff"
        if download:
            response["Content-Disposition"] = content_disposition_header(
                True, video.original_filename or f"{video.id}.mp4"
            )
        _record_access(
            request,
            video,
            PublicVideoAccess.Action.DOWNLOAD if download else PublicVideoAccess.Action.STREAM,
        )
        return response

    size = storage.provider.size(video.storage_key)
    start, end = 0, size - 1
    status_code = 200
    range_header = request.headers.get("Range")
    if range_header:
        match = _RANGE_PATTERN.fullmatch(range_header.strip())
        if not match or (not match.group(1) and not match.group(2)):
            response = HttpResponse(status=416)
            response["Content-Range"] = f"bytes */{size}"
            return response
        if match.group(1):
            start = int(match.group(1))
            end = int(match.group(2)) if match.group(2) else end
        else:
            suffix = int(match.group(2))
            start = max(0, size - suffix)
        if start >= size or start > end:
            response = HttpResponse(status=416)
            response["Content-Range"] = f"bytes */{size}"
            return response
        end = min(end, size - 1)
        status_code = 206

    length = end - start + 1
    stream = storage.provider.open(video.storage_key)
    response = StreamingHttpResponse(
        _file_chunks(stream, start, length),
        status=status_code,
        content_type=video.mime_type or "video/mp4",
    )
    response["Accept-Ranges"] = "bytes"
    response["Content-Length"] = str(length)
    response["Cache-Control"] = "private, no-store"
    response["X-Content-Type-Options"] = "nosniff"
    if status_code == 206:
        response["Content-Range"] = f"bytes {start}-{end}/{size}"
    if download:
        response["Content-Disposition"] = content_disposition_header(
            True, video.original_filename or f"{video.id}.mp4"
        )
    _record_access(
        request,
        video,
        PublicVideoAccess.Action.DOWNLOAD if download else PublicVideoAccess.Action.STREAM,
    )
    return response


@rate_limited(PublicMediaRateThrottle)
def public_stream(request, token: str):
    return _video_bytes(request, token, download=False)


@rate_limited(PublicMediaRateThrottle)
def public_download(request, token: str):
    return _video_bytes(request, token, download=True)
