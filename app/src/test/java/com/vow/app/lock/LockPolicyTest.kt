package com.vow.app.lock

import com.vow.app.data.db.entity.DayStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {

    private val blocked = setOf("instagram.com", "youtube.com", "x.com", "reddit.com")

    @Test
    fun hostOf_handlesUrlsBareDomainsAndSearchQueries() {
        assertEquals("m.youtube.com", LockPolicy.hostOf("https://m.youtube.com/watch?v=abc"))
        assertEquals("youtube.com", LockPolicy.hostOf("youtube.com/shorts/xyz"))
        assertEquals("www.reddit.com", LockPolicy.hostOf("  WWW.Reddit.com  "))
        assertEquals("x.com", LockPolicy.hostOf("x.com"))
        assertEquals("instagram.com", LockPolicy.hostOf("https://user@instagram.com:443/p/1"))
        assertNull(LockPolicy.hostOf("how to focus better"))
        assertNull(LockPolicy.hostOf("youtube"))
        assertNull(LockPolicy.hostOf(""))
    }

    @Test
    fun domainMatching_coversSubdomainsButNotLookalikes() {
        assertTrue(LockPolicy.isDomainBlocked("youtube.com", blocked))
        assertTrue(LockPolicy.isDomainBlocked("m.youtube.com", blocked))
        assertTrue(LockPolicy.isDomainBlocked("old.reddit.com", blocked))
        assertFalse(LockPolicy.isDomainBlocked("notyoutube.com", blocked))
        assertFalse(LockPolicy.isDomainBlocked("box.com", blocked))
        assertFalse(LockPolicy.isDomainBlocked("x.com.evil.net", blocked))
    }

    @Test
    fun safetyWhitelist_neverBlocksCallsEmergencyUpiOrVow() {
        val own = "com.vow.app"
        listOf(
            "com.android.phone",
            "com.google.android.dialer",
            "com.android.emergency",
            "com.android.cellbroadcastreceiver",
            "com.google.android.cellbroadcastreceiver",
            "com.samsung.android.emergencymode.service",
            "com.android.systemui",
            "com.phonepe.app",
            "net.one97.paytm",
            "com.google.android.apps.nbu.paisa.user",
            own,
        ).forEach { assertTrue(it, LockPolicy.isSafe(it, own, emptySet())) }

        assertTrue(LockPolicy.isSafe("com.oem.dialer", own, setOf("com.oem.dialer")))
        assertFalse(LockPolicy.isSafe("com.instagram.android", own, emptySet()))
    }

    @Test
    fun snapshot_enforcesOnlyWhenArmedFrozenAndInsideWindow() {
        val armed = LockSnapshot(
            loaded = true,
            contractFrozen = true,
            dayNumber = 3,
            dayStatus = DayStatus.ARMED,
            lockWindowStart = 6 * 60,
            lockWindowEnd = 23 * 60,
            remainingTasks = listOf(RemainingTask("Study", 0, 60, 0, 10)),
        )
        assertTrue(armed.isEnforcing(10 * 60))
        assertFalse(armed.copy(remainingTasks = emptyList()).isEnforcing(10 * 60))
        assertFalse(armed.isEnforcing(5 * 60))
        assertFalse(armed.isEnforcing(23 * 60 + 30))
        assertFalse(armed.copy(dayStatus = DayStatus.UNLOCKED).isEnforcing(10 * 60))
        assertFalse(armed.copy(dayStatus = DayStatus.SCARRED).isEnforcing(10 * 60))
        assertFalse(armed.copy(contractFrozen = false).isEnforcing(10 * 60))

        val overnight = armed.copy(lockWindowStart = 22 * 60, lockWindowEnd = 2 * 60)
        assertTrue(overnight.isEnforcing(23 * 60))
        assertTrue(overnight.isEnforcing(60))
        assertFalse(overnight.isEnforcing(12 * 60))
    }
}
