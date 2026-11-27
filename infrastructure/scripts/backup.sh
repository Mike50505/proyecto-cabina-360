#!/usr/bin/env bash
set -Eeuo pipefail

umask 077

script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
project_dir=$(cd -- "$script_dir/../.." && pwd)
backup_root=${1:-"$project_dir/backups"}
timestamp=${BACKUP_TIMESTAMP:-$(date -u +%Y%m%dT%H%M%SZ)}
final_dir="$backup_root/cabina360-$timestamp"
working_dir="$backup_root/.cabina360-$timestamp.incomplete"

command -v docker >/dev/null || { echo "Docker no está instalado." >&2; exit 1; }
[[ -f "$project_dir/.env" ]] || { echo "Falta $project_dir/.env" >&2; exit 1; }
[[ ! -e "$final_dir" && ! -e "$working_dir" ]] || {
    echo "El respaldo $timestamp ya existe." >&2
    exit 1
}

mkdir -p -- "$backup_root" "$working_dir"

docker compose --project-directory "$project_dir" exec -T postgres \
    sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null

# Respaldo en caliente, sin detener el servicio (los eventos suelen terminar de
# madrugada). pg_dump ya produce una foto consistente de la base, y los medios
# finales nunca se reescriben: se copian después del volcado, de modo que todo
# archivo referenciado por la base ya existe. Se excluyen las partes temporales
# de subidas en curso y los archivos a medio escribir.
docker compose --project-directory "$project_dir" exec -T postgres \
    sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom' \
    >"$working_dir/database.dump"

docker compose --project-directory "$project_dir" run --rm --no-deps -T \
    --entrypoint tar backend \
    -C /app/media --exclude=./temporary --exclude='*.writing' -czf - . \
    >"$working_dir/media.tar.gz"

(
    cd -- "$working_dir"
    sha256sum database.dump media.tar.gz >SHA256SUMS
)

revision=$(git -C "$project_dir" rev-parse HEAD 2>/dev/null || printf 'unknown')
cat >"$working_dir/MANIFEST" <<EOF
created_at_utc=$timestamp
git_revision=$revision
database_format=postgres_custom
media_format=tar_gzip
EOF

mv -- "$working_dir" "$final_dir"
echo "Respaldo creado: $final_dir"
