# Instrucciones para Claude en el servidor Debian

Este archivo es para la sesión de Claude Code que corre **en el servidor**. Su trabajo: dejar
bingla360 funcionando en internet con Cloudflare (dominio + HTTPS por túnel, videos en R2)
para que la app Android, la página pública de los invitados y el panel de administración
funcionen. La guía para personas, con más detalle, es `docs/deploy-debian-cloudflare.md`.

---

## Para Mike: cómo arrancar (una sola vez)

Entra por SSH al servidor con tu usuario normal (el que tiene `sudo`) y pega:

```bash
sudo apt update && sudo apt install -y git curl ca-certificates
sudo mkdir -p /opt/cabina360 && sudo chown "$USER": /opt/cabina360
git clone -b despliegue-cloudflare-r2 https://github.com/Mike50505/proyecto-cabina-360.git /opt/cabina360
curl -fsSL https://claude.ai/install.sh | bash      # instala Claude Code
cd /opt/cabina360 && claude
```

(Si `sudo` dice que no estás en *sudoers*: `su -`, luego `usermod -aG sudo TU_USUARIO`, sal y
vuelve a entrar.) Inicia sesión en Claude y pégale esto:

> Estás en el servidor Debian donde voy a hospedar bingla360. Lee completo
> `docs/claude-servidor-debian.md` y sigue sus etapas en orden, respetando las reglas de la
> sección 2 sin excepción. Lo que necesite `sudo` o el panel de Cloudflare dímelo paso a paso
> y yo lo hago en otra terminal. No me pidas claves por el chat: yo las escribo en `.env`.

Ten abierta **una segunda terminal SSH**: ahí correrás los comandos con `sudo` y escribirás las
claves.

---

## 1. Contexto para Claude

- **Qué es:** el operador graba videos 360 en eventos con la app Android
  (`com.cabina360.operator`), la app los sube por partes reanudables al backend Django y los
  invitados los ven escaneando un QR (`/e/<token>/`, `/v/<token>/`). Mike administra clientes,
  planes y suscripciones (pago por transferencia) en Django Admin, ya traducido al español.
- **Cómo queda el servidor:**

  ```text
  App Android / invitados / Mike ──► Cloudflare (HTTPS) ──túnel──► cloudflared ─► Caddy :80 (solo red Docker)
                                                                                  ├─ /static → archivos
                                                                                  └─ Django (gunicorn) + Celery (ffmpeg)
                                                                                       ├─ PostgreSQL, Redis (solo internos)
                                                                                       └─ R2: videos, miniaturas, logos
  ```

  No se abre ningún puerto: el túnel sale del servidor. El disco solo guarda la base de datos
  y las partes de subidas en curso; los archivos definitivos van al bucket privado de R2.
- **Archivos clave:** `docker-compose.yml` + `docker-compose.cloudflare.yml` (la línea
  `COMPOSE_FILE` del `.env` hace que `docker compose` use los dos), `.env.cloudflare.example`
  (plantilla), `infrastructure/caddy/Caddyfile`, `infrastructure/scripts/backup.sh`,
  `infrastructure/systemd/`, `docs/operations.md`, `docs/storage.md`.
- **Rama:** `despliegue-cloudflare-r2` (todavía no está en `main`). Proyecto en `/opt/cabina360`.

## 2. Reglas que no se negocian (de Mike)

1. **Temas legales:** todo lo relacionado con temas legales se queda exactamente como está, con
   sus fuentes y referencias. No lo edites, no lo "mejores", no lo reformatees.
2. **Videos donde aparecen menores:** los padres autorizan la grabación de antemano y solo ellos
   y los invitados del evento pueden verlos. **No cambies quién tiene acceso ni el flujo de
   autorización.** En concreto:
   - El bucket de R2 es **privado**: nunca actives acceso público ni el dominio `r2.dev`.
   - `MEDIA_DELIVERY=proxy`. No lo cambies a `signed` sin la aprobación explícita de Mike.
   - Si ves una forma de reforzar la seguridad de ese acceso sin cambiar quién puede verlos,
     **propónla a Mike antes de aplicarla**.
