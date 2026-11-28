import os
import secrets
from datetime import timedelta
from pathlib import Path


BASE_DIR = Path(__file__).resolve().parents[2]


def env(name: str, default: str | None = None) -> str:
    value = os.getenv(name, default)
    if value is None:
        raise RuntimeError(f"Missing required environment variable: {name}")
    return value


def env_bool(name: str, default: bool = False) -> bool:
    return env(name, str(default)).lower() in {"1", "true", "yes", "on"}


def env_list(name: str, default: str = "") -> list[str]:
    return [item.strip() for item in env(name, default).split(",") if item.strip()]


# Sin claves escritas en el código. Si falta la variable, desarrollo y pruebas usan
# una clave efímera por proceso; production.py exige una clave real.
SECRET_KEY = os.getenv("DJANGO_SECRET_KEY", "")
EPHEMERAL_SECRET_KEY = not SECRET_KEY
if EPHEMERAL_SECRET_KEY:
    SECRET_KEY = secrets.token_urlsafe(64)
DEBUG = env_bool("DJANGO_DEBUG", False)
ALLOWED_HOSTS = env_list("DJANGO_ALLOWED_HOSTS", "localhost,127.0.0.1")
CSRF_TRUSTED_ORIGINS = env_list("DJANGO_CSRF_TRUSTED_ORIGINS")

INSTALLED_APPS = [
    "django.contrib.admin",
    "django.contrib.auth",
    "django.contrib.contenttypes",
    "django.contrib.sessions",
    "django.contrib.messages",
    "django.contrib.staticfiles",
    "rest_framework",
    "rest_framework_simplejwt.token_blacklist",
    "apps.core.apps.CoreConfig",
    "apps.accounts.apps.AccountsConfig",
    "apps.operators.apps.OperatorsConfig",
    "apps.subscriptions.apps.SubscriptionsConfig",
    "apps.events.apps.EventsConfig",
    "apps.storage.apps.StorageConfig",
    "apps.videos.apps.VideosConfig",
    "apps.uploads.apps.UploadsConfig",
]

MIDDLEWARE = [
    "django.middleware.security.SecurityMiddleware",
    "django.contrib.sessions.middleware.SessionMiddleware",
    "django.middleware.common.CommonMiddleware",
    "django.middleware.csrf.CsrfViewMiddleware",
    "django.contrib.auth.middleware.AuthenticationMiddleware",
    "django.contrib.messages.middleware.MessageMiddleware",
    "django.middleware.clickjacking.XFrameOptionsMiddleware",
    "apps.core.middleware.ContentSecurityPolicyMiddleware",
]

ROOT_URLCONF = "config.urls"
WSGI_APPLICATION = "config.wsgi.application"
ASGI_APPLICATION = "config.asgi.application"

TEMPLATES = [
    {
        "BACKEND": "django.template.backends.django.DjangoTemplates",
        "DIRS": [BASE_DIR / "templates"],
        "APP_DIRS": True,
        "OPTIONS": {
            "context_processors": [
                "django.template.context_processors.request",
                "django.contrib.auth.context_processors.auth",
                "django.contrib.messages.context_processors.messages",
            ],
        },
    }
]

DATABASES = {
    "default": {
        "ENGINE": "django.db.backends.postgresql",
        "NAME": env("POSTGRES_DB", "cabina360"),
        "USER": env("POSTGRES_USER", "cabina360"),
        "PASSWORD": os.getenv("POSTGRES_PASSWORD", ""),
        "HOST": env("POSTGRES_HOST", "localhost"),
        "PORT": env("POSTGRES_PORT", "5432"),
        "CONN_MAX_AGE": int(env("DATABASE_CONN_MAX_AGE", "60")),
        "CONN_HEALTH_CHECKS": True,
    }
}

AUTH_PASSWORD_VALIDATORS = [
    {"NAME": "django.contrib.auth.password_validation.UserAttributeSimilarityValidator"},
    {"NAME": "django.contrib.auth.password_validation.MinimumLengthValidator"},
    {"NAME": "django.contrib.auth.password_validation.CommonPasswordValidator"},
    {"NAME": "django.contrib.auth.password_validation.NumericPasswordValidator"},
]

AUTH_USER_MODEL = "accounts.User"
LANGUAGE_CODE = "es-mx"
TIME_ZONE = "America/Mexico_City"
USE_I18N = True
USE_TZ = True

