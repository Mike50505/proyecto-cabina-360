"""Local settings for validating the Android app from a physical phone.

This profile intentionally uses a persistent SQLite database and eager Celery
tasks so the complete local flow can be exercised without Docker services.
It is only intended for development on a trusted local network.
"""

from .development import *  # noqa: F403


DATABASES = {
    "default": {
        "ENGINE": "django.db.backends.sqlite3",
        "NAME": BASE_DIR / ".phone.sqlite3",  # noqa: F405
    }
}
PASSWORD_HASHERS = ["django.contrib.auth.hashers.PBKDF2PasswordHasher"]
CELERY_TASK_ALWAYS_EAGER = True
CELERY_TASK_EAGER_PROPAGATES = True
CACHES = {"default": {"BACKEND": "django.core.cache.backends.locmem.LocMemCache"}}
# El teléfono llega directo a runserver (sin Caddy): no hay proxies de confianza,
# así que X-Forwarded-For no debe usarse para identificar al cliente.
REST_FRAMEWORK = {**REST_FRAMEWORK, "NUM_PROXIES": 0}  # noqa: F405
