package de.yodoki.xlauthenticator.core

import java.util.UUID

/** A PC/VM running XIVLauncher that should receive the OTP. */
data class LauncherTarget(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val host: String,
    val port: Int = DEFAULT_PORT,
) {
    val address: String get() = if (host.contains(':')) "[$host]:$port" else "$host:$port"

    companion object {
        const val DEFAULT_PORT = 4646
    }
}

/** Validates and normalises what the user types as a target address. */
object HostInput {
    data class Parsed(val host: String, val port: Int)

    private val hostnameLabel = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$")
    private val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    /**
     * Accepts `192.168.1.20`, `gaming-pc`, `vm.tail1234.ts.net`, `100.101.102.103:4646`,
     * `[fd7a::1]:4646`, a raw IPv6 address, and tolerates a pasted `http://` prefix or path.
     * @return the parsed host or a user-facing error message.
     */
    fun parse(raw: String, defaultPort: Int = LauncherTarget.DEFAULT_PORT): Result<Parsed> = runCatching {
        var text = raw.trim()
        require(text.isNotEmpty()) { "Bitte eine IP-Adresse oder einen Hostnamen eingeben" }
        text = text.substringAfter("://")
        var host: String
        var port = defaultPort
        if (text.startsWith("[")) {
            val end = text.indexOf(']')
            require(end > 0) { "IPv6-Adresse: schließende Klammer fehlt" }
            host = text.substring(1, end)
            val rest = text.substring(end + 1).substringBefore('/')
            if (rest.startsWith(":")) port = parsePort(rest.drop(1))
        } else if (text.count { it == ':' } >= 2) {
            host = text.substringBefore('/') // bare IPv6 without port
        } else {
            text = text.substringBefore('/')
            host = text.substringBefore(':')
            if (text.contains(':')) port = parsePort(text.substringAfter(':'))
        }
        host = host.trim().trimEnd('.')
        require(host.isNotEmpty()) { "Bitte eine IP-Adresse oder einen Hostnamen eingeben" }
        when {
            host.contains(':') -> require(host.all { it.isLetterOrDigit() || it in ":.%" }) {
                "Ungültige IPv6-Adresse"
            }
            ipv4.matches(host) -> require(host.split('.').all { it.toInt() in 0..255 }) {
                "Ungültige IPv4-Adresse (jeder Teil muss zwischen 0 und 255 liegen)"
            }
            else -> require(host.length <= 253 && host.split('.').all { hostnameLabel.matches(it) }) {
                "Ungültiger Hostname. Erlaubt sind Buchstaben, Ziffern, Bindestriche und Punkte"
            }
        }
        Parsed(host, port)
    }

    private fun parsePort(text: String): Int {
        val port = text.toIntOrNull()
        require(port != null && port in 1..65535) { "Ungültiger Port" }
        return port
    }
}
