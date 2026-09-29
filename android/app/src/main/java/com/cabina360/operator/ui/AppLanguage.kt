package com.cabina360.operator.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

enum class AppLanguage { ES, EN }

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ES }

@Composable
fun tr(spanish: String, english: String): String =
    if (LocalAppLanguage.current == AppLanguage.EN) english else spanish
