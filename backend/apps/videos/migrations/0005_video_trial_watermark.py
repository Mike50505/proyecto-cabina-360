from django.db import migrations, models


class Migration(migrations.Migration):
    dependencies = [
        ("videos", "0004_alter_publicvideoaccess_options_alter_video_options_and_more"),
    ]

    operations = [
        migrations.AddField(
            model_name="video",
            name="trial_watermark",
            field=models.BooleanField(default=False),
        ),
    ]
