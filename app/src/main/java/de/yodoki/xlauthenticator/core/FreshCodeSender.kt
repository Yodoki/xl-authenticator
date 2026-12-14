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
    private val retryDelayMillis: Long = 400L,
    private val elapsed: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    /**
     * @param patienceMillis how long to keep trying while no launcher is listening yet. XIVLauncher
     * opens its port only a moment after the OTP dialog appears, so a send right away would
     * otherwise fail. 0 sends once.
     * @param onWaitingForLauncher true while retrying because no launcher answered yet.
     */
    suspend fun send(
        totp: Totp,
        targets: List<LauncherTarget>,
        clock: () -> Long,
        onWaiting: (Boolean) -> Unit = {},
        patienceMillis: Long = 0L,
        onWaitingForLauncher: (Boolean) -> Unit = {},
    ): Map<String, SendOutcome> {
        val deadline = elapsed() + patienceMillis
        var results = sendOnce(totp, targets, clock, onWaiting)
        try {
            while (results.values.none { it.isSuccess } && elapsed() < deadline) {
                val retry = targets.filter { results[it.id]?.isWorthRetrying == true }
                if (retry.isEmpty()) break
                onWaitingForLauncher(true)
                delay(retryDelayMillis)
                results = results + sendOnce(totp, retry, clock, onWaiting)
            }
        } finally {
            onWaitingForLauncher(false)
        }
        return results
    }

    private suspend fun sendOnce(
        totp: Totp,
        targets: List<LauncherTarget>,
        clock: () -> Long,
        onWaiting: (Boolean) -> Unit,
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

/**
 * Outcomes that can turn into a delivery a moment later: the launcher's OTP dialog is open but
 * its port is not listening yet. Windows' firewall may drop instead of refuse, so a timeout counts too.
 */
val SendOutcome.isWorthRetrying: Boolean
    get() = this == SendOutcome.PortClosed || this == SendOutcome.Timeout || this == SendOutcome.NoResponse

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