STATIC_URL = "/static/"
STATIC_ROOT = BASE_DIR / "staticfiles"
STATICFILES_DIRS = [BASE_DIR / "static"]
MEDIA_ROOT = Path(env("LOCAL_STORAGE_ROOT", str(BASE_DIR / "media")))
DEFAULT_AUTO_FIELD = "django.db.models.BigAutoField"

# "local": todo en el disco del servidor. "r2": videos, miniaturas y logos en Cloudflare R2
# (las partes temporales de cada subida siguen en el disco; duran minutos).
STORAGE_BACKEND = env("STORAGE_BACKEND", "local")
if STORAGE_BACKEND not in {"local", "r2"}:
    raise RuntimeError(f"STORAGE_BACKEND debe ser 'local' o 'r2' (valor actual: {STORAGE_BACKEND!r})")
R2_ACCOUNT_ID = env("R2_ACCOUNT_ID", "")
R2_ACCESS_KEY_ID = env("R2_ACCESS_KEY_ID", "")
R2_SECRET_ACCESS_KEY = env("R2_SECRET_ACCESS_KEY", "")
R2_BUCKET = env("R2_BUCKET", "")
# Normalmente se deduce de la cuenta; se puede cambiar (p. ej. jurisdicción UE o pruebas con MinIO).
R2_ENDPOINT_URL = env("R2_ENDPOINT_URL", "") or (
    f"https://{R2_ACCOUNT_ID}.r2.cloudflarestorage.com" if R2_ACCOUNT_ID else ""
)
R2_KEY_PREFIX = env("R2_KEY_PREFIX", "").strip("/")
# Cómo llegan los videos al invitado. "proxy": el servidor los lee de R2 y los entrega
# (las URLs nunca salen del servidor, igual que con el disco). "signed": tras validar el
# enlace del evento, se redirige a una URL temporal de R2 que caduca en R2_SIGNED_URL_SECONDS.
MEDIA_DELIVERY = env("MEDIA_DELIVERY", "proxy")
if MEDIA_DELIVERY not in {"proxy", "signed"}:
    raise RuntimeError(f"MEDIA_DELIVERY debe ser 'proxy' o 'signed' (valor actual: {MEDIA_DELIVERY!r})")
if MEDIA_DELIVERY == "signed" and STORAGE_BACKEND != "r2":
    raise RuntimeError("MEDIA_DELIVERY=signed requiere STORAGE_BACKEND=r2")
R2_SIGNED_URL_SECONDS = int(env("R2_SIGNED_URL_SECONDS", "3600"))
# X-Accel-Redirect solo sirve archivos del disco local: con R2, Caddy no puede leerlos.
CADDY_ACCEL_REDIRECT_ENABLED = env_bool("CADDY_ACCEL_REDIRECT_ENABLED", False) and STORAGE_BACKEND == "local"
PUBLIC_BASE_URL = env("PUBLIC_BASE_URL", "http://localhost")
EVENT_BASE_URL = env("EVENT_BASE_URL", f"{PUBLIC_BASE_URL}/e")
PUBLIC_URL_FROM_REQUEST = env_bool("PUBLIC_URL_FROM_REQUEST", DEBUG)
VIDEO_RETENTION_DEFAULT_DAYS = int(env("VIDEO_RETENTION_DEFAULT_DAYS", "30"))
MAX_UPLOAD_SIZE_BYTES = int(env("MAX_UPLOAD_SIZE_BYTES", str(512 * 1024 * 1024)))
UPLOAD_PART_SIZE_BYTES = int(env("UPLOAD_PART_SIZE_BYTES", str(8 * 1024 * 1024)))
UPLOAD_SESSION_HOURS = int(env("UPLOAD_SESSION_HOURS", "48"))
MIN_FREE_STORAGE_BYTES = int(env("MIN_FREE_STORAGE_BYTES", str(2 * 1024**3)))
METRICS_TOKEN = env("METRICS_TOKEN", "")
GOOGLE_WEB_CLIENT_ID = env("GOOGLE_WEB_CLIENT_ID", "")
ADMIN_URL = env("DJANGO_ADMIN_URL", "admin/").strip("/") + "/"
LOGIN_FAILURE_LIMIT = int(env("LOGIN_FAILURE_LIMIT", "8"))
LOGIN_FAILURE_WINDOW_SECONDS = int(env("LOGIN_FAILURE_WINDOW_SECONDS", str(15 * 60)))
# Un empleado puede descartar ("Repetir") una toma recién subida durante esta ventana;
# después solo el propietario puede borrar videos.
VIDEO_RETAKE_WINDOW_SECONDS = int(env("VIDEO_RETAKE_WINDOW_SECONDS", str(30 * 60)))
EMAIL_BACKEND = env("EMAIL_BACKEND", "django.core.mail.backends.console.EmailBackend")
DEFAULT_FROM_EMAIL = env("DEFAULT_FROM_EMAIL", "no-reply@cabina360.local")
EMAIL_HOST = env("EMAIL_HOST", "localhost")
EMAIL_PORT = int(env("EMAIL_PORT", "25"))
EMAIL_HOST_USER = env("EMAIL_HOST_USER", "")
EMAIL_HOST_PASSWORD = env("EMAIL_HOST_PASSWORD", "")
EMAIL_USE_TLS = env_bool("EMAIL_USE_TLS", False)

