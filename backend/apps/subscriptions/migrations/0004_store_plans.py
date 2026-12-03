from django.db import migrations, models


def create_paid_plans(apps, schema_editor):
    plan = apps.get_model("subscriptions", "Plan")
    for code, name, price, events, retention, storage in (
        ("essential-360", "Esencial 360", "299.00", 12, 15, 25),
        ("pro-360", "Pro 360", "699.00", 35, 30, 100),
    ):
        plan.objects.using(schema_editor.connection.alias).get_or_create(
            code=code,
            defaults={
                "name": name, "price": price, "currency": "MXN",
                "max_events_per_month": events, "retention_days": retention,
                "max_storage_bytes": storage * 1024**3,
                "branding_enabled": True, "is_public": True, "billing_days": 30,
                "features": ["Videos sin marca de prueba", "Galería por QR", "Subidas reanudables"],
            },
        )


class Migration(migrations.Migration):
    dependencies = [("subscriptions", "0003_offline_trial")]
    operations = [
        migrations.AddField(
            model_name="plan", name="is_public",
            field=models.BooleanField(default=False, verbose_name="mostrar en la tienda"),
        ),
        migrations.AddField(
            model_name="plan", name="billing_days",
            field=models.PositiveSmallIntegerField(default=30, verbose_name="días por pago"),
        ),
        migrations.RunPython(create_paid_plans, migrations.RunPython.noop),
    ]
