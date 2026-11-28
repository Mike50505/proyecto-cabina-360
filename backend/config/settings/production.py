from .base import *  # noqa: F403

import os

if EPHEMERAL_SECRET_KEY or len(SECRET_KEY) < 50:  # noqa: F405
    raise RuntimeError("DJANGO_SECRET_KEY (50+ caracteres) es obligatoria en producción")
if not os.getenv("JWT_SIGNING_KEY") or os.getenv("JWT_SIGNING_KEY") == SECRET_KEY:  # noqa: F405
    raise RuntimeError("JWT_SIGNING_KEY es obligatoria en producción y debe ser distinta de DJANGO_SECRET_KEY")
if not os.getenv("POSTGRES_PASSWORD"):
    raise RuntimeError("POSTGRES_PASSWORD es obligatoria en producción")
if STORAGE_BACKEND == "r2":  # noqa: F405
    _missing_r2 = [
        name
        for name in ("R2_ACCESS_KEY_ID", "R2_SECRET_ACCESS_KEY", "R2_BUCKET")
        if not os.getenv(name)
    ]
    if not R2_ENDPOINT_URL:  # noqa: F405
        _missing_r2.append("R2_ACCOUNT_ID (o R2_ENDPOINT_URL)")
    if _missing_r2:
        raise RuntimeError("Con STORAGE_BACKEND=r2 faltan: " + ", ".join(_missing_r2))

DEBUG = False
SECURE_PROXY_SSL_HEADER = ("HTTP_X_FORWARDED_PROTO", "https")
SECURE_SSL_REDIRECT = env_bool("DJANGO_SECURE_SSL_REDIRECT", True)  # noqa: F405
# Los healthchecks internos (Docker y Caddy) llegan por HTTP sin X-Forwarded-Proto:
# sin esta excepción reciben 301, el contenedor nunca queda "healthy" y Caddy no arranca.
SECURE_REDIRECT_EXEMPT = [r"^api/v1/health/(live/)?$"]
SECURE_HSTS_SECONDS = int(env("DJANGO_SECURE_HSTS_SECONDS", "31536000"))  # noqa: F405
SECURE_HSTS_INCLUDE_SUBDOMAINS = True
SECURE_HSTS_PRELOAD = True
SESSION_COOKIE_SECURE = True
CSRF_COOKIE_SECURE = True
SECURE_CONTENT_TYPE_NOSNIFF = True
X_FRAME_OPTIONS = "DENY"
SESSION_COOKIE_HTTPONLY = True
# Nombres con hash (gallery.3f2a….css): Caddy puede cachearlos un año sin servir versiones viejas.
STORAGES = {
    "default": {"BACKEND": "django.core.files.storage.FileSystemStorage"},
    "staticfiles": {"BACKEND": "django.contrib.staticfiles.storage.ManifestStaticFilesStorage"},
}
CSRF_COOKIE_HTTPONLY = True
