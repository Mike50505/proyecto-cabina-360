from functools import wraps

from django.http import HttpResponse
from rest_framework.throttling import SimpleRateThrottle


class ScopedClientThrottle(SimpleRateThrottle):
    """Throttle a scope by authenticated user or client address."""

    def get_cache_key(self, request, view):
        user = getattr(request, "user", None)
        if user is not None and user.is_authenticated:
            ident = str(user.pk)
        else:
            ident = self.get_ident(request)
        return self.cache_format % {"scope": self.scope, "ident": ident}


class LoginRateThrottle(ScopedClientThrottle):
    scope = "login"


class RefreshRateThrottle(ScopedClientThrottle):
    """Separado del login: varios dispositivos de un salón comparten la IP pública."""

    scope = "refresh"


class AdminLoginRateThrottle(ScopedClientThrottle):
    scope = "admin_login"


class EventMutationRateThrottle(ScopedClientThrottle):
    scope = "event_mutation"


class UploadCreateRateThrottle(ScopedClientThrottle):
    scope = "upload_create"


class PublicPageRateThrottle(ScopedClientThrottle):
    scope = "public_page"


class PublicMediaRateThrottle(ScopedClientThrottle):
    scope = "public_media"


def rate_limited(throttle_class):
    """Apply a DRF cache-backed throttle to a regular Django view."""

    def decorator(view_func):
        @wraps(view_func)
        def wrapped(request, *args, **kwargs):
            throttle = throttle_class()
            if not throttle.allow_request(request, None):
                response = HttpResponse(
                    "Demasiadas solicitudes. Inténtalo de nuevo más tarde.",
                    status=429,
                    content_type="text/plain; charset=utf-8",
                )
                wait = throttle.wait()
                if wait is not None:
                    response["Retry-After"] = str(max(1, int(wait)))
                return response
            return view_func(request, *args, **kwargs)

        return wrapped

    return decorator
