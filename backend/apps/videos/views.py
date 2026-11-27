from django.shortcuts import get_object_or_404
from django.db.models import Prefetch
from rest_framework import mixins, viewsets
from rest_framework.generics import ListAPIView
from rest_framework.permissions import IsAuthenticated

from apps.events.models import Event
from apps.operators.permissions import CanDeleteVideo, IsActiveOperatorMember
from apps.operators.services import membership_for_user
from apps.uploads.models import UploadSession

from .models import Video
from .serializers import VideoSerializer
from .services import delete_video


class VideoViewSet(
    mixins.RetrieveModelMixin,
    mixins.DestroyModelMixin,
    viewsets.GenericViewSet,
):
    serializer_class = VideoSerializer
    permission_classes = (IsAuthenticated, IsActiveOperatorMember)
    lookup_field = "id"

    def get_permissions(self):
        permissions = [IsAuthenticated(), IsActiveOperatorMember()]
        if self.action == "destroy":
            permissions.append(CanDeleteVideo())
        return permissions

    def get_queryset(self):
        membership = membership_for_user(self.request.user)
        return Video.objects.select_related("token_reservation", "event").prefetch_related(
            Prefetch(
                "upload_sessions",
                queryset=UploadSession.objects.order_by("-created_at"),
                to_attr="kiosk_upload_sessions",
            )
        ).filter(operator=membership.operator)

    def perform_destroy(self, instance):
        delete_video(instance)


class EventVideoListView(ListAPIView):
    serializer_class = VideoSerializer
    permission_classes = (IsAuthenticated, IsActiveOperatorMember)

    def get_queryset(self):
        membership = membership_for_user(self.request.user)
        event = get_object_or_404(
            Event.objects,
            pk=self.kwargs["event_id"], operator=membership.operator
        )
        return Video.objects.select_related("token_reservation").prefetch_related(
            Prefetch(
                "upload_sessions",
                queryset=UploadSession.objects.order_by("-created_at"),
                to_attr="kiosk_upload_sessions",
            )
        ).filter(event=event)
