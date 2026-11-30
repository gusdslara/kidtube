package com.kidstv.core.common

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration

object DeviceInfo {
    fun isAndroidTv(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        return uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
}

/** Device-owner (kiosk) provisioning lets the child lock pin the screen without Android's confirmation. */
fun DeviceInfo.isDeviceOwner(context: Context): Boolean = runCatching {
    context.getSystemService(android.app.admin.DevicePolicyManager::class.java)?.isDeviceOwnerApp(context.packageName) == true
}.getOrDefault(false)
