package com.vow.app.lock

import com.vow.app.data.db.entity.DayStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShouldBlockTest {

    private val own = "com.vow.app"
    private val insta = "com.instagram.android"
    private val noon = 12 * 60

    private val armed = LockSnapshot(
        loaded = true,
        contractFrozen = true,
        dayNumber = 3,
        dayStatus = DayStatus.ARMED,
        lockWindowStart = 6 * 60,
        lockWindowEnd = 23 * 60,
        restrictedPackages = setOf(insta, "com.android.settings", "com.android.dialer", "com.phonepe.app"),
        remainingTasks = listOf(RemainingTask("Study", 0, 60, 0, 10)),
    )

    @Test
    fun nothingIsBlockedWhenNoTaskIsLeft() {
        assertFalse(block(insta, armed.copy(remainingTasks = emptyList())))
    }

    private fun block(pkg: String?, snapshot: LockSnapshot = armed, minute: Int = noon, safe: Set<String> = emptySet()) =
        LockPolicy.shouldBlock(pkg, snapshot, minute, own, safe)

    @Test fun blocksListedAppOnArmedDayInWindow() = assertTrue(block(insta))

    @Test fun nothingKnownInFrontIsNotBlocked() = assertFalse(block(null))

    @Test fun unlistedAppIsNotBlocked() = assertFalse(block("com.whatsapp"))

    @Test fun unlockedDayIsNotBlocked() = assertFalse(block(insta, armed.copy(dayStatus = DayStatus.UNLOCKED)))

    @Test fun outsideLockWindowIsNotBlocked() = assertFalse(block(insta, minute = 2 * 60))

    @Test fun unfrozenContractIsNotBlocked() = assertFalse(block(insta, armed.copy(contractFrozen = false)))

    @Test fun safetyAndUpiAppsAreNeverBlockedEvenIfListed() {
        assertFalse(block("com.android.dialer"))
        assertFalse(block("com.phonepe.app"))
    }

    @Test fun settingsIsNeverBlockedWholesale() = assertFalse(block("com.android.settings"))

    @Test fun ownAppAndRuntimeSafeAppsAreNeverBlocked() {
        assertFalse(block(own, armed.copy(restrictedPackages = setOf(own))))
        assertFalse(block(insta, safe = setOf(insta)))
    }
}
