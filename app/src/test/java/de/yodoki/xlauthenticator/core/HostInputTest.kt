package de.yodoki.xlauthenticator.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostInputTest {
    private fun ok(input: String) = HostInput.parse(input).getOrThrow()

    @Test
    fun acceptsCommonForms() {
        assertEquals(HostInput.Parsed("192.168.178.20", 4646), ok(" 192.168.178.20 "))
        assertEquals(HostInput.Parsed("gaming-pc", 4646), ok("gaming-pc"))
        assertEquals(HostInput.Parsed("vm.tail1234.ts.net", 4646), ok("vm.tail1234.ts.net."))
        assertEquals(HostInput.Parsed("100.64.1.2", 14646), ok("100.64.1.2:14646"))
        assertEquals(HostInput.Parsed("192.168.0.5", 4646), ok("http://192.168.0.5:4646/ffxivlauncher/"))
        assertEquals(HostInput.Parsed("fd7a:115c::1", 4646), ok("[fd7a:115c::1]:4646"))
        assertEquals(HostInput.Parsed("fe80::1%wlan0", 4646), ok("fe80::1%wlan0"))
    }

    @Test
    fun rejectsInvalid() {
        assertTrue(HostInput.parse("").isFailure)
        assertTrue(HostInput.parse("192.168.1.300").isFailure)
        assertTrue(HostInput.parse("my pc").isFailure)
        assertTrue(HostInput.parse("pc:99999").isFailure)
        assertTrue(HostInput.parse("pc_name").isFailure)
        assertEquals(
            InputError.InvalidIpv4,
            (HostInput.parse("10.0.0.256").exceptionOrNull() as InputException).error,
        )
    }
}
