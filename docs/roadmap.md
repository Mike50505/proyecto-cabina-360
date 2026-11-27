# Roadmap de implementación

Cada incremento termina con código ejecutable, pruebas correspondientes y documentación actualizada. No se inicia el siguiente mientras existan errores conocidos en el recorrido anterior.

## 0. Contratos y alcance

Estado: completado inicialmente.

- Alcance y criterio de aceptación.
- Arquitectura, modelo preliminar y límites entre componentes.
- Navegación y comportamiento offline.
- Protocolo de sincronización, almacenamiento y API.

Salida: los documentos de `docs/`. Se actualizarán con decisiones comprobadas durante la implementación.

## 1. Base ejecutable

Estado: implementado; pendiente ejecutar Docker Compose en una máquina con Docker Engine.

- Monorepo, configuración y `.env.example`.
- Django, PostgreSQL y modelo `User` personalizado antes de la primera migración.
- Docker Compose, healthchecks y Caddy para desarrollo.
- Formato de errores, logging y pruebas base.

Salida: `docker compose up` levanta servicios saludables y ejecuta una API de estado.

## 2. Identidad y negocio

Estado: implementado y verificado mediante pruebas automatizadas.

- Operadores, membresías, dispositivos, planes y suscripciones.
- JWT con rotación y revocación.
- Django Admin y aislamiento por operador.
- Pruebas de autenticación, estado de suscripción e IDOR.

Salida: un operador creado en Admin inicia sesión y solo consulta sus datos.

## 3. Eventos y acceso público

Estado: implementado y verificado mediante pruebas automatizadas.

- CRUD de eventos y transiciones de estado.
- Configuración versionada y copia local prevista.
- Tokens del evento y reserva de tokens individuales.
- Página pública en estados vacío, preparando, disponible y expirado.

Salida: Android o un cliente HTTP crea un evento y obtiene URLs públicas no enumerables.

## 4. Almacenamiento y subida

Estado: implementado y verificado mediante pruebas automatizadas.

- `StorageService` y `LocalStorageProvider`.
- Sesiones, partes, reanudación, idempotencia y checksum.
- Cuotas y limpieza de sesiones incompletas.
- Pruebas de interrupción, repetición y archivos inválidos.

Salida: un archivo grande se reanuda, verifica y persiste sin cargarse completo en RAM.

## 5. Android base

Estado: implementado y verificado mediante compilación y pruebas unitarias.

- Proyecto Compose, tema, navegación y componentes principales.
- Login, sesión segura, Home, Plan y Cuenta.
- Room, DataStore, repositorios y formato de errores.
- Eventos, configuración básica y reanudación del evento activo.

Salida: la app inicia sesión, crea un evento y conserva su estado al reiniciar.

## 6. Captura durable

Estado: implementado en código y verificado mediante compilación y pruebas locales; pendiente validación de cámara en un dispositivo físico.

- Descubrimiento de capacidades CameraX/Camera2.
- Preview, permisos, contador y grabación con duración fija.
- Guardado temporal, cierre, renombrado atómico y registro Room.
- Reconciliación después de cierre forzado y control de espacio.

Salida: tres videos grabados offline sobreviven cierre y reinicio en un dispositivo físico.

## 7. Procesamiento y sincronización

Estado: implementado en código y verificado mediante compilación y pruebas unitarias; pendiente una prueba de interrupción prolongada contra un dispositivo y backend desplegados.

- Archivo final básico y arquitectura extensible de efectos.
- WorkManager, restricciones de red, backoff y progreso en Room.
- Cliente de partes reanudables y confirmación final.
- Galería, estados, reintento y política de limpieza local.

Salida: al recuperar Internet, los videos llegan una sola vez y Android los confirma.

## 8. Entrega pública

Estado: recorrido funcional validado desde un dispositivo Android físico contra el
backend local: creación de evento, captura, sincronización, galería pública,
reproducción y descarga. La delegación protegida a Caddy continúa pendiente de una
prueba específica en Docker. Android vuelve a consultar el estado remoto después de
la subida y muestra pendiente, subiendo, procesando, listo o expirado; cuando está
listo ofrece QR individual, apertura del enlace público y la acción Compartir.

El modo kiosco ya puede abrirse desde el panel de un evento en otro dispositivo con
sesión del mismo operador. Consulta el estado remoto cada tres segundos, muestra el
QR más reciente y permite recuperar los QR listos recientes. También expone progreso
de carga, reconexión automática, mensaje de bienvenida por dispositivo y fijación de
pantalla de Android. En dispositivos sin administración empresarial, Android usa
Fijar pantalla y el usuario puede salir con el gesto del sistema; el bloqueo estricto
requiere que un administrador del dispositivo permita la app en Lock Task.

