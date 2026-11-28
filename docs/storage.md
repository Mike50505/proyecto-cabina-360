# Almacenamiento

## Contrato

La lógica de negocio utiliza claves opacas y una interfaz de proveedor. No concatena rutas ni llama `os.remove()`.

```python
class StorageProvider(Protocol):
    def put_stream(self, key, stream, size, content_type): ...
    def compose(self, source_keys, destination_key, expected_size, expected_sha256): ...
    def open(self, key, byte_range=None): ...
    def stat(self, key): ...
    def exists(self, key): ...
    def move(self, source_key, destination_key): ...
    def delete(self, key): ...
    def create_upload_target(self, context): ...
    def create_download_target(self, context): ...
```

`StorageService` valida pertenencia, construye claves, registra operaciones y delega los detalles físicos al proveedor configurado.

## Proveedor local

Raíz dentro del contenedor: `LOCAL_STORAGE_ROOT=/app/media`. En el host se monta un volumen o bind mount persistente, por ejemplo `/srv/360saas/media`.

```text
temporary/{upload_uuid}/parts/{number}
operators/{operator_uuid}/events/{event_uuid}/videos/{video_uuid}.mp4
operators/{operator_uuid}/events/{event_uuid}/videos/{video_uuid}.processed.mp4
operators/{operator_uuid}/events/{event_uuid}/thumbnails/{video_uuid}.jpg
operators/{operator_uuid}/events/{event_uuid}/branding/{asset_sha256}
```

Las claves se validan como rutas relativas conocidas; se rechazan componentes `..`, rutas absolutas y nombres proporcionados directamente por el cliente. Los nombres originales se conservan solamente como metadata sanitizada para descarga.

El ensamblado se realiza por streaming a un archivo temporal, verificando tamaño y SHA-256. El archivo solo se hace visible mediante movimiento atómico cuando finaliza la validación.

Para reversa y boomerang, el primer archivo permanece como original inmutable y el
worker publica el resultado en `.processed.mp4`. Esto hace idempotentes los reintentos:
un fallo nunca vuelve a invertir un resultado previamente invertido. La cuota reserva
original más resultado y la retención elimina ambos objetos.

La implementación actual guarda cada parte en `temporary/{upload_uuid}/parts/{number}`. `compose()` lee las partes secuencialmente, calcula nuevamente el SHA-256 y publica el MP4 definitivo mediante `os.replace`. También comprueba la firma `ftyp`; `ffprobe` realizará validación multimedia profunda en la etapa de procesamiento.

## Descarga y reproducción

Django valida el token, el estado del video y la vigencia del evento. Luego entrega a Caddy una referencia interna que el cliente no puede fabricar como ruta física. Caddy sirve el archivo y conserva `Range`, `Content-Length`, `Content-Type` y `Content-Disposition` según reproducción o descarga.

Con `CADDY_ACCEL_REDIRECT_ENABLED=1`, Django responde internamente con
`X-Accel-Redirect` después de autorizar la solicitud. Caddy intercepta esa cabecera,
reescribe la URI dentro de `/srv/media` y sirve el volumen `media_data` montado como
solo lectura. La ruta pública siempre conserva el token; el cliente no recibe la clave
de almacenamiento. El contenedor backend no publica su puerto al host.

El modo local sin Caddy mantiene una respuesta streaming por bloques como respaldo
funcional, nunca una lectura completa en memoria. La configuración de Caddy está
implementada y cubierta en el límite Django; todavía debe validarse extremo a extremo
al disponer de Docker Engine.

## Retención

1. Celery Beat selecciona registros vencidos.
2. Los marca `PENDING_DELETE` de forma idempotente.
3. Una tarea llama `StorageService.delete` para video y miniatura.
4. Verifica inexistencia o acepta que el objeto ya no exista.
5. Marca `DELETED`, registra fecha y ajusta consumo.
6. Los errores temporales conservan `PENDING_DELETE` y se reintentan.

Celery Beat ejecuta `expire_due_events` cada 15 minutos para desactivar el acceso
público y marcar videos y tokens como vencidos. `delete_expired_events` se ejecuta
cada hora, elimina video, miniatura, partes temporales, logos y portada, y solamente marca
el evento `DELETED` cuando todos sus videos llegaron a ese estado. Ambas tareas
procesan lotes acotados y se pueden ejecutar repetidamente sin duplicar efectos.

Las sesiones temporales tienen su propia expiración. Nunca se eliminan sesiones activas solo por un error transitorio.

## Capacidad

El límite considera bytes definitivos y bytes reservados por uploads activos. Antes de aceptar una sesión, el backend reserva su tamaño esperado de manera transaccional. Esto evita que varias sesiones válidas llenen el disco por encima del plan.

El servidor también necesita un umbral operativo global: al alcanzarlo deja de aceptar nuevas sesiones y conserva lectura, captura local Android y reintentos posteriores.

## Cloudflare R2 (`STORAGE_BACKEND=r2`)

Implementado en `apps/storage/r2.py` (cliente S3 de boto3) y `apps/storage/routing.py`:

- `temporary/…` (partes de subidas en curso) sigue en el disco local; todo lo demás va a R2.
- `put_stream` y `compose` verifican tamaño y SHA-256 igual que el proveedor local; si no
  coinciden, el objeto se borra antes de devolver el error.
- `open` devuelve un stream con `seek`: cada salto pide a R2 solo el rango necesario, así que
  `Range 206` sigue funcionando para el reproductor.
- Lectura, tamaño y borrado también miran el disco: los archivos guardados antes de activar
  R2 siguen sirviéndose hasta copiarlos con `manage.py copy_media_to_r2 --apply` (no borra nada).
- Con R2 se desactiva `X-Accel-Redirect` (Caddy no puede leer el bucket).
- `/api/v1/health/` agrega `object_storage` (acceso al bucket).

Entrega a los invitados (`MEDIA_DELIVERY`):

- `proxy` (predeterminado): Django valida el enlace y entrega los bytes leyendo de R2. Las
  URLs del bucket nunca salen del servidor.
- `signed`: Django valida el enlace con las mismas reglas y redirige (302) a una URL temporal
  de R2 con `Cache-Control: private, no-store` y vigencia `R2_SIGNED_URL_SECONDS`.

El bucket debe ser privado. Guía de despliegue: `docs/deploy-debian-cloudflare.md`.
