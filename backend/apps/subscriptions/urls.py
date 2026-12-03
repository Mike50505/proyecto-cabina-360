from django.urls import path

from .views import OfflineAccessView, SubscriptionView

urlpatterns = [
    path("subscription/", SubscriptionView.as_view(), name="subscription-detail"),
    path("subscription/offline-access/", OfflineAccessView.as_view(), name="offline-access"),
]

