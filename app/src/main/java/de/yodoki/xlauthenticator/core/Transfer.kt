package de.yodoki.xlauthenticator.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Base64

/**
 * Everything that moves to a new phone: the account, the targets and the behavior switches.
 * The switches are null when the source did not contain them.
 */
data class TransferData(
    val account: AccountSetup,
    val targets: List<LauncherTarget>,
    val autoSend: Boolean? = null,
    val closeAfterSend: Boolean? = null,
    val checkClock: Boolean? = null,
)

/**
 * Serializes [TransferData] as JSON, and as the text of a transfer QR code:
 * `xlauth-transfer:` followed by the Base64url-encoded JSON. Base64 keeps non-ASCII target
 * names intact, because QR scanners guess the character set of raw bytes.
 */
object TransferCodec {
    const val QR_PREFIX = "xlauth-transfer:"
    const val VERSION = 1

    fun toJson(data: TransferData): String {
        val targets = JSONArray()
        data.targets.forEach {
            targets.put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("port", it.port))
        }
        val settings = JSONObject()
        data.autoSend?.let { settings.put("autoSend", it) }
        data.closeAfterSend?.let { settings.put("closeAfterSend", it) }
        data.checkClock?.let { settings.put("checkClock", it) }
        return JSONObject()
            .put("v", VERSION)
            .put(
                "account",
                JSONObject()
                    .put("secret", data.account.secret)
                    .put("name", data.account.accountName)
                    .put("issuer", data.account.issuer),
            )
            .put("targets", targets)
            .put("settings", settings)
            .toString()
    }

    /** @throws InputException when the JSON is not valid transfer data. */
    fun fromJson(json: String): TransferData {
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            throw InputException(InputError.InvalidTransfer)
        }
        val version = root.optInt("v", -1)
        requireInput(version >= 1) { InputError.InvalidTransfer }
        requireInput(version <= VERSION) { InputError.TransferTooNew }
        return try {
            val account = root.getJSONObject("account")
            val secret = account.getString("secret")
            Base32.decode(secret) // validates
            val targetsJson = root.optJSONArray("targets") ?: JSONArray()
            val targets = List(targetsJson.length()) { i ->
                val o = targetsJson.getJSONObject(i)
                val parsed = HostInput.parse(o.getString("host"), o.optInt("port", LauncherTarget.DEFAULT_PORT)).getOrThrow()
                LauncherTarget(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    name = o.optString("name"),
                    host = parsed.host,
                    port = parsed.port,
                )
            }.distinctBy { it.id }
            val settings = root.optJSONObject("settings") ?: JSONObject()
            TransferData(
                account = AccountSetup(
                    secret = Base32.normalize(secret),
                    accountName = account.optString("name"),
                    issuer = account.optString("issuer"),
                ),
                targets = targets,
                autoSend = settings.optBooleanOrNull("autoSend"),
                closeAfterSend = settings.optBooleanOrNull("closeAfterSend"),
                checkClock = settings.optBooleanOrNull("checkClock"),
            )
        } catch (e: JSONException) {
            throw InputException(InputError.InvalidTransfer)
        } catch (e: InputException) {
            throw InputException(InputError.InvalidTransfer)
        }
    }

    fun isQr(text: String): Boolean = text.trim().startsWith(QR_PREFIX, ignoreCase = true)

    fun toQr(data: TransferData): String =
        QR_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(toJson(data).toByteArray(Charsets.UTF_8))

    /** @throws InputException when [text] is not a valid transfer QR code. */
    fun fromQr(text: String): TransferData {
        val trimmed = text.trim()
        requireInput(isQr(trimmed)) { InputError.InvalidTransfer }
        val json = try {
            String(Base64.getUrlDecoder().decode(trimmed.substring(QR_PREFIX.length)), Charsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            throw InputException(InputError.InvalidTransfer)
        }
        return fromJson(json)
    }

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? = if (has(key)) optBoolean(key) else null
}
