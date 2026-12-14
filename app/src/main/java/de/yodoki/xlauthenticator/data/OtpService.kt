package de.yodoki.xlauthenticator.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import de.yodoki.xlauthenticator.core.ClockCheck
import de.yodoki.xlauthenticator.core.FreshCodeSender
import de.yodoki.xlauthenticator.core.LauncherClient
import de.yodoki.xlauthenticator.core.LauncherTarget
import de.yodoki.xlauthenticator.core.SendOutcome
import de.yodoki.xlauthenticator.core.Totp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

enum class NetworkKind { Lan, Vpn, MobileOnly, None }

/** Sending and clock logic shared by the app and the home-screen widget. */
class OtpService(
    private val context: Context,
    private val settings: SettingsRepository,
    client: LauncherClient,
) {
    private val sender = FreshCodeSender(client)

    /** Phone time corrected by the last measured offset, if it was significant. */
    fun correctedClock(settings: AppSettings): () -> Long {
        val offset = if (settings.checkClock && ClockCheck.isSignificant(settings.clockOffsetMillis)) {
            settings.clockOffsetMillis
        } else {
            0L
        }
        return { System.currentTimeMillis() + offset }
    }

    suspend fun send(
        totp: Totp,
        targets: List<LauncherTarget>,
        onWaiting: (Boolean) -> Unit = {},
        patienceMillis: Long = 0L,
        onWaitingForLauncher: (Boolean) -> Unit = {},
    ): Map<String, SendOutcome> {
        val current = settings.settings.first()
        val results = sender.send(totp, targets, correctedClock(current), onWaiting, patienceMillis, onWaitingForLauncher)
        if (!current.firstDeliveryDone && results.values.any { it.isSuccess }) settings.markFirstDelivery()
        return results
    }

    /** Measures the clock offset at most every [maxAgeMillis]; returns the stored or new offset. */
    suspend fun refreshClockOffset(maxAgeMillis: Long = 6 * 60 * 60 * 1000L, force: Boolean = false): Long? {
        val current = settings.settings.first()
        if (!current.checkClock) return null
        val now = System.currentTimeMillis()
        if (!force && current.clockCheckedAtMillis > 0 && now - current.clockCheckedAtMillis in 0..maxAgeMillis) {
            return current.clockOffsetMillis
        }
        val offset = withContext(Dispatchers.IO) { ClockCheck.measure() } ?: return null
        settings.setClockOffset(offset, System.currentTimeMillis())
        return offset
    }

    fun networkKind(): NetworkKind {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return NetworkKind.None
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return NetworkKind.None
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkKind.Vpn
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkKind.Lan
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.MobileOnly
            else -> NetworkKind.None
        }
    }
}
