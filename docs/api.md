# Contrato REST preliminar

## Convenciones

- Base: `/api/v1/`.
- Identificadores: UUID, nunca IDs incrementales públicos.
- Fechas: ISO 8601 UTC.
- Autenticación privada: `Authorization: Bearer <access-token>`.
- Listados paginados.
- Las mutaciones reintentables aceptan `Idempotency-Key`.

Error uniforme:

```json
{
  "error": {
    "code": "SUBSCRIPTION_EXPIRED",
    "message": "La suscripción ha expirado.",
    "details": {}
  }
}
```

Los códigos son estables para que Android los traduzca; el texto del servidor no controla la lógica de la app.

## Autenticación

```text
POST /auth/login/
POST /auth/refresh/
POST /auth/logout/
GET  /auth/me/
```

El refresh token rota en cada uso. Logout revoca el token presentado. Android guarda secretos con almacenamiento cifrado respaldado por Android Keystore.

## Suscripción

```text
GET /subscription/
```

La tienda y el catálogo del editor son privados y requieren sesión.

| Método | Ruta | Resultado |
|---|---|---|
| GET | `/store/` | WhatsApp de ventas y lista de planes activos publicados, con precio, días por pago y capacidades. |
| GET | `/design-catalog/` | Lista de marcos, stickers y fuentes visibles, con identificador, nombre y categoría. |
| GET | `/design-catalog/{uuid}/` | Archivo con su tipo MIME, tamaño y SHA-256 en `X-Asset-SHA256`. Los diseños guardados pueden recuperar archivos archivados. |

Devuelve estado, plan, vigencia, capacidades y uso. El registro de un nuevo operador crea el
plan gratuito de tres videos con marca de agua. Este plan tiene cupo total y devuelve
`expires_at: null`.

```text
POST /subscription/offline-access/
```

Recibe `installation_id` (UUID) y requiere sesión. Devuelve `grant`, `public_key` y
`subscription`. El permiso firmado se vincula al usuario, operador e instalación. La
autorización de grabación termina en la fecha más temprana entre siete días desde su verificación
y el vencimiento del plan. La primera instalación de prueba reserva los cupos disponibles.

## Dispositivos

```text
GET  /devices/
POST /devices/
```

El registro recibe `installation_id`, nombre, plataforma y versión de la aplicación. Repetirlo con el mismo identificador actualiza el dispositivo del operador; jamás permite reasignar un identificador perteneciente a otro operador. La cantidad activa se limita mediante el plan vigente.

## Eventos

```text
GET    /events/
POST   /events/
GET    /events/{event_uuid}/
PATCH  /events/{event_uuid}/
DELETE /events/{event_uuid}/
POST   /events/{event_uuid}/start/
POST   /events/{event_uuid}/finish/
POST   /events/{event_uuid}/video-tokens/reserve/
PUT    /events/{event_uuid}/branding/{asset_sha256}/
GET    /events/{event_uuid}/branding/{asset_sha256}/
```

Crear evento devuelve su token público, revisión, retención calculada y un lote inicial de tokens de video. `finish` es idempotente.

Los tipos configurables se obtienen mediante:

```text
GET /event-types/
```

Crear o iniciar eventos exige una suscripción activa. Finalizar un evento ya iniciado sigue permitido si la suscripción vence, para establecer su retención y proteger el material existente.

La configuración de procesamiento admite duración de 5 a 15 segundos, temporizador
de 0 a 5 segundos, lente, resolución, bitrate, `effect_mode`, `speed_factor`, un
overlay de texto normalizado y un logo opcional mediante `overlay_asset_id`. El identificador
del logo es un SHA-256 hexadecimal de 64 caracteres; posición, escala y opacidad usan
`overlay_image_x`, `overlay_image_y`, `overlay_image_scale` y
`overlay_image_opacity`. Android conserva una copia privada y sincroniza el recurso
por una ruta autenticada; el backend verifica tipo, límite de 5 MB y checksum antes
de publicarlo para otros dispositivos del mismo operador.

El editor también persiste `overlay_font`, `overlay_color`, `sticker` con posición y
escala normalizadas, y `frame_style`. Los estilos admitidos son validados por la API.

El editor visual actual guarda una composición en `settings.design`:

- `aspect_ratio`: `9:16`, `16:9` o `1:1`.
- `frame_asset`: marco local fijo que ocupa todo el encuadre.
- `elements`: hasta 24 capas `TEXT` o `STICKER`, cada una con `id`, coordenadas
  normalizadas `x`/`y` en el intervalo `0..1`, `scale`, `rotation` y `z_index`.
- Los textos añaden `content`, `font`, `font_size`, `color` y `alignment`; los
  stickers usan un identificador `asset` incluido en la aplicación.

Android utiliza la misma estructura para el canvas táctil, la previsualización sobre
CameraX y el render final. La API valida límites, identificadores, assets y capas;
la composición no contiene rutas arbitrarias ni recursos descargados de Internet.
Los identificadores corresponden a recursos empaquetados desde las carpetas raíz
`Marcos/`, `stikers/` y `fuentes/`. El script
`infrastructure/scripts/import_design_assets.sh` conserva alfa, genera WebP locales
para imágenes y extrae una variante TTF/OTF de cada paquete de fuente.

