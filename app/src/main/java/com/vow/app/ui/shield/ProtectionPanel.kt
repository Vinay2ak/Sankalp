package com.vow.app.ui.shield

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.vow.app.admin.VowDeviceAdminReceiver
import com.vow.app.lock.HealthVerdict
import com.vow.app.lock.LockHealthReport
import com.vow.app.lock.OemBatteryGuides
import com.vow.app.lock.ProtectionStatus
import com.vow.app.ui.components.HairlinePanel
import com.vow.app.ui.components.VowButton
import com.vow.app.ui.components.VowButtonKind
import com.vow.app.ui.theme.ObsidianSignalTokens as T
import com.vow.app.ui.theme.VowTextStyles

/**
 * Setup and health monitor for every OS grant the contract and UPI capture rely on, each
 * with a one-tap deep link.
 */
@Composable
fun ProtectionPanel(
    status: ProtectionStatus,
    lastCaptureAt: Long?,
    health: LockHealthReport,
    onStartHealthTest: () -> Unit,
    onEndHealthTest: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        onChanged()
    }

    Column(verticalArrangement = Arrangement.spacedBy(T.Space.md)) {
        LockHealthPanel(health, status, onStartHealthTest, onEndHealthTest)
        PermissionCard()
        HealthPanel(status, lastCaptureAt)

        HairlinePanel(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            GrantRow(
                title = "UPI notification access",
                description = "Captures payments from PhonePe, Paytm and Google Pay.",
                granted = status.upiListener,
                notice = "Privacy: SANKALP reads notifications from exactly three apps (com.phonepe.app, net.one97.paytm, " +
                    "com.google.android.apps.nbu.paisa.user). Every other notification is discarded by package name before " +
                    "its text is read. No SMS access, no network. Captures stay in SANKALP's encrypted on-device database.",
            ) { context.launchSafely(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

            GrantRow(
                title = "Usage access (needed to block apps)",
                description = "Lets SANKALP see which app is in front, to block your listed apps. Also asks to add a payment " +
                    "right after a UPI PIN screen closes.",
                granted = status.usageAccess,
                notice = "Privacy: Android tells SANKALP only which app and screen was open, never what is on it. SANKALP can't " +
                    "see your PIN, balance, amount or who you paid, so you type the amount and name.",
            ) { context.launchSafely(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }

            GrantRow(
                title = "Open over other apps (needed to block apps)",
                description = "Lets SANKALP put its lock page in front of a blocked app.",
                granted = status.openOverApps,
                notice = "Android only lets a background app open a screen when it has this permission. SANKALP " +
                    "never draws anything over other apps with it, so payment apps see nothing on top of them.",
            ) {
                context.launchSafely(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                )
            }

            GrantRow(
                title = "Contract Guard (device admin)",
                description = "Optional. SANKALP can't be uninstalled during an armed day until you switch this off.",
                granted = status.deviceAdmin,
            ) { context.launchSafely(VowDeviceAdminReceiver.activationIntent(context)) }

            GrantRow(
                title = "Battery: unrestricted",
                description = "Stops Android from killing UPI capture in the background.",
                granted = status.batteryExempt,
            ) { context.requestBatteryExemption() }
            OemBatteryGuidance(context)

            GrantRow(
                title = "Notifications",
                description = "Payment prompts and live contract status.",
                granted = status.notifications,
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.launchSafely(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }
            }
        }
    }
}

/**
 * Lock Health Check: proves on this exact phone that the lock engine survives 24 hours of
 * normal use (battery saver, cleaners, restarts). Any kill fails the test and shows the
 * brand-specific fix.
 */
@Composable
private fun LockHealthPanel(
    report: LockHealthReport,
    status: ProtectionStatus,
    onStart: () -> Unit,
    onEnd: () -> Unit,
) {
    val color = when (report.verdict) {
        HealthVerdict.PASSED -> T.Emerald
        HealthVerdict.FAILED -> T.Vermilion
        HealthVerdict.RUNNING -> T.Amber
        HealthVerdict.NOT_TESTED -> T.TextSecondary
    }
    HairlinePanel(
        Modifier.fillMaxWidth(),
        accent = if (report.verdict == HealthVerdict.FAILED) T.Vermilion else null,
        verticalArrangement = Arrangement.spacedBy(T.Space.sm),
    ) {
        Text(
            when (report.verdict) {
                HealthVerdict.NOT_TESTED -> "LOCK HEALTH CHECK · NOT RUN"
                HealthVerdict.RUNNING -> "LOCK HEALTH CHECK · ${(report.progress * 100).toInt()}% OF 24H"
                HealthVerdict.PASSED -> "LOCK HEALTH CHECK · PASSED"
                HealthVerdict.FAILED -> "LOCK HEALTH CHECK · FAILED"
            },
            style = VowTextStyles.telemetry,
            color = color,
        )
        Text(
            when (report.verdict) {
                HealthVerdict.NOT_TESTED ->
                    "Many phones (Xiaomi, Vivo, OPPO, realme) quietly kill background apps. Run this once: " +
                        "SANKALP keeps its lock engine running for 24 hours while you use your phone normally, " +
                        "and tells you if your phone stopped it even once."
                HealthVerdict.RUNNING ->
                    "Use your phone normally. Restart it at least once to check SANKALP comes back. " +
                        "Kills so far: ${report.kills}. Restarts survived: ${report.reboots}."
                HealthVerdict.PASSED ->
                    "Your phone kept SANKALP alive for 24 hours" +
                        (if (report.reboots > 0) " and through ${report.reboots} restart(s)" else "") +
                        ". The lock will hold on this phone."
                HealthVerdict.FAILED ->
                    "Your phone stopped SANKALP ${report.kills} time(s), about ${report.killedMinutes} min in total. " +
                        "Turn on every item below, follow your phone's battery steps, then run the check again."
            },
            style = MaterialTheme.typography.bodySmall,
            color = T.TextSecondary,
        )
        if (report.verdict == HealthVerdict.RUNNING) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(T.Elevated),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(report.progress)
                        .height(3.dp)
                        .background(color),
                )
            }
        }
        if (report.verdict == HealthVerdict.NOT_TESTED && !status.batteryExempt) {
            Text(
                "Tip: set Battery to unrestricted below first, or the check will likely fail.",
                style = MaterialTheme.typography.bodySmall,
                color = T.Amber,
            )
        }
        when (report.verdict) {
            HealthVerdict.NOT_TESTED ->
                VowButton("Start 24-hour check", onClick = onStart, modifier = Modifier.fillMaxWidth())
            HealthVerdict.RUNNING ->
                VowButton("Stop check", onClick = onEnd, kind = VowButtonKind.Secondary, modifier = Modifier.fillMaxWidth())
            HealthVerdict.PASSED ->
                VowButton("Done", onClick = onEnd, kind = VowButtonKind.Positive, modifier = Modifier.fillMaxWidth())
            HealthVerdict.FAILED -> Row(horizontalArrangement = Arrangement.spacedBy(T.Space.sm)) {
                VowButton("Run again", onClick = onStart, modifier = Modifier.weight(1f))
                VowButton("Close", onClick = onEnd, kind = VowButtonKind.Secondary, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Every permission in plain words, mirroring AndroidManifest.xml. Keep the two in sync.
 */
@Composable
private fun PermissionCard() {
    var open by rememberSaveable { mutableStateOf(false) }
    HairlinePanel(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Text(
            (if (open) "▾ " else "▸ ") + "WHAT SANKALP CAN AND CAN'T DO",
            style = VowTextStyles.sourceTag,
            color = T.TextSecondary,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .padding(vertical = T.Space.xs),
        )
        Text(
            "Internet is used only if you join the Friends Circle, and then only your name, XP, streak and day are shared. " +
                "Tasks, notes, payments and apps never leave your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = T.Emerald,
        )
        if (open) {
            PERMISSION_LINES.forEach { (name, why) ->
                Column(Modifier.padding(vertical = 2.dp)) {
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    Text(why, style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
                }
            }
        }
    }
}

private val PERMISSION_LINES = listOf(
    "Notification access" to
        "Reads payment notifications from PhonePe, Paytm and Google Pay only. Every other app's notifications are ignored unread.",
    "Usage access (needed to block apps)" to
        "Tells SANKALP which app is open, never what is on the screen. Used to spot a blocked app, and to ask about a " +
            "payment after a UPI PIN screen closes.",
    "Open over other apps (needed to block apps)" to
        "Lets SANKALP open its lock page in front of a blocked app. SANKALP never draws over other apps with it.",
    "Device admin (optional)" to
        "Only makes uninstalling need one extra step during an armed day. SANKALP never locks your screen, wipes your " +
            "phone or sets passwords. Switch it off any time no day is armed.",
    "Battery: unrestricted" to
        "Stops your phone from killing the lock engine in the background.",
    "Notifications" to
        "Shows today's lock status and payment prompts.",
    "Start at boot" to
        "Turns the lock back on after you restart your phone.",
    "Never asked for" to
        "Internet, SMS, contacts, location, microphone or accessibility. " +
            "Proof photos open your own camera app and stay in SANKALP's private storage.",
)

@Composable
private fun HealthPanel(status: ProtectionStatus, lastCaptureAt: Long?) {
    val healthColor = if (status.upiListener) T.Emerald else T.Vermilion
    HairlinePanel(Modifier.fillMaxWidth(), accent = if (status.upiListener) null else healthColor) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    !status.upiListener -> "UPI CAPTURE · OFF"
                    lastCaptureAt == null -> "UPI CAPTURE · LISTENING · NO CAPTURES YET"
                    else -> "UPI CAPTURE · LAST " +
                        DateUtils.getRelativeTimeSpanString(lastCaptureAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                            .toString().uppercase()
                },
                style = VowTextStyles.telemetry,
                color = healthColor,
                modifier = Modifier.weight(1f),
            )
            Text("${status.grantedCount}/${status.totalCount}", style = VowTextStyles.telemetry, color = T.TextSecondary)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(T.Elevated),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(status.grantedCount.toFloat() / status.totalCount)
                    .height(3.dp)
                    .background(healthColor),
            )
        }
    }
}

@Composable
private fun OemBatteryGuidance(context: Context) {
    var open by rememberSaveable { mutableStateOf(false) }
    val guide = remember { OemBatteryGuides.forThisDevice(context.packageName) }
    Column(Modifier.padding(bottom = T.Space.sm)) {
        Text(
            (if (open) "▾ " else "▸ ") + "${guide.brand.uppercase()} BATTERY STEPS",
            style = VowTextStyles.sourceTag,
            color = T.TextSecondary,
            modifier = Modifier
                .clickable(role = Role.Button) { open = !open }
                .padding(vertical = T.Space.sm),
        )
        if (open) {
            guide.steps.forEachIndexed { i, step ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text("${i + 1}. ", style = VowTextStyles.sourceTag, color = T.Vermilion)
                    Text(step, style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
                }
            }
            if (guide.intents.isNotEmpty()) {
                VowButton(
                    "Open ${guide.brand.substringBefore(' ')} settings",
                    onClick = { context.launchFirstAvailable(guide.intents) },
                    kind = VowButtonKind.Secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = T.Space.sm),
                )
            }
        }
    }
}

