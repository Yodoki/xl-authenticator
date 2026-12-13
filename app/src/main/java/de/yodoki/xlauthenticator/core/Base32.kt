package de.yodoki.xlauthenticator.core

import java.io.ByteArrayOutputStream

/** RFC 4648 Base32 decoding, tolerant of spaces, dashes, lower case and padding. */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun normalize(input: String): String =
        input.filterNot { it.isWhitespace() || it == '-' }.trimEnd('=').uppercase()

    /** @throws InputException if the input is empty or contains invalid characters. */
    fun decode(input: String): ByteArray {
        val clean = normalize(input)
        requireInput(clean.isNotEmpty()) { InputError.EmptySecret }
        val out = ByteArrayOutputStream(clean.length * 5 / 8)
        var buffer = 0
        var bits = 0
        for (c in clean) {
            val value = ALPHABET.indexOf(c)
            requireInput(value >= 0) { InputError.InvalidSecretChar(c) }
            buffer = ((buffer shl 5) or value) and 0x1FFF
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 0x1F])
                bits -= 5
            }
            buffer = buffer and 0xFF
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        return sb.toString()
    }
}
