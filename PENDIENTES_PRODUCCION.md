# Pendientes para cerrar producción

Este archivo conserva lo que todavía requiere un entorno físico o de producción.

## Validación en dispositivo

- Instalar el APK en los teléfonos objetivo.
- Medir temperatura, memoria, batería y tiempo de procesamiento con video normal,
  cámara lenta, reversa, boomerang y el patrón compuesto.
- Verificar calidad y tamaño de salida en 720p y 1080p con varios bitrates.
- Ajustar y validar el umbral del inicio automático por movimiento en los teléfonos
  y plataformas 360 objetivo.
- Probar el kiosco con el teléfono operador y una tablet con sesión del mismo
  operador: capturar, confirmar progreso, mostrar/recuperar QR y reconectar tras
  cortes de internet.
- Si el kiosco debe impedir también el gesto de salida de Android, aprovisionar la
  tablet como dispositivo dedicado y permitir la app mediante Android Lock Task.
- Probar pérdida de red durante captura, procesamiento y subida, incluyendo el
  reinicio de la app.

## Infraestructura de producción

- Ejecutar Docker Compose con PostgreSQL, Redis, Celery y Caddy.
- Validar delegación X-Accel-Redirect, Range 206 y descarga pública.
- Ejecutar simulacro de backup/restauración, disco lleno y recuperación.
- Conectar métricas a alertas externas y configurar HTTPS y secretos de producción.

## Producto posterior al MVP

- Pagos y suscripciones reales.
- Galería Android nativa completa con miniaturas y reproducción local.
- Validación de accesibilidad y pruebas con operadores.
