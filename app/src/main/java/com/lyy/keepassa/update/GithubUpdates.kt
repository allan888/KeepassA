// SPDX-License-Identifier: MPL-2.0
package com.lyy.keepassa.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class Release(val tag: String, val notes: String, val size: Long) {
  val url get() = "https://github.com/allan888/KeepassA/releases/download/$tag"
}

internal object GithubUpdates {
  private const val API = "https://api.github.com/repos/allan888/KeepassA/releases/latest"
  private const val CERT = "a04270525083a9acab2dd981714f963031970f803f83ad5802734ccf9629c931"
  private val client = OkHttpClient.Builder()
    .followSslRedirects(false)
    .callTimeout(5, TimeUnit.MINUTES)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

  private fun get(url: String) = client.newCall(
    Request.Builder().url(url).header("User-Agent", "KeepassA-Android").build()
  )

  fun latest(installed: String): Release? {
    val call = get(API)
    call.timeout().timeout(15, TimeUnit.SECONDS)
    return call.execute().use { response ->
      if (response.code == 404) return null
      check(response.isSuccessful)
      val json = JSONObject(requireNotNull(response.body).string())
      val tag = json.getString("tag_name")
      if (!UpdatePolicy.newer(tag, installed) || json.optBoolean("prerelease") ||
        json.optBoolean("draft")) return null
      val assets = json.getJSONArray("assets")
      val sizes = (0 until assets.length()).map { assets.getJSONObject(it) }
        .associate { it.getString("name") to it.getLong("size") }
      val size = sizes.getValue(UpdatePolicy.APK)
      require(size in 1..UpdatePolicy.MAX_SIZE && sizes.getValue("SHA256SUMS") in 1..4096L)
      val notes = json.optString("body").substringBefore("\nARM64 · Android versionCode")
        .trim().take(3000)
      Release(tag, notes, size)
    }
  }

  fun download(context: Context, release: Release, progress: (Int) -> Unit): File {
    val expected = get("${release.url}/SHA256SUMS").execute().use {
      check(it.isSuccessful)
      UpdatePolicy.checksum(requireNotNull(it.body).string())
    }
    val dir = File(context.cacheDir, "apk-updates").apply { mkdirs() }
    dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000L }
      ?.forEach { it.delete() }
    val apk = File.createTempFile("update-", ".apk", dir)
    try {
      get("${release.url}/${UpdatePolicy.APK}").execute().use {
        check(it.isSuccessful)
        val source = requireNotNull(it.body).byteStream()
        apk.outputStream().use { out ->
          UpdatePolicy.copyVerified(source, out, expected, release.size, progress)
        }
      }
      verify(context, apk, release.tag.removePrefix("v"))
      return apk
    } catch (e: Exception) {
      apk.delete()
      throw e
    }
  }

  @Suppress("DEPRECATION")
  private fun verify(context: Context, apk: File, version: String) {
    val pm = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
      else PackageManager.GET_SIGNATURES
    val installed = pm.getPackageInfo(context.packageName, flags)
    val update = requireNotNull(pm.getPackageArchiveInfo(apk.absolutePath, flags))
    require(update.packageName == installed.packageName && update.versionName == version)
    require(PackageInfoCompat.getLongVersionCode(update) > PackageInfoCompat.getLongVersionCode(installed))
    fun fingerprint(info: PackageInfo): String {
      val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
        else info.signatures
      val signer = requireNotNull(signatures?.singleOrNull())
      return UpdatePolicy.hex(MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()))
    }
    require(fingerprint(installed) == CERT && fingerprint(update) == CERT)
  }
}
