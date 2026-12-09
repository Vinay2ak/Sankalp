package com.vow.app.lock

import com.vow.app.data.db.entity.DayStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseAppsTest {

    private val start = 6 * 60
    private val end = 23 * 60

    @Test fun cannotReleaseDuringAnArmedDayInsideTheWindow() =
        assertFalse(LockPolicy.canReleaseApps(DayStatus.ARMED, start, end, 12 * 60))

    @Test fun canReleaseWhenNoUnfinishedTaskIsLeft() =
        assertTrue(LockPolicy.canReleaseApps(DayStatus.ARMED, start, end, 12 * 60, hasUnfinishedTasks = false))

    @Test fun canReleaseOnceTodayUnlocks() =
        assertTrue(LockPolicy.canReleaseApps(DayStatus.UNLOCKED, start, end, 12 * 60))

    @Test fun canReleaseAfterAnOverride() =
        assertTrue(LockPolicy.canReleaseApps(DayStatus.SCARRED, start, end, 12 * 60))

    @Test fun canReleaseOutsideTheLockWindow() =
        assertTrue(LockPolicy.canReleaseApps(DayStatus.ARMED, start, end, 23 * 60 + 30))

    @Test fun canReleaseWithNoActiveDay() =
        assertTrue(LockPolicy.canReleaseApps(null, start, end, 12 * 60))

    @Test fun curatedListHasNoDuplicatesAndNoEssentialApps() {
        val packages = DistractingApps.ALL.map { it.packageName }
        assertEquals(packages.size, packages.toSet().size)
        assertTrue(packages.none { it in LockPolicy.SAFETY_PACKAGES })
        assertTrue("com.whatsapp" !in packages)
        assertEquals("Instagram", DistractingApps.find("com.instagram.android")?.label)
    }
}
