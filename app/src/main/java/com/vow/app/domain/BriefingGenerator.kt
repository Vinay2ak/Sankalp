package com.vow.app.domain

import com.vow.app.data.db.entity.BlockType
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.data.model.BlockPayloads
import com.vow.app.data.repository.LockRepository
import com.vow.app.ui.format.InrFormat
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class BriefingInput(
    val dayNumber: Int,
    val goal: String,
    val tasks: List<TaskWithDetails>,
    val days: List<DailyPlanEntity>,
    val todaySpendPaise: Long,
    val monthSpendPaise: Long,
    val monthBudgetPaise: Long?,
    val dayOfMonth: Int,
    val daysInMonth: Int,
)

data class Briefing(
    val tomorrowPriorities: List<String>,
    val bottleneckSummary: String,
    val trajectory30d: String,
    val trajectory90d: String,
    val spendFeedback: String,
)

/**
 * Deterministic, fully on-device Future-Path briefing. Nothing leaves the phone.
 *
 * Tomorrow's battle plan is mined from today's own notes:
 *  1. Lines starting "next:" / "tomorrow:" in text, heading or callout blocks.
 *  2. Unchecked TODO blocks and unchecked checklist items (carry-over).
 *  3. An anchor focus block for the task that took the most focus today.
 */
object BriefingGenerator {

    private const val MAX_PRIORITIES = 5
    private val NEXT_LINE = Regex("""^\s*(?:next|tomorrow)\s*[:\-–]\s*(.+)$""", RegexOption.IGNORE_CASE)

    fun generate(input: BriefingInput): Briefing = Briefing(
        tomorrowPriorities = priorities(input),
        bottleneckSummary = bottleneck(input),
        trajectory30d = trajectory30(input),
        trajectory90d = trajectory90(input),
        spendFeedback = spend(input),
    )

    private fun priorities(input: BriefingInput): List<String> {
        val explicit = mutableListOf<String>()
        val carry = mutableListOf<String>()

        input.tasks.forEach { t ->
            t.blocks.forEach { b ->
                when (b.type) {
                    BlockType.TEXT, BlockType.HEADING, BlockType.CALLOUT ->
                        b.content.lineSequence()
                            .mapNotNull { NEXT_LINE.find(it)?.groupValues?.get(1)?.trim() }
                            .filter { it.isNotEmpty() }
                            .forEach { explicit += it }
                    BlockType.TODO ->
                        if (!b.isChecked && b.content.isNotBlank()) carry += "Finish: ${b.content.trim()}"
                    BlockType.CHECKLIST ->
                        BlockPayloads.checklist(b.payloadJson).items
                            .filter { !it.checked && it.text.isNotBlank() }
                            .forEach { carry += "Finish: ${it.text.trim()}" }
                    else -> Unit
                }
            }
        }

        val result = (explicit + carry).distinct().take(MAX_PRIORITIES - 1).toMutableList()

        val anchor = input.tasks.maxByOrNull { it.gate?.loggedFocusMinutes ?: 0 }
        if (anchor != null) {
            val minutes = max(25, anchor.gate?.requiredFocusMinutes ?: 25)
            result += "Open with a $minutes-min focus block on “${anchor.task.title}” before touching any feed."
        }
        if (result.isEmpty()) {
            result += "Plan Day ${input.dayNumber + 1} tonight: one deep-work task that moves “${input.goal}” forward."
        }
        return result.take(MAX_PRIORITIES)
    }

    private fun bottleneck(input: BriefingInput): String {
        val gated = input.tasks.mapNotNull { t -> t.gate?.let { t to it } }
        if (gated.isEmpty()) return "No tasks were recorded for Day ${input.dayNumber}."

        val worstOverrun = gated
            .filter { (_, g) -> g.requiredFocusMinutes > 0 }
            .maxByOrNull { (_, g) -> g.loggedFocusMinutes.toDouble() / g.requiredFocusMinutes }
        if (worstOverrun != null) {
            val (t, g) = worstOverrun
            val ratio = g.loggedFocusMinutes.toDouble() / g.requiredFocusMinutes
            if (ratio >= 1.25) {
                val over = ((ratio - 1.0) * 100).roundToInt()
                return "“${t.task.title}” took ${g.loggedFocusMinutes} min against a ${g.requiredFocusMinutes}-min plan " +
                    "($over% over). Split it into smaller tasks or start it earlier tomorrow."
            }
        }

        // Notes are optional, so a short or empty note is never called a bottleneck.
        return "No bottleneck: every task cleared its gate with margin. Raise tomorrow's focus target by 10 minutes."
    }

