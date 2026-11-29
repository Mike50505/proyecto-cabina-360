from django.conf import settings
from django.contrib import admin
from django.urls import include, path

from apps.core.security import protect_admin_login

# El admin limita intentos por IP y bloquea por cuenta tras varios fallos.
admin.site.login = protect_admin_login(admin.site.login)

admin.site.site_header = "Panel de bingla360"
admin.site.site_title = "Panel de bingla360"
admin.site.index_title = "Clientes, suscripciones y eventos"

urlpatterns = [
    path(settings.ADMIN_URL, admin.site.urls),
    path("api/v1/", include("apps.core.urls")),
    path("api/v1/auth/", include("apps.accounts.urls")),
    path("api/v1/", include("apps.operators.urls")),
    path("api/v1/", include("apps.subscriptions.urls")),
    path("api/v1/", include("apps.events.api_urls")),
    path("api/v1/", include("apps.videos.urls")),
    path("api/v1/", include("apps.uploads.urls")),
    path("", include("apps.events.public_urls")),
]