CACHES = {
    "default": {
        "BACKEND": "django.core.cache.backends.redis.RedisCache",
        "LOCATION": env("CACHE_URL", "redis://localhost:6379/2"),
    }
}

REST_FRAMEWORK = {
    "NUM_PROXIES": int(env("TRUSTED_PROXY_COUNT", "1")),
    "DEFAULT_AUTHENTICATION_CLASSES": [
        "rest_framework_simplejwt.authentication.JWTAuthentication"
    ],
    "DEFAULT_PERMISSION_CLASSES": [
        "apps.operators.permissions.IsActiveOperatorMember"
    ],
    "DEFAULT_RENDERER_CLASSES": ["rest_framework.renderers.JSONRenderer"],
    "EXCEPTION_HANDLER": "apps.core.exceptions.api_exception_handler",
    "DEFAULT_THROTTLE_RATES": {
        "login": env("RATE_LIMIT_LOGIN", "10/minute"),
        "refresh": env("RATE_LIMIT_REFRESH", "120/minute"),
        "admin_login": env("RATE_LIMIT_ADMIN_LOGIN", "5/minute"),
        "event_mutation": env("RATE_LIMIT_EVENT_MUTATION", "60/hour"),
        "upload_create": env("RATE_LIMIT_UPLOAD_CREATE", "120/hour"),
        "public_page": env("RATE_LIMIT_PUBLIC_PAGE", "600/minute"),
        "public_media": env("RATE_LIMIT_PUBLIC_MEDIA", "6000/minute"),
    },
}

SIMPLE_JWT = {
    "ACCESS_TOKEN_LIFETIME": timedelta(minutes=int(env("JWT_ACCESS_MINUTES", "15"))),
    "REFRESH_TOKEN_LIFETIME": timedelta(days=int(env("JWT_REFRESH_DAYS", "30"))),
    "ROTATE_REFRESH_TOKENS": True,
    "BLACKLIST_AFTER_ROTATION": True,
    "UPDATE_LAST_LOGIN": True,
    "ALGORITHM": "HS256",
    "SIGNING_KEY": os.getenv("JWT_SIGNING_KEY") or SECRET_KEY,
    "AUTH_HEADER_TYPES": ("Bearer",),
}

CELERY_BROKER_URL = env("CELERY_BROKER_URL", "redis://localhost:6379/0")
CELERY_RESULT_BACKEND = env("CELERY_RESULT_BACKEND", "redis://localhost:6379/1")
CELERY_TASK_TRACK_STARTED = True
CELERY_TASK_TIME_LIMIT = 30 * 60
CELERY_TIMEZONE = TIME_ZONE
CELERY_BEAT_SCHEDULE = {
    "cleanup-expired-upload-sessions": {
        "task": "apps.uploads.tasks.cleanup_expired_upload_sessions",
        "schedule": 60 * 60,
    },
    "expire-due-events": {
        "task": "apps.events.tasks.expire_due_events",
        "schedule": 15 * 60,
    },
    "delete-expired-events": {
        "task": "apps.events.tasks.delete_expired_events",
        "schedule": 60 * 60,
    },
    "enqueue-unprocessed-videos": {
        "task": "apps.videos.tasks.enqueue_unprocessed_videos",
        "schedule": 5 * 60,
    },
}

LOGGING = {
    "version": 1,
    "disable_existing_loggers": False,
    "formatters": {"json": {"()": "apps.core.logging.JsonFormatter"}},
    "handlers": {"console": {"class": "logging.StreamHandler", "formatter": "json"}},
    "root": {"handlers": ["console"], "level": env("LOG_LEVEL", "INFO")},
    "loggers": {
        "django.server": {"handlers": ["console"], "level": "INFO", "propagate": False},
    },
}
