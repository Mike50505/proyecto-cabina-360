from django.conf import settings

# Las páginas públicas y de cuenta no cargan nada de terceros ni código en línea:
# fuentes, CSS y JS se sirven desde /static/. Esto bloquea cualquier script inyectado.
CONTENT_SECURITY_POLICY = "; ".join((
    "default-src 'self'",
    "script-src 'self'",
    "style-src 'self'",
    "font-src 'self'",
    "img-src 'self' data:",
    "media-src 'self'",
    "connect-src 'self'",
    "object-src 'none'",
    "base-uri 'none'",
    "form-action 'self'",
    "frame-ancestors 'none'",
))


class ContentSecurityPolicyMiddleware:
    def __init__(self, get_response):
        self.get_response = get_response

    def __call__(self, request):
        response = self.get_response(request)
        if not response.get("Content-Type", "").startswith("text/html"):
            return response
        # El admin de Django 5.2 usa estilos en línea; la página de error de DEBUG también.
        if request.path.startswith("/" + settings.ADMIN_URL) or (settings.DEBUG and response.status_code >= 500):
            return response
        response.setdefault("Content-Security-Policy", CONTENT_SECURITY_POLICY)
        response.setdefault("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()")
        return response
