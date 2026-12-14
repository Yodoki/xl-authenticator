package de.yodoki.xlauthenticator.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import de.yodoki.xlauthenticator.MainActivity
import de.yodoki.xlauthenticator.R
import de.yodoki.xlauthenticator.XlAuthApplication
import de.yodoki.xlauthenticator.core.Totp
import de.yodoki.xlauthenticator.core.summarize
import de.yodoki.xlauthenticator.ui.summaryText
import de.yodoki.xlauthenticator.data.AppSettings
import de.yodoki.xlauthenticator.data.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.DateFormat
import java.util.Date

/**
 * Home-screen widget: one tap sends the current code to all targets without opening the app.
 * With the app lock enabled, a tap opens the app instead, which asks for unlock and then sends.
 */
class SendWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                val settings = app(context).settingsRepository.settings.first()
                render(context, ids, statusFor(context, settings), settings)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SEND) {
            super.onReceive(context, intent)
            return
        }
        val pending = goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(9_000) { send(context) }
                    ?: renderAll(context, context.getString(R.string.widget_ready))
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun send(context: Context) {
        val app = app(context)
        val settings = app.settingsRepository.settings.first()
        val account = (app.secretStore.load() as? SecretStore.LoadResult.Loaded)?.account
        if (account == null || settings.targets.isEmpty() || settings.appLock) {
            renderAll(context, statusFor(context, settings, account != null))
            return
        }
        renderAll(context, context.getString(R.string.widget_sending))
        var shownWaiting = false
        // A widget broadcast may only run ~10 s, so it waits less for the launcher than the app does.
        val results = app.otpService.send(Totp.fromBase32(account.secret), settings.targets, patienceMillis = WIDGET_PATIENCE_MILLIS) { waiting ->
            if (waiting && !shownWaiting) {
                shownWaiting = true
                scope.launch { renderAll(context, context.getString(R.string.send_waiting_launcher)) }
            }
        }
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        renderAll(context, "$time · ${summaryText(context, summarize(settings.targets, results))}")
    }

    private fun statusFor(context: Context, settings: AppSettings, hasAccount: Boolean = true): String = when {
        !hasAccount || settings.targets.isEmpty() -> context.getString(R.string.widget_setup)
        settings.appLock -> context.getString(R.string.widget_locked)
        else -> context.getString(R.string.widget_ready)
    }

    companion object {
        private const val ACTION_SEND = "de.yodoki.xlauthenticator.widget.SEND"
        private const val WIDGET_PATIENCE_MILLIS = 4_000L
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private fun app(context: Context) = context.applicationContext as XlAuthApplication

        /** Re-renders all widgets, e.g. after the app lock or the targets changed. */
        fun refresh(context: Context) {
            scope.launch {
                val settings = app(context).settingsRepository.settings.first()
                val status = when {
                    settings.targets.isEmpty() -> context.getString(R.string.widget_setup)
                    settings.appLock -> context.getString(R.string.widget_locked)
                    else -> context.getString(R.string.widget_ready)
                }
                renderAll(context, status, settings)
            }
        }

        private suspend fun renderAll(context: Context, status: String, settings: AppSettings? = null) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SendWidgetProvider::class.java))
            if (ids.isEmpty()) return
            render(context, ids, status, settings ?: app(context).settingsRepository.settings.first())
        }

        private fun render(context: Context, ids: IntArray, status: String, settings: AppSettings) {
            val click = if (settings.appLock || settings.targets.isEmpty()) {
                // Opening an activity from a widget tap is allowed; the app unlocks and then sends.
                val intent = Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_SEND)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            } else {
                val intent = Intent(context, SendWidgetProvider::class.java).setAction(ACTION_SEND)
                PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            val views = RemoteViews(context.packageName, R.layout.widget_send).apply {
                setTextViewText(R.id.widget_status, status)
                setOnClickPendingIntent(R.id.widget_root, click)
            }
            AppWidgetManager.getInstance(context).updateAppWidget(ids, views)
        }
    }
}
