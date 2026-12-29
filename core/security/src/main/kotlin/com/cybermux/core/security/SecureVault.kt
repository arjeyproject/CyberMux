package com.cybermux.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecureVault {
    fun putSecret(key: String, value: String)
    fun getSecret(key: String): String?
    fun removeSecret(key: String)
    fun clearAll()
    fun contains(key: String): Boolean
}

class InMemorySecureVault : SecureVault {
    private val map = LinkedHashMap<String, String>()
    override fun putSecret(key: String, value: String) {
        synchronized(map) { map[key] = value }
    }
    override fun getSecret(key: String): String? = synchronized(map) { map[key] }
    override fun removeSecret(key: String) {
        synchronized(map) { map.remove(key) }
    }
    override fun clearAll() {
        synchronized(map) { map.clear() }
    }
    override fun contains(key: String): Boolean = synchronized(map) { map.containsKey(key) }
}

/**
 * Hardware-backed Android Keystore AES-256-GCM secret vault.
 * Secrets are encrypted with a non-exportable MasterKey in AndroidKeyStore and stored
 * in a non-backed-up private SharedPreferences file.
 */
class KeystoreSecureVault(
    context: Context,
    private val keyAlias: String = "cybermux_master_aes256_v1",
    prefsName: String = "cybermux_secure_vault"
) : SecureVault {

    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun putSecret(key: String, value: String) {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
            .putInt(iv.size)
            .put(iv)
            .put(ciphertext)
            .array()
        val encoded = Base64.encodeToString(packed, Base64.NO_WRAP)
        prefs.edit().putString(key, encoded).apply()
    }

    override fun getSecret(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return try {
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            if (packed.size < 16) return null
            val buffer = ByteBuffer.wrap(packed)
            val ivLen = buffer.int
            if (ivLen !in 12..16 || packed.size <= 4 + ivLen) return null
            val iv = ByteArray(ivLen)
            buffer.get(iv)
            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            // Key invalidated or corrupted entry; clear entry safely rather than crashing.
            removeSecret(key)
            null
        } catch (_: IllegalArgumentException) {
            removeSecret(key)
            null
        }
    }

    override fun removeSecret(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun clearAll() {
        prefs.edit().clear().apply()
    }

    override fun contains(key: String): Boolean = prefs.contains(key)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"

        const val KEY_CLOUDFLARE_API_TOKEN = "cf_scoped_api_token"
        const val KEY_CLOUDFLARE_ACCOUNT_ID = "cf_account_id"
        const val KEY_WARP_PRIVATE_KEY = "warp_private_key"
        const val KEY_WARP_ACCOUNT_JSON = "warp_account_json"
        const val KEY_ADMIN_SESSION_TOKEN = "admin_session_token"
        const val KEY_ADMIN_SESSION_EXPIRES = "admin_session_expires"
        const val KEY_ADMIN_OWNER_LABEL = "admin_owner_label"
        const val KEY_PSIPHON_AUTHORIZED_CONFIG_JSON = "psiphon_authorized_config_json"
        const val KEY_PSIPHON_EMBEDDED_SERVERS = "psiphon_embedded_servers"

        fun workerUuidKey(workerId: String): String = "cf_worker_uuid_${workerId.trim()}"
        fun workerTrojanPasswordKey(workerId: String): String = "cf_worker_trojan_pw_${workerId.trim()}"
    }
}
