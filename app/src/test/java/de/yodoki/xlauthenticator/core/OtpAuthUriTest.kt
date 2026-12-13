package de.yodoki.xlauthenticator.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpAuthUriTest {
    @Test
    fun parsesSquareEnixStyleUri() {
        val a = OtpAuthUri.parse("otpauth://totp/Square%20Enix%20ID:chris123?secret=JBSWY3DPEHPK3PXP&issuer=Square%20Enix%20ID")
        assertEquals("JBSWY3DPEHPK3PXP", a.secret)
        assertEquals("chris123", a.accountName)
        assertEquals("Square Enix ID", a.issuer)
    }

    @Test
    fun parsesUriWithoutIssuerPrefix() {
        val a = OtpAuthUri.parse("otpauth://totp/someone?secret=jbsw%20y3dp")
        assertEquals("JBSWY3DP", a.secret)
        assertEquals("someone", a.accountName)
        assertEquals("", a.issuer)
    }

    @Test
    fun acceptsBareSecret() {
        val a = OtpAuthUri.parse(" jbsw-y3dp ehpk 3pxp ", fallbackName = "Main")
        assertEquals("JBSWY3DPEHPK3PXP", a.secret)
        assertEquals("Main", a.accountName)
    }

    @Test
    fun rejectsHotpAndMissingSecret() {
        assertTrue(runCatching { OtpAuthUri.parse("otpauth://hotp/x?secret=JBSWY3DP") }.isFailure)
        assertTrue(runCatching { OtpAuthUri.parse("otpauth://totp/x?issuer=a") }.isFailure)
        assertTrue(runCatching { OtpAuthUri.parse("otpauth://totp/x?secret=JBSWY3DP&digits=8") }.isFailure)
    }
}
