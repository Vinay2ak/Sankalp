package com.vow.app.lock

import com.vow.app.lock.QuoteEngine.AppKind
import com.vow.app.lock.QuoteEngine.Interest
import com.vow.app.lock.QuoteEngine.TimeSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteEngineTest {

    private fun ctx(
        pkg: String = "com.instagram.android",
        label: String = "Instagram",
        hour: Int = 14,
        day: Int = 3,
        tasks: Int = 2,
        goal: String = "Strong fullstack",
    ) = QuoteEngine.Context(label, pkg, hour, day, tasks, goal)

    @Test fun classifiesApps() {
        assertEquals(AppKind.SOCIAL, QuoteEngine.appKind("com.instagram.android"))
        assertEquals(AppKind.VIDEO, QuoteEngine.appKind("com.google.android.youtube"))
        assertEquals(AppKind.GAME, QuoteEngine.appKind("com.garena.game.ffi"))
        assertEquals(AppKind.OTHER, QuoteEngine.appKind("com.example.notes"))
    }

    @Test fun classifiesTime() {
        assertEquals(TimeSlot.MORNING, QuoteEngine.timeSlot(7))
        assertEquals(TimeSlot.AFTERNOON, QuoteEngine.timeSlot(14))
        assertEquals(TimeSlot.EVENING, QuoteEngine.timeSlot(19))
        assertEquals(TimeSlot.NIGHT, QuoteEngine.timeSlot(23))
        assertEquals(TimeSlot.LATE_NIGHT, QuoteEngine.timeSlot(2))
    }

    @Test fun readsInterestFromGoal() {
        assertEquals(Interest.CODING, QuoteEngine.interest("Strong fullstack"))
        assertEquals(Interest.EXAM, QuoteEngine.interest("Crack NEET 2027"))
        assertEquals(Interest.FITNESS, QuoteEngine.interest("Lose weight, gym daily"))
        assertEquals(Interest.BUSINESS, QuoteEngine.interest("Get 10 clients for my startup"))
        assertEquals(Interest.GENERAL, QuoteEngine.interest("Be a better person"))
    }

    @Test fun everyRotationFillsAllPlaceholdersInBothLanguages() {
        val contexts = listOf(
            ctx(), ctx(hour = 7), ctx(hour = 23), ctx(hour = 2), ctx(hour = 19, tasks = 0),
            ctx(pkg = "com.google.android.youtube", label = "YouTube", goal = "Crack NEET"),
            ctx(pkg = "com.garena.game.ffi", label = "Free Fire", goal = "gym"),
            ctx(pkg = "com.example.x", label = "X", goal = ""),
        )
        for (c in contexts) for (r in 0 until 12) {
            val q = QuoteEngine.pick(c, r)
            for (line in listOf(q.english, q.hinglish)) {
                val text = line.title + " " + line.body
                assertFalse("unfilled placeholder in: $text", text.contains('{') || text.contains('}'))
                assertTrue(line.title.isNotBlank() && line.body.isNotBlank())
            }
            assertTrue(q.emoji.isNotBlank())
        }
    }

    @Test fun neverTalksAboutTasksLeftWhenNoneAreLeft() {
        for (r in 0 until 20) {
            val q = QuoteEngine.pick(ctx(tasks = 0), r)
            assertFalse(q.english.body.contains("0 task"))
        }
    }

    @Test fun matchesTheAppAndInterest() {
        val q = QuoteEngine.pick(ctx(), 0)
        // Instagram + coding goal: the top match is the social x coding line.
        assertTrue(q.english.title.contains("commits") || q.english.body.contains("Instagram") || q.english.title.contains("Instagram"))
    }

    @Test fun rotationChangesTheLine() {
        val seen = (0 until 6).map { QuoteEngine.pick(ctx(), it).english.title }.toSet()
        assertTrue(seen.size > 1)
        assertNotEquals(QuoteEngine.pick(ctx(), 0).english, QuoteEngine.pick(ctx(), 1).english)
    }
}
