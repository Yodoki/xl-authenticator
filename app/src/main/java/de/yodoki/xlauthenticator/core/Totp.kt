package de.yodoki.xlauthenticator.core

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * RFC 6238 TOTP. Every code is derived directly from the given wall-clock time, so the
 * displayed code can never drift away from the real 30-second window.
 */
class Totp(
    private val key: ByteArray,
    val digits: Int = 6,
    val periodSeconds: Long = 30,
    private val algorithm: String = "HmacSHA1",
) {
    data class Window(val code: String, val remainingMillis: Long, val periodMillis: Long) {
        val progress: Float get() = remainingMillis.toFloat() / periodMillis
    }

    init {
        require(key.isNotEmpty()) { "Secret ist leer" }
        require(digits in 6..8)
        require(periodSeconds > 0)
    }

    fun codeAt(epochMillis: Long): String {
        val counter = Math.floorDiv(epochMillis, 1000L * periodSeconds)
        val msg = ByteArray(8) { i -> (counter ushr (8 * (7 - i))).toByte() }
        val mac = Mac.getInstance(algorithm).apply { init(SecretKeySpec(key, "RAW")) }
        val hash = mac.doFinal(msg)
        val offset = hash.last().toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        var mod = 1
        repeat(digits) { mod *= 10 }
        return (binary % mod).toString().padStart(digits, '0')
    }

    fun windowAt(epochMillis: Long): Window {
        val periodMillis = periodSeconds * 1000
        val remaining = periodMillis - Math.floorMod(epochMillis, periodMillis)
        return Window(codeAt(epochMillis), remaining, periodMillis)
    }

    companion object {
        fun fromBase32(secret: String) = Totp(Base32.decode(secret))
    }
}
