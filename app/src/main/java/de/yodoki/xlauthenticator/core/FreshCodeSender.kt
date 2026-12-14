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

/** Overall result of one send, e.g. for the widget's status line. */
sealed interface SendSummary {
    data class Delivered(val targetNames: List<String>) : SendSummary
    data object LauncherNotWaiting : SendSummary
    data object HostNotFound : SendSummary
    data object NothingReachable : SendSummary
}

fun summarize(targets: List<LauncherTarget>, results: Map<String, SendOutcome>): SendSummary {
    val delivered = targets.filter { results[it.id]?.isSuccess == true }
    return when {
        delivered.isNotEmpty() -> SendSummary.Delivered(delivered.map { it.name.ifBlank { it.host } })
        results.values.any { it == SendOutcome.PortClosed } -> SendSummary.LauncherNotWaiting
        results.values.any { it == SendOutcome.UnknownHost } -> SendSummary.HostNotFound
        else -> SendSummary.NothingReachable
    }
}
