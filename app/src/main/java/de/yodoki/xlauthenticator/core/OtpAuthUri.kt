package de.yodoki.xlauthenticator.core

import java.net.URI
import java.net.URLDecoder

/** Account data from an otpauth:// QR code or from manual entry. */
data class AccountSetup(val secret: String, val accountName: String, val issuer: String)

object OtpAuthUri {
    /**
     * Accepts either a full `otpauth://totp/Label?secret=...` URI or a bare Base32 secret.
     * @throws InputException on invalid input.
     */
    fun parse(input: String, fallbackName: String = ""): AccountSetup {
        val text = input.trim()
        if (!text.startsWith("otpauth://", ignoreCase = true)) {
            Base32.decode(text) // validates
            return AccountSetup(Base32.normalize(text), fallbackName.trim(), "")
        }
        val uri = try {
            URI(text)
        } catch (e: Exception) {
            throw InputException(InputError.InvalidUri)
        }
        requireInput(uri.host.equals("totp", ignoreCase = true)) { InputError.NotTotp }
        val params = parseQuery(uri.rawQuery.orEmpty())
        val secret = params["secret"]?.takeIf { it.isNotBlank() }
            ?: throw InputException(InputError.MissingSecret)
        Base32.decode(secret)
        params["digits"]?.let { requireInput(it == "6") { InputError.UnsupportedDigits } }
        params["period"]?.let { requireInput(it == "30") { InputError.UnsupportedPeriod } }
        params["algorithm"]?.let { requireInput(it.equals("SHA1", true)) { InputError.UnsupportedAlgorithm } }

        val label = uri.path.orEmpty().removePrefix("/")
        val labelIssuer = label.substringBefore(':', "").trim()
        val name = label.substringAfter(':').trim()
        val issuer = params["issuer"]?.trim().orEmpty().ifEmpty { labelIssuer }
        return AccountSetup(Base32.normalize(secret), name, issuer)
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').filter { it.isNotEmpty() }.associate { part ->
            val key = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            URLDecoder.decode(key, "UTF-8").lowercase() to URLDecoder.decode(value, "UTF-8")
        }
}
