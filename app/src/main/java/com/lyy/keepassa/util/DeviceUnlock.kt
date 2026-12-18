// SPDX-License-Identifier: MPL-2.0
package com.lyy.keepassa.util

import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import com.lyy.keepassa.R
import com.lyy.keepassa.entity.DbHistoryRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A separate, device-bound key for each database. Never reuse the fingerprint key. */
class DeviceUnlock(context: Context, record: DbHistoryRecord) {
  private val identity = identity(record)
  private val alias = "kpa.screen.v1." + Base64.encodeToString(
    MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()),
    Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
  )
  private val file = File(context.noBackupFilesDir, alias)

  private fun identity(record: DbHistoryRecord) =
    listOf(record.type, record.localDbUri, record.cloudDiskPath.orEmpty()).joinToString("\u0000")

  fun matches(record: DbHistoryRecord?) = record != null && identity == identity(record)
  fun enabled() = file.isFile

  private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

  fun disable() {
    if (!enabled()) return
    store().deleteEntry(alias)
    check(file.delete() || !file.exists())
  }

  @RequiresApi(30)
  suspend fun enable(context: Context, sessionPassword: String, stillOpen: () -> Boolean) {
    require(sessionPassword.isNotEmpty() && !enabled())
    val cipher = withContext(Dispatchers.IO) {
      val spec = KeyGenParameterSpec.Builder(
        alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
      ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setUserAuthenticationRequired(true)
        .setUserAuthenticationParameters(0, KeyProperties.AUTH_DEVICE_CREDENTIAL)
        .build()
      val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
      generator.init(spec)
      Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(Cipher.ENCRYPT_MODE, generator.generateKey())
      }
    }
    val authorized = authenticate(context, cipher) ?: return
    if (!stillOpen()) return
    val bytes = sessionPassword.toByteArray()
    try {
      check(authorized.iv.size == IV_SIZE)
      val data = authorized.iv + authorized.doFinal(bytes)
      val temp = File.createTempFile("screen", ".tmp", file.parentFile)
      try {
        temp.writeBytes(data)
        check(temp.renameTo(file))
      } finally {
        temp.delete()
      }
    } finally {
      bytes.fill(0)
    }
  }

  @RequiresApi(30)
  suspend fun unlock(context: Context): String? {
    val (cipher, data) = withContext(Dispatchers.IO) {
      val data = file.readBytes()
      require(data.size > IV_SIZE + 16)
      val key = store().getKey(alias, null) as SecretKey
      Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, IV_SIZE))
      } to data
    }
    val authorized = authenticate(context, cipher) ?: return null
    val bytes = authorized.doFinal(data, IV_SIZE, data.size - IV_SIZE)
    return try {
      QuickUnLockUtil.decryption(String(bytes, Charsets.UTF_8))
    } finally {
      bytes.fill(0)
    }
  }

  @RequiresApi(30)
  private suspend fun authenticate(context: Context, cipher: Cipher): Cipher? =
    suspendCancellableCoroutine { continuation ->
      val signal = CancellationSignal()
      continuation.invokeOnCancellation { signal.cancel() }
      val prompt = BiometricPrompt.Builder(context)
        .setTitle(context.getString(R.string.device_unlock))
        .setAllowedAuthenticators(DEVICE_CREDENTIAL)
        .build()
      prompt.authenticate(BiometricPrompt.CryptoObject(cipher), signal, context.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            if (continuation.isActive) continuation.resume(result.cryptoObject?.cipher)
          }

          override fun onAuthenticationError(code: Int, message: CharSequence) {
            if (!continuation.isActive) return
            if (code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED ||
              code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
              continuation.resume(null)
            } else {
              continuation.resumeWithException(IllegalStateException(message.toString()))
            }
          }
        })
    }

  private companion object {
    const val IV_SIZE = 12
  }
}
