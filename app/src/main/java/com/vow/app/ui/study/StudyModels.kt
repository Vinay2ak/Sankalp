package com.vow.app.ui.study

/**
 * Pure data and rules for the Study OS prototype (Resolve, Focus, Move, Cohort).
 * Everything here is deterministic so it can be unit tested without Android.
 */

enum class Tier(val label: String, val minXp: Int, val nextXp: Int?) {
    Initiate("Initiate", 0, 300),
    Seeker("Seeker", 300, 800),
    Acharya("Acharya", 800, null);

    val levelNumber: Int get() = ordinal + 1

    companion object {
        fun of(xp: Int): Tier = when {
            xp >= 800 -> Acharya
            xp >= 300 -> Seeker
            else -> Initiate
        }
    }
}

enum class Rhythm(val focusMin: Int, val breakMin: Int, val label: String) {
    Standard(30, 5, "30m Focus / 5m Break"),
    Deep(50, 10, "50m / 10m Deep Work"),
}

data class Slice(val index: Int, val startMin: Int, val endMin: Int, val isBreak: Boolean) {
    val minutes: Int get() = endMin - startMin
}

object Slicer {
    /** Focus blocks with a break after each, never a trailing break, never past [endMin]. */
    fun slice(startMin: Int, endMin: Int, rhythm: Rhythm): List<Slice> {
        val out = mutableListOf<Slice>()
        var t = startMin
        var cycle = 0
        while (t + rhythm.focusMin <= endMin) {
            out += Slice(cycle, t, t + rhythm.focusMin, isBreak = false)
            t += rhythm.focusMin
            if (t + rhythm.breakMin + rhythm.focusMin <= endMin) {
                out += Slice(cycle, t, t + rhythm.breakMin, isBreak = true)
                t += rhythm.breakMin
            } else {
                break
            }
            cycle++
        }
        return out
    }

    fun cycles(slices: List<Slice>): Int = slices.count { !it.isBreak }
    fun focusMinutes(slices: List<Slice>): Int = slices.filter { !it.isBreak }.sumOf { it.minutes }

    /** 1 XP per focus minute (same rule as the app) plus a capped +15 per break game. */
    fun projectedXp(slices: List<Slice>): Int =
        focusMinutes(slices) + slices.count { it.isBreak } * BREAK_GAME_XP

    const val BREAK_GAME_XP = 15
}

fun clock(min: Int): String {
    val h = (min / 60) % 24
    val m = min % 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%02d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
}

fun shortClock(min: Int): String = "%02d:%02d".format((min / 60) % 24, min % 60)

fun hm(totalMin: Int): String = "${totalMin / 60}h %02dm".format(totalMin % 60)

val Subjects = listOf(
    "Organic Chemistry", "Electrochemistry", "Microeconomics", "Polity", "Calculus", "Modern History",
)

/** Hardest subject, used by the Post-Workout Peak Brain launch. */
const val HardestSubject = "Organic Chemistry"

data class RecallQuestion(val prompt: String, val options: List<String>, val answer: Int)

data class ProofTopic(val topic: String, val questions: List<RecallQuestion>)

/** Mock OCR: the extracted topic and its quick recall questions, keyed by subject. */
fun proofTopicFor(subject: String): ProofTopic = when (subject) {
    "Electrochemistry" -> ProofTopic(
        "Electrochemistry — Nernst Equation",
        listOf(
            RecallQuestion("At 298 K the Nernst slope is about…", listOf("0.0591 V / n", "0.591 V / n", "8.314 V / n"), 0),
            RecallQuestion("E = E° − (RT/nF) ln Q. What is Q?", listOf("Rate constant", "Reaction quotient", "Charge"), 1),
            RecallQuestion("At equilibrium, E(cell) equals…", listOf("E°", "1 V", "0"), 2),
        ),
    )
    "Organic Chemistry" -> ProofTopic(
        "Organic Chemistry — SN1 vs SN2",
        listOf(
            RecallQuestion("SN2 rate depends on…", listOf("Substrate only", "Substrate and nucleophile", "Solvent only"), 1),
            RecallQuestion("SN1 is fastest for which halide?", listOf("Tertiary", "Primary", "Methyl"), 0),
            RecallQuestion("SN2 gives which stereo result?", listOf("Racemisation", "Retention", "Inversion"), 2),
        ),
    )
    "Microeconomics" -> ProofTopic(
        "Microeconomics — Price Elasticity",
        listOf(
            RecallQuestion("|Ed| > 1 means demand is…", listOf("Inelastic", "Elastic", "Unit elastic"), 1),
            RecallQuestion("Necessities usually have demand that is…", listOf("Inelastic", "Perfectly elastic", "Elastic"), 0),
            RecallQuestion("Price up, revenue up. Demand is…", listOf("Elastic", "Unit elastic", "Inelastic"), 2),
        ),
    )
    "Polity" -> ProofTopic(
        "Polity — Fundamental Rights",
        listOf(
            RecallQuestion("Right to Constitutional Remedies is Article…", listOf("32", "21", "14"), 0),
            RecallQuestion("Article 21 protects…", listOf("Equality", "Life and personal liberty", "Religion"), 1),
            RecallQuestion("Fundamental Rights are in Part…", listOf("IV", "II", "III"), 2),
        ),
    )
    "Calculus" -> ProofTopic(
        "Calculus — Derivatives",
        listOf(
            RecallQuestion("d/dx (sin x) =", listOf("cos x", "−cos x", "tan x"), 0),
            RecallQuestion("d/dx (eˣ) =", listOf("x eˣ⁻¹", "eˣ", "ln x"), 1),
            RecallQuestion("d/dx (ln x) =", listOf("x", "eˣ", "1/x"), 2),
        ),
    )
    else -> ProofTopic(
        "Modern History — Revolt of 1857",
        listOf(
            RecallQuestion("The revolt began at…", listOf("Meerut", "Delhi", "Kanpur"), 0),
            RecallQuestion("Governor-General in 1857 was…", listOf("Dalhousie", "Canning", "Curzon"), 1),
            RecallQuestion("Rani Lakshmibai led from…", listOf("Lucknow", "Awadh", "Jhansi"), 2),
        ),
    )
}

data class Peer(
    val name: String,
    val minutesToday: Int,
    val live: Boolean,
    val proofVerified: Boolean,
    val isYou: Boolean = false,
)

private val PeerNames = listOf(
    "Aarav", "Diya", "Rohan", "Kabir", "Ananya", "Ishaan", "Meera", "Vihaan", "Saanvi", "Arjun",
    "Kavya", "Reyansh", "Aditi", "Dhruv", "Riya", "Atharv", "Tara", "Vivaan", "Nisha", "Krish",
    "Pooja", "Yash", "Sneha", "Aryan",
)

/** 24 sample peers plus you: a 25-student cohort. Deterministic so the list is stable. */
fun sampleCohort(yourMinutes: Int, youLive: Boolean, youVerified: Boolean): List<Peer> {
    val peers = PeerNames.mapIndexed { i, n ->
        val minutes = 40 + ((i * 37 + 11) % 260)
        Peer(n, minutes, live = i % 3 == 0, proofVerified = i % 4 != 1)
    }
    return (peers + Peer("You", yourMinutes, youLive, youVerified, isYou = true))
        .sortedByDescending { it.minutesToday }
}

/** Sample 7-day consistency: minutes studied, oldest first; the last entry is today. */
val SampleWeek = listOf(210, 0, 150, 240, 95, 180, 0)
val WeekLabels = listOf("M", "T", "W", "T", "F", "S", "S")
