from django.urls import path

from .views import HealthView, LivenessView, OperationalMetricsView

urlpatterns = [
    path("health/", HealthView.as_view(), name="health"),
    path("health/live/", LivenessView.as_view(), name="health-live"),
    path("operations/metrics/", OperationalMetricsView.as_view(), name="operations-metrics"),
]
