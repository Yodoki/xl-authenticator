package de.yodoki.xlauthenticator.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TransferTest {
    private val data = TransferData(
        account = AccountSetup("JBSWY3DPEHPK3PXP", "chris123", "Square Enix ID"),
        targets = listOf(
            LauncherTarget(id = "a", name = "Büro-PC", host = "192.168.178.20"),
            LauncherTarget(id = "b", name = "VM", host = "fd7a::1", port = 4647),
        ),
        autoSend = false,
        closeAfterSend = true,
        checkClock = true,
    )

    @Test
    fun qrRoundTrip() {
        val qr = TransferCodec.toQr(data)
        assertTrue(qr.startsWith(TransferCodec.QR_PREFIX))
        assertTrue(qr.all { it.code < 128 })
        assertTrue(TransferCodec.isQr(qr))
        assertEquals(data, TransferCodec.fromQr(qr))
    }

    @Test
    fun jsonRoundTripWithoutSettings() {
        val plain = data.copy(autoSend = null, closeAfterSend = null, checkClock = null, targets = emptyList())
        val back = TransferCodec.fromJson(TransferCodec.toJson(plain))
        assertEquals(plain, back)
        assertNull(back.autoSend)
    }

    @Test
    fun otpauthIsNotATransferCode() {
        assertFalse(TransferCodec.isQr("otpauth://totp/x?secret=JBSWY3DP"))
    }

    @Test
    fun rejectsGarbage() {
        expect(InputError.InvalidTransfer) { TransferCodec.fromQr("xlauth-transfer:!!!") }
        expect(InputError.InvalidTransfer) { TransferCodec.fromJson("{\"v\":1}") }
        expect(InputError.InvalidTransfer) {
            TransferCodec.fromJson("{\"v\":1,\"account\":{\"secret\":\"0189\"}}")
        }
        expect(InputError.InvalidTransfer) {
            TransferCodec.fromJson("{\"v\":1,\"account\":{\"secret\":\"JBSWY3DP\"},\"targets\":[{\"host\":\"bad host!\"}]}")
        }
    }

    @Test
    fun rejectsNewerVersion() {
        expect(InputError.TransferTooNew) { TransferCodec.fromJson("{\"v\":99}") }
    }

    private fun expect(error: InputError, block: () -> Unit) {
        try {
            block()
            fail("expected $error")
        } catch (e: InputException) {
            assertEquals(error, e.error)
        }
    }
}
