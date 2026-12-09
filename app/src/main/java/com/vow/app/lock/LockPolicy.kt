package com.vow.app.lock

import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.UpiSource
import com.vow.app.data.repository.LockRepository

/** Pure, unit-tested blocking rules. No Android types, so every rule is testable on the JVM. */
object LockPolicy {

    /** Browser package → URL-bar view ids, in priority order. */
    val BROWSER_URL_BARS: Map<String, List<String>> = mapOf(
        "com.android.chrome" to listOf("com.android.chrome:id/url_bar"),
        "com.chrome.beta" to listOf("com.chrome.beta:id/url_bar"),
        "com.brave.browser" to listOf("com.brave.browser:id/url_bar"),
        "com.sec.android.app.sbrowser" to listOf(
            "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            "com.sec.android.app.sbrowser:id/custom_tab_toolbar_url_bar_text",
        ),
        "com.sec.android.app.sbrowser.beta" to listOf(
            "com.sec.android.app.sbrowser.beta:id/location_bar_edit_text",
        ),
    )

    /** Settings and installer surfaces that could disable or uninstall VOW. */
    val TAMPER_PACKAGES: Set<String> = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
    )

    /**
     * Never blocked, even if the user lists them: telephony, dialers, emergency, System UI,
     * and the three whitelisted UPI apps.
     */
    val SAFETY_PACKAGES: Set<String> = setOf(
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.incallui",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.google.android.apps.emergencyassist",
        "com.samsung.android.emergencymode.service",
        "com.samsung.android.app.safetyassurance",
        "com.android.cellbroadcastreceiver",
        "com.google.android.cellbroadcastreceiver",
        "com.android.cellbroadcastreceiver.module",
        "com.android.systemui",
    ) + UpiSource.entries.map { it.packageName }

    fun isSafe(packageName: String, ownPackage: String, runtimeSafe: Set<String>): Boolean =
        packageName == ownPackage || packageName in SAFETY_PACKAGES || packageName in runtimeSafe

    /**
     * Extracts a lowercase host from URL-bar text, which may be a full URL, a bare domain,
     * or a search query. Search queries (no dot, or containing spaces) return null.
     */
    fun hostOf(urlBarText: String): String? {
        val raw = urlBarText.trim().lowercase()
        if (raw.isEmpty() || raw.contains(' ')) return null
        val host = raw.substringAfter("://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfter('@')
            .substringBefore(':')
            .trimEnd('.')
        return host.takeIf { it.contains('.') && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' } }
    }

    /**
     * True when [foregroundPackage] must be blocked right now: the day is armed, inside the
     * lock window, the app is on the contract's list, and it is not a safety app. Settings and
     * installers are never blocked wholesale (Wi-Fi, SOS and emergency info live there).
     */
    fun shouldBlock(
        foregroundPackage: String?,
        snapshot: LockSnapshot,
        minuteOfDay: Int,
        ownPackage: String,
        runtimeSafe: Set<String>,
    ): Boolean =
        foregroundPackage != null &&
            snapshot.isEnforcing(minuteOfDay) &&
            foregroundPackage in snapshot.restrictedPackages &&
            foregroundPackage !in TAMPER_PACKAGES &&
            !isSafe(foregroundPackage, ownPackage, runtimeSafe)

    /**
     * Apps may be taken off an armed contract's block list only when today is not being
     * enforced: the day is not ARMED (tasks done, or no active day), or it is outside the
     * lock window. Releasing mid-day would simply undo the lock.
     */
    fun canReleaseApps(
        todayStatus: DayStatus?,
        lockWindowStart: Int,
        lockWindowEnd: Int,
        minuteOfDay: Int,
        hasUnfinishedTasks: Boolean = true,
    ): Boolean =
        todayStatus != DayStatus.ARMED || !hasUnfinishedTasks ||
            !LockRepository.isWithinLockWindow(lockWindowStart, lockWindowEnd, minuteOfDay)

    /** "m.youtube.com" matches "youtube.com"; "notyoutube.com" does not. */
    fun isDomainBlocked(host: String, blocked: Set<String>): Boolean =
        blocked.any { d -> host == d || host.endsWith(".$d") }
}
