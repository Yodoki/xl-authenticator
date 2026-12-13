package de.yodoki.xlauthenticator.core

import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Compares the phone clock with a server's HTTP `Date` header. Square Enix only accepts the
 * code of the current 30-second window, so a clock that is off by a few seconds already breaks logins.
 */
object ClockCheck {
    /** Deviation from which the app warns and compensates. */
    const val WARN_THRESHOLD_MILLIS = 5_000L

    /** Small, fast endpoint Android itself uses for connectivity checks. */
    const val DEFAULT_URL = "https://connectivitycheck.gstatic.com/generate_204"

    /**
     * @return server time minus phone time in milliseconds (positive: the phone is behind),
     * or null if the header cannot be parsed.
     */
    fun offsetMillis(dateHeader: String?, requestStartMillis: Long, responseMillis: Long): Long? {
        if (dateHeader.isNullOrBlank()) return null
        val server = runCatching {
            ZonedDateTime.parse(dateHeader.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrNull() ?: return null
        // The header has whole seconds only; assume the middle of that second and of the round trip.
        val localMidpoint = (requestStartMillis + responseMillis) / 2
        return server + 500 - localMidpoint
    }

    fun isSignificant(offsetMillis: Long) = kotlin.math.abs(offsetMillis) >= WARN_THRESHOLD_MILLIS

    /** Blocking network call; run it on an IO dispatcher. Returns null on any failure. */
    fun measure(url: String = DEFAULT_URL, clock: () -> Long = System::currentTimeMillis): Long? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "HEAD"
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.useCaches = false
            val start = clock()
            connection.connect()
            val date = connection.getHeaderField("Date")
            val end = clock()
            offsetMillis(date, start, end)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
