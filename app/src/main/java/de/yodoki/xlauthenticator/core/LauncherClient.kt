package de.yodoki.xlauthenticator.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** What happened when talking to one launcher. */
sealed interface SendOutcome {
    /** The launcher answered. For an OTP request this means it received the code. */
    data class Delivered(val launcherVersion: String?) : SendOutcome
    /** Host reachable, but nothing listens on the port: the OTP dialog is not open (or the option is off). */
    data object PortClosed : SendOutcome
    /** No answer within the timeout: PC off, wrong address, firewall or VPN down. */
    data object Timeout : SendOutcome
    data object UnknownHost : SendOutcome
    data object Unreachable : SendOutcome
    /** Connected and sent, but the answer did not come from XIVLauncher. */
    data object NotXivLauncher : SendOutcome
    /** Connected and sent, but the connection closed without any answer. */
    data object NoResponse : SendOutcome
    data class Failed(val message: String) : SendOutcome

    val isSuccess: Boolean get() = this is Delivered
}

/**
 * Speaks XIVLauncher's tiny OTP protocol over a raw socket:
 * `GET /ffxivlauncher/<otp> HTTP/1.1`. The launcher always answers with a small JSON
 * (`{"app":"XIVLauncher","version":"…"}`) and only listens while its OTP dialog is open.
 * A raw socket is used because the launcher's HTTP response is not strictly valid HTTP.
 */
class LauncherClient(
    private val connectTimeoutMillis: Int = 3_000,
    private val readTimeoutMillis: Int = 2_000,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    // Blocking work runs detached, so a hanging DNS lookup can never hold up the result.
    private val blockingScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    suspend fun sendOtp(target: LauncherTarget, otp: String): SendOutcome {
        require(otp.length == 6 && otp.all { it.isDigit() }) { "OTP must be 6 digits" }
        return request(target, "/ffxivlauncher/$otp")
    }

    /** Connection test that does not submit a code. Only works while the OTP dialog is open. */
    suspend fun probe(target: LauncherTarget): SendOutcome = request(target, "/")

    suspend fun sendOtpToAll(targets: List<LauncherTarget>, otp: String): Map<String, SendOutcome> =
        coroutineScope {
            targets.map { t -> async { t.id to sendOtp(t, otp) } }.awaitAll().toMap()
        }

    private suspend fun request(target: LauncherTarget, path: String): SendOutcome {
        val socket = Socket()
        val job = blockingScope.async { blockingRequest(socket, target, path) }
        val overall = (connectTimeoutMillis + readTimeoutMillis + 500).toLong()
        return try {
            withTimeoutOrNull(overall) { job.await() } ?: SendOutcome.Timeout
        } finally {
            if (!job.isCompleted) runCatching { socket.close() }
        }
    }

    private fun blockingRequest(socket: Socket, target: LauncherTarget, path: String): SendOutcome = try {
        socket.use { s ->
            s.connect(InetSocketAddress(target.host, target.port), connectTimeoutMillis)
            s.soTimeout = readTimeoutMillis
            val hostHeader = target.address
            val request = "GET $path HTTP/1.1\r\nHost: $hostHeader\r\nUser-Agent: XL-Authenticator\r\n" +
                "Connection: close\r\n\r\n"
            s.getOutputStream().apply { write(request.toByteArray(Charsets.US_ASCII)); flush() }
            val response = readResponse(s)
            parseResponse(response)
        }
    } catch (e: UnknownHostException) {
        SendOutcome.UnknownHost
    } catch (e: NoRouteToHostException) {
        SendOutcome.Unreachable
    } catch (e: SocketTimeoutException) {
        SendOutcome.Timeout
    } catch (e: ConnectException) {
        val msg = e.message.orEmpty()
        when {
            "EHOSTUNREACH" in msg || "ENETUNREACH" in msg -> SendOutcome.Unreachable
            "ETIMEDOUT" in msg -> SendOutcome.Timeout
            else -> SendOutcome.PortClosed
        }
    } catch (e: IOException) {
        SendOutcome.Failed(e.message ?: e.javaClass.simpleName)
    }

    private fun readResponse(socket: Socket): String {
        val input = socket.getInputStream()
        val buffer = ByteArray(1024)
        val sb = StringBuilder()
        try {
            while (sb.length < 8192) {
                val n = input.read(buffer)
                if (n < 0) break
                sb.append(String(buffer, 0, n, Charsets.UTF_8))
                if (looksComplete(sb)) break
            }
        } catch (e: SocketTimeoutException) {
            if (sb.isEmpty()) throw e
        } catch (e: IOException) {
            // Connection reset after the answer was written still counts as an answer.
            if (sb.isEmpty()) throw e
        }
        return sb.toString()
    }

    private fun looksComplete(sb: CharSequence): Boolean {
        val bodyStart = sb.indexOf("{")
        return bodyStart >= 0 && sb.indexOf("}", bodyStart) > 0
    }

    companion object {
        private val versionRegex = Regex("\"version\"\\s*:\\s*\"([^\"]*)\"")

        internal fun parseResponse(response: String): SendOutcome = when {
            response.isEmpty() -> SendOutcome.NoResponse
            response.contains("XIVLauncher") ->
                SendOutcome.Delivered(versionRegex.find(response)?.groupValues?.get(1))
            else -> SendOutcome.NotXivLauncher
        }
    }
}
