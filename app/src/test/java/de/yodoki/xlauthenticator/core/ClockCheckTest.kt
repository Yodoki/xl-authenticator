package de.yodoki.xlauthenticator.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockCheckTest {
    // Sun, 13 Dec 2026 18:00:00 GMT
    private val serverMillis = 1_797_184_800_000L
    private val header = "Sun, 13 Dec 2026 18:00:00 GMT"

    @Test
    fun phoneInSyncGivesSmallOffset() {
        val offset = ClockCheck.offsetMillis(header, serverMillis + 300, serverMillis + 700)!!
        assertEquals(0L, offset)
        assertFalse(ClockCheck.isSignificant(offset))
    }

    @Test
    fun phoneBehindGivesPositiveOffset() {
        val offset = ClockCheck.offsetMillis(header, serverMillis - 10_000, serverMillis - 9_000)!!
        assertEquals(10_000L, offset)
        assertTrue(ClockCheck.isSignificant(offset))
    }

    @Test
    fun phoneAheadGivesNegativeOffset() {
        val offset = ClockCheck.offsetMillis(header, serverMillis + 30_400, serverMillis + 30_600)!!
        assertEquals(-30_000L, offset)
    }

    @Test
    fun invalidHeaderIsIgnored() {
        assertNull(ClockCheck.offsetMillis(null, 0, 0))
        assertNull(ClockCheck.offsetMillis("gestern", 0, 0))
    }
}
