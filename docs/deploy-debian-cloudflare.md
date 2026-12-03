# Despliegue en Debian con Cloudflare (Tunnel + R2)

Guía para publicar bingla360 en un servidor propio con Debian, usando Cloudflare para el
dominio y el HTTPS (Tunnel) y para guardar los videos (R2).

```text
Teléfono del operador ─┐
Invitado (QR)  ────────┼──► Cloudflare (dominio, HTTPS) ──túnel──► Servidor Debian
Tú (panel admin) ──────┘        │                                   ├─ cloudflared
                                │                                   ├─ Caddy (:80, solo interno)
                                │                                   ├─ Django + Celery (ffmpeg)
                                │                                   ├─ PostgreSQL, Redis
                                └──── R2 (videos, miniaturas, logos) ◄┘
```

- **No se abren puertos**: el túnel sale del servidor hacia Cloudflare. El firewall solo deja SSH.
- **R2 guarda los archivos definitivos**. El disco del servidor solo guarda la base de datos y
  las partes de las subidas en curso (duran minutos).
- **El panel de administración** (Django Admin) queda en `https://videos.tudominio.com/<ruta-privada>/`
  y se protege además con Cloudflare Access.
- ¿Lo va a hacer Claude Code en el servidor? Dale `docs/claude-servidor-debian.md`.

## 0. Antes de empezar

| Necesitas | Recomendado |
|---|---|
| Servidor Debian 12 o 13 (VPS o equipo propio) | 2 vCPU, 4 GB de RAM, 40 GB de disco |
| Un dominio administrado en Cloudflare | p. ej. `tudominio.com` → la app usará `videos.tudominio.com` |
| Cuenta de Cloudflare con R2 activado | R2 pide tarjeta aunque el uso entre en la capa gratuita |

Los efectos se hacen en el teléfono; el servidor solo procesa con ffmpeg si un teléfono no
pudo. Si esperas muchos eventos a la vez, usa 8 GB de RAM y sube `CELERY_CONCURRENCY`.

## 1. Preparar Debian

```bash
sudo apt update && sudo apt full-upgrade -y
sudo apt install -y git ufw unattended-upgrades
sudo dpkg-reconfigure -plow unattended-upgrades      # parches de seguridad automáticos

sudo ufw allow OpenSSH
sudo ufw enable                                       # con el túnel no hace falta abrir 80/443
```

Usa llaves SSH y desactiva el acceso con contraseña (`PasswordAuthentication no` en
`/etc/ssh/sshd_config`) antes de dejar el servidor en internet.

## 2. Instalar Docker (repositorio oficial)

```bash
sudo apt install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] \
  https://download.docker.com/linux/debian $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt update
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo usermod -aG docker "$USER"     # cierra sesión y vuelve a entrar
```

## 3. Descargar el proyecto

```bash
sudo mkdir -p /opt/cabina360 && sudo chown "$USER": /opt/cabina360
git clone https://github.com/Mike50505/proyecto-cabina-360.git /opt/cabina360
cd /opt/cabina360
```

## 4. Crear el bucket de R2

1. Cloudflare → **R2 Object Storage** → **Create bucket** → nombre `bingla360-videos`.
   **No** actives el acceso público ni el dominio `r2.dev`: los videos de los eventos (muchos con
   menores) solo deben poder verse a través del enlace del evento.
2. R2 → **Manage API tokens** → **Create API token**:
   - Permiso: **Object Read & Write**.
   - Alcance: **solo** el bucket `bingla360-videos`.
   - Copia el **Access Key ID** y el **Secret Access Key** (el secreto solo se muestra una vez).
3. Copia tu **Account ID** (aparece en la página de R2).

## 5. Crear el túnel

1. Cloudflare → **Zero Trust** → **Networks** → **Tunnels** → **Create a tunnel** → **Cloudflared**.
2. Nombre: `bingla360`. En "Install connector" elige **Docker** y copia solo el **token**
   (el texto largo después de `--token`). No ejecutes ese comando: el proyecto ya trae cloudflared.
3. **Public Hostname**:
   - Subdomain `videos`, Domain `tudominio.com`.
   - Service: **HTTP** → `caddy:80`.

## 6. Configurar `.env`

```bash
cp .env.cloudflare.example .env
chmod 600 .env
python3 -c "import secrets; print(secrets.token_urlsafe(64))"   # una vez por cada clave
nano .env
```

Completa: `DJANGO_SECRET_KEY`, `JWT_SIGNING_KEY`, `POSTGRES_PASSWORD`, `METRICS_TOKEN` (claves
distintas), el dominio en `DJANGO_ALLOWED_HOSTS`, `DJANGO_CSRF_TRUSTED_ORIGINS`, `PUBLIC_BASE_URL`
y `EVENT_BASE_URL`, los datos de R2, `CLOUDFLARE_TUNNEL_TOKEN` y una ruta privada en
`DJANGO_ADMIN_URL` (p. ej. `gestion-7f3k2/`). La línea `COMPOSE_FILE` hace que todos los
comandos `docker compose` usen el túnel.

## 7. Arrancar

