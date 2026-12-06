package com.example.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.ui.theme.LauncherIconCostume

/**
 * Switches the Android home-screen launcher icon safely between the declared
 * `<activity-alias>` components in AndroidManifest.xml without restarting the app.
 */
object LauncherIconManager {

    fun applyLauncherCostume(context: Context, costume: LauncherIconCostume): Result<LauncherIconCostume> {
        return runCatching {
            val appContext = context.applicationContext ?: context
            val pm = appContext.packageManager
            val pkg = appContext.packageName
            LauncherIconCostume.entries.forEach { entry ->
                val state = if (entry == costume) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, entry.aliasClassName),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            }
            costume
        }
    }

    fun resolveActiveCostume(context: Context): LauncherIconCostume {
        return runCatching {
            val appContext = context.applicationContext ?: context
            val pm = appContext.packageManager
            val pkg = appContext.packageName
            LauncherIconCostume.entries.firstOrNull { entry ->
                val state = pm.getComponentEnabledSetting(ComponentName(pkg, entry.aliasClassName))
                state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: LauncherIconCostume.OBSIDIAN_PRISM
        }.getOrDefault(LauncherIconCostume.OBSIDIAN_PRISM)
    }
}
