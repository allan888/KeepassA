/*
 * Copyright (C) 2020 AriaLyy(https://github.com/AriaLyy/KeepassA)
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, you can obtain one at http://mozilla.org/MPL/2.0/.
 */


package com.lyy.keepassa.util

import android.annotation.TargetApi
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Build.VERSION
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.Nullable
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.preference.PreferenceManager
import com.lyy.keepassa.R
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * 指纹工具
 *
 */
object FingerprintUtil {

  fun hasBiometricPrompt(context: Context): Boolean =
    VERSION.SDK_INT > Build.VERSION_CODES.M &&
      BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) ==
      BiometricManager.BIOMETRIC_SUCCESS

  // Keep the fingerprint controls available even if the service is temporarily unavailable.
  fun showFingerprintEntry(context: Context): Boolean =
    hasBiometricPrompt(context) || (VERSION.SDK_INT > Build.VERSION_CODES.M &&
      context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT))

  fun supportsFace(context: Context): Boolean =
    VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
      context.packageManager.hasSystemFeature(PackageManager.FEATURE_FACE)

  fun canUseFaceQuickUnlock(context: Context, dbUri: String): Boolean =
    supportsFace(context) &&
      PreferenceManager.getDefaultSharedPreferences(context)
        .getBoolean(facePreferenceKey(dbUri), false) &&
      BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) ==
      BiometricManager.BIOMETRIC_SUCCESS

  fun facePreferenceKey(dbUri: String) = "face_quick_unlock:$dbUri"

  // Class 2 is opt-in for a live session only. Never use it with a database key.
  fun promptInfo(context: Context, quickFace: Boolean = false): BiometricPrompt.PromptInfo =
    BiometricPrompt.PromptInfo.Builder()
      .setTitle(context.getString(if (quickFace) R.string.face_quick_unlock else R.string.fingerprint_unlock))
      .setNegativeButtonText(context.getString(R.string.cancel))
      .setConfirmationRequired(!quickFace)
      .setAllowedAuthenticators(if (quickFace) BIOMETRIC_WEAK else BIOMETRIC_STRONG)
      .build()

  /**
   * 生成密钥对
   */
  @TargetApi(Build.VERSION_CODES.M)
  @Throws(Exception::class) fun generateKeyPair(
    keyName: String,
    invalidatedByBiometricEnrollment: Boolean
  ): KeyPair? {
    val keyPairGenerator: KeyPairGenerator =
      KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
    val builder: KeyGenParameterSpec.Builder = KeyGenParameterSpec.Builder(
        keyName,
        KeyProperties.PURPOSE_SIGN
    )
        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
        .setDigests(
            KeyProperties.DIGEST_SHA256,
            KeyProperties.DIGEST_SHA384,
            KeyProperties.DIGEST_SHA512
        ) // Require the user to authenticate with a biometric to authorize every use of the key
        .setUserAuthenticationRequired(true)

    // Generated keys will be invalidated if the biometric templates are added more to user device
    if (Build.VERSION.SDK_INT >= 24) {
      builder.setInvalidatedByBiometricEnrollment(invalidatedByBiometricEnrollment)
    }
    keyPairGenerator.initialize(builder.build())
    return keyPairGenerator.generateKeyPair()
  }

  /**
   * 获取密钥对
   */
  @TargetApi(Build.VERSION_CODES.M)
  @Throws(java.lang.Exception::class)
  fun getKeyPair(keyName: String): KeyPair? {
    val keyStore: KeyStore = KeyStore.getInstance("AndroidKeyStore")
    keyStore.load(null)
    if (keyStore.containsAlias(keyName)) {
      // Get public key
      val publicKey: PublicKey = keyStore.getCertificate(keyName).publicKey
      // Get private key
      val privateKey: PrivateKey = keyStore.getKey(keyName, null) as PrivateKey
      // Return a key pair
      return KeyPair(publicKey, privateKey)
    }
    return null
  }

  @TargetApi(Build.VERSION_CODES.M)
  @Nullable @Throws(java.lang.Exception::class)
  fun initSignature(keyName: String): Signature? {
    val keyPair = getKeyPair(keyName)
    if (keyPair != null) {
      val signature: Signature = Signature.getInstance("SHA256withECDSA")
      signature.initSign(keyPair.private)
      return signature
    }
    return null
  }

}