```bash
docker compose up -d --build
docker compose ps                     # todo "Up"; backend "healthy"
docker compose exec backend python manage.py createsuperuser --email tu@correo.com
curl -fsS https://videos.tudominio.com/api/v1/health/   # "object_storage": true
```

Si `health` dice `object_storage: false`, revisa las claves y el nombre del bucket.

## 8. Proteger el panel de administración

El panel ya pide usuario y contraseña y bloquea tras varios intentos. Para que ni siquiera se vea
desde internet:

1. Zero Trust → **Access** → **Applications** → **Add an application** → **Self-hosted**.
2. Dominio `videos.tudominio.com`, ruta `gestion-7f3k2/*` (la de `DJANGO_ADMIN_URL`).
3. Política **Allow** → **Emails** → tu correo. Método de acceso: **One-time PIN**.

Así Cloudflare te pide un código por correo antes de mostrar el login del panel.
**No** pongas Access sobre todo el dominio: la app y los invitados deben entrar sin él.

## 9. Ajustes de Cloudflare

- SSL/TLS → **Always Use HTTPS**: activado.
- **No** actives *Bot Fight Mode* ni *Under Attack Mode* para este dominio: la app Android no es
  un navegador y quedaría bloqueada.
- No hace falta crear reglas de caché: los videos responden `private, no-store` y Cloudflare
  solo guarda en caché los estilos e imágenes estáticas.

## 10. APK para tus clientes

La app de producción solo acepta `https://` y debe ir firmada. Crea la llave **una sola vez**
y guárdala con respaldo: si la pierdes no podrás actualizar la app instalada en los teléfonos.

```bash
keytool -genkeypair -keystore ~/bingla360-release.jks -alias bingla360 \
  -keyalg RSA -keysize 4096 -validity 10000
```

En `~/.gradle/gradle.properties` (fuera del proyecto):

```properties
cabina360KeystoreFile=/home/tu-usuario/bingla360-release.jks
cabina360KeystorePassword=…
cabina360KeyAlias=bingla360
cabina360KeyPassword=…
```

```bash
cd android
./gradlew -Pcabina360ApiBaseUrl=https://videos.tudominio.com/ :app:assembleFullRelease
# APK: android/app/build/outputs/apk/full/release/app-full-release.apk
# (La edición local no usa servidor: se compila aparte con :app:assembleLocalRelease.)
```

## 11. Traer los datos del Docker local (opcional)

En la computadora donde corre hoy:

```bash
infrastructure/scripts/backup.sh ~/respaldo-bingla360
```

Copia esa carpeta al servidor y restaura (reemplaza la base de datos del servidor):

```bash
CONFIRM_RESTORE=RESTORE_CABINA360 infrastructure/scripts/restore.sh ~/respaldo-bingla360/cabina360-AAAAMMDDTHHMMSSZ
docker compose exec backend python manage.py copy_media_to_r2            # solo muestra
docker compose exec backend python manage.py copy_media_to_r2 --apply    # copia a R2, no borra
```

Mientras no copies un archivo, el servidor lo sigue sirviendo desde su disco. Los QR viejos
(con la IP local) dejan de funcionar: los nuevos usan el dominio.

## 12. Respaldos

- `infrastructure/scripts/backup.sh` + el timer de `infrastructure/systemd/` respaldan la base de
  datos todos los días (ver `docs/operations.md`). Copia los respaldos fuera del servidor.
- Los videos en R2 no entran en ese respaldo. R2 es muy durable, pero si quieres una copia aparte
  usa `rclone sync` hacia otro proveedor. Recuerda que la retención borra los videos vencidos a
  propósito.

## 13. Actualizar a una versión nueva

```bash
cd /opt/cabina360
git pull
docker compose up -d --build          # aplica migraciones al arrancar
docker compose logs --since=10m backend celery_worker
```

## Entrega de videos: `MEDIA_DELIVERY`

- `proxy` (predeterminado): el servidor lee el video de R2 y se lo entrega al invitado. Las URLs
  de R2 nunca salen del servidor; es exactamente el mismo control de acceso de siempre. El video
  pasa dos veces por la conexión del servidor (R2 → servidor → invitado).
- `signed`: después de validar el enlace del evento (mismas reglas), el servidor redirige a una URL
  temporal de R2 que caduca en `R2_SIGNED_URL_SECONDS`. Los bytes van directo de R2 al invitado:
  menos carga para el servidor, y es la forma que Cloudflare indica para servir video. Quien
  tenga esa URL temporal puede ver ese video hasta que caduque.

## Problemas comunes

| Síntoma | Causa probable |
|---|---|
| La página redirige sin fin | Falta `CADDY_TRUSTED_PROXIES` (usa los dos archivos compose) o `TRUSTED_PROXY_COUNT` distinto de 2 |
| `400 Bad Request` | El dominio no está en `DJANGO_ALLOWED_HOSTS` |
| No se puede entrar al panel (CSRF) | Falta `https://videos.tudominio.com` en `DJANGO_CSRF_TRUSTED_ORIGINS` |
| `health` con `object_storage: false` | Claves R2, Account ID o nombre de bucket incorrectos |
| La app no conecta | El APK se compiló con otra URL, o Bot Fight Mode está activo |
