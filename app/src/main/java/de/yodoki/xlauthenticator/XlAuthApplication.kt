package de.yodoki.xlauthenticator

import android.app.Application
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import de.yodoki.xlauthenticator.core.LauncherClient
import de.yodoki.xlauthenticator.data.OtpService
import de.yodoki.xlauthenticator.data.SecretStore
import de.yodoki.xlauthenticator.data.SettingsRepository

class XlAuthApplication : Application() {
    val secretStore by lazy { SecretStore(this) }
    val settingsRepository by lazy { SettingsRepository(this) }
    val launcherClient by lazy { LauncherClient() }
    val otpService by lazy { OtpService(this, settingsRepository, launcherClient) }

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        publishShortcuts()
    }

    /** Long-press on the app icon → "Settings": opens the app without auto-sending or auto-closing. */
    private fun publishShortcuts() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val shortcut = ShortcutInfoCompat.Builder(this, "settings")
            .setShortLabel(getString(R.string.shortcut_settings))
            .setLongLabel(getString(R.string.shortcut_settings_long))
            .setIcon(IconCompat.createWithResource(this, R.drawable.ic_shortcut_settings))
            .setIntent(intent)
            .build()
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(this, listOf(shortcut)) }
    }
}
