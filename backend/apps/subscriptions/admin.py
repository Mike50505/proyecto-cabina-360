from datetime import timedelta

from django import forms
from django.contrib import admin
from django.db import transaction

from apps.operators.models import Operator

from .models import Plan, Subscription


@admin.register(Plan)
class PlanAdmin(admin.ModelAdmin):
    list_display = (
        "name",
        "price",
        "currency",
        "retention_days",
        "max_devices",
        "is_active",
        "is_public",
    )
    list_filter = ("is_active", "is_public", "branding_enabled")
    search_fields = ("name", "code")


class SubscriptionAdminForm(forms.ModelForm):
    class Meta:
        model = Subscription
        fields = "__all__"

    def _get_validation_exclusions(self):
        # Se reemplaza la suscripción vigente con un bloqueo al guardar.
        return super()._get_validation_exclusions() | {"is_current"}

    def clean(self):
        cleaned = super().clean()
        plan = cleaned.get("plan")
        starts_at = cleaned.get("starts_at")
        if plan and plan.is_public and starts_at and not cleaned.get("expires_at"):
            cleaned["expires_at"] = starts_at + timedelta(days=plan.billing_days)
        return cleaned


@admin.register(Subscription)
class SubscriptionAdmin(admin.ModelAdmin):
    form = SubscriptionAdminForm
    list_display = (
        "operator",
        "plan",
        "status",
        "provider",
        "starts_at",
        "expires_at",
        "is_current",
    )
    list_filter = ("status", "provider", "is_current", "plan")
    search_fields = ("operator__name", "provider_reference")
    autocomplete_fields = ("operator", "plan")
    date_hierarchy = "expires_at"

    @transaction.atomic
    def save_model(self, request, obj, form, change):
        Operator.objects.select_for_update().get(pk=obj.operator_id)
        if obj.is_current:
            Subscription.objects.filter(
                operator=obj.operator, is_current=True
            ).exclude(pk=obj.pk).update(is_current=False)
        obj.full_clean()
        super().save_model(request, obj, form, change)

