package io.github.wolvie1975.tvdash.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class PlexCredentials(context: Context) {
    private val preferences = context.getSharedPreferences("plex", Context.MODE_PRIVATE)

    fun clientId(): String = preferences.getString("client_id", null) ?: UUID.randomUUID().toString().also {
        check(preferences.edit().putString("client_id", it).commit())
    }

    fun readToken(): String? = readSecret("account")

    fun saveToken(token: String) = saveSecret("account", token)

    fun clearToken() = clearSecret("account")

    fun readSportsPassword(): String? = readSecret("sports_password")

    fun saveSportsPassword(password: String) = saveSecret("sports_password", password)

    fun clearSportsPassword() = clearSecret("sports_password")

    private fun readSecret(prefKey: String): String? {
        val encoded = preferences.getString(prefKey, null) ?: return null
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        require(bytes.size > IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, bytes.copyOf(IV_BYTES)))
        return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    }

    private fun saveSecret(prefKey: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        check(cipher.iv.size == IV_BYTES)
        val encrypted = cipher.iv + cipher.doFinal(value.encodeToByteArray())
        check(preferences.edit().putString(prefKey, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
    }

    private fun clearSecret(prefKey: String) {
        check(preferences.edit().remove(prefKey).commit())
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        check(create) { "Plex credential key is unavailable" }
        val parameters = KeyGenParameterSpec.Builder(
            KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(parameters)
            generateKey()
        }
    }

    private companion object {
        const val KEY_ALIAS = "tvdash_plex_account"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
