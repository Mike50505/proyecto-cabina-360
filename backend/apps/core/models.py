import hashlib
import uuid
from pathlib import Path

from django.core.exceptions import ValidationError
from django.core.validators import RegexValidator
from django.db import models
from PIL import Image, ImageFont, UnidentifiedImageError


def catalog_upload_path(asset, filename):
    return f"design-catalog/{asset.filename}"


class DesignAsset(models.Model):
    class Kind(models.TextChoices):
        FRAME = "FRAME", "Marco"
        STICKER = "STICKER", "Sticker"
        FONT = "FONT", "Fuente"

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    kind = models.CharField("tipo", max_length=12, choices=Kind.choices)
    title = models.CharField("nombre visible", max_length=100)
    category = models.CharField("categoría", max_length=60, blank=True)
    file = models.FileField("archivo", upload_to=catalog_upload_path)
    extension = models.CharField(max_length=5, editable=False)
    sha256 = models.CharField(max_length=64, editable=False)
    size_bytes = models.PositiveIntegerField(editable=False, default=0)
    is_active = models.BooleanField("visible en el catálogo", default=True)

    class Meta:
        ordering = ("kind", "category", "title", "id")
        verbose_name = "recurso de diseño"
        verbose_name_plural = "recursos de diseño"

    @property
    def filename(self):
        return f"catalog_{self.id.hex}.{self.extension}"

    @property
    def mime_type(self):
        return {
            "png": "image/png", "webp": "image/webp",
            "ttf": "font/ttf", "otf": "font/otf",
        }[self.extension]

    def clean(self):
        super().clean()
        if not self.file or self.file._committed:
            return
        if not self._state.adding:
            raise ValidationError({"file": "Para cambiar el archivo, crea un recurso nuevo y desactiva el anterior."})
        extension = Path(self.file.name).suffix.lower().removeprefix(".")
        allowed = {"ttf", "otf"} if self.kind == self.Kind.FONT else {"png", "webp"}
        if extension not in allowed or not 0 < self.file.size <= 8 * 1024 * 1024:
            raise ValidationError({"file": f"Usa un archivo {' o '.join(sorted(allowed)).upper()} de hasta 8 MiB."})
        try:
            if self.kind == self.Kind.FONT:
                expected_header = b"OTTO" if extension == "otf" else b"\x00\x01\x00\x00"
                if self.file.read(4) != expected_header:
                    raise ValueError
                self.file.seek(0)
                ImageFont.truetype(self.file, size=16).getname()
            else:
                with Image.open(self.file) as image:
                    if (image.format != extension.upper() or image.width > 4096 or image.height > 4096
                            or image.width * image.height > 12_000_000 or getattr(image, "is_animated", False)):
                        raise ValueError
                    image.load()
                    if self.kind == self.Kind.FRAME:
                        alpha = image.convert("RGBA").getchannel("A")
                        if alpha.getextrema()[0] == 255:
                            raise ValueError
        except (Image.DecompressionBombError, UnidentifiedImageError, OSError, SyntaxError, ValueError) as error:
            raise ValidationError({
                "file": "El archivo no se puede usar. Sube una fuente válida o una imagen estática de hasta 4096 px. Los marcos requieren transparencia.",
            }) from error
        finally:
            self.file.seek(0)
        digest = hashlib.sha256()
        for chunk in self.file.chunks():
            digest.update(chunk)
        self.file.seek(0)
        self.extension = extension
        self.sha256 = digest.hexdigest()
        self.size_bytes = self.file.size

    def save(self, *args, **kwargs):
        if self.file and not self.file._committed:
            self.clean()
        return super().save(*args, **kwargs)

    def __str__(self):
        return self.title


class SalesSettings(models.Model):
    whatsapp = models.CharField(
        "WhatsApp de ventas y soporte",
        max_length=16,
        blank=True,
        validators=[RegexValidator(r"^\+?[1-9][0-9]{7,14}\Z", "Escribe el número completo con código de país, sin espacios.")],
        help_text="Incluye el código del país, por ejemplo +525512345678. Usa el número real del negocio.",
    )

    class Meta:
        verbose_name = "configuración de ventas"
        verbose_name_plural = "configuración de ventas"

    def __str__(self):
        return "WhatsApp de ventas y soporte"
