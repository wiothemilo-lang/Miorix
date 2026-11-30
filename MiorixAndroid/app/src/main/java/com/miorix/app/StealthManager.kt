package com.miorix.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

object StealthManager {
    fun apply(context: Context, enabled: Boolean) {
        val packageManager = context.packageManager
        val normal = ComponentName(context.packageName, "${context.packageName}.LauncherNormal")
        val stealth = ComponentName(context.packageName, "${context.packageName}.LauncherStealth")
        packageManager.setComponentEnabledSetting(
            normal,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        packageManager.setComponentEnabledSetting(
            stealth,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}
