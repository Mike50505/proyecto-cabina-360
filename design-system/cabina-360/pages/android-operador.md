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

## Editor de diseño (marco, textos y stickers)

Código: `ui/editor/` (`VisualDesignEditor`, `EditorCanvas`, `EditorPanels`, `DesignEditorState`).

- **Siempre oscuro**, como los editores de Fotos, PicsArt o Canva: el diseño es lo que resalta. Tokens propios en
  `EditorColors` (fondo `#0B0B0D`, barras `#161618`, elevado `#2C2C2E`, texto `#F5F5F7`, secundario `#A1A1A6`,
  acento `#0A84FF`, botón `#0071E3`). Íconos de la barra de estado claros mientras está abierto.
- Estructura: barra superior (✕ descartar · deshacer/rehacer · fondo de prueba claro/oscuro · **Listo**), lienzo 9:16
  al centro, panel que sube sobre la barra de herramientas inferior (Marcos · Texto · Stickers · Capas).
- Al seleccionar un objeto la barra inferior cambia a sus herramientas (✓ para terminar; Texto: Editar, Fuente, Color,
  Contorno, Fondo, Sombra, Formato, Opacidad, Orden, Duplicar, Eliminar; Sticker: Ajustar, Voltear, Opacidad, Orden,
  Duplicar, Eliminar). La fila se desplaza: el último botón debe asomar cortado para que se note.
- Lienzo: arrastrar mueve, pellizcar escala y gira, asa ↘ escala y gira con un dedo, asa ✕ elimina, tocar un texto ya
  seleccionado lo edita. Imanes al centro, bordes y 0°/90°/180° con vibración; los controles continuos guardan un solo
  paso de deshacer.
- **Marcos:** catálogo `FrameCatalog` (`data/video/OverlayTemplate.kt`) por categoría, un zip de `Marcos/` por categoría;
  se abre en la del marco puesto o la del tipo de evento. Miniaturas en `assets/design/frame_thumbs/`. El id guardado
  es el nombre del archivo: **no renombrar marcos**.
- **Un solo dibujo** (`data/video/OverlayRenderer.kt`) para editor, cámara y video final: lo que se ve al editar es lo
  que sale. El marco va al fondo y los textos y stickers encima.

# Override · Kiosco (tablet para invitados)

- Texto ≥ 20 sp, el QR ocupa el elemento dominante.
- **QR negro sobre blanco** con zona de silencio de 4 módulos, aunque el tema sea oscuro.
- Salir del kiosco requiere el PIN del operador.
