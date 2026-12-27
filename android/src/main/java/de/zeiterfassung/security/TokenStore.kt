package de.zeiterfassung.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.zeiterfassung.db.AppDb
import de.zeiterfassung.db.MetaEntity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

val Context.prefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "einstellungen")

object PrefsKeys {
    val SERVER_URL = stringPreferencesKey("server_url")
    val DEVICE_TOKEN = stringPreferencesKey("device_token")
    val DYNAMIC_COLOR = stringPreferencesKey("dynamic_color")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT = stringPreferencesKey("accent")
}

/**
 * Gerätetoken, verschlüsselt mit einem Android-Keystore-Schlüssel (AES/GCM,
 * Nonce vorangestellt) und als Base64 in den DataStore-Einstellungen abgelegt.
 * Nie im Klartext gespeichert.
 */
class TokenStore(private val context: Context) {

    private val alias = "zeiterfassung_token_key"

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun getOrCreateKey(): SecretKey {
        val ks = keyStore()
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain)
        return iv + body
    }

    private fun decrypt(blob: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, blob.copyOfRange(0, 12))
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
        return cipher.doFinal(blob.copyOfRange(12, blob.size))
    }

    suspend fun saveToken(token: String) {
        val encoded = Base64.encodeToString(encrypt(token.toByteArray()), Base64.NO_WRAP)
        context.prefsDataStore.edit { it[PrefsKeys.DEVICE_TOKEN] = encoded }
    }

    /** Saves token and address together, so that a token never goes to the wrong server. */
    suspend fun saveLogin(token: String, serverUrl: String) {
        val encoded = Base64.encodeToString(encrypt(token.toByteArray()), Base64.NO_WRAP)
        context.prefsDataStore.edit {
            it[PrefsKeys.DEVICE_TOKEN] = encoded
            it[PrefsKeys.SERVER_URL] = serverUrl.trim()
        }
    }

    suspend fun token(): String? {
        val encoded = context.prefsDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { it[PrefsKeys.DEVICE_TOKEN] }
            .firstOrNull()
        if (encoded == null) return null
        return runCatching { String(decrypt(Base64.decode(encoded, Base64.NO_WRAP))) }.getOrNull()
    }

    suspend fun clearToken() {
        context.prefsDataStore.edit { it.remove(PrefsKeys.DEVICE_TOKEN) }
    }

    fun serverUrlFlow(): Flow<String> =
        context.prefsDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { it[PrefsKeys.SERVER_URL] ?: "" }

    suspend fun serverUrl(): String = serverUrlFlow().firstOrNull() ?: ""

    suspend fun setServerUrl(url: String) {
        context.prefsDataStore.edit { it[PrefsKeys.SERVER_URL] = url.trim() }
    }

    /** Ob überhaupt ein Gerätetoken gespeichert ist (für die UI-Anzeige). */
    fun hasTokenFlow(): Flow<Boolean> =
        context.prefsDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { it[PrefsKeys.DEVICE_TOKEN] != null }

    fun dynamicColorFlow(): Flow<Boolean> =
        context.prefsDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { it[PrefsKeys.DYNAMIC_COLOR] == "1" }

    suspend fun setDynamicColor(on: Boolean) {
        context.prefsDataStore.edit { it[PrefsKeys.DYNAMIC_COLOR] = if (on) "1" else "0" }
    }

    /** Akzentfarbe. Früher gab es nur „Farben vom Hintergrundbild“ an/aus. */
    fun accentFlow(): Flow<String> =
        context.prefsDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { it[PrefsKeys.ACCENT] ?: if (it[PrefsKeys.DYNAMIC_COLOR] == "1") "dynamisch" else "gruen" }

    suspend fun setAccent(accent: String) {
        context.prefsDataStore.edit { it[PrefsKeys.ACCENT] = accent }
    }

    /** Design: "system" (wie das Handy), "hell" oder "dunkel". */
    fun themeModeFlow(): Flow<String> =
        context.prefsDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { it[PrefsKeys.THEME_MODE] ?: "system" }

    suspend fun setThemeMode(mode: String) {
        context.prefsDataStore.edit { it[PrefsKeys.THEME_MODE] = mode }
    }

    /** Gerätename für die Server-Anmeldung (Meta-Wert, wird auch bei Sync mitgeschickt). */
    suspend fun deviceName(db: AppDb): String {
        val existing = db.metaDao().getValue("deviceName")
        if (existing != null) return existing
        val name = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        db.metaDao().set(MetaEntity("deviceName", name))
        return name
    }
}