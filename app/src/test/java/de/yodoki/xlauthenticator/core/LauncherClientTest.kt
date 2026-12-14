package de.yodoki.xlauthenticator.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class LauncherClientTest {
    /** Mimics XIVLauncher's OtpListener: read the request, answer with "\n" line endings, keep path. */
    private fun fakeLauncher(answer: Boolean = true, onPath: (String) -> Unit = {}): ServerSocket {
        val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    server.accept().use { client ->
                        val buf = ByteArray(1024)
                        val n = client.getInputStream().read(buf)
                        val req = String(buf, 0, n)
                        onPath(req.substringAfter("GET ").substringBefore(" HTTP"))
                        if (answer) {
                            val body = "{\"app\":\"XIVLauncher\", \"version\":\"legacy-1.2.3\"}"
                            client.getOutputStream().write(
                                "HTTP/1.1 200 OK\nContent-Type: application/json\nContent-Length: ${body.length}\n\n$body"
                                    .toByteArray()
                            )
                        } else {
                            Thread.sleep(5_000)
                        }
                    }
                }
            }
        }
        return server
    }

    private fun target(port: Int) = LauncherTarget(name = "t", host = "127.0.0.1", port = port)

    @Test
    fun deliversOtpAndReadsVersion() = runBlocking {
        var path = ""
        fakeLauncher { path = it }.use { server ->
            val outcome = LauncherClient().sendOtp(target(server.localPort), "123456")
            assertEquals(SendOutcome.Delivered("legacy-1.2.3"), outcome)
            assertEquals("/ffxivlauncher/123456", path)
        }
    }

    @Test
    fun closedPortIsReportedAsPortClosed() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        assertEquals(SendOutcome.PortClosed, LauncherClient().probe(target(port)))
    }

    @Test
    fun silentServerTimesOut() = runBlocking {
        fakeLauncher(answer = false).use { server ->
            val start = System.currentTimeMillis()
            val outcome = LauncherClient(connectTimeoutMillis = 500, readTimeoutMillis = 500).probe(target(server.localPort))
            assertEquals(SendOutcome.Timeout, outcome)
            assertTrue(System.currentTimeMillis() - start < 2_500)
        }
    }

    @Test
    fun sendsToAllTargetsInParallel() = runBlocking {
        fakeLauncher().use { good ->
            val closedPort = ServerSocket(0).use { it.localPort }
            val a = target(good.localPort)
            val b = target(closedPort)
            val results = LauncherClient().sendOtpToAll(listOf(a, b), "654321")
            assertTrue(results.getValue(a.id).isSuccess)
            assertEquals(SendOutcome.PortClosed, results.getValue(b.id))
        }
    }

    @Test
    fun emptyAnswerIsNoResponse() {
        assertEquals(SendOutcome.NoResponse, LauncherClient.parseResponse(""))
    }

    @Test
    fun foreignServiceIsDetected() {
        assertEquals(SendOutcome.NotXivLauncher, LauncherClient.parseResponse("HTTP/1.0 404 Not Found\r\n\r\n"))
    }
}
