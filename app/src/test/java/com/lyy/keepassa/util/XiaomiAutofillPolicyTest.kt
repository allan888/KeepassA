package com.lyy.keepassa.util

import android.app.AppOpsManager
import android.content.pm.ApplicationInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaomiAutofillPolicyTest {
  @Test fun xiaomiHardwareWithAospNeverProbesPrivateAppOps() {
    assertTrue(XiaomiAutofillPolicy.canRequestFill(null) { error("No MIUI AppOps on AOSP") })
  }

  @Test fun userInstalledLookalikeIsNotTheSystemPermissionManager() {
    assertTrue(XiaomiAutofillPolicy.canRequestFill(ApplicationInfo.FLAG_DEBUGGABLE) {
      error("Do not use private AppOps for a user app")
    })
  }

  @Test fun miuiAllowsGrantedMode() {
    assertTrue(XiaomiAutofillPolicy.canRequestFill(ApplicationInfo.FLAG_SYSTEM) {
      AppOpsManager.MODE_ALLOWED
    })
  }

  @Test fun miuiDenialIsRespectedAndRecheckedAfterSettingsChange() {
    var mode = AppOpsManager.MODE_IGNORED
    fun canFill() = XiaomiAutofillPolicy.canRequestFill(ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) {
      mode
    }
    assertFalse(canFill())
    mode = AppOpsManager.MODE_ERRORED
    assertFalse(canFill())
    mode = AppOpsManager.MODE_ALLOWED
    assertTrue(canFill())
  }

  @Test fun unavailableVendorMethodLeavesTheDecisionToAndroid() {
    assertTrue(XiaomiAutofillPolicy.canRequestFill(ApplicationInfo.FLAG_SYSTEM) { null })
  }
}
