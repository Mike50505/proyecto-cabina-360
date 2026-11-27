import uuid

from django.contrib.auth.models import AbstractUser
from django.db import models

from .managers import UserManager


class User(AbstractUser):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    username = None
    email = models.EmailField("correo electrónico", unique=True)
    # Se marca al demostrar control del correo (Google verificado o restablecimiento).
    # Impide que una cuenta registrada por terceros con tu correo se adueñe de tu acceso.
    email_verified = models.BooleanField("correo verificado", default=False)

    USERNAME_FIELD = "email"
    REQUIRED_FIELDS: list[str] = []

    objects = UserManager()

    def __str__(self) -> str:
        return self.email

