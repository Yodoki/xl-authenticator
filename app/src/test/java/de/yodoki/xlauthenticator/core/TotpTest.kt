package de.yodoki.xlauthenticator.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpTest {
    // RFC 6238 Appendix B, SHA1 seed "12345678901234567890"
    private val rfcKey = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    @Test
    fun rfc6238VectorsEightDigits() {
        val totp = Totp(rfcKey, digits = 8)
        assertEquals("94287082", totp.codeAt(59_000L))
        assertEquals("07081804", totp.codeAt(1_111_111_109_000L))
        assertEquals("14050471", totp.codeAt(1_111_111_111_000L))
        assertEquals("89005924", totp.codeAt(1_234_567_890_000L))
        assertEquals("69279037", totp.codeAt(2_000_000_000_000L))
        assertEquals("65353130", totp.codeAt(20_000_000_000_000L))
    }

    @Test
    fun sixDigitsAreLastSixOfEight() {
        val totp = Totp(rfcKey)
        assertEquals("287082", totp.codeAt(59_000L))
        assertEquals("081804", totp.codeAt(1_111_111_109_000L))
    }

    @Test
    fun base32SecretMatchesRawKey() {
        val secret = Base32.encode(rfcKey)
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", secret)
        assertEquals("287082", Totp.fromBase32(secret.lowercase().chunked(4).joinToString(" ")).codeAt(59_000L))
    }

    @Test
    fun windowIsAlignedToWallClock() {
        val totp = Totp(rfcKey)
        val w = totp.windowAt(1_111_111_109_000L) // 1111111109 % 30 = 29 → 1 s left
        assertEquals(1_000L, w.remainingMillis)
        val start = totp.windowAt(1_111_111_110_000L)
        assertEquals(30_000L, start.remainingMillis)
        assertTrue(start.code != w.code)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidBase32IsRejected() {
        Base32.decode("ABC1")
    }
}
