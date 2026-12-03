# bingla360 (antes Cabina 360)

SaaS para operadores de cabinas de video 360, diseñado para grabar sin conexión y sincronizar de forma recuperable.

## Estado

Las fases 1 a 8 están implementadas; el recorrido funcional se validó con un teléfono Android físico y la fase 9 está en desarrollo. El backend cubre identidad, suscripciones, eventos, cargas reanudables, procesamiento, entrega pública protegida y retención idempotente. La app Android incluye sesión segura, navegación, captura durable, procesamiento básico, sincronización reanudable y códigos QR.

## Requisitos

- Docker Engine con Docker Compose v2.
- Para desarrollo sin Docker: Python 3.13 y PostgreSQL 17.

## Inicio con Docker

```bash
cp .env.example .env
```

Cambie al menos `DJANGO_SECRET_KEY`, `JWT_SIGNING_KEY` y `POSTGRES_PASSWORD` (el código no trae
claves por defecto; producción no arranca sin ellas). Genere cada una con
`python -c "import secrets; print(secrets.token_urlsafe(64))"`. Para desarrollo local puede usar:

```env
DJANGO_SETTINGS_MODULE=config.settings.development
DJANGO_DEBUG=true
DJANGO_SECURE_SSL_REDIRECT=false
CADDY_SITE_ADDRESS=:80
PUBLIC_BASE_URL=http://localhost
EVENT_BASE_URL=http://localhost/e
```

Después ejecute:

```bash
docker compose up --build
curl http://localhost/api/v1/health/
```

La respuesta esperada es:

```json
{"status":"ok","checks":{"database":true,"storage":true,"storage_capacity":true},"storage":{"healthy":true}}
```

Crear un administrador:

```bash
docker compose exec backend python manage.py createsuperuser
```

En `/admin/` (configurable con `DJANGO_ADMIN_URL`) cree, en este orden:

1. Un usuario operador.
2. Un operador y una membresía con rol `OWNER`.
3. Un plan.
4. Una suscripción vigente asociada al operador.

El operador puede iniciar sesión mediante `POST /api/v1/auth/login/` usando `email` y `password`. La API ofrece también refresh, logout, perfil, suscripción y registro de dispositivos bajo `/api/v1/`.

Para probar la app en desarrollo, cree una cuenta demo después de iniciar los contenedores:

```bash
docker compose exec backend python manage.py seed_demo
```

Use `demo@cabina360.local` y la contraseña que imprime el comando (puede fijarla con
`--password` o con la variable `DEMO_PASSWORD`; ya no hay contraseña escrita en el código). El comando se puede ejecutar varias veces y renueva la suscripción de prueba por 30 días.

La migración de eventos crea los tipos iniciales: boda, XV años, cumpleaños, graduación, evento empresarial, fiesta y otro. Pueden editarse o desactivarse desde Django Admin. La API privada de eventos está en `/api/v1/events/`; las páginas públicas usan `/e/{token}/` y `/v/{token}/`.

Las subidas reanudables usan `/api/v1/uploads/`. Los chunks temporales se guardan bajo `LOCAL_STORAGE_ROOT` y los videos finales en el disco o en Cloudflare R2 (`STORAGE_BACKEND=r2`); la ruta nunca se expone al cliente. Consulte `docs/api.md` y `docs/storage.md` para el protocolo y estructura física.

## Pruebas

```bash
docker compose build backend
docker run --rm --network none --user app --entrypoint python \
  --tmpfs /app/.test-media:uid=10001,gid=10001 \
  -e DJANGO_SETTINGS_MODULE=config.settings.test \
  cabina360-backend manage.py test
```

Corren aisladas, sin `.env` y sin red: nunca tocan la base de datos real ni el bucket de R2.
(`docker compose run … manage.py test` hereda el `.env` y el entorno del servicio, y falla.)

La app Android requiere JDK 17 y Android SDK 37. Para el botón "Continuar con Google" defina
`cabina360GoogleWebClientId=<client-id>.apps.googleusercontent.com` en `~/.gradle/gradle.properties`
(o la variable `CABINA360_GOOGLE_WEB_CLIENT_ID`); si falta, el botón se oculta. Los builds
release exigen `-Pcabina360ApiBaseUrl=https://…`. Desde `android/`:

```bash
./gradlew testDebugUnitTest assembleDebug
```

Hay dos ediciones del mismo código, instalables a la vez:

- `full` (la normal, con servidor, cuentas y QR): `android/app/build/outputs/apk/full/debug/app-full-debug.apk`. En el emulador usa `http://10.0.2.2/` para acceder al backend de la máquina anfitriona; la URL se define como `API_BASE_URL` en `android/app/build.gradle.kts`. El release de clientes se compila con `./gradlew -Pcabina360ApiBaseUrl=https://… :app:assembleFullRelease`.
- `local` (sin red ni inicio de sesión; los videos se quedan en el teléfono): `android/app/build/outputs/apk/local/debug/app-local-debug.apk`. Su manifiesto no pide `INTERNET`, así que ningún video puede salir del teléfono. Se compila con `./gradlew :app:assembleLocalDebug`.

## Comandos útiles

```bash
docker compose logs -f backend celery_worker
docker compose exec backend python manage.py check --deploy
docker compose down
```

Los volúmenes de PostgreSQL, Redis y medios persisten al reconstruir contenedores. `docker compose down -v` elimina esos datos y no debe usarse en un servidor con contenido real.

## Documentación

Consulte `docs/architecture.md`, `docs/mvp-scope.md` y `docs/roadmap.md` para arquitectura, alcance y orden de implementación. Los procedimientos de respaldo, restauración y operación están en `docs/operations.md`.

**Publicar en un servidor:** `docs/deploy-debian-cloudflare.md` (Debian + Cloudflare Tunnel, videos en Cloudflare R2, panel de administración protegido con Cloudflare Access).
