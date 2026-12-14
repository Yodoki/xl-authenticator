package de.yodoki.xlauthenticator.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.yodoki.xlauthenticator.core.LauncherTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class AppSettings(
    val targets: List<LauncherTarget> = emptyList(),
    /** Send the current code to all targets as soon as the app opens. */
    val autoSend: Boolean = true,
    /** Close the app after at least one launcher confirmed receipt. */
    val closeAfterSend: Boolean = false,
    /** Ask for fingerprint/device PIN before showing or sending codes. */
    val appLock: Boolean = false,
    /** Compare the phone clock with an internet time source. */
    val checkClock: Boolean = true,
    /** Last measured server-minus-phone offset and when it was measured. */
    val clockOffsetMillis: Long = 0,
    val clockCheckedAtMillis: Long = 0,
    /** Set after the first confirmed delivery; hides the getting-started card. */
    val firstDeliveryDone: Boolean = false,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private val targetsKey = stringPreferencesKey("targets")
    private val autoSendKey = booleanPreferencesKey("auto_send")
    private val closeKey = booleanPreferencesKey("close_after_send")
    private val lockKey = booleanPreferencesKey("app_lock")
    private val checkClockKey = booleanPreferencesKey("check_clock")
    private val clockOffsetKey = longPreferencesKey("clock_offset")
    private val clockCheckedKey = longPreferencesKey("clock_checked_at")
    private val firstDeliveryKey = booleanPreferencesKey("first_delivery_done")

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            targets = decodeTargets(p[targetsKey]),
            autoSend = p[autoSendKey] ?: true,
            closeAfterSend = p[closeKey] ?: false,
            appLock = p[lockKey] ?: false,
            checkClock = p[checkClockKey] ?: true,
            clockOffsetMillis = p[clockOffsetKey] ?: 0,
            clockCheckedAtMillis = p[clockCheckedKey] ?: 0,
            firstDeliveryDone = p[firstDeliveryKey] ?: false,
        )
    }

    suspend fun setAutoSend(value: Boolean) = context.dataStore.edit { it[autoSendKey] = value }
    suspend fun setCloseAfterSend(value: Boolean) = context.dataStore.edit { it[closeKey] = value }

    suspend fun setAppLock(value: Boolean) = context.dataStore.edit { it[lockKey] = value }
    suspend fun setCheckClock(value: Boolean) = context.dataStore.edit {
        it[checkClockKey] = value
        if (!value) {
            it[clockOffsetKey] = 0
            it[clockCheckedKey] = 0
        }
    }
    suspend fun setClockOffset(offsetMillis: Long, atMillis: Long) = context.dataStore.edit {
        it[clockOffsetKey] = offsetMillis
        it[clockCheckedKey] = atMillis
    }
    suspend fun markFirstDelivery() = context.dataStore.edit { it[firstDeliveryKey] = true }

    /** Moves a target up (delta -1) or down (delta +1) in the list. */
    suspend fun moveTarget(id: String, delta: Int) = context.dataStore.edit { p ->
        val list = decodeTargets(p[targetsKey]).toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return@edit
        list.add(to, list.removeAt(from))
        p[targetsKey] = encodeTargets(list)
    }

    suspend fun upsertTarget(target: LauncherTarget) = context.dataStore.edit { p ->
        val list = decodeTargets(p[targetsKey]).toMutableList()
        val index = list.indexOfFirst { it.id == target.id }
        if (index >= 0) list[index] = target else list += target
        p[targetsKey] = encodeTargets(list)
    }

    /** Replaces all targets and, where given, the behavior switches (used by transfer and backup import). */
    suspend fun applyTransfer(
        targets: List<LauncherTarget>,
        autoSend: Boolean?,
        closeAfterSend: Boolean?,
        checkClock: Boolean?,
    ) = context.dataStore.edit { p ->
        p[targetsKey] = encodeTargets(targets)
        autoSend?.let { p[autoSendKey] = it }
        closeAfterSend?.let { p[closeKey] = it }
        checkClock?.let { p[checkClockKey] = it }
    }

    suspend fun deleteTarget(id: String) = context.dataStore.edit { p ->
        p[targetsKey] = encodeTargets(decodeTargets(p[targetsKey]).filterNot { it.id == id })
    }

    private fun encodeTargets(targets: List<LauncherTarget>): String = JSONArray().apply {
        targets.forEach {
            put(JSONObject().put("id", it.id).put("name", it.name).put("host", it.host).put("port", it.port))
        }
    }.toString()

    private fun decodeTargets(json: String?): List<LauncherTarget> {
        if (json.isNullOrEmpty()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                LauncherTarget(
                    id = o.getString("id"),
                    name = o.optString("name"),
                    host = o.getString("host"),
                    port = o.optInt("port", LauncherTarget.DEFAULT_PORT),
                )
            }
        }.getOrDefault(emptyList())
    }
}
