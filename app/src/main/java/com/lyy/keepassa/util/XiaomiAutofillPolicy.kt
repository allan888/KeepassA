package com.lyy.keepassa.util

import android.app.AppOpsManager
import android.content.pm.ApplicationInfo

/** Missing vendor features are not permission denials. This never grants an OS permission. */
internal object XiaomiAutofillPolicy {
  private const val SYSTEM_FLAGS =
    ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP

  fun canRequestFill(securityCenterFlags: Int?, checkMode: () -> Int?): Boolean {
    if (securityCenterFlags == null || (securityCenterFlags and SYSTEM_FLAGS) == 0) return true
    val mode = checkMode() ?: return true
    return mode == AppOpsManager.MODE_ALLOWED
  }
}
