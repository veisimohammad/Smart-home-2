package com.example

import com.example.data.security.Pbkdf2Helper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class Pbkdf2HelperTest {

    @Test
    fun newHashesUse600kIterationsAndLegacyAccountsKeep100k() {
        assertEquals(600_000, Pbkdf2Helper.DEFAULT_ITERATIONS)
        assertEquals(100_000, Pbkdf2Helper.LEGACY_ITERATIONS)
    }

    // Test vectors from RFC 7914 section 11 (PBKDF2-HMAC-SHA-256), first 32 bytes.
    @Test
    fun matchesRfc7914VectorWithOneIteration() {
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc",
            Pbkdf2Helper.deriveHashHex("passwd", "salt".toByteArray(), iterations = 1),
        )
    }

    @Test
    fun matchesRfc7914VectorWith80000Iterations() {
        assertEquals(
            "4ddcd8f60b98be21830cee5ef22701f9641a4418d04c0414aeff08876b34ab56",
            Pbkdf2Helper.deriveHashHex("Password", "NaCl".toByteArray(), iterations = 80_000),
        )
    }

    @Test
    fun iterationCountChangesTheHash() {
        val salt = ByteArray(16) { it.toByte() }
        assertNotEquals(
            Pbkdf2Helper.deriveHashHex("same-password", salt, iterations = 1_000),
            Pbkdf2Helper.deriveHashHex("same-password", salt, iterations = 2_000),
        )
    }
}
