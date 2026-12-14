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
     * @return the parsed host, or a failure holding an [InputException].
     */
    fun parse(raw: String, defaultPort: Int = LauncherTarget.DEFAULT_PORT): Result<Parsed> = runCatching {
        var text = raw.trim()
        requireInput(text.isNotEmpty()) { InputError.EmptyHost }
        text = text.substringAfter("://")
        var host: String
        var port = defaultPort
        if (text.startsWith("[")) {
            val end = text.indexOf(']')
            requireInput(end > 0) { InputError.MissingBracket }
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
        requireInput(host.isNotEmpty()) { InputError.EmptyHost }
        when {
            host.contains(':') -> requireInput(host.all { it.isLetterOrDigit() || it in ":.%" }) { InputError.InvalidIpv6 }
            ipv4.matches(host) -> requireInput(host.split('.').all { it.toInt() in 0..255 }) { InputError.InvalidIpv4 }
            else -> requireInput(host.length <= 253 && host.split('.').all { hostnameLabel.matches(it) }) {
                InputError.InvalidHostname
            }
        }
        Parsed(host, port)
    }

    private fun parsePort(text: String): Int {
        val port = text.toIntOrNull()
        if (port == null || port !in 1..65535) throw InputException(InputError.InvalidPort)
        return port
    }
}