`effect_mode` admite `NORMAL`, `SLOW_MOTION`, `REVERSE`, `BOOMERANG` y
`NORMAL_SLOW_REVERSE`. En este último patrón, la primera mitad conserva la velocidad,
la segunda mitad se reproduce a 0.5x y el resultado completo vuelve en reversa.
Los modos con reversa se limitan a capturas de 15 segundos y generan salida sin audio. Al crear
la sesión de subida Android envía una copia inmutable en
`processing_config.effect_mode`; el worker aplica el efecto temporal antes de marcar
el video como `READY`.

## Videos

```text
GET    /events/{event_uuid}/videos/
POST   /events/{event_uuid}/videos/
GET    /videos/{video_uuid}/
DELETE /videos/{video_uuid}/
```

Registrar un video asocia un UUID local y uno de los tokens reservados. La restricción única `(operator, uuid)` y la idempotency key impiden duplicados.

## Uploads

```text
POST /uploads/
GET  /uploads/{upload_uuid}/
PUT  /uploads/{upload_uuid}/parts/{part_number}/
POST /uploads/{upload_uuid}/complete/
POST /uploads/{upload_uuid}/abort/
```

Ejemplo de creación:

```json
{
  "video_uuid": "uuid",
  "event_uuid": "uuid",
  "size_bytes": 73400320,
  "sha256": "hexadecimal",
  "mime_type": "video/mp4"
}
```

Respuesta:

```json
{
  "upload_uuid": "uuid",
  "video_uuid": "uuid",
  "status": "RECEIVING",
  "part_size": 8388608,
  "received_parts": []
}
```

Cada parte incluye longitud y rango esperados. `complete` no responde éxito hasta comprobar todas las partes, tamaño y checksum. Una validación multimedia más costosa y la miniatura pueden continuar como tareas posteriores; el video público permanece en preparación hasta llegar a `READY`.

`POST /uploads/` exige `Idempotency-Key`. Las partes están numeradas desde cero, utilizan `Content-Type: application/octet-stream` y pueden incluir `X-Part-SHA256`. El tamaño de parte devuelto por la sesión es obligatorio salvo para la última parte.

Las grabaciones autorizadas sin conexión adjuntan `capture_grant` y `captured_at`. En prueba
también requieren `trial_slot`. Un cupo queda asociado al UUID del video y los reintentos
reutilizan esa asociación. El servidor incrusta la marca de agua en la copia pública de prueba.
Con un permiso válido, el servidor puede asignar un token público al crear la subida si el
teléfono no tenía uno reservado. Las tomas autorizadas antes del vencimiento pueden iniciar
su entrega durante los siete días siguientes, sujeto a la vigencia del evento y sus cuotas.

`POST /events/sync/` publica un evento creado sin conexión. Recibe el UUID generado en el
teléfono como `client_id`, el permiso firmado `capture_grant`, la hora de creación UTC
`recorded_at` y los campos normales del evento. En esta ruta, `event_type` es el código de la
categoría. Devuelve el evento activo con sus enlaces en `201`, o el mismo evento en `200` si
ya se publicó. Los reintentos conservan el mismo UUID. Si se rechaza la publicación, la app
conserva el evento y sus videos en el dispositivo para revisarlos.

La consulta de una sesión devuelve `received_parts`; Android debe usar esa lista después de reiniciar o perder conexión y enviar únicamente las partes faltantes.

## Portal público

```text
GET /e/{event_token}/
GET /v/{video_token}/
GET /v/{video_token}/stream/
GET /v/{video_token}/download/
```

`stream` acepta un único rango `bytes` y responde `206` con `Content-Range`; los
rangos imposibles reciben `416`. Mientras el token esté reservado pero el video no
haya llegado a `READY`, la página individual conserva el estado de preparación.
Las rutas nunca exponen `storage_key` ni la ubicación física del archivo.

Un token reservado sin archivo muestra un estado de preparación. Un evento vencido, desactivado o eliminado no entrega metadata privada ni rutas de almacenamiento.

## Respuestas relevantes

- `400`: formato inválido.
- `401`: autenticación ausente o expirada.
- `403`: suscripción o capacidad no autorizada.
- `404`: objeto inexistente o perteneciente a otro operador.
- `409`: conflicto de estado o idempotencia incompatible.
- `413`: archivo o parte demasiado grande.
- `422`: checksum, tamaño o medio inválido.
- `429`: límite de frecuencia.
- `507`: capacidad del operador o servidor agotada.

## Límites de frecuencia

Los contadores se comparten en Redis y separan autenticación, mutaciones de eventos,
creación de sesiones de subida, páginas públicas y entrega de medios. Una solicitud
rechazada responde `429` e incluye `Retry-After`. Las tasas se configuran mediante
`RATE_LIMIT_LOGIN`, `RATE_LIMIT_EVENT_MUTATION`, `RATE_LIMIT_UPLOAD_CREATE`,
`RATE_LIMIT_PUBLIC_PAGE` y `RATE_LIMIT_PUBLIC_MEDIA`.

En producción `TRUSTED_PROXY_COUNT=1` representa a Caddy, que es el único proxy entre
el cliente y Django. El backend no debe publicarse directamente cuando se confía en
la cabecera de dirección reenviada.

## Pruebas contractuales obligatorias

- Un operador no accede a recursos de otro por UUID conocido.
- Repetir creación, parte o finalización no duplica datos.
- Una parte distinta con el mismo número produce conflicto.
- No se completa una sesión con partes faltantes o checksum incorrecto.
- Un token vencido no reproduce ni descarga.
- Las respuestas Range válidas producen `206`; rangos inválidos producen `416`.
- El backend ignora cualquier intento del cliente de escoger otro operador.