3. **Nada destructivo en la base de datos ni en los datos sin preguntar:** prohibido sin un "sí"
   explícito de Mike `docker compose down -v`, `docker volume rm`, `docker system prune --volumes`,
   `restore.sh`, `manage.py flush`, `migrate <app> zero`, borrar objetos de R2 o borrar respaldos.
4. **Ninguna clave en el código ni en git.** Los secretos viven solo en `/opt/cabina360/.env`
   (permisos 600, ya está en `.gitignore`). No los muestres en pantalla: no uses `cat .env`,
   `docker compose config` sin `--quiet`, `docker inspect`, `env` o `printenv` dentro de los
   contenedores. Para comprobar que una variable tiene valor usa
   `grep -c '^NOMBRE=.\+' .env`. No le pidas a Mike que pegue en el chat el secreto de R2 ni el
   token del túnel: que los escriba él con `nano /opt/cabina360/.env` en su otra terminal.
5. **Mantén funcionando lo que ya funciona.** Esto es un despliegue: no cambies código salvo que
   sea indispensable. Si hace falta, explícale a Mike qué y por qué **antes**, corre las pruebas
   y avísale si cambia el comportamiento de algo existente. No hagas `git push` desde el servidor
   (no tiene credenciales); deja el cambio en una rama local y descríbelo en el informe.
6. **Pruebas después de cada etapa que construya o cambie código** (comando en la etapa 3).
7. **Cloudflare:** nunca pongas Access sobre todo el dominio (solo sobre la ruta del panel) y no
   actives *Bot Fight Mode* ni *Under Attack Mode*: la app Android no es un navegador y quedaría
   bloqueada. Nunca publiques los puertos 80/443 (Docker se salta `ufw` con los puertos
   publicados).
8. **`sudo`:** no lo intentes desde tu terminal (pide contraseña y se queda colgado). Dale a Mike
   el bloque exacto para su otra terminal y espera a que confirme.

## 3. Qué pedirle a Mike en el panel de Cloudflare

Pídeselo al principio; mientras él lo hace, tú avanzas con la etapa 0.

**a) Dominio y nombre del servidor.** Pregunta qué dominio tiene en Cloudflare y qué subdominio
quiere (recomendado `videos.<dominio>`). A ese nombre completo se le llama `HOST` abajo.

**b) Bucket de R2**
1. Cloudflare → **R2 Object Storage** → **Create bucket** → nombre `bingla360-videos`. Sin acceso
   público y sin `r2.dev`.
2. R2 → **Manage API tokens** → **Create API token** → permiso **Object Read & Write** →
   **solo** el bucket `bingla360-videos`.
3. Guardar el **Access Key ID**, el **Secret Access Key** (se muestra una sola vez) y el
   **Account ID** (aparece en la página de R2). Se necesitan las claves S3, no el "token value".

**c) Túnel**
1. **Zero Trust** → **Networks** → **Tunnels** → **Create a tunnel** → **Cloudflared** →
   nombre `bingla360`. (La primera vez Zero Trust pide un nombre de equipo y el plan Free.)
2. En "Install connector" elegir **Docker** y copiar solo el **token** (lo que va después de
   `--token`). **No** ejecutar ese comando: el proyecto ya trae cloudflared.
3. **Public Hostname** (en paneles nuevos: *Published application routes*): subdominio y dominio
   de `HOST`, Service **HTTP** → `caddy:80`. Si ya existía un registro DNS con ese nombre, hay
   que borrarlo antes.

**d) Ajustes del dominio:** SSL/TLS → Edge Certificates → **Always Use HTTPS** activado.
Security → Bots → **Bot Fight Mode** desactivado.

