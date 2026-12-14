package de.yodoki.xlauthenticator.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupFileTest {
    private val payload = "{\"hello\":\"wörld\"}"
    // The minimum accepted count keeps the tests fast; the app uses DEFAULT_ITERATIONS.
    private val iterations = 100_000

    @Test
    fun roundTrip() {
        val file = BackupFile.encrypt(payload, "correct horse".toCharArray(), iterations)
        assertTrue(BackupFile.looksLikeBackup(file))
        assertFalse(file.contains("wörld"))
        assertEquals(payload, BackupFile.decrypt(file, "correct horse".toCharArray()))
    }

    @Test
    fun sameInputGivesDifferentFiles() {
        val a = BackupFile.encrypt(payload, "password1".toCharArray(), iterations)
        val b = BackupFile.encrypt(payload, "password1".toCharArray(), iterations)
        assertNotEquals(JSONObject(a).getString("salt"), JSONObject(b).getString("salt"))
        assertNotEquals(JSONObject(a).getString("data"), JSONObject(b).getString("data"))
    }

    @Test
    fun wrongPassword() {
        val file = BackupFile.encrypt(payload, "password1".toCharArray(), iterations)
        expect(InputError.WrongPassword) { BackupFile.decrypt(file, "password2".toCharArray()) }
    }

    @Test
    fun tamperedHeaderFails() {
        val file = JSONObject(BackupFile.encrypt(payload, "password1".toCharArray(), iterations))
        file.put("iterations", iterations + 1)
        expect(InputError.WrongPassword) { BackupFile.decrypt(file.toString(), "password1".toCharArray()) }
    }

    @Test
    fun rejectsOtherFiles() {
        assertFalse(BackupFile.looksLikeBackup("not json"))
        expect(InputError.NotABackup) { BackupFile.decrypt("not json", "x".toCharArray()) }
        expect(InputError.NotABackup) { BackupFile.decrypt("{\"format\":\"other\"}", "x".toCharArray()) }
        val tooFew = JSONObject(BackupFile.encrypt(payload, "password1".toCharArray(), iterations)).put("iterations", 1)
        expect(InputError.NotABackup) { BackupFile.decrypt(tooFew.toString(), "password1".toCharArray()) }
    }

    @Test
    fun rejectsNewerVersion() {
        val newer = JSONObject(BackupFile.encrypt(payload, "password1".toCharArray(), iterations)).put("v", 2)
        expect(InputError.TransferTooNew) { BackupFile.decrypt(newer.toString(), "password1".toCharArray()) }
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