    private data class Pace(val clean: Int, val scars: Int, val rate: Double, val totalXp: Int)

    private fun pace(days: List<DailyPlanEntity>): Pace {
        val clean = days.count { it.status == DayStatus.UNLOCKED }
        val scars = days.count { it.status == DayStatus.SCARRED }
        val closed = clean + scars
        val rate = if (closed == 0) 1.0 else clean.toDouble() / closed
        return Pace(clean, scars, rate, days.sumOf { it.xpAwarded })
    }

    private fun trajectory30(input: BriefingInput): String {
        val p = pace(input.days)
        val closed = p.clean + p.scars
        val remaining = (DailyPlanEntity.CONTRACT_LENGTH_DAYS - closed).coerceAtLeast(0)
        val projectedClean = p.clean + (remaining * p.rate).roundToInt()
        val avgXp = if (p.clean > 0) p.totalXp.toDouble() / p.clean else LockRepository.XP_PER_DAY.toDouble()
        val projectedXp = p.totalXp + (remaining * p.rate * avgXp).roundToLong()
        val scarNote = when (p.scars) {
            0 -> ""
            1 -> " 1 amber scar on the grid so far."
            else -> " ${p.scars} amber scars on the grid so far."
        }
        return "Day ${input.dayNumber}/30 · ${(p.rate * 100).roundToInt()}% clean. At this pace you finish with " +
            "~$projectedClean/30 clean days and ~${InrFormat.groupIndian(projectedXp)} Discipline XP.$scarNote"
    }

    private fun trajectory90(input: BriefingInput): String {
        val p = pace(input.days)
        val focusToday = input.tasks.sumOf { it.gate?.loggedFocusMinutes ?: 0 }
        val clean90 = (90 * p.rate).roundToInt()
        val hours90 = (focusToday * 90 * p.rate / 60.0).roundToInt()
        val warning = if (p.rate < 0.8) " Below 80% the habit doesn't compound: protect the next 3 days first." else ""
        return "Held for 90 days: ~$clean90 clean days and ~$hours90 hours of verified deep work toward “${input.goal}”.$warning"
    }

    private fun spend(input: BriefingInput): String {
        val today = InrFormat.format(input.todaySpendPaise, showPaise = false)
        val budget = input.monthBudgetPaise
        if (budget == null || budget <= 0) {
            return if (input.todaySpendPaise == 0L) {
                "No UPI spend captured today. Set a monthly budget in Spend to get daily pacing."
            } else {
                "$today spent today via UPI. Set a monthly budget in Spend to get daily pacing."
            }
        }

        val spentBeforeToday = (input.monthSpendPaise - input.todaySpendPaise).coerceAtLeast(0)
        val daysLeftInclToday = (input.daysInMonth - input.dayOfMonth + 1).coerceAtLeast(1)
        val allowance = (budget - spentBeforeToday).coerceAtLeast(0) / daysLeftInclToday
        val month = InrFormat.format(input.monthSpendPaise, showPaise = false)
        val budgetText = InrFormat.format(budget, showPaise = false)

        return if (input.todaySpendPaise <= allowance) {
            "$today spent today, ${InrFormat.format(allowance - input.todaySpendPaise, false)} under today's " +
                "${InrFormat.format(allowance, false)} allowance. Month: $month of $budgetText."
        } else {
            val daysAfterToday = (input.daysInMonth - input.dayOfMonth).coerceAtLeast(1)
            val nextAllowance = (budget - input.monthSpendPaise).coerceAtLeast(0) / daysAfterToday
            "$today spent today, ${InrFormat.format(input.todaySpendPaise - allowance, false)} over today's " +
                "${InrFormat.format(allowance, false)} allowance. Tomorrow's allowance drops to " +
                "${InrFormat.format(nextAllowance, false)}."
        }
    }
}