@Composable
private fun GrantRow(
    title: String,
    description: String,
    granted: Boolean,
    hint: String? = null,
    notice: String? = null,
    onEnable: () -> Unit,
) {
    Column(Modifier.padding(vertical = T.Space.sm), verticalArrangement = Arrangement.spacedBy(T.Space.xs)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !granted, role = Role.Button, onClick = onEnable),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(T.Space.md),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(description, style = MaterialTheme.typography.bodySmall, color = T.TextSecondary)
            }
            val color = if (granted) T.Emerald else T.Vermilion
            Box(
                Modifier
                    .border(T.Hairline, color, RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(if (granted) "ON" else "ENABLE", style = VowTextStyles.sourceTag, color = color)
            }
        }
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = T.Amber)
        if (notice != null) {
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = T.TextSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(T.Canvas, RoundedCornerShape(T.ControlRadius))
                    .border(T.Hairline, T.HairlineBorder, RoundedCornerShape(T.ControlRadius))
                    .padding(T.Space.md),
            )
        }
    }
}

private fun Context.launchSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
        )
    } catch (_: SecurityException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

/** OEM screens move between firmware versions; try each known one, then fall back to App info. */
private fun Context.launchFirstAvailable(intents: List<Intent>) {
    for (intent in intents) {
        try {
            startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            continue
        }
    }
    launchSafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
}

@SuppressLint("BatteryLife")
private fun Context.requestBatteryExemption() {
    launchSafely(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
}
