import uuid

from django.core.validators import RegexValidator
from django.db import migrations, models

from apps.core.models import catalog_upload_path


class Migration(migrations.Migration):
    initial = True
    dependencies = []

    operations = [
        migrations.CreateModel(
            name="DesignAsset",
            fields=[
                ("id", models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ("kind", models.CharField(choices=[("FRAME", "Marco"), ("STICKER", "Sticker"), ("FONT", "Fuente")], max_length=12, verbose_name="tipo")),
                ("title", models.CharField(max_length=100, verbose_name="nombre visible")),
                ("category", models.CharField(blank=True, max_length=60, verbose_name="categoría")),
                ("file", models.FileField(upload_to=catalog_upload_path, verbose_name="archivo")),
                ("extension", models.CharField(editable=False, max_length=5)),
                ("sha256", models.CharField(editable=False, max_length=64)),
                ("size_bytes", models.PositiveIntegerField(default=0, editable=False)),
                ("is_active", models.BooleanField(default=True, verbose_name="visible en el catálogo")),
            ],
            options={"ordering": ("kind", "category", "title", "id"), "verbose_name": "recurso de diseño", "verbose_name_plural": "recursos de diseño"},
        ),
        migrations.CreateModel(
            name="SalesSettings",
            fields=[
                ("id", models.BigAutoField(auto_created=True, primary_key=True, serialize=False, verbose_name="ID")),
                ("whatsapp", models.CharField(
                    blank=True,
                    help_text="Incluye el código del país, por ejemplo +525512345678. Usa el número real del negocio.",
                    max_length=16,
                    validators=[RegexValidator(r"^\+?[1-9][0-9]{7,14}\Z", "Escribe el número completo con código de país, sin espacios.")],
                    verbose_name="WhatsApp de ventas y soporte",
                )),
            ],
            options={"verbose_name": "configuración de ventas", "verbose_name_plural": "configuración de ventas"},
        ),
    ]
