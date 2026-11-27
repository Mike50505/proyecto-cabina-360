from django.core.management.base import BaseCommand
from django.db.models import Count, Q

from apps.events.models import Event
from apps.videos.models import Video


class Command(BaseCommand):
    help = (
        "Encuentra eventos borrados antes de la corrección de retención que todavía "
        "conservan videos o imágenes en disco. Por defecto solo los lista; con --apply "
        "los pasa a PENDING_DELETE para que la tarea de retención borre sus archivos."
    )

    def add_arguments(self, parser):
        parser.add_argument(
            "--apply",
            action="store_true",
            help="Marca los eventos para borrado definitivo (irreversible).",
        )

    def handle(self, *args, **options):
        events = (
            Event.objects.filter(status=Event.Status.DELETED)
            .annotate(
                pending_videos=Count("videos", filter=~Q(videos__status=Video.Status.DELETED), distinct=True),
                assets=Count("branding_assets", distinct=True),
            )
            .filter(Q(pending_videos__gt=0) | Q(assets__gt=0))
            .order_by("updated_at")
        )
        total = 0
        for event in events:
            total += 1
            self.stdout.write(
                f"{event.id} · {event.name} · videos sin borrar: {event.pending_videos} · imágenes: {event.assets}"
            )
        if not options["apply"]:
            self.stdout.write(self.style.WARNING(
                f"{total} evento(s) encontrados. No se modificó nada; usa --apply para marcarlos."
            ))
            return
        updated = Event.objects.filter(pk__in=[event.pk for event in events]).update(
            status=Event.Status.PENDING_DELETE, public_access_enabled=False
        )
        self.stdout.write(self.style.SUCCESS(
            f"{updated} evento(s) marcados como PENDING_DELETE; la tarea de retención borrará sus archivos."
        ))
