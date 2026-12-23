package com.example.data.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Almacén seguro basado en Android Keystore (AES-256-GCM).
 * Guarda únicamente el token Bearer opaco (nunca contraseñas).
 * Excluido de Auto Backup y transferencia de dispositivo.
 */
class SecureSessionStore(context: Context) {
  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  @Volatile
  private var inMemoryToken: String? = null

  @Volatile
  private var loaded = false

  fun getToken(): String? {
    if (loaded) return inMemoryToken
    synchronized(this) {
      if (loaded) return inMemoryToken
      val token = readDecrypted()
      inMemoryToken = token
      loaded = true
      return token
    }
  }

  fun saveToken(token: String) {
    synchronized(this) {
      val clean = token.trim()
      if (clean.isEmpty()) {
        clear()
        return
      }
      val key = getOrCreateKey()
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, key)
      val iv = cipher.iv
      val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
      prefs.edit()
        .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
        .putString(KEY_TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
        .apply()
      inMemoryToken = clean
      loaded = true
    }
  }

  fun clear() {
    synchronized(this) {
      prefs.edit().remove(KEY_IV).remove(KEY_TOKEN).apply()
      inMemoryToken = null
      loaded = true
    }
  }

  private fun readDecrypted(): String? {
    val ivB64 = prefs.getString(KEY_IV, null) ?: return null
    val dataB64 = prefs.getString(KEY_TOKEN, null) ?: return null
    return try {
      val key = getOrCreateKey()
      val iv = Base64.decode(ivB64, Base64.NO_WRAP)
      val encrypted = Base64.decode(dataB64, Base64.NO_WRAP)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
      String(cipher.doFinal(encrypted), Charsets.UTF_8)
    } catch (_: Exception) {
      prefs.edit().remove(KEY_IV).remove(KEY_TOKEN).apply()
      null
    }
  }

  private fun getOrCreateKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    generator.init(spec)
    return generator.generateKey()
  }

  companion object {
    const val PREFS_NAME = "taplink_secure_session"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "taplink_bearer_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val KEY_IV = "iv"
    private const val KEY_TOKEN = "token_enc"
  }
}