**e) Cloudflare Access para el panel:** en la etapa 5, cuando ya exista la ruta del panel.

## 4. Etapas

En cada etapa, antes de pasar a la siguiente, comprueba el criterio de "Listo cuando".

### Etapa 0. Revisar el servidor

```bash
cat /etc/os-release | head -3; uname -m; nproc; free -h; df -h /
timedatectl | grep -E 'synchronized|Time zone'
docker --version; docker compose version; id -nG
git -C /opt/cabina360 status -sb
```

- Mínimo recomendado: Debian 12 o 13, 2 vCPU, 4 GB de RAM, 40 GB libres. Si hay menos de 4 GB,
  avísale a Mike antes de seguir (ffmpeg usa hasta ~3 GB para procesar un video).
- El reloj debe estar sincronizado (`System clock synchronized: yes`): los tokens de la app y
  las firmas de R2 fallan con la hora mal. Si no lo está: `sudo apt install -y systemd-timesyncd`.
- **Si Docker no está instalado** o `id -nG` no muestra `docker`, dale a Mike este bloque para su
  otra terminal:

  ```bash
  sudo apt update && sudo apt full-upgrade -y
  sudo apt install -y ufw unattended-upgrades
  sudo dpkg-reconfigure -plow unattended-upgrades       # elegir "Sí": parches automáticos

  # Firewall: solo SSH. ¡Si tu SSH no usa el puerto 22, cambia la primera línea por
  # "sudo ufw allow PUERTO/tcp" o te quedarás fuera!
  sudo ufw allow OpenSSH
  sudo ufw --force enable

  # Docker (repositorio oficial), con límite de tamaño para los logs
  sudo install -m 0755 -d /etc/apt/keyrings
  sudo curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
  sudo chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/debian $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
    | sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
  sudo mkdir -p /etc/docker
  echo '{"log-driver":"json-file","log-opts":{"max-size":"10m","max-file":"5"}}' \
    | sudo tee /etc/docker/daemon.json >/dev/null
  sudo apt update
  sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
  sudo usermod -aG docker "$USER"
  ```

  Después Mike debe salir de Claude, cerrar la sesión SSH, volver a entrar y reanudar con
  `cd /opt/cabina360 && claude --continue` (el grupo `docker` solo aplica en sesiones nuevas).

**Listo cuando:** `docker compose version` responde sin `sudo`, el reloj está sincronizado y
`ufw status` (Mike, con sudo) muestra solo SSH.

### Etapa 1. Datos de Cloudflare

Confirma con Mike que hizo los pasos a–d de la sección 3 y que tiene `HOST`. No necesitas ver las
claves.

**Listo cuando:** Mike confirma el bucket, el token de R2, el túnel con su Public Hostname
`http://caddy:80` y te dice `HOST`.

### Etapa 2. Crear `.env` sin mostrar secretos

Genera las claves internas directamente en el archivo (cambia `HOST`). El script se niega a
sobrescribir un `.env` existente:

```bash
cd /opt/cabina360
HOST=videos.tudominio.com python3 - <<'PY'
import os, pathlib, re, secrets
host = os.environ["HOST"].strip().lower()
assert re.fullmatch(r"[a-z0-9-]+(\.[a-z0-9-]+)+", host), "HOST inválido"
text = pathlib.Path(".env.cloudflare.example").read_text()
admin_path = f"gestion-{secrets.token_hex(4)}/"
values = {
    "DJANGO_SECRET_KEY": secrets.token_urlsafe(64),
    "JWT_SIGNING_KEY": secrets.token_urlsafe(64),
    "POSTGRES_PASSWORD": secrets.token_urlsafe(32),
    "METRICS_TOKEN": secrets.token_urlsafe(48),
    "DJANGO_ADMIN_URL": admin_path,
}
for key, value in values.items():
    text, count = re.subn(rf"^{key}=.*$", f"{key}={value}", text, flags=re.M)
    assert count == 1, key
text = text.replace("videos.tudominio.com", host)
fd = os.open(".env", os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
with os.fdopen(fd, "w") as f:
    f.write(text)
print("Listo. Ruta del panel:", "/" + admin_path)
PY
```

