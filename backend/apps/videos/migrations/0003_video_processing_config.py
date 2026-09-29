from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [("videos", "0002_publicvideoaccess")]

    operations = [
        migrations.AddField(
            model_name="video",
            name="original_storage_key",
            field=models.CharField(blank=True, max_length=500),
        ),
        migrations.AddField(
            model_name="video",
            name="processing_config",
            field=models.JSONField(default=dict),
        ),
    ]
