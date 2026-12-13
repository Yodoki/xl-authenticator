package de.yodoki.xlauthenticator.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
)

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private val targetsKey = stringPreferencesKey("targets")
    private val autoSendKey = booleanPreferencesKey("auto_send")
    private val closeKey = booleanPreferencesKey("close_after_send")

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            targets = decodeTargets(p[targetsKey]),
            autoSend = p[autoSendKey] ?: true,
            closeAfterSend = p[closeKey] ?: false,
        )
    }

    suspend fun setAutoSend(value: Boolean) = context.dataStore.edit { it[autoSendKey] = value }
    suspend fun setCloseAfterSend(value: Boolean) = context.dataStore.edit { it[closeKey] = value }

    suspend fun upsertTarget(target: LauncherTarget) = context.dataStore.edit { p ->
        val list = decodeTargets(p[targetsKey]).toMutableList()
        val index = list.indexOfFirst { it.id == target.id }
        if (index >= 0) list[index] = target else list += target
        p[targetsKey] = encodeTargets(list)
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
