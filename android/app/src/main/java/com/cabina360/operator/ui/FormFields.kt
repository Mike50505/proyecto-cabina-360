package com.cabina360.operator.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType

// Teclado adecuado por campo y avance con "Siguiente"/"Listo" sin cerrar el teclado.
internal val EmailKeyboard = KeyboardOptions(
    keyboardType = KeyboardType.Email,
    imeAction = ImeAction.Next,
    autoCorrectEnabled = false,
    capitalization = KeyboardCapitalization.None,
)
internal val PasswordNextKeyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false)
internal val PasswordDoneKeyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false)
internal val NameKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)

/** Permite que los gestores de contraseñas (Google, 1Password, etc.) rellenen el campo. */
internal fun Modifier.autofill(type: ContentType): Modifier = semantics { contentType = type }
