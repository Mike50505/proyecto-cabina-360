from django.contrib import admin

from .models import DesignAsset, SalesSettings


@admin.register(DesignAsset)
class DesignAssetAdmin(admin.ModelAdmin):
    list_display = ("title", "kind", "category", "is_active")
    list_filter = ("kind", "is_active")
    list_editable = ("is_active",)
    search_fields = ("title", "category")
    actions = None

    def get_fields(self, request, obj=None):
        return ("title", "category", "is_active", "kind", "filename") if obj else (
            "kind", "title", "category", "file", "is_active",
        )

    def get_readonly_fields(self, request, obj=None):
        return ("kind", "filename") if obj else ()

    def has_delete_permission(self, request, obj=None):
        # Los eventos guardados pueden seguir referenciando recursos archivados.
        return False


@admin.register(SalesSettings)
class SalesSettingsAdmin(admin.ModelAdmin):
    fields = ("whatsapp",)
    list_display = ("whatsapp",)

    def has_add_permission(self, request):
        return super().has_add_permission(request) and not SalesSettings.objects.exists()

    def has_delete_permission(self, request, obj=None):
        return False

    def save_model(self, request, obj, form, change):
        obj.pk = 1
        super().save_model(request, obj, form, change)
