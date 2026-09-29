#!/usr/bin/env bash
set -Eeuo pipefail

script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
project_dir=$(cd -- "$script_dir/../.." && pwd)
backup_dir=${1:-}
services_stopped=0

resume_services() {
    if [[ $services_stopped -eq 1 ]]; then
        docker compose --project-directory "$project_dir" up -d \
            backend celery_worker celery_beat caddy >/dev/null
    fi
}
trap resume_services EXIT

[[ -n "$backup_dir" ]] || {
    echo "Uso: CONFIRM_RESTORE=RESTORE_CABINA360 $0 /ruta/al/respaldo" >&2
    exit 2
}
backup_dir=$(cd -- "$backup_dir" 2>/dev/null && pwd) || {
    echo "El directorio de respaldo no existe." >&2
    exit 2
}
[[ ${CONFIRM_RESTORE:-} == "RESTORE_CABINA360" ]] || {
    echo "Restauración cancelada: falta CONFIRM_RESTORE=RESTORE_CABINA360" >&2
    exit 2
}
command -v docker >/dev/null || { echo "Docker no está instalado." >&2; exit 1; }
[[ -f "$project_dir/.env" ]] || { echo "Falta $project_dir/.env" >&2; exit 1; }
for required in database.dump media.tar.gz SHA256SUMS MANIFEST; do
    [[ -f "$backup_dir/$required" ]] || {
        echo "Falta $required en el respaldo." >&2
        exit 1
    }
done

(cd -- "$backup_dir" && sha256sum --check SHA256SUMS)

docker compose --project-directory "$project_dir" exec -T postgres \
    sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null
docker compose --project-directory "$project_dir" stop \
    backend celery_worker celery_beat caddy >/dev/null
services_stopped=1

docker compose --project-directory "$project_dir" exec -T postgres \
    sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner' \
    <"$backup_dir/database.dump"

docker compose --project-directory "$project_dir" run --rm --no-deps -T \
    --entrypoint sh backend -c \
    'find /app/media -mindepth 1 -delete && tar -C /app/media -xzf -' \
    <"$backup_dir/media.tar.gz"

docker compose --project-directory "$project_dir" up -d \
    backend celery_worker celery_beat caddy >/dev/null
services_stopped=0

docker compose --project-directory "$project_dir" exec -T backend \
    python manage.py migrate --noinput
docker compose --project-directory "$project_dir" exec -T backend \
    python manage.py check

echo "Restauración completada desde: $backup_dir"
