from django.urls import path

from .views import HealthView, OperationalMetricsView

urlpatterns = [
    path("health/", HealthView.as_view(), name="health"),
    path("operations/metrics/", OperationalMetricsView.as_view(), name="operations-metrics"),
]
