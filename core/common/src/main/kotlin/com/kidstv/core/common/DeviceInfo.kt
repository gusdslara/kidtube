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