Anota la ruta del panel y díselo a Mike (no es una clave, pero es privada). Luego pídele que, en
su otra terminal, abra `nano /opt/cabina360/.env` y reemplace los cuatro valores `replace-…` que
quedan: `R2_ACCOUNT_ID`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY` y `CLOUDFLARE_TUNNEL_TOKEN`.
Comprueba sin mostrar valores:

```bash
grep -n '^[A-Z0-9_]*=replace-' .env | cut -d= -f1      # debe salir vacío
stat -c '%a %U' .env                                   # 600 y el usuario de Mike
grep -E '^(DJANGO_ALLOWED_HOSTS|DJANGO_CSRF_TRUSTED_ORIGINS|PUBLIC_BASE_URL|EVENT_BASE_URL|STORAGE_BACKEND|MEDIA_DELIVERY|COMPOSE_FILE)=' .env
```

Ajusta según la RAM (etapa 0): con 4 GB deja `CELERY_CONCURRENCY=1` y `CELERY_MEM_LIMIT=3g`; con
8 GB o más usa `2` y `6g`. Deja el correo (SMTP) comentado salvo que Mike te dé los datos; sin
él, "recuperar contraseña" solo escribe el correo en el log.

**Listo cuando:** no queda ningún `replace-`, el archivo tiene permisos 600 y las URLs usan
`https://HOST`.

### Etapa 3. Construir, probar y arrancar

```bash
cd /opt/cabina360
docker compose config --quiet && echo "configuración válida"
docker compose build          # tarda varios minutos: usa un timeout largo o segundo plano
```

**Pruebas** (este es el comando que debes usar siempre). Corren aisladas, sin `.env` y sin red:
nunca tocan la base de datos real ni el bucket de R2.

```bash
docker run --rm --network none --user app --entrypoint python \
  --tmpfs /app/.test-media:uid=10001,gid=10001 \
  -e DJANGO_SETTINGS_MODULE=config.settings.test \
  cabina360-backend manage.py test
```

Deben pasar todas (149 al 28-nov-2026). No uses `docker compose run … manage.py test`: hereda el
`.env` de producción (incluido R2) y además falla. Si alguna falla, detente y avísale a Mike.
Arranca:

```bash
docker compose up -d
docker compose ps --format 'table {{.Service}}\t{{.State}}\t{{.Health}}\t{{.Ports}}'
```

Deben estar arriba `postgres`, `redis`, `backend` (healthy), `celery_worker`, `celery_beat`,
`caddy` y `cloudflared`. En la columna de puertos **no** debe aparecer `0.0.0.0`.

**Listo cuando:** pruebas OK, los 7 servicios arriba, `ss -tln | grep -E ':(80|443)\b'` vacío y
`docker compose logs --tail=40 cloudflared` muestra conexiones registradas
(`Registered tunnel connection`).

### Etapa 4. Verificar como lo usan la app y los invitados

