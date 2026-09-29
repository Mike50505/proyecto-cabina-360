from django.conf import settings


def public_origin(request=None) -> str:
    """Return the externally reachable origin for links sent to clients."""
    if request is not None and settings.PUBLIC_URL_FROM_REQUEST:
        return request.build_absolute_uri("/").rstrip("/")
    return settings.PUBLIC_BASE_URL.rstrip("/")


def public_video_url(token: str, request=None) -> str:
    return f"{public_origin(request)}/v/{token}/"


def public_event_url(token: str, request=None) -> str:
    if request is not None and settings.PUBLIC_URL_FROM_REQUEST:
        return f"{public_origin(request)}/e/{token}/"
    return f"{settings.EVENT_BASE_URL.rstrip('/')}/{token}/"
