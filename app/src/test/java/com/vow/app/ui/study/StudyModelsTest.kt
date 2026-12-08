package com.vow.app.ui.study

import org.junit.Assert.assertEquals
import org.junit.Test

class StudyModelsTest {
    @Test fun eightToTwelve_standard_isSevenCycles() {
        val s = Slicer.slice(8 * 60, 12 * 60, Rhythm.Standard)
        assertEquals(7, Slicer.cycles(s))
        assertEquals(6, s.count { it.isBreak })
        assertEquals(12 * 60, s.last().endMin)
        assertEquals(210 + 6 * 15, Slicer.projectedXp(s))
    }

    @Test fun eightToTwelve_deep_isFourCycles() {
        val s = Slicer.slice(8 * 60, 12 * 60, Rhythm.Deep)
        assertEquals(4, Slicer.cycles(s))
        assertEquals(false, s.last().isBreak)
    }

    @Test fun shortWindow_neverStacksFocusWithoutBreak() {
        val s = Slicer.slice(0, 60, Rhythm.Standard)
        assertEquals(1, Slicer.cycles(s))
    }

    @Test fun tiers() {
        assertEquals(Tier.Initiate, Tier.of(180))
        assertEquals(Tier.Seeker, Tier.of(350))
        assertEquals(Tier.Acharya, Tier.of(850))
    }

    @Test fun cohortHasTwentyFive() {
        assertEquals(25, sampleCohort(0, false, false).size)
    }
}
