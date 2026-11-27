#!/bin/sh
set -eu

# Gunicorn, Celery y ffmpeg (que procesa videos subidos por terceros) no deben
# correr como root. Los volúmenes creados con versiones anteriores pertenecen
# a root, así que se corrige su dueño una sola vez antes de soltar privilegios.
if [ "$(id -u)" = "0" ]; then
    for dir in /app/media /app/staticfiles; do
        mkdir -p "$dir"
        if [ "$(stat -c %u "$dir")" != "10001" ]; then
            chown -R app:app "$dir"
        fi
    done
    exec setpriv --reuid=app --regid=app --init-groups --no-new-privs "$0" "$@"
fi

if [ "${RUN_MIGRATIONS:-0}" = "1" ]; then
    python manage.py migrate --noinput
    python manage.py collectstatic --noinput
fi

exec "$@"
