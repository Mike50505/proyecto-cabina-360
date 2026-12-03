# Operación y recuperación

## Recursos de diseño y ventas

- En Django Admin, abre **General → Recursos de diseño**. Elige marco, sticker o fuente y asigna un nombre y una categoría. Puedes subir PNG o WebP para imágenes, y TTF u OTF para fuentes. Cada archivo admite hasta 8 MiB. Los marcos requieren transparencia.
- La app consulta el catálogo al abrir el editor y conserva los archivos que descarga. Para retirar un recurso de la lista, desactívalo. Los eventos que ya lo usan conservan su referencia.
- En **General → Configuración de ventas**, registra tu WhatsApp con código de país. Android lo usa en **Plan** y **Ayuda**.
- En **Suscripciones → Planes**, edita los precios, cupos, días de retención y días por pago de Esencial 360 y Pro 360. **Mostrar en la tienda** permite publicar otros planes activos de pago.
- El cliente solicita el plan vía WhatsApp e indica su correo. Envía los datos de transferencia y, cuando se confirme el pago, crea una suscripción **Activa** y **Vigente** para el operador. Al dejar el vencimiento vacío en un plan publicado, se calcula con sus días por pago. La nueva suscripción vigente sustituye la anterior.

## Respaldo

El respaldo contiene un dump PostgreSQL en formato custom, todos los medios y un
archivo de checksums. Se hace en caliente, **sin detener el servicio** (los eventos
suelen terminar de madrugada): `pg_dump` produce una foto consistente de la base y los
medios finales nunca se reescriben, así que se copian después del volcado. Se excluyen
las partes temporales de subidas en curso (`temporary/`) y los archivos `*.writing`. Redis no se respalda porque solo contiene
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

Hay dos comprobaciones de salud:

- `GET /api/v1/health/live/` solo indica que el proceso responde. La usan Docker y Caddy:
  si el disco se llena, el sitio (login, galería) sigue en pie aunque no acepte subidas.
- `GET /api/v1/health/` informa base de datos, escritura y capacidad de almacenamiento
  (sin cifras del disco; esas están en las métricas). Responde `503` cuando se cruza el
  umbral: úsala para alertas, no para sacar el servicio de rotación.

Ambas están exentas de la redirección a HTTPS para que los healthchecks internos por
HTTP funcionen con `DJANGO_SECURE_SSL_REDIRECT=true`.

## Eventos borrados con archivos anteriores a la corrección

Antes de esta versión, borrar un evento no eliminaba sus archivos. Para revisarlos:

```bash
docker compose exec backend python manage.py purge_deleted_events          # solo lista
docker compose exec backend python manage.py purge_deleted_events --apply  # irreversible
```

Con `--apply` los eventos pasan a `PENDING_DELETE` y la tarea de retención borra sus
videos e imágenes en la siguiente ejecución (cada hora).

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
