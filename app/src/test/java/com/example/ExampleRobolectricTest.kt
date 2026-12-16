package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.security.Pbkdf2Helper
import com.example.ui.i18n.PersianCalendarUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `app name matches SMART HOME`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("SMART HOME", appName)
    }

    @Test
    fun `persian calendar formats digits and jalali date`() {
        assertEquals("۱۶", PersianCalendarUtil.toPersianDigits(16))
        val formatted = PersianCalendarUtil.formatDateTime(1700000000000L, "fa")
        assertTrue(formatted.contains("۱۴۰۲"))
    }

    @Test
    fun `pbkdf2 challenge proof is deterministic and sensitive to nonce`() {
        val salt = Pbkdf2Helper.generateSaltBase64()
        val proofA = Pbkdf2Helper.deriveChallengeProof("admin1234", salt, "nonce1", iterations = 1_000)
        val proofB = Pbkdf2Helper.deriveChallengeProof("admin1234", salt, "nonce1", iterations = 1_000)
        val proofC = Pbkdf2Helper.deriveChallengeProof("admin1234", salt, "nonce2", iterations = 1_000)
        assertEquals(64, proofA.length)
        assertEquals(proofA, proofB)
        assertNotEquals(proofA, proofC)
    }
}
