# Override · App Android del operador (Jetpack Compose)

Tema: `android/app/src/main/java/com/cabina360/operator/ui/theme/CabinaTheme.kt`.
Componentes: `ui/CabinaComponents.kt` (secciones agrupadas, filas, interruptores, segmentados, steppers,
sliders, botones en cápsula, campos, barra de navegación).
Público: operadores trabajando de pie, con prisa, en salones oscuros y ruidosos; a veces con una mano ocupada.

## Reglas específicas

- Colores desde `MaterialTheme.colorScheme` y `LocalCabinaExtraColors`. Nada de `Color(0x…)` en pantallas,
  salvo contenido sobre video y cámara (siempre oscuro) y los colores de los íconos de fila (`TileColors`).
- Pantallas principales (pestañas Eventos, Plan, Cuenta, Ayuda): título grande (`LargeTitle`). Pantallas internas:
  `CabinaNavBar` con "‹ Atrás" o "Cancelar" a la izquierda y la acción de texto a la derecha.
- Formularios y ajustes en `GroupedSection` + filas; la acción que guarda va en un botón en cápsula fijo abajo.
- **Configuración del evento:** una sola pantalla (`EventConfiguratorScreen`) para crear y editar, con un solo modelo
  (`EventSetupDraft`) que se guarda completo en el servidor. No crear pantallas o modelos paralelos.
- Estados de video siempre con texto + color (`StatusBadge`), nunca solo color.
- Objetivos táctiles ≥ 48 dp; el obturador de la cámara mide 84 dp.
- Respetar "Quitar animaciones" del sistema.

## Cámara

- Fondo negro; controles en cápsulas oscuras translúcidas (`#2C2C2E` al 78 %).
- Obturador estilo iPhone: aro blanco y botón rojo que se vuelve cuadrado al grabar; contador en cápsula roja.
- Tras grabar no se muestra la toma cruda: "Aplicando efectos y música…" → resultado final con **Repetir / Aceptar arriba**.

# Override · Kiosco (tablet para invitados)

- Texto ≥ 20 sp, el QR ocupa el elemento dominante.
- **QR negro sobre blanco** con zona de silencio de 4 módulos, aunque el tema sea oscuro.
- Salir del kiosco requiere el PIN del operador.