- Miniaturas con Celery y FFmpeg/ffprobe.
- Galería mobile-first, QR y página individual.
- Reproducción Range y descarga autorizada a través de Caddy.
- Registro estadístico mínimo y no invasivo.

Salida: otro teléfono escanea, reproduce, busca y descarga el video.

## 9. Retención, operación y hardening

Estado: en implementación. La expiración y eliminación idempotente ya están en código
y cubiertas por pruebas automatizadas, incluida la recuperación tras un fallo de
almacenamiento. También se añadieron límites de frecuencia compartidos mediante
Redis para autenticación, mutaciones, subidas y acceso público. Existen scripts de
backup/restauración con checksums y automatización systemd; falta ejecutar el
simulacro real en un host con Docker. El backend ya reserva espacio operativo,
responde `507` antes de llenar el disco y expone healthcheck y métricas protegidas.

- Expiración y eliminación idempotente. Implementada.
- Backups de PostgreSQL y medios, restauración y timer implementados; simulacro real
  pendiente.
- Límites y rate limiting. Implementados el límite de frecuencia y el umbral global
  de disco; continúan pendientes los límites del proxy.
- Healthcheck de capacidad y métricas operativas protegidas implementados; pendiente
  conectarlos a un sistema externo de alertas.
- Cabeceras y validación operativa de recuperación de disco lleno.
- Prueba completa de aceptación y documentación de despliegue Debian.

Salida: el MVP satisface el recorrido definido en `mvp-scope.md`.

## 10. Experiencia de video

Estado: sexto incremento implementado. Android ya conserva por video una copia
inmutable de la configuración de procesamiento, dispone de una interfaz modular
`VideoEffect` y exporta cámara lenta a 0.5x mediante Media3 Transformer. Los eventos
nuevos permiten elegir entre video normal y cámara lenta y añadir una firma de texto
normalizada que se adapta a portrait y landscape. También admiten un logo PNG, JPG o
WebP de hasta 5 MB, copiado al almacenamiento privado, identificado por SHA-256 y
sincronizado mediante endpoints autenticados para los demás dispositivos. La
exportación combina velocidad, texto y logo en una sola transformación y el original
nunca se reemplaza. Reversa y boomerang se procesan de forma idempotente con FFmpeg
después de la subida, mantienen el original separado y quedan limitados a clips de 15
segundos para acotar memoria. Ya existe el patrón compuesto `NORMAL_SLOW_REVERSE`,
que divide la captura entre ritmo normal y cámara lenta y agrega la reversa del
resultado. La creación usa un asistente separado para identidad, video y diseño;
el panel del evento permite volver a editar las tres etapas. CameraX aplica lente,
720p/1080p, temporizador y bitrate, con respaldo a la cámara principal si no existe
gran angular. El modo 360 permite iniciar la cuenta regresiva al detectar un giro
sostenido del dispositivo; el botón manual sigue disponible. El editor ofrece texto posicionable con tamaño, fuente y color,
stickers posicionables y escalables, marcos y vista previa. El configurador inicial
de diseño fue reemplazado por un canvas táctil 9:16 con múltiples elementos,
arrastre, pinch-to-scale, rotación, snap con guías y respuesta háptica, orden de
capas, duplicado, borrado y un historial de deshacer/rehacer. La plantilla usa
coordenadas normalizadas, aparece sobre la cámara y se reconstruye en el video final.
El catálogo ya consume los 9 marcos de `Marcos/`, los 10 PNG de `stikers/` y las 58
fuentes empaquetadas en `fuentes/`; no usa símbolos provisionales ni descargas web.
También incluye presets rápidos integrados para 360 compuesto, cámara lenta y
boomerang, además de las plantillas personalizadas guardadas por el operador.

- Efectos medidos sobre dispositivos objetivo.
- Overlays normalizados de texto, imagen, stickers y marcos implementados.
- Presets y concurrencia controlada. Los presets rápidos están integrados en Android
  y el procesamiento pesado local se serializa para evitar picos de CPU, memoria y
  espacio temporal; queda pendiente medir el límite óptimo por dispositivo.
- Pruebas térmicas, de rendimiento y calidad de salida.

Esta etapa amplía el producto después de asegurar la captura y sincronización.
