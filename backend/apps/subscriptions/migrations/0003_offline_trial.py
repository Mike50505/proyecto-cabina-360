import uuid

import django.db.models.deletion
from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [
        ("subscriptions", "0002_alter_plan_options_alter_subscription_options_and_more"),
        ("operators", "0002_alter_device_options_alter_operator_options_and_more"),
    ]

    operations = [
        migrations.AlterField(
            model_name="subscription",
            name="expires_at",
            field=models.DateTimeField(blank=True, null=True, verbose_name="vence"),
        ),
        migrations.CreateModel(
            name="TrialSlot",
            fields=[
                ("id", models.UUIDField(default=uuid.uuid4, editable=False, primary_key=True, serialize=False)),
                ("number", models.PositiveSmallIntegerField()),
                ("installation_id", models.UUIDField(blank=True, null=True)),
                ("video_id", models.UUIDField(blank=True, null=True, unique=True)),
                ("operator", models.ForeignKey(on_delete=django.db.models.deletion.CASCADE, related_name="trial_slots", to="operators.operator")),
            ],
            options={
                "constraints": [
                    models.UniqueConstraint(fields=("operator", "number"), name="unique_operator_trial_slot"),
                    models.CheckConstraint(condition=models.Q(("number__gte", 1), ("number__lte", 3)), name="valid_trial_slot_number"),
                ],
            },
        ),
    ]
