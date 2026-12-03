package com.cabina360.operator.ui

/** Saludo según la hora local (0–23): mañana, tarde o noche. */
internal fun greetingFor(hour: Int, english: Boolean): String = when (hour) {
    in 5..11 -> if (english) "Good morning" else "Buenos días"
    in 12..18 -> if (english) "Good afternoon" else "Buenas tardes"
    else -> if (english) "Good evening" else "Buenas noches"
}
