package com.vow.app.lock

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.vow.app.admin.VowDeviceAdminReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ProtectionStatus(
    val deviceAdmin: Boolean = false,
    val batteryExempt: Boolean = false,
    val notifications: Boolean = false,
    val upiListener: Boolean = false,
    val usageAccess: Boolean = false,
    val openOverApps: Boolean = false,
) {
    val grantedCount: Int
        get() = listOf(deviceAdmin, batteryExempt, notifications, upiListener, usageAccess, openOverApps).count { it }

    val totalCount: Int get() = 6

    /** Both are needed for a blocked app to be replaced by SANKALP's lock page. */
    val canBlockApps: Boolean get() = usageAccess && openOverApps
}

/** Reads which OS-level grants SANKALP holds. Cheap; call on every resume. */
@Singleton
class ProtectionChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun check(): ProtectionStatus = ProtectionStatus(
        deviceAdmin = VowDeviceAdminReceiver.isActive(context),
        batteryExempt = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true,
        notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
        upiListener = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context),
        usageAccess = hasUsageAccess(),
        openOverApps = Settings.canDrawOverlays(context),
    )

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}

/** Per-OEM battery-killer guidance, with deep links that are tried in order. */
data class OemBatteryGuide(val brand: String, val steps: List<String>, val intents: List<Intent>)

object OemBatteryGuides {

    fun forThisDevice(packageName: String): OemBatteryGuide {
        val maker = Build.MANUFACTURER.lowercase()
        return when {
            maker in setOf("xiaomi", "redmi", "poco") -> OemBatteryGuide(
                brand = "Xiaomi / Redmi / POCO (HyperOS, MIUI)",
                steps = listOf(
                    "Security app → Permissions → Autostart → turn ON for SANKALP.",
                    "Settings → Apps → SANKALP → Battery saver → No restrictions.",
                    "Recents: long-press SANKALP → tap the lock icon so it is never cleared.",
                ),
                intents = listOf(
                    component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                    component("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                        .putExtra("package_name", packageName).putExtra("package_label", "SANKALP"),
                ),
            )
            maker in setOf("oneplus", "oppo", "realme") -> OemBatteryGuide(
                brand = "OnePlus / OPPO / realme (OxygenOS, ColorOS)",
                steps = listOf(
                    "Settings → Battery → (Advanced settings) → App battery management → SANKALP → Allow background activity / Don't optimise.",
                    "Settings → Apps → Auto launch (Startup manager) → turn ON for SANKALP.",
                    "Recents: pull down on SANKALP's card (or ⋮ → Lock) so it is never cleared.",
                ),
                intents = listOf(
                    component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                    component("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"),
                    component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
                ),
            )
            maker == "samsung" -> OemBatteryGuide(
                brand = "Samsung (One UI)",
                steps = listOf(
                    "Settings → Apps → SANKALP → Battery → Unrestricted.",
                    "Settings → Battery → Background usage limits → Never sleeping apps → add SANKALP.",
                    "Make sure SANKALP is NOT in Sleeping apps or Deep sleeping apps.",
                ),
                intents = listOf(
                    component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                    component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
                ),
            )
            else -> OemBatteryGuide(
                brand = Build.MANUFACTURER.replaceFirstChar(Char::uppercase),
                steps = listOf(
                    "Settings → Apps → SANKALP → Battery → Unrestricted (or \"Don't optimise\").",
                    "Disable any \"auto-clean\" or \"app freezer\" for SANKALP in your phone's manager app.",
                ),
                intents = emptyList(),
            )
        }
    }

    private fun component(pkg: String, cls: String): Intent =
        Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
