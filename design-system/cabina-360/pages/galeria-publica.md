# Override · Galería pública web (`/e/<token>/`, `/v/<token>/`)

Plantillas: `backend/templates/public_gallery/*.html`. Público: invitados que escanean un QR durante
o después del evento, casi siempre desde el celular y a veces con mala señal.

## Prioridades

1. **Ver y guardar el video en dos toques.** Descargar es el botón azul en cápsula; Compartir es secundario (tintado).
2. **Confianza**: mostrar hasta cuándo estará disponible (`retention_until`) y que se borra solo.
3. **Rendimiento con mala señal**: miniaturas `loading="lazy"` desde la quinta, `aspect-ratio` reservado
   (9:16, los videos 360 son verticales), sin frameworks ni JS obligatorio.

## Reglas específicas

- Video: `controls playsinline preload="metadata"` con póster; sin autoplay.
- Compartir: Web Share API con respaldo "Copiar enlace" y confirmación en región `aria-live`.
- Página "pendiente": revisa sola a los 10 s y luego cada 30 s (20 veces como máximo), solo con la pestaña visible; lo anuncia en texto y ofrece "Revisar ahora". El QR se muestra en cuanto el operador acepta, así que es normal llegar aquí unos segundos.
- En iPhone el video descargado va a la app Archivos: decirlo junto al botón.
- Ancho máximo de contenido 980 px; rejilla `minmax(150px, 1fr)` para que en 375 px quepan 2 columnas.
- Barra superior translúcida con la marca "Cabina 360"; volver con chevron "‹ Todos los videos".
- Fuente del sistema (SF en Apple) con Inter propia como respaldo; nada de fuentes de terceros.
- Sin marca del operador ni datos personales en la página (solo nombre, tipo y fecha del evento).
- CSS en `backend/static/css/gallery.css` y JS en `backend/static/js/`; nada en línea (lo exige la CSP).
