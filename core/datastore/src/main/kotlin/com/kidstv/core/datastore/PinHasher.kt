package com.kidstv.core.datastore

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Parents' PIN hashing. New PINs use PBKDF2-HMAC-SHA256 with a random salt; PINs saved by
 * v1.x (salted SHA-256) still verify and are re-hashed with PBKDF2 on the next correct entry.
 */
object PinHasher {
    const val ALGO_PBKDF2 = "pbkdf2-sha256"
    const val ALGO_LEGACY_SHA256 = "sha256"
    const val MIN_LENGTH = 4
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    data class Hashed(val algorithm: String, val salt: String, val hash: String)

    fun hash(pin: String, random: SecureRandom = SecureRandom()): Hashed {
        val salt = ByteArray(16).also(random::nextBytes)
        val encodedSalt = Base64.getEncoder().encodeToString(salt)
        return Hashed(ALGO_PBKDF2, encodedSalt, pbkdf2(pin.trim(), salt))
    }

    fun verify(pin: String, stored: Hashed): Boolean {
        val candidate = when (stored.algorithm) {
            ALGO_PBKDF2 -> pbkdf2(pin.trim(), Base64.getDecoder().decode(stored.salt))
            else -> legacySha256("${stored.salt}:${pin.trim()}")
        }
        return MessageDigest.isEqual(stored.hash.toByteArray(), candidate.toByteArray())
    }

    fun isValid(pin: String): Boolean = pin.trim().length >= MIN_LENGTH

    private fun pbkdf2(pin: String, salt: ByteArray): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return Base64.getEncoder().encodeToString(bytes)
        } finally {
            spec.clearPassword()
        }
    }

    internal fun legacySha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
