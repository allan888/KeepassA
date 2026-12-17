// SPDX-License-Identifier: MPL-2.0
package com.lyy.keepassa.update

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.lyy.keepassa.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal class AppUpdater(private val activity: FragmentActivity) {
  private val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
  private var task: Job? = null
  private val active get() = !activity.isFinishing &&
    activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

  @Suppress("DEPRECATION")
  val version = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName.orEmpty()

  fun check(manual: Boolean) {
    if (task?.isActive == true || !active) return
    val now = System.currentTimeMillis()
    if (!manual && !UpdatePolicy.due(prefs.getBoolean("auto_update_check", true),
        prefs.getLong("last_update_check", 0), now)) return
    prefs.edit().putLong("last_update_check", now).apply()
    if (manual) toast(R.string.update_checking)
    task = activity.lifecycleScope.launch {
      try {
        val release = withContext(Dispatchers.IO) { GithubUpdates.latest(version) }
        if (!active) return@launch
        if (release == null) {
          if (manual) toast(R.string.update_current)
        } else if (manual || prefs.getString("skipped_update", null) != release.tag) {
          // Let any startup dialog finish before presenting another one.
          while (active && !activity.hasWindowFocus()) delay(300)
          if (active) offer(release)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        if (manual && active) toast(R.string.update_check_failed)
      }
    }
  }

  private fun offer(release: Release) {
    AlertDialog.Builder(activity)
      .setTitle(activity.getString(R.string.update_found, release.tag))
      .setMessage(activity.getString(R.string.update_details, version,
        release.size / 1048576.0, release.notes))
      .setPositiveButton(R.string.update_now) { _, _ -> download(release) }
      .setNegativeButton(R.string.update_later, null)
      .setNeutralButton(R.string.update_skip) { _, _ ->
        prefs.edit().putString("skipped_update", release.tag).apply()
      }.show()
  }

  private fun download(release: Release) {
    val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
    val dialog = AlertDialog.Builder(activity)
      .setTitle(R.string.update_downloading)
      .setView(bar, 48, 32, 48, 0)
      .setNegativeButton(android.R.string.cancel) { _, _ -> task?.cancel() }
      .setOnCancelListener { task?.cancel() }
      .show()
    task = activity.lifecycleScope.launch {
      try {
        val apk = withContext(Dispatchers.IO) {
          var last = -1
          GithubUpdates.download(activity.applicationContext, release) { percent ->
            ensureActive()
            if (last != percent) {
              last = percent
              bar.post { bar.progress = percent }
            }
          }
        }
        if (active) install(apk) else apk.delete()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        if (active) toast(R.string.update_failed)
      } finally {
        dialog.dismiss()
      }
    }
  }

  private fun install(apk: File) {
    if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
      AlertDialog.Builder(activity)
        .setMessage(R.string.update_permission)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(android.R.string.ok) { _, _ ->
          try {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
              Uri.parse("package:${activity.packageName}")))
            // Wait for a real pause before observing the return from system settings.
            activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
              private var left = false
              override fun onPause(owner: LifecycleOwner) { left = true }
              override fun onResume(owner: LifecycleOwner) {
                if (!left) return
                owner.lifecycle.removeObserver(this)
                if (activity.packageManager.canRequestPackageInstalls()) openInstaller(apk)
              }
            })
          } catch (_: Exception) {
            toast(R.string.update_install_failed)
          }
        }.show()
    } else openInstaller(apk)
  }

  private fun openInstaller(apk: File) {
    try {
      val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.provider", apk)
      activity.startActivity(Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: Exception) {
      toast(R.string.update_install_failed)
    }
  }

  private fun toast(message: Int) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
}
