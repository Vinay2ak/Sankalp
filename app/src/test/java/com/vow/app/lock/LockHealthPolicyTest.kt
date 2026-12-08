package com.vow.app.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LockHealthPolicyTest {

    private val min = 60_000L
    private val start = 1_000_000_000_000L

    @Test fun noPreviousBeatIsNotAGap() {
        assertNull(LockHealthPolicy.classifyGap(0L, 0L, start, 5_000L))
    }

    @Test fun shortSilenceIsNotAGap() {
        assertNull(LockHealthPolicy.classifyGap(start, 50 * min, start + 2 * min, 52 * min))
    }

    @Test fun longSilenceWithUptimeGoingOnIsAKill() {
        val gap = LockHealthPolicy.classifyGap(start, 50 * min, start + 30 * min, 80 * min)!!
        assertEquals(GapCause.KILLED, gap.cause)
        assertEquals(30L, gap.minutes)
    }

    @Test fun uptimeResetIsAReboot() {
        val gap = LockHealthPolicy.classifyGap(start, 500 * min, start + 4 * min, 1 * min)!!
        assertEquals(GapCause.REBOOT, gap.cause)
    }

    @Test fun noTestMeansNotTested() {
        val r = LockHealthPolicy.evaluate(null, start, emptyList(), start + min)
        assertEquals(HealthVerdict.NOT_TESTED, r.verdict)
        assertEquals(true, r.aliveNow)
    }

    @Test fun aliveWithoutKillsIsRunningThenPassed() {
        val running = LockHealthPolicy.evaluate(start, start + 60 * min, emptyList(), start + 60 * min)
        assertEquals(HealthVerdict.RUNNING, running.verdict)
        val end = start + LockHealthPolicy.TEST_MILLIS
        assertEquals(HealthVerdict.PASSED, LockHealthPolicy.evaluate(start, end, emptyList(), end).verdict)
    }

    @Test fun rebootsDoNotFailTheTest() {
        val end = start + LockHealthPolicy.TEST_MILLIS
        val reboot = EngineGap(start + 10 * min, start + 14 * min, GapCause.REBOOT)
        val r = LockHealthPolicy.evaluate(start, end, listOf(reboot), end)
        assertEquals(HealthVerdict.PASSED, r.verdict)
        assertEquals(1, r.reboots)
    }

    @Test fun aKillFailsTheTest() {
        val kill = EngineGap(start + 10 * min, start + 40 * min, GapCause.KILLED)
        val r = LockHealthPolicy.evaluate(start, start + 50 * min, listOf(kill), start + 50 * min)
        assertEquals(HealthVerdict.FAILED, r.verdict)
        assertEquals(1, r.kills)
        assertEquals(30L, r.killedMinutes)
    }

    @Test fun deadEngineRightNowFailsTheTest() {
        val r = LockHealthPolicy.evaluate(start, start + 10 * min, emptyList(), start + 30 * min)
        assertEquals(HealthVerdict.FAILED, r.verdict)
        assertEquals(20L, r.killedMinutes)
    }

    @Test fun gapsBeforeTheTestAreIgnored() {
        val old = EngineGap(start - 90 * min, start - 60 * min, GapCause.KILLED)
        val r = LockHealthPolicy.evaluate(start, start + 5 * min, listOf(old), start + 5 * min)
        assertEquals(HealthVerdict.RUNNING, r.verdict)
    }

    @Test fun encodeDecodeRoundTrip() {
        val gaps = listOf(
            EngineGap(1L, 2L, GapCause.KILLED),
            EngineGap(3L, 4L, GapCause.REBOOT),
        )
        assertEquals(gaps, LockHealthPolicy.decode(LockHealthPolicy.encode(gaps)))
        assertEquals(emptyList<EngineGap>(), LockHealthPolicy.decode(""))
        assertEquals(emptyList<EngineGap>(), LockHealthPolicy.decode("garbage;1:2"))
    }
}
