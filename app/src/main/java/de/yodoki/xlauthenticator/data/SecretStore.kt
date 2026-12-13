package de.yodoki.xlauthenticator.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import de.yodoki.xlauthenticator.core.AccountSetup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the TOTP secret encrypted with an AES-256-GCM key that never leaves the
 * Android Keystore. The ciphertext lives in a private preferences file that is excluded
 * from cloud backup and device transfer (see res/xml/data_extraction_rules.xml).
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    sealed interface LoadResult {
        data object Empty : LoadResult
        data class Loaded(val account: AccountSetup) : LoadResult
        /** Ciphertext exists but the key is gone (e.g. restored to a new device). */
        data object Unreadable : LoadResult
    }

    suspend fun load(): LoadResult = withContext(Dispatchers.IO) {
        val stored = prefs.getString(KEY_BLOB, null) ?: return@withContext LoadResult.Empty
        try {
            val (ivB64, ctB64) = stored.split(':', limit = 2)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, existingKey() ?: return@withContext LoadResult.Unreadable,
                GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
            val json = JSONObject(String(cipher.doFinal(Base64.decode(ctB64, Base64.NO_WRAP)), Charsets.UTF_8))
            LoadResult.Loaded(
                AccountSetup(
                    secret = json.getString("secret"),
                    accountName = json.optString("name"),
                    issuer = json.optString("issuer"),
                )
            )
        } catch (e: Exception) {
            LoadResult.Unreadable
        }
    }

    suspend fun save(account: AccountSetup) = withContext(Dispatchers.IO) {
        val json = JSONObject()
            .put("secret", account.secret)
            .put("name", account.accountName)
            .put("issuer", account.issuer)
            .toString()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        val ct = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        val blob = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(ct, Base64.NO_WRAP)
        check(prefs.edit().putString(KEY_BLOB, blob).commit()) { "Secret konnte nicht gespeichert werden" }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        prefs.edit().remove(KEY_BLOB).commit()
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
        Unit
    }

    private fun keyStore() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? =
        (keyStore().getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS = "secret_store"
        const val KEY_BLOB = "account"
        const val KEY_ALIAS = "xl_authenticator_account_key"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
