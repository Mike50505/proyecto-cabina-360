# bingla360 — documentación del proyecto final

## 1. Problema y usuario
Quien opera una cabina de video 360 en fiestas, bodas y eventos necesita grabar a los invitados
con efectos, y entregarles su video sin pedirles datos ni instalar nada. **bingla360** resuelve eso:
el **operador** usa la app Android para crear el evento y grabar; los **invitados** escanean un QR
y ven o descargan su video desde una página web. El **administrador** del negocio gestiona
clientes, planes y suscripciones desde un panel web (pago por transferencia).

## 2. Arquitectura
Android (Kotlin, Compose, MVVM, Room/SQLite) ⇄ API REST (Django + DRF, JWT) ⇄ PostgreSQL.
Los videos se guardan en Cloudflare R2; Redis + Celery procesan tareas; Cloudflare Tunnel
publica el servidor. Detalle en `docs/architecture.md`, `docs/storage.md` y `docs/deploy-debian-cloudflare.md`.

## 3. Modelo de datos (tablas relacionadas)
| Entidad | Relaciones principales |
|---|---|
| Usuario | pertenece a un Operador mediante una Membresía con rol |
| Operador | tiene Membresías, Dispositivos, Suscripciones, Eventos y Videos |
| Membresía | rol **OWNER** (propietario) o **EMPLOYEE** (empleado) |
| Plan / Suscripción | una suscripción vigente por operador; el plan define los límites |
| Tipo de evento | catálogo (boda, XV años, cumpleaños…) |
| Evento | de un operador; tiene tokens reservados y logos/portada |
| Video | de un evento; tiene sesión de subida con partes |
| Acceso público | registro de reproducciones y descargas por video |

### Estados y reglas (`backend/apps/*/services.py`)
- **Evento en el servidor:** `DRAFT → ACTIVE → FINISHED → EXPIRED`; al eliminarlo pasa por `PENDING_DELETE` y después `DELETED`. Los eventos creados sin conexión se guardan localmente con UUID y estado activo, y se publican al recuperar internet. La solicitud de sincronización es idempotente para que reintentar con el mismo UUID no duplique el evento.
- **Video:** `PENDING_UPLOAD → UPLOADING → VERIFYING → UPLOADED → PROCESSING → READY`. También puede quedar `FAILED`, `CORRUPT`, `EXPIRED`, `PENDING_DELETE` o `DELETED`, según el fallo o la retención. Las partes se verifican por tamaño y SHA-256 antes de publicar el archivo.
- **Sesión de subida:** `CREATED → RECEIVING → VERIFYING → COMPLETED`, con estados recuperables `FAILED`, `ABORTED` y `EXPIRED`. Android guarda el progreso y reintenta la publicación al restablecerse la conexión.
- **Suscripción y prueba:** `TRIAL` y `ACTIVE` con acceso vigente permiten operar según los límites del plan. El modo de prueba permite hasta tres videos con marca de agua. El permiso offline firmado dura como máximo siete días o hasta el vencimiento del plan, si ocurre antes.
- **Límites del plan:** eventos mensuales, almacenamiento total, retención y cupos de prueba se validan en el servidor.
- **Roles:** propietario y empleado tienen permisos distintos. Las operaciones exclusivas del propietario responden **403** al empleado.
- **Estrategia de conflicto offline:** cada evento local conserva su UUID y su solicitud hasta que el servidor confirma su publicación. El servidor aplica la solicitud una sola vez. Si rechaza la publicación por permisos, vigencia o cupo, el evento y los videos permanecen en el dispositivo para revisión, y el QR no se habilita hasta publicar el evento.
- **En la app:** las acciones que no corresponden al estado actual se deshabilitan. El QR solo está disponible después de publicar el evento.

## 4. Contrato de la API
Rutas, verbos y respuestas en `docs/api.md` (base `https://videos.mesaramos.com/api/v1/`).
Resumen: `/auth/login|refresh|logout|me`, `/events/` (CRUD + `start`/`finish` y sincronización idempotente de eventos offline), `/videos/`,
`/uploads/` (subida reanudable por partes), `/subscription/` y su permiso offline, `/event-types/`.
Las páginas públicas son `/e/{token}/` y `/v/{token}/`.

## 5. Autenticación y la "puerta cerrada"
Login con JWT (access + refresh); la identidad sale **del token**, nunca de la petición.
Pruebas automáticas: sin token los endpoints privados responden **401**
(`apps/core/tests/test_security.py`), y un operador que pide datos de otro recibe **404**
(`test_events_api`, `test_video_api`, `test_upload_api`).

## 6. Secretos
Viven solo en el archivo `.env` del servidor (fuera de git) y en `~/.gradle/gradle.properties`
para la firma del APK. El repositorio contiene únicamente plantillas (`.env.cloudflare.example`).
Motivo: un repositorio público con claves permitiría suplantar al servidor y leer los videos.

## 7. Cómo levantar todo desde el repositorio
Migraciones: `python manage.py migrate`. Datos de referencia: `backend/sql/seed.sql`
(idempotente; tipos de evento y un plan de ejemplo). Guía completa: `docs/deploy-debian-cloudflare.md`.

## 8. Pruebas
Las cantidades dependen de la revisión del código. En la revisión del 3 de diciembre de 2026, la suite del backend ejecutó 162 pruebas y las suites unitarias de Android ejecutaron 104 para Full y 104 para Local. La compilación reciente de Full generó una APK firmada. La prueba física de desconexión, cámara y sincronización debe repetirse con el servidor actualizado.

## 9. Qué no alcanzamos y qué haríamos con dos semanas más
- Registrar el dispositivo del operador en el servidor para que el límite de dispositivos del plan se aplique (hoy no se aplica).
- Verificación de correo al registrarse y recuperación de contraseña con correo real.
- Pruebas instrumentadas y de interfaz Android en varios modelos, incluidas las combinaciones reales de cámara, lentes y FPS.
- Mostrar y aplicar "funciones" y "logo propio" del plan (hoy son informativos).
- Política de gracia al vencer la suscripción para las subidas en curso.
- Pruebas automáticas de interfaz en Android.

## 10. Declaración de uso de IA
Durante el desarrollo y mantenimiento del proyecto se usaron asistentes de programación con IA, incluidos Claude Code y OpenAI Codex, para proponer y modificar código Android y Django, pruebas automatizadas y documentación, siempre a partir de instrucciones del equipo. El equipo debe atribuir cada contribución individual con precisión antes de entregar, porque el historial disponible no identifica qué integrante revisó o escribió cada parte.

Los cambios se validaron mediante pruebas automatizadas del backend y Android, compilaciones de la edición Full y revisión de migraciones y artefactos. Estas comprobaciones no sustituyen la demostración en el teléfono. Antes de la defensa, cada integrante debe poder explicar el código que presenta, las reglas de planes y permisos, la sincronización offline y los conflictos, y hacer una modificación pequeña en vivo. Las decisiones de producto corresponden al equipo. La atribución individual y la explicación oral se completan durante la preparación de la defensa.
