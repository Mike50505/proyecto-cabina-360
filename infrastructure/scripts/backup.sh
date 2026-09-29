#!/usr/bin/env bash
set -Eeuo pipefail

umask 077

script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
project_dir=$(cd -- "$script_dir/../.." && pwd)
backup_root=${1:-"$project_dir/backups"}
timestamp=${BACKUP_TIMESTAMP:-$(date -u +%Y%m%dT%H%M%SZ)}
final_dir="$backup_root/cabina360-$timestamp"
working_dir="$backup_root/.cabina360-$timestamp.incomplete"
services_stopped=0

resume_services() {
    if [[ $services_stopped -eq 1 ]]; then
        docker compose --project-directory "$project_dir" up -d \
            backend celery_worker celery_beat caddy >/dev/null
    fi
}
trap resume_services EXIT

command -v docker >/dev/null || { echo "Docker no está instalado." >&2; exit 1; }
[[ -f "$project_dir/.env" ]] || { echo "Falta $project_dir/.env" >&2; exit 1; }
[[ ! -e "$final_dir" && ! -e "$working_dir" ]] || {
    echo "El respaldo $timestamp ya existe." >&2
    exit 1
}

mkdir -p -- "$backup_root" "$working_dir"

docker compose --project-directory "$project_dir" exec -T postgres \
    sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null

# Detener escritores produce una pareja consistente de base de datos y medios.
docker compose --project-directory "$project_dir" stop \
    backend celery_worker celery_beat >/dev/null
services_stopped=1

docker compose --project-directory "$project_dir" exec -T postgres \
    sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom' \
    >"$working_dir/database.dump"

docker compose --project-directory "$project_dir" run --rm --no-deps -T \
    --entrypoint sh caddy -c 'tar -C /srv/media -czf - .' \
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
