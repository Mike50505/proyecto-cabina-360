from django.urls import path

from .catalog import DesignAssetFileView, DesignCatalogView, StoreView
from .views import HealthView, LivenessView, OperationalMetricsView

urlpatterns = [
    path("design-catalog/", DesignCatalogView.as_view(), name="design-catalog"),
    path("design-catalog/<uuid:asset_id>/", DesignAssetFileView.as_view(), name="design-asset-file"),
    path("store/", StoreView.as_view(), name="store"),
    path("health/", HealthView.as_view(), name="health"),
    path("health/live/", LivenessView.as_view(), name="health-live"),
    path("operations/metrics/", OperationalMetricsView.as_view(), name="operations-metrics"),
]
