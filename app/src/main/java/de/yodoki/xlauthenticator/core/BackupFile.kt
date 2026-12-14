package de.yodoki.xlauthenticator.core

import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-protected backup file. The key is derived from the password with
 * PBKDF2-HMAC-SHA256 (600,000 iterations, as OWASP recommends) and a random 16-byte salt;
 * the payload is encrypted with AES-256-GCM. The header fields are bound to the ciphertext as
 * associated data, so changing the iteration count or salt makes decryption fail.
 *
 * File layout (JSON):
 * `{"format":"xl-authenticator-backup","v":1,"kdf":"PBKDF2-HMAC-SHA256","iterations":600000,
 *   "salt":"<b64>","iv":"<b64>","data":"<b64 ciphertext+tag>"}`
 */
object BackupFile {
    const val FORMAT = "xl-authenticator-backup"
    const val VERSION = 1
    const val KDF = "PBKDF2-HMAC-SHA256"
    const val DEFAULT_ITERATIONS = 600_000
    const val MIN_PASSWORD_LENGTH = 8

    /** Bounds for the iteration count read from a file, so a crafted file cannot hang the app. */
    private const val MIN_ITERATIONS = 100_000
    private const val MAX_ITERATIONS = 10_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    fun encrypt(
        plaintext: String,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(associatedData(iterations, salt))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return JSONObject()
            .put("format", FORMAT)
            .put("v", VERSION)
            .put("kdf", KDF)
            .put("iterations", iterations)
            .put("salt", b64.encodeToString(salt))
            .put("iv", b64.encodeToString(iv))
            .put("data", b64.encodeToString(ct))
            .toString(2)
    }

    /** Cheap check before asking for the password. */
    fun looksLikeBackup(file: String): Boolean =
        runCatching { JSONObject(file).optString("format") == FORMAT }.getOrDefault(false)

    /**
     * @throws InputException with [InputError.NotABackup], [InputError.TransferTooNew] or
     *   [InputError.WrongPassword].
     */
    fun decrypt(file: String, password: CharArray): String {
        val root = try {
            JSONObject(file)
        } catch (e: JSONException) {
            throw InputException(InputError.NotABackup)
        }
        requireInput(root.optString("format") == FORMAT) { InputError.NotABackup }
        val version = root.optInt("v", -1)
        requireInput(version >= 1) { InputError.NotABackup }
        requireInput(version <= VERSION && root.optString("kdf") == KDF) { InputError.TransferTooNew }
        val iterations = root.optInt("iterations", -1)
        requireInput(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { InputError.NotABackup }
        val b64 = Base64.getDecoder()
        val (salt, iv, ct) = try {
            Triple(b64.decode(root.getString("salt")), b64.decode(root.getString("iv")), b64.decode(root.getString("data")))
        } catch (e: Exception) {
            throw InputException(InputError.NotABackup)
        }
        requireInput(salt.size >= SALT_BYTES && iv.size == IV_BYTES) { InputError.NotABackup }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(associatedData(iterations, salt))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (e: AEADBadTagException) {
            throw InputException(InputError.WrongPassword)
        } catch (e: GeneralSecurityException) {
            throw InputException(InputError.WrongPassword)
        }
    }

    private fun associatedData(iterations: Int, salt: ByteArray): ByteArray =
        "$FORMAT:$VERSION:$KDF:$iterations:${Base64.getEncoder().encodeToString(salt)}".toByteArray(Charsets.UTF_8)

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
