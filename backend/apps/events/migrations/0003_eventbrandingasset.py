import django.db.models.deletion
import uuid
from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [("events", "0002_seed_event_types")]

    operations = [
        migrations.CreateModel(
            name="EventBrandingAsset",
            fields=[
                ("id", models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ("asset_id", models.CharField(max_length=64)),
                ("storage_key", models.CharField(max_length=500)),
                ("mime_type", models.CharField(max_length=40)),
                ("size_bytes", models.PositiveBigIntegerField()),
                ("created_at", models.DateTimeField(auto_now_add=True)),
                ("event", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="branding_assets", to="events.event")),
            ],
            options={"ordering": ("created_at",)},
        ),
        migrations.AddConstraint(
            model_name="eventbrandingasset",
            constraint=models.UniqueConstraint(fields=("event", "asset_id"), name="unique_event_branding_asset"),
        ),
    ]
