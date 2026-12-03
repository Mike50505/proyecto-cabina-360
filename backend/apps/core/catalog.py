from django.http import FileResponse, Http404
from django.shortcuts import get_object_or_404
from rest_framework.response import Response
from rest_framework.views import APIView

from apps.subscriptions.models import Plan
from apps.subscriptions.serializers import PlanSerializer

from .models import DesignAsset, SalesSettings


class DesignCatalogView(APIView):
    def get(self, request):
        return Response([
            {
                "filename": asset.filename,
                "kind": asset.kind,
                "title": asset.title,
                "category": asset.category,
            }
            for asset in DesignAsset.objects.filter(is_active=True)
        ])


class DesignAssetFileView(APIView):
    def get(self, request, asset_id):
        # Un recurso archivado sigue disponible para diseños que ya lo utilizan.
        asset = get_object_or_404(DesignAsset, pk=asset_id)
        try:
            file = asset.file.open("rb")
        except FileNotFoundError as error:
            raise Http404 from error
        response = FileResponse(file, content_type=asset.mime_type, filename=asset.filename)
        response["Content-Length"] = str(asset.size_bytes)
        response["Cache-Control"] = "private, max-age=86400, immutable"
        response["X-Content-Type-Options"] = "nosniff"
        response["X-Asset-SHA256"] = asset.sha256
        return response


class StoreView(APIView):
    def get(self, request):
        whatsapp = SalesSettings.objects.filter(pk=1).values_list("whatsapp", flat=True).first() or ""
        plans = Plan.objects.filter(is_public=True, is_active=True, price__gt=0)
        return Response({
            "whatsapp": whatsapp.lstrip("+"),
            "plans": PlanSerializer(plans, many=True).data,
        })
