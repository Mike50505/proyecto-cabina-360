from .base import *  # noqa: F403

import warnings

DEBUG = True

if EPHEMERAL_SECRET_KEY:  # noqa: F405
    warnings.warn(
        "DJANGO_SECRET_KEY no está definida: se usa una clave efímera; las sesiones se "
        "invalidan al reiniciar. Defínela en .env para conservarlas.",
        stacklevel=1,
    )

