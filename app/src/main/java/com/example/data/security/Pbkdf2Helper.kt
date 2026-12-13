package com.example.data.security

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object Pbkdf2Helper {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    /** Used for every NEW hash: new users, changed passwords, admin password resets. */
    const val DEFAULT_ITERATIONS = 600_000

    /** Accounts created before the 600k upgrade keep this count until their password is changed. */
    const val LEGACY_ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256

    fun deriveHashHex(
        password: String,
        salt: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM)
            val bytes = factory.generateSecret(spec).encoded
            bytes.joinToString("") { "%02x".format(it) }
        } finally {
            spec.clearPassword()
        }
    }

    fun deriveChallengeProof(
        password: String,
        saltBase64: String,
        nonce: String,
        iterations: Int = DEFAULT_ITERATIONS,
    ): String {
        val salt = Base64.decode(saltBase64, Base64.DEFAULT)
        val passwordHashHex = deriveHashHex(password, salt, iterations)
        val combined = "$passwordHashHex:$nonce"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(combined.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateSaltBase64(sizeBytes: Int = 16): String {
        val bytes = ByteArray(sizeBytes)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
