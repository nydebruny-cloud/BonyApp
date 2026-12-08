package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.di.NetworkModule
import com.example.domain.model.AuthSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.talatioSecureDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "talatio_secure_vault"
)

class SecureVault(
    private val context: Context,
    private val json: Json = NetworkModule.json
) {
    private val keyAlias = "talatio_vault_aes256_gcm"
    private val accessTokenKey = stringPreferencesKey("enc_access_token")
    private val refreshTokenKey = stringPreferencesKey("enc_refresh_token")
    private val userProfileJsonKey = stringPreferencesKey("enc_user_profile")
    private val standaloneFlagKey = stringPreferencesKey("enc_standalone_flag")
    private val explicitLogoutKey = stringPreferencesKey("explicit_logout_flag")
    private val deviceIdKey = stringPreferencesKey("device_id")

    @Volatile
    private var cachedSession: AuthSession? = null

    fun currentAccessTokenOrNull(): String? = cachedSession?.accessToken?.takeIf { it.isNotBlank() }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encrypt(plainText: String): String {
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse {
            Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    private fun decrypt(cipherText: String): String? {
        return runCatching {
            val combined = Base64.decode(cipherText, Base64.NO_WRAP)
            if (combined.size <= 12) return String(combined, Charsets.UTF_8)
            val iv = combined.copyOfRange(0, 12)
            val encrypted = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()
    }

    suspend fun saveSession(session: AuthSession) {
        cachedSession = session
        val userJson = json.encodeToString(session.user)
        context.talatioSecureDataStore.edit { prefs ->
            prefs[accessTokenKey] = encrypt(session.accessToken)
            prefs[refreshTokenKey] = encrypt(session.refreshToken)
            prefs[userProfileJsonKey] = encrypt(userJson)
            prefs[standaloneFlagKey] = session.isStandaloneMode.toString()
            prefs[explicitLogoutKey] = "false"
        }
    }

    suspend fun readSession(): AuthSession? {
        cachedSession?.let { return it }
        val prefs = context.talatioSecureDataStore.data.first()
        val encAccess = prefs[accessTokenKey] ?: return null
        val encRefresh = prefs[refreshTokenKey] ?: return null
        val encUser = prefs[userProfileJsonKey] ?: return null
        val access = decrypt(encAccess) ?: return null
        val refresh = decrypt(encRefresh) ?: return null
        val userJson = decrypt(encUser) ?: return null
        val user = runCatching { json.decodeFromString<com.example.domain.model.UserProfile>(userJson) }.getOrNull()
            ?: return null
        val standalone = prefs[standaloneFlagKey]?.toBooleanStrictOrNull() ?: true
        return AuthSession(
            accessToken = access,
            refreshToken = refresh,
            user = user,
            isStandaloneMode = standalone
        ).also { cachedSession = it }
    }

    suspend fun clearSession(explicitLogout: Boolean = true) {
        cachedSession = null
        context.talatioSecureDataStore.edit { prefs ->
            prefs.remove(accessTokenKey)
            prefs.remove(refreshTokenKey)
            prefs.remove(userProfileJsonKey)
            prefs.remove(standaloneFlagKey)
            prefs[explicitLogoutKey] = explicitLogout.toString()
        }
    }

    suspend fun hasExplicitlyLoggedOut(): Boolean {
        return context.talatioSecureDataStore.data.map {
            it[explicitLogoutKey]?.toBooleanStrictOrNull() ?: false
        }.first()
    }

    suspend fun savePlaybackProgress(videoId: String, positionMs: Long) {
        val key = longPreferencesKey("talatio:progress:$videoId")
        context.talatioSecureDataStore.edit { prefs ->
            prefs[key] = positionMs.coerceAtLeast(0L)
        }
    }

    suspend fun readPlaybackProgress(videoId: String): Long {
        val key = longPreferencesKey("talatio:progress:$videoId")
        return context.talatioSecureDataStore.data.map { it[key] ?: 0L }.first()
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.talatioSecureDataStore.data.map { it[deviceIdKey] }.first()
        if (!existing.isNullOrBlank()) return existing
        val generated = "android-${java.util.UUID.randomUUID().toString().take(8)}"
        context.talatioSecureDataStore.edit { it[deviceIdKey] = generated }
        return generated
    }
}