```bash
cd /opt/cabina360
# 1) Salud interna (sin pasar por Cloudflare)
docker compose exec -T backend python -c "
import urllib.request, urllib.error
try:
    r = urllib.request.urlopen('http://localhost:8000/api/v1/health/', timeout=15); print(r.status, r.read().decode())
except urllib.error.HTTPError as e:
    print(e.code, e.read().decode())"

# 2) R2 permite escribir, leer y borrar (crea y elimina un archivo de prueba propio)
docker compose exec -T backend python manage.py shell -c "
import io, uuid
from apps.storage.service import get_storage_provider
p = get_storage_provider()
k = f'diagnostico/{uuid.uuid4().hex}.txt'
p.put_stream(k, io.BytesIO(b'ok'), expected_size=2)
with p.open(k) as f:
    print('escritura y lectura:', f.read() == b'ok')
print('borrado:', p.delete(k))
"

# 3) Desde internet, por el túnel (cambia HOST y RUTA_PANEL)
curl -sS https://HOST/api/v1/health/; echo
curl -sS -o /dev/null -w 'http→ %{http_code} %{redirect_url}\n' http://HOST/
curl -sS -o /dev/null -w 'panel %{http_code}\n' https://HOST/RUTA_PANEL/login/
curl -sS -X POST https://HOST/api/v1/auth/login/ -H 'Content-Type: application/json' \
  -H 'User-Agent: okhttp/4.12.0' -d '{"email":"nadie@example.com","password":"x"}' -w '\n%{http_code}\n'
```

Resultado esperado:
1. `200` con `"database": true`, `"storage": true` y `"object_storage": true`.
2. `escritura y lectura: True` y `borrado: True`. Si falla con *AccessDenied*, el token de R2 es
   de solo lectura o es de otro bucket.
3. Health `200` con el mismo JSON; `http://` redirige (301/308) a `https://`; el panel responde
   `200`; el login falso responde **401 en JSON** (`NO_ACTIVE_ACCOUNT`). Si en lugar de JSON llega
   una página HTML de Cloudflare ("Just a moment…"), hay una protección anti-bots activa que
   bloquearía la app: díselo a Mike.

**Listo cuando:** los tres puntos dan lo esperado.

### Etapa 5. Cuenta de administrador y protección del panel

1. Pídele a Mike que cree su usuario en su terminal (la contraseña no pasa por el chat):

   ```bash
   cd /opt/cabina360 && docker compose exec backend python manage.py createsuperuser
   ```

2. Mike entra a `https://HOST/RUTA_PANEL/` y comprueba que el panel ("Panel de bingla360") se ve
   en español y con estilos.
3. Cloudflare Access (Mike, en el panel de Cloudflare): Zero Trust → **Access** →
   **Applications** → **Add an application** → **Self-hosted** → dominio `HOST`, ruta
   `RUTA_PANEL/*` → política **Allow** con su correo → método **One-time PIN**.
4. Verifica:

   ```bash
   curl -sS -o /dev/null -w '%{http_code} %{redirect_url}\n' https://HOST/RUTA_PANEL/
   curl -sS -o /dev/null -w '%{http_code}\n' https://HOST/api/v1/health/
   ```

   El panel debe redirigir (302) a `…cloudflareaccess.com…` y health seguir dando `200`. Si health
   también redirige, Access quedó sobre todo el dominio: hay que corregir la ruta.

**Listo cuando:** Mike entró al panel (pasando por el código de Access) y la app/health siguen
abiertos.

### Etapa 6. Respaldos diarios de la base de datos

Las unidades de `infrastructure/systemd/` usan el usuario `cabina360`. Usa el usuario real de
Mike. Bloque para su otra terminal (cambia `TU_USUARIO`):

```bash
sudo install -d -m 700 -o TU_USUARIO -g TU_USUARIO /srv/cabina360-backups
sed 's/^User=cabina360$/User=TU_USUARIO/' /opt/cabina360/infrastructure/systemd/cabina360-backup.service \
  | sudo tee /etc/systemd/system/cabina360-backup.service >/dev/null
sudo cp /opt/cabina360/infrastructure/systemd/cabina360-backup.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now cabina360-backup.timer
```

Luego tú, para probar (solo crea archivos, no borra nada):

```bash
/opt/cabina360/infrastructure/scripts/backup.sh /srv/cabina360-backups
systemctl list-timers cabina360-backup.timer
```

Recuérdale a Mike que copie los respaldos fuera del servidor (contienen datos personales: deben
quedar cifrados o en un lugar privado). Los videos están en R2 y no entran en ese respaldo.

