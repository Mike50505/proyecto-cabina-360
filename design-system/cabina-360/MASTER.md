# Cabina 360 · Sistema de diseño (MASTER)

Fuente única de verdad visual para la galería pública web, la app Android del operador y el kiosco.
Las reglas de `pages/<superficie>.md` sobrescriben este documento solo en lo que indiquen.

> 27 nov 2026: a pedido del dueño del producto, el sistema anterior ("Noche de gala", negro + dorado
> con Cormorant) se reemplazó por **"Claro"**, basado en la línea visual de Apple. Se usa el lenguaje
> visual (formas, jerarquía, espaciado), nunca su marca, logotipos ni la fuente SF en Android.

## 0. Marca

- Nombre: **bingla360** (en minúsculas). Archivos originales: `bingla360-icono.svg` y `bingla360-logo-v2.svg` (raíz del repo).
- Degradado de marca `#00C2A8 → #0066FF` y tinta `#1A1A2E`: **solo en el logo y el icono**; la interfaz usa el acento del punto 2.
- Web: `backend/static/img/bingla360-logo.svg` (claro), `-logo-dark.svg` (oscuro) e `-icono.svg` (favicon), con el nombre
  convertido a trazos (Poppins Bold, OFL) para que se vea igual sin descargar la fuente.
- Android: icono adaptable `res/mipmap-anydpi-v26/ic_launcher.xml` (fondo blanco + monocromo para iconos temáticos) y
  `ui/BrandLogo.kt` (`BrandMark`, `BrandLogo`), dibujados con la misma geometría del SVG.
- El trazo blanco que separa la órbita del círculo ("halo") debe tomar el color del fondo donde se coloque el logo.

## 1. Concepto

**"Claro"**: la interfaz desaparece y el contenido (los videos del evento) es el protagonista.
Fondos gris claro, superficies blancas sin bordes, un único color de acento, títulos grandes y
listas agrupadas como en Ajustes de iOS.

- Secciones agrupadas (Inset Grouped): encabezado pequeño, filas en una tarjeta blanca con líneas finas, nota al pie.
- Un solo acento azul para todo lo interactivo; el resto en escala de grises.
- Botones en cápsula; controles segmentados, steppers e interruptores verdes de iOS.
- Claro y oscuro son igual de importantes; se respeta la preferencia del sistema.

## 2. Color (tokens semánticos)

Nunca uses hex sueltos en pantallas o componentes: usa el token.

| Token | Claro | Oscuro | Uso |
|---|---|---|---|
| `background` | `#F2F2F7` (web `#F5F5F7`) | `#000000` | Fondo agrupado de página |
| `surface` | `#FFFFFF` | `#1C1C1E` | Secciones, tarjetas, hojas |
| `fill` | `rgb(118 118 128 / .12)` | `rgb(118 118 128 / .24)` | Campos, segmentados, steppers, chips |
| `foreground` | `#1D1D1F` | `#F5F5F7` | Texto principal |
| `foreground-muted` | `#6C6C70` (web `#6E6E73`) | `#98989F` (web `#A1A1A6`) | Texto secundario |
| `separator` | `#D8D8DC` | `#38383A` | Líneas entre filas (0.5 dp) |
| `accent` (texto/enlace) | `#0071E3` (web `#0066CC`) | `#0A84FF` (web `#2997FF`) | Enlaces, acciones de texto, iconos activos |
| `accent-fill` / texto | `#0071E3` / blanco | `#0071E3` / blanco | Botón principal (Grabar, Crear, Descargar) |
| `accent-tint` | acento al 10–12 % | acento al 18 % | Botón secundario, chips activos |
| `success` | `#1F7A35` | `#30D158` | Listo, subido |
| `warning` | `#B25000` | `#FF9F0A` | Poco espacio, canción faltante |
| `danger` | `#D70015` | `#FF6961` | Errores, borrar |
| `switch-on` | `#34C759` | `#30D158` | Interruptores encendidos |

