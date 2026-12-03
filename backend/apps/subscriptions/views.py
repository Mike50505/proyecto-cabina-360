from rest_framework import serializers
from rest_framework.response import Response
from rest_framework.views import APIView

from apps.operators.services import membership_for_user

from .offline import issue_offline_access
from .serializers import SubscriptionSerializer, usage_for
from .services import current_subscription


def subscription_data(operator, subscription):
    if subscription is not None:
        return SubscriptionSerializer(subscription).data
    return {"status": "NONE", "grants_access": False, "plan": None, "usage": usage_for(operator)}


class SubscriptionView(APIView):
    def get(self, request):
        membership = membership_for_user(request.user)
        return Response(subscription_data(membership.operator, current_subscription(membership.operator)))


class InstallationSerializer(serializers.Serializer):
    installation_id = serializers.UUIDField()


class OfflineAccessView(APIView):
    def post(self, request):
        serializer = InstallationSerializer(data=request.data)
        serializer.is_valid(raise_exception=True)
        membership = membership_for_user(request.user)
        proof, subscription = issue_offline_access(membership, serializer.validated_data["installation_id"])
        return Response({**proof, "subscription": subscription_data(membership.operator, subscription)})
