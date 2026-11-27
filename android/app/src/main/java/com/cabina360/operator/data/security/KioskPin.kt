package com.cabina360.operator.data.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN que protege la salida del kiosco. Se guarda solo un hash PBKDF2 con sal,
 * nunca el PIN en texto plano.
 */
object KioskPin {
    private const val VERSION = "v1"
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun isValid(pin: String): Boolean = pin.length in 4..8 && pin.all(Char::isDigit)

    fun hash(pin: String, salt: ByteArray = ByteArray(16).also(SecureRandom()::nextBytes)): String {
        require(isValid(pin)) { "El PIN debe tener de 4 a 8 dígitos." }
        val encoder = Base64.getEncoder()
        return listOf(VERSION, encoder.encodeToString(salt), encoder.encodeToString(derive(pin, salt))).joinToString(":")
    }

    fun verify(pin: String, stored: String?): Boolean {
        val parts = stored?.split(":") ?: return false
        if (parts.size != 3 || parts[0] != VERSION || !isValid(pin)) return false
        return runCatching {
            val decoder = Base64.getDecoder()
            MessageDigest.isEqual(derive(pin, decoder.decode(parts[1])), decoder.decode(parts[2]))
        }.getOrDefault(false)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS))
            .encoded
}