Íconos de fila (estilo Ajustes): azul `#0A84FF`, índigo `#5E5CE6`, morado `#AF52DE`, rosa `#FF2D55`,
naranja `#FF9500`, verde `#34C759`, turquesa `#30B0C7`, gris `#8E8E93`, siempre con glifo blanco.

Contrastes medidos (WCAG 2.2 AA):
- **Claro:** acento 4.7:1 sobre blanco; texto blanco en botón 4.7:1; secundario 5.2:1 sobre blanco y 4.7:1 sobre fondo; texto principal 15:1.
- **Oscuro:** acento 4.7:1 sobre `#1C1C1E`; secundario 5.9:1.
- **Botón en oscuro:** usa `#0071E3` porque el azul brillante `#0A84FF` con texto blanco solo daba 3.6:1.
- **Web:** secundario 4.7:1; enlace 5.1–5.6:1; enlace en oscuro 5.6:1.

**El color nunca es el único indicador**: los estados llevan texto (y casi siempre icono).

## 3. Tipografía

| Rol | Web | Android |
|---|---|---|
| Toda la interfaz | Pila del sistema: `-apple-system, BlinkMacSystemFont, "SF Pro Text", "Inter", system-ui…`. En iPhone/iPad/Mac se ve SF y no se descarga nada; en el resto, **Inter** servida desde el servidor | **Inter** (OFL, `res/font/inter_*.ttf`, licencia en `assets/licenses/inter-OFL.txt`) |

Escala (iOS): Large Title 34 bold · Title 28/22 bold · Title 3 20 semibold · Headline 17 semibold ·
Body 17 · Subheadline 15 · Footnote 13 · Caption 12. Tracking negativo en tamaños grandes
(−0.8 sp a 34 sp, −0.4 a 22 sp). Web: h1 `clamp(2.125rem, 7vw, 3.5rem)` con `letter-spacing: -.035em`.

## 4. Espaciado, forma y elevación

- Ritmo de 4/8: 4, 8, 12, 16, 22–28 (entre secciones), 48.
- Margen lateral 16 dp; filas de ≥ 50 dp (≥ 62 con subtítulo).
- Radios: 10 controles · 12–14 secciones y tarjetas · 18–22 tarjetas de video y hojas · 26–28 hero/diálogos · cápsula (980 px) en botones y chips.
- Elevación: casi plana. En claro, sombra muy suave solo en tarjetas web (`0 10px 30px rgb(0 0 0 / .06)`); en oscuro, sin sombras (superficies `#1C1C1E` sobre negro).
- Barra superior web translúcida con `backdrop-filter: saturate(180%) blur(20px)`.

## 5. Movimiento

- Presión: escala 0.97 en tarjetas (140 ms) y oscurecido sutil en filas, sin ondas de Material.
- Cambios de estado 160–300 ms con `cubic-bezier(.25,.1,.25,1)`. Solo opacidad y transform.
- `prefers-reduced-motion` / animaciones del sistema desactivadas → sin animación.
- Video: **click-to-play**, nunca autoplay con sonido.

## 6. Iconos e interacción

- Web: SVG inline de trazo 2 px, 20 px; volver con chevron "‹". Android: Material Icons (relleno en la pestaña activa, contorno en el resto).
- Sin emojis como iconos estructurales (♪ solo como texto en chips de canción).
- Objetivo táctil ≥ 48 dp (Android) y ≥ 44 px (web).
- Campos con etiqueta visible siempre (nunca solo placeholder); en TalkBack etiqueta y campo son un solo elemento.
- Foco visible web: `outline: 3px solid var(--accent); outline-offset: 3px`.

## 7. Anti-patrones (prohibidos)

- Varios colores de acento compitiendo; sombras fuertes o bordes gruesos en tarjetas.
- Gris sobre gris para texto (el secundario mínimo es 4.5:1).
- QR sobre fondo oscuro o de color: el QR siempre es negro sobre blanco con zona de silencio.
- Opciones que no hacen nada (p. ej. la "imagen final" del editor anterior, que no llegaba al video).
- Autoplay, carruseles automáticos, animaciones llamativas.
- Estados vacíos sin mensaje ni acción. Errores solo con color.
