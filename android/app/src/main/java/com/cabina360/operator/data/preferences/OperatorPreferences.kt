package com.cabina360.operator.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.cabina360.operator.data.security.KioskPin

private val Context.dataStore by preferencesDataStore("operator_preferences")

class OperatorPreferences(private val context: Context) {
    val uploadOnMobileData: Flow<Boolean> = context.dataStore.data.map { values ->
        values[UPLOAD_ON_MOBILE] ?: false
    }
    val localRetentionDays: Flow<Int> = context.dataStore.data.map { values ->
        values[LOCAL_RETENTION_DAYS] ?: 7
    }
    val language: Flow<String> = context.dataStore.data.map { values ->
        values[LANGUAGE] ?: "es"
    }
    val kioskMode: Flow<Boolean> = context.dataStore.data.map { values ->
        values[KIOSK_MODE] ?: false
    }
    val kioskWelcomeMessage: Flow<String> = context.dataStore.data.map { values ->
        values[KIOSK_WELCOME_MESSAGE] ?: DEFAULT_KIOSK_WELCOME_MESSAGE
    }

    /** Último correo con el que se inició sesión (el login lo propone al abrir). */
    val lastEmail: Flow<String> = context.dataStore.data.map { values -> values[LAST_EMAIL] ?: "" }

    suspend fun setLastEmail(email: String) {
        context.dataStore.edit { it[LAST_EMAIL] = email.trim().take(254) }
    }

    /** Hash del PIN que protege la salida del kiosco (null si no se ha configurado). */
    val kioskPinHash: Flow<String?> = context.dataStore.data.map { values -> values[KIOSK_PIN_HASH] }

    suspend fun setKioskPin(pin: String) {
        val hash = KioskPin.hash(pin)
        context.dataStore.edit { it[KIOSK_PIN_HASH] = hash }
    }

    suspend fun clearKioskPin() {
        context.dataStore.edit { it.remove(KIOSK_PIN_HASH) }
    }

    suspend fun setUploadOnMobileData(enabled: Boolean) {
        context.dataStore.edit { it[UPLOAD_ON_MOBILE] = enabled }
    }

    suspend fun setLocalRetentionDays(days: Int) {
        require(days in setOf(0, 1, 3, 7))
        context.dataStore.edit { it[LOCAL_RETENTION_DAYS] = days }
    }

    suspend fun setLanguage(language: String) {
        require(language in setOf("es", "en"))
        context.dataStore.edit { it[LANGUAGE] = language }
    }

    suspend fun setKioskMode(enabled: Boolean) {
        context.dataStore.edit { it[KIOSK_MODE] = enabled }
    }

    suspend fun setKioskWelcomeMessage(message: String) {
        context.dataStore.edit { it[KIOSK_WELCOME_MESSAGE] = message.trim().take(140) }
    }

    private companion object {
        val UPLOAD_ON_MOBILE = booleanPreferencesKey("upload_on_mobile_data")
        val LOCAL_RETENTION_DAYS = intPreferencesKey("local_retention_days")
        val LANGUAGE = stringPreferencesKey("language")
        val LAST_EMAIL = stringPreferencesKey("last_email")
        val KIOSK_MODE = booleanPreferencesKey("kiosk_mode")
        val KIOSK_WELCOME_MESSAGE = stringPreferencesKey("kiosk_welcome_message")
        val KIOSK_PIN_HASH = stringPreferencesKey("kiosk_pin_hash")
        const val DEFAULT_KIOSK_WELCOME_MESSAGE = "Escanea el código para ver y descargar tu video."
    }
}
