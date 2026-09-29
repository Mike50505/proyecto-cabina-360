# Operación y recuperación

## Respaldo

El respaldo contiene un dump PostgreSQL en formato custom, todos los medios y un
archivo de checksums. Para evitar una fotografía inconsistente, el script detiene
temporalmente backend y workers mientras PostgreSQL y el volumen de medios se copian.
PostgreSQL y Redis permanecen activos. Redis no se respalda porque solo contiene
colas, resultados transitorios y contadores de frecuencia.

Desde la raíz del proyecto:

```bash
infrastructure/scripts/backup.sh /srv/cabina360-backups
```

El resultado es un directorio `cabina360-AAAAMMDDTHHMMSSZ` con:

- `database.dump`
- `media.tar.gz`
- `SHA256SUMS`
- `MANIFEST`

Los respaldos deben copiarse a otra máquina o proveedor. Mantenerlos únicamente en
el mismo disco no protege contra pérdida física. El directorio debe ser legible solo
por la cuenta operativa porque contiene información del servicio.

## Automatización con systemd

Copie las unidades de `infrastructure/systemd/` a `/etc/systemd/system/`, ajuste las
rutas y el usuario si el proyecto no vive en `/opt/cabina360`, y active el timer:

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now cabina360-backup.timer
systemctl list-timers cabina360-backup.timer
```

Configure una política externa de retención y una alerta de espacio. El script no
borra respaldos antiguos automáticamente.

## Restauración

La restauración reemplaza la base de datos y todos los medios actuales. El script
valida primero los checksums y exige una confirmación explícita:

```bash
CONFIRM_RESTORE=RESTORE_CABINA360 \
  infrastructure/scripts/restore.sh /srv/cabina360-backups/cabina360-AAAAMMDDTHHMMSSZ
```

Después de restaurar ejecuta migraciones y `manage.py check`. Verifique además:

```bash
curl --fail https://videos.example.com/api/v1/health/
docker compose ps
docker compose logs --since=10m backend celery_worker
```

La prueba de restauración debe hacerse periódicamente en una instalación separada,
nunca por primera vez durante una emergencia. El criterio de éxito es iniciar sesión,
abrir un evento restaurado y reproducir y descargar al menos un video cuyo checksum
coincida con el respaldo.

## Capacidad y healthcheck

`MIN_FREE_STORAGE_BYTES` reserva espacio operativo global. Antes de crear una sesión,
escribir una parte o componer el MP4, el backend comprueba que la operación no reduzca
el espacio libre por debajo del umbral. Si no hay capacidad responde `507`; Android
lo considera temporal y reintenta con backoff.

`GET /api/v1/health/` informa conectividad de base de datos, escritura y capacidad de
almacenamiento. Responde `503` cuando se cruza el umbral, por lo que puede utilizarse
en healthchecks y alertas.

## Métricas operativas

Configure `METRICS_TOKEN` con un secreto aleatorio y consulte:

```bash
curl --fail \
  -H "Authorization: Bearer $METRICS_TOKEN" \
  https://videos.example.com/api/v1/operations/metrics/
```

La respuesta incluye bytes totales/usados/libres y conteos de eventos activos,
subidas activas o fallidas, videos procesando/fallidos y elementos pendientes de
borrado. Sin token válido la ruta responde `404` para no publicar datos operativos.

Alertas mínimas recomendadas:

- healthcheck en `503` durante dos comprobaciones consecutivas;
- espacio libre menor al mayor entre `MIN_FREE_STORAGE_BYTES` y 10% del volumen;
- videos o uploads fallidos creciendo durante 15 minutos;
- elementos `PENDING_DELETE` sin disminuir durante dos ejecuciones horarias;
- ausencia de un respaldo válido durante más de 26 horas.
