"""Copia a R2 los archivos guardados en el disco antes de activar `STORAGE_BACKEND=r2`.

No borra nada del disco: cuando confirmes que todo se ve bien desde R2, puedes liberar el
espacio a mano. Sin `--apply` solo muestra lo que copiaría.
"""

from pathlib import Path

from django.conf import settings
from django.core.management.base import BaseCommand, CommandError

from apps.storage.r2 import R2StorageProvider


class Command(BaseCommand):
    help = "Copia videos, miniaturas, logos y portadas del disco local al bucket R2 (no borra nada)."

    def add_arguments(self, parser):
        parser.add_argument("--apply", action="store_true", help="Copiar de verdad (sin esto solo lista).")

    def handle(self, *args, **options):
        if not (settings.R2_BUCKET and settings.R2_ENDPOINT_URL and settings.R2_ACCESS_KEY_ID):
            raise CommandError("Configura R2_ACCOUNT_ID, R2_ACCESS_KEY_ID, R2_SECRET_ACCESS_KEY y R2_BUCKET.")
        root = Path(settings.MEDIA_ROOT)
        if not root.is_dir():
            raise CommandError(f"No existe la carpeta de medios: {root}")
        remote = R2StorageProvider.from_settings()
        remote.ping()

        pending = copied = skipped = 0
        total_bytes = 0
        for path in sorted(root.rglob("*")):
            if not path.is_file():
                continue
            key = path.relative_to(root).as_posix()
            # Partes de subidas en curso y escrituras a medias: no se migran.
            if key.startswith("temporary/") or path.name.startswith(".") or path.name.endswith(".writing"):
                continue
            size = path.stat().st_size
            if remote.exists(key) and remote.size(key) == size:
                skipped += 1
                continue
            pending += 1
            total_bytes += size
            if not options["apply"]:
                self.stdout.write(f"copiaría  {key}  ({size / 1_000_000:.1f} MB)")
                continue
            with path.open("rb") as stream:
                stored = remote.put_stream(key, stream, expected_size=size)
            if remote.size(key) != size:
                raise CommandError(f"El tamaño en R2 no coincide para {key}")
            copied += 1
            self.stdout.write(f"copiado   {key}  sha256={stored.sha256[:12]}…")

        verb = "Copiados" if options["apply"] else "Por copiar"
        self.stdout.write(self.style.SUCCESS(
            f"{verb}: {copied if options['apply'] else pending} archivos ({total_bytes / 1_000_000:.1f} MB). "
            f"Ya estaban en R2: {skipped}."
        ))
        if not options["apply"] and pending:
            self.stdout.write("Vuelve a ejecutar con --apply para copiarlos. No se borra nada del disco.")
