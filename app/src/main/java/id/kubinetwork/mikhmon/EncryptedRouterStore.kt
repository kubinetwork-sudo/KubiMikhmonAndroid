package id.kubinetwork.mikhmon.routeros

import android.content.Context
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
private data class StoredRouter(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    val password: String,
    val useTls: Boolean,
    val caCertificatePem: String
)

class EncryptedRouterStore(context: Context) {
    private val preferences = context.getSharedPreferences("router_profiles_secure", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun list(): List<RouterProfile> = runCatching {
        val value = preferences.getString(KEY_PROFILES, null) ?: return emptyList()
        json.decodeFromString<List<StoredRouter>>(decrypt(value)).map { it.toProfile() }
    }.getOrDefault(emptyList())

    fun save(profile: RouterProfile) {
        val next = list().filterNot { it.id == profile.id } + profile
        val stored = next.map { StoredRouter(it.id, it.name, it.host, it.port, it.username, it.password, it.useTls, it.caCertificatePem) }
        preferences.edit().putString(KEY_PROFILES, encrypt(json.encodeToString(stored))).apply()
    }

    fun delete(id: String) {
        val next = list().filterNot { it.id == id }
        val stored = next.map { StoredRouter(it.id, it.name, it.host, it.port, it.username, it.password, it.useTls, it.caCertificatePem) }
        preferences.edit().putString(KEY_PROFILES, encrypt(json.encodeToString(stored))).apply()
    }

    private fun StoredRouter.toProfile() = RouterProfile(id, name, host, port, username, password, useTls, caCertificatePem)

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(android.security.keystore.KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val bytes = Base64.decode(value, Base64.DEFAULT)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12))) }
        return cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }

    private companion object {
        const val KEY_ALIAS = "kubimikhmon-router-profiles"
        const val KEY_PROFILES = "encrypted_profiles"
    }
}

