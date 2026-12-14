package de.yodoki.xlauthenticator

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the stack trace of the last crash in the app's private storage, so the user can copy it
 * after the next start. Nothing is sent anywhere.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val header = "XL Authenticator ${BuildConfigInfo.versionName(app)} · Android ${Build.VERSION.RELEASE} " +
                    "(API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\nThread: ${thread.name}\n\n"
                File(app.filesDir, FILE).writeText(header + trace.take(MAX_CHARS))
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The last crash report, if any. */
    fun read(context: Context): String? =
        runCatching { File(context.filesDir, FILE).takeIf { it.exists() }?.readText() }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    private const val MAX_CHARS = 20_000
}
