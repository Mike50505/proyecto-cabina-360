import os
import secrets
from pathlib import Path

from django.conf import settings
from django.db import connection
from django.http import Http404
from django.utils import timezone
from rest_framework import status
from rest_framework.permissions import AllowAny
from rest_framework.response import Response
from rest_framework.views import APIView

from apps.events.models import Event
from apps.storage.capacity import storage_capacity
from apps.uploads.models import UploadSession
from apps.videos.models import Video


class LivenessView(APIView):
    """Solo indica que el proceso responde. Lo usan Docker y Caddy: si el disco se llena,
    el sitio (login, galería) debe seguir en pie aunque no acepte nuevas subidas."""

    authentication_classes = []
    permission_classes = [AllowAny]

    def get(self, request):
        return Response({"status": "ok"})


class HealthView(APIView):
    """Disponibilidad completa para monitoreo; sin cifras del disco (solo en métricas)."""

    authentication_classes = []
    permission_classes = [AllowAny]

    def get(self, request):
        checks = {"database": False, "storage": False, "storage_capacity": False}
        capacity = None

        try:
            with connection.cursor() as cursor:
                cursor.execute("SELECT 1")
                checks["database"] = cursor.fetchone() == (1,)
        except Exception:
            checks["database"] = False

        try:
            storage_root = Path(settings.MEDIA_ROOT)
            storage_root.mkdir(parents=True, exist_ok=True)
            checks["storage"] = storage_root.is_dir() and os.access(storage_root, os.W_OK)
            capacity = storage_capacity()
            checks["storage_capacity"] = capacity.healthy
        except OSError:
            checks["storage"] = False

        if settings.STORAGE_BACKEND == "r2":
            # Los videos viven en R2: sin el bucket no se puede publicar ni reproducir nada.
            try:
                from apps.storage.service import get_storage_provider

                checks["object_storage"] = bool(get_storage_provider().ping())
            except Exception:
                checks["object_storage"] = False

        healthy = all(checks.values())
        return Response(
            {
                "status": "ok" if healthy else "unhealthy",
                "checks": checks,
                "storage": {"healthy": capacity.healthy} if capacity else None,
            },
            status=status.HTTP_200_OK if healthy else status.HTTP_503_SERVICE_UNAVAILABLE,
        )


class OperationalMetricsView(APIView):
    authentication_classes = []
    permission_classes = [AllowAny]

    def get(self, request):
        configured = settings.METRICS_TOKEN
        supplied = request.headers.get("Authorization", "").removeprefix("Bearer ")
        if not configured or not supplied or not secrets.compare_digest(configured, supplied):
            raise Http404

        capacity = storage_capacity()
        return Response(
            {
                "generated_at": timezone.now(),
                "storage": capacity.as_dict(),
                "events": {
                    "active": Event.objects.filter(status=Event.Status.ACTIVE).count(),
                    "pending_delete": Event.objects.filter(
                        status=Event.Status.PENDING_DELETE
                    ).count(),
                },
                "videos": {
                    "processing": Video.objects.filter(
                        status=Video.Status.PROCESSING
                    ).count(),
                    "failed": Video.objects.filter(
                        status__in=(Video.Status.FAILED, Video.Status.CORRUPT)
                    ).count(),
                    "pending_delete": Video.objects.filter(
                        status=Video.Status.PENDING_DELETE
                    ).count(),
                },
                "uploads": {
                    "active": UploadSession.objects.filter(
                        status__in=UploadSession.ACTIVE_STATUSES
                    ).count(),
                    "failed": UploadSession.objects.filter(
                        status=UploadSession.Status.FAILED
                    ).count(),
                },
            }
        )
