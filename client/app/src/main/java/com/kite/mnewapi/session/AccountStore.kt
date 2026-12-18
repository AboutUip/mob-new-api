package com.kite.mnewapi.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val cipher = FieldCipher()

    var baseUrl: String
        get() = prefs.getString(KEY_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_URL, value).commit().let {}

    var username: String
        get() = secret(KEY_USERNAME)
        set(value) = putSecret(KEY_USERNAME, value)

    var password: String
        get() = secret(KEY_PASSWORD)
        set(value) = putSecret(KEY_PASSWORD, value)

    var accessToken: String
        get() = secret(KEY_ACCESS)
        set(value) = putSecret(KEY_ACCESS, value)

    var refreshToken: String
        get() = secret(KEY_REFRESH)
        set(value) = putSecret(KEY_REFRESH, value)

    var sessionId: String
        get() = secret(KEY_SESSION)
        set(value) = putSecret(KEY_SESSION, value)

    var accessExpiresAt: Long
        get() = prefs.getLong(KEY_EXPIRES, 0L)
        set(value) = prefs.edit().putLong(KEY_EXPIRES, value).commit().let {}

    fun hasLoginMaterial(): Boolean {
        return baseUrl.isNotBlank() &&
            (refreshToken.isNotBlank() || password.isNotBlank() || accessToken.isNotBlank())
    }

    fun accessStillValid(skewSeconds: Long = 30): Boolean {
        if (accessToken.isBlank()) return false
        val now = System.currentTimeMillis() / 1000
        return accessExpiresAt > now + skewSeconds
    }

    fun saveSession(access: String, expiresAt: Long, session: String, refresh: String?) {
        val editor = prefs.edit()
            .putString(KEY_ACCESS, cipher.encrypt(access))
            .putLong(KEY_EXPIRES, expiresAt)
            .putString(KEY_SESSION, cipher.encrypt(session))
        if (refresh != null) editor.putString(KEY_REFRESH, cipher.encrypt(refresh))
        editor.commit()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_ACCESS)
            .remove(KEY_REFRESH)
            .remove(KEY_SESSION)
            .remove(KEY_EXPIRES)
            .commit()
    }

    fun replaceSite(url: String) {
        val previous = baseUrl
        if (previous.isNotBlank() && hostOf(previous) != hostOf(url)) {
            clearSession()
            password = ""
        }
        baseUrl = url
    }

    private fun secret(key: String): String = cipher.decrypt(prefs.getString(key, null))

    private fun putSecret(key: String, value: String) {
        val editor = prefs.edit()
        if (value.isEmpty()) editor.remove(key) else editor.putString(key, cipher.encrypt(value))
        editor.commit()
    }

    private class FieldCipher {
        private val lock = Any()

        fun encrypt(text: String): String {
            if (text.isEmpty()) return ""
            synchronized(lock) {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, secretKey())
                val encrypted = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
                val packed = cipher.iv + encrypted
                return Base64.encodeToString(packed, Base64.NO_WRAP)
            }
        }

        fun decrypt(packed: String?): String {
            if (packed.isNullOrBlank()) return ""
            synchronized(lock) {
                return try {
                    val bytes = Base64.decode(packed, Base64.NO_WRAP)
                    if (bytes.size <= IV_BYTES) return ""
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    val spec = GCMParameterSpec(128, bytes.copyOfRange(0, IV_BYTES))
                    cipher.init(Cipher.DECRYPT_MODE, secretKey(), spec)
                    String(cipher.doFinal(bytes.copyOfRange(IV_BYTES, bytes.size)), Charsets.UTF_8)
                } catch (_: Exception) {
                    ""
                }
            }
        }

        private fun secretKey(): SecretKey {
            val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = store.getKey(ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            generator.init(spec)
            return generator.generateKey()
        }
    }

    private companion object {
        const val FILE = "mnew_account"
        const val KEY_URL = "url"
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
        const val KEY_ACCESS = "access"
        const val KEY_REFRESH = "refresh"
        const val KEY_SESSION = "session"
        const val KEY_EXPIRES = "expires"
        const val ALIAS = "mnew_account"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

internal fun hostOf(url: String): String {
    return try {
        java.net.URI(url).host.orEmpty().lowercase()
    } catch (_: Exception) {
        ""
    }
}

internal fun normalizeBaseUrl(raw: String): String? {
    var text = raw.trim()
    if (text.isEmpty()) return null
    if (!text.contains("://")) text = "https://$text"
    val uri = try {
        java.net.URI(text)
    } catch (_: Exception) {
        return null
    }
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host ?: return null
    if (host.isBlank()) return null
    var path = uri.path.orEmpty().trimEnd('/')
    if (path.endsWith("/api")) path = path.removeSuffix("/api").trimEnd('/')
    val port = if (uri.port == -1) "" else ":${uri.port}"
    return "$scheme://$host$port$path"
}

internal fun originOf(baseUrl: String): String {
    val uri = java.net.URI(baseUrl)
    val port = if (uri.port == -1) "" else ":${uri.port}"
    return "${uri.scheme}://${uri.host}$port"
}