**Listo cuando:** existe `/srv/cabina360-backups/cabina360-<fecha>/` con `SHA256SUMS` y el timer
aparece programado.

### Etapa 7. Datos del Docker de la PC (solo si Mike lo pide)

Por defecto el servidor arranca vacío. Si Mike quiere pasar los eventos y videos de su PC, sigue
la sección 11 de `docs/deploy-debian-cloudflare.md`. **`restore.sh` reemplaza la base de datos del
servidor: pide confirmación explícita antes**, aunque esté vacía. Después corre
`copy_media_to_r2` primero sin `--apply` (solo muestra) y luego con `--apply` (copia, no borra).
Los QR viejos tienen la IP de la PC y dejan de servir; los nuevos usan `HOST`.

### Etapa 8. Informe final para Mike

Corre las pruebas una vez más y entrégale un resumen corto en español con:

- `HOST`, la ruta del panel y el resultado de cada "Listo cuando".
- Cualquier cosa que no se pudo hacer o que quedó distinta de esta guía.
- Lo que sigue en su teléfono:
  1. **APK:** el servidor no compila la app. En la conversación de Claude de su PC debe decir:
     *"El servidor ya está en https://HOST — compila el APK release"*. Ese APK se instala junto
     a la versión de prueba (otro identificador). La de prueba sigue apuntando a la PC y sus
     videos pendientes no se pasan solos.
  2. Instalar el APK, registrarse (o entrar) en la app.
  3. En el panel: **Suscripciones → Planes → Agregar** (si no hay planes) y luego
     **Suscripciones → Agregar** con su operador, Estado **Activa** y fecha de **Vence**.
  4. En la app: crear un evento, grabar un video y esperar a que quede listo.
  5. Escanear el QR con otro teléfono **con datos móviles** (no en el wifi del servidor): el video
     debe reproducirse y descargarse.
- Cuando Mike termine la prueba, revisa
  `docker compose logs --since=30m backend celery_worker | grep -iE 'error|traceback'` y dile si
  hay algo.

## 5. Actualizar a una versión nueva (después)

```bash
cd /opt/cabina360
infrastructure/scripts/backup.sh /srv/cabina360-backups     # antes de migraciones nuevas
git pull
docker compose build
# pruebas (comando de la etapa 3); si fallan, no sigas
docker compose up -d                                        # aplica migraciones al arrancar
docker compose logs --since=10m backend celery_worker
```

Y repite la etapa 4.

## 6. Problemas comunes

| Síntoma | Causa probable |
|---|---|
| `cloudflared` reinicia; log con `Unauthorized` o `Invalid tunnel secret` | Token del túnel mal copiado en `.env` |
| Cloudflare muestra error **1033** | `cloudflared` no está conectado (revisa sus logs) |
| Cloudflare muestra **502** | El Public Hostname no apunta a `http://caddy:80`, o Caddy/backend no están arriba |
| La página redirige sin fin | No se cargó `docker-compose.cloudflare.yml` (falta `COMPOSE_FILE` en `.env`) o `TRUSTED_PROXY_COUNT` no es 2 |
| `400 Bad Request` | `HOST` no está en `DJANGO_ALLOWED_HOSTS` |
| No se puede entrar al panel (error CSRF) | Falta `https://HOST` en `DJANGO_CSRF_TRUSTED_ORIGINS` |
| `object_storage: false` | Account ID, claves o nombre del bucket de R2 incorrectos |
| El archivo de prueba de R2 da *AccessDenied* | Token de R2 de solo lectura o de otro bucket |
| Videos que no pasan a "listo" | `docker compose logs celery_worker` (memoria: `CELERY_MEM_LIMIT`) |
| La app no conecta | APK compilado con otra URL, Bot Fight Mode activo o Access sobre todo el dominio |
| La app dice que la sesión caducó al instante | Reloj del servidor desincronizado (`timedatectl`) |
