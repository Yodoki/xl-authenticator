package de.yodoki.xlauthenticator.core

import kotlinx.coroutines.delay

/**
 * Sends a code that is still valid long enough to reach Square Enix: if the current one runs
 * out within [minRemainingMillis], waits for the next window first. Square Enix does not accept
 * the previous window's code.
 */
class FreshCodeSender(
    private val client: LauncherClient,
    private val minRemainingMillis: Long = 2_000L,
) {
    suspend fun send(
        totp: Totp,
        targets: List<LauncherTarget>,
        clock: () -> Long,
        onWaiting: (Boolean) -> Unit = {},
    ): Map<String, SendOutcome> {
        val window = totp.windowAt(clock())
        if (window.remainingMillis < minRemainingMillis) {
            onWaiting(true)
            delay(window.remainingMillis + 150)
            onWaiting(false)
        }
        return client.sendOtpToAll(targets, totp.codeAt(clock()))
    }
}

/** One short line describing a whole send, e.g. for the widget. */
fun summarize(targets: List<LauncherTarget>, results: Map<String, SendOutcome>): String {
    val delivered = targets.filter { results[it.id]?.isSuccess == true }
    return when {
        delivered.isNotEmpty() -> "Zugestellt: " + delivered.joinToString(", ") { it.name.ifBlank { it.host } }
        results.values.any { it == SendOutcome.PortClosed } -> "Launcher wartet nicht. OTP-Fenster offen?"
        results.values.any { it == SendOutcome.UnknownHost } -> "Hostname nicht gefunden. VPN verbunden?"
        else -> "Kein Launcher erreichbar"
    }
}
