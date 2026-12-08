package com.vow.app.domain

import com.vow.app.data.db.entity.BlockType
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.ProofGateEntity
import com.vow.app.data.db.entity.TaskBlockEntity
import com.vow.app.data.db.entity.TaskEntity
import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.data.model.BlockPayloads
import com.vow.app.data.model.ChecklistItem
import com.vow.app.data.model.ChecklistPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BriefingGeneratorTest {

    private fun task(
        id: Long,
        title: String,
        logged: Int,
        required: Int,
        words: Int,
        minWords: Int,
        blocks: List<TaskBlockEntity>,
    ) = TaskWithDetails(
        task = TaskEntity(id = id, dailyPlanId = 1, title = title, position = id.toInt(), createdAt = 0, updatedAt = 0),
        blocks = blocks,
        gate = ProofGateEntity(
            id = id, taskId = id, requiredFocusMinutes = required, loggedFocusMinutes = logged,
            minWordCount = minWords, currentWordCount = words, isVerified = true,
        ),
    )

    private fun block(taskId: Long, type: BlockType, content: String = "", checked: Boolean = false, payload: String = "{}") =
        TaskBlockEntity(taskId = taskId, type = type, position = 0, content = content, isChecked = checked, payloadJson = payload, updatedAt = 0)

    private fun days(clean: Int, scars: Int): List<DailyPlanEntity> = (1..30).map { n ->
        DailyPlanEntity(
            id = n.toLong(), contractId = 1, dayNumber = n,
            status = when {
                n <= clean -> DayStatus.UNLOCKED
                n <= clean + scars -> DayStatus.SCARRED
                else -> DayStatus.LOCKED
            },
            xpAwarded = if (n <= clean) 150 else 0,
        )
    }

    private fun input(tasks: List<TaskWithDetails>, budget: Long? = null, today: Long = 0, month: Long = 0) = BriefingInput(
        dayNumber = 4, goal = "Ship v1", tasks = tasks, days = days(clean = 3, scars = 1),
        todaySpendPaise = today, monthSpendPaise = month, monthBudgetPaise = budget, dayOfMonth = 10, daysInMonth = 31,
    )

    @Test
    fun prioritiesComeFromNextLinesAndOpenItemsThenAnchor() {
        val checklist = BlockPayloads.encodeChecklist(
            ChecklistPayload(listOf(ChecklistItem("Write tests", checked = true), ChecklistItem("Deploy staging"))),
        )
        val t = task(
            1, "Payments", logged = 60, required = 45, words = 120, minWords = 80,
            blocks = listOf(
                block(1, BlockType.TEXT, "Fixed retry bug.\nNext: wire webhooks"),
                block(1, BlockType.TODO, "Update changelog", checked = false),
                block(1, BlockType.TODO, "Done thing", checked = true),
                block(1, BlockType.CHECKLIST, payload = checklist),
            ),
        )
        val p = BriefingGenerator.generate(input(listOf(t))).tomorrowPriorities

        assertEquals("wire webhooks", p[0])
        assertTrue(p.contains("Finish: Update changelog"))
        assertTrue(p.contains("Finish: Deploy staging"))
        assertTrue(p.none { it.contains("Done thing") || it.contains("Write tests") })
        assertTrue(p.last().contains("“Payments”"))
    }

    @Test
    fun bottleneckFlagsFocusOverrun() {
        val t = task(1, "Auth", logged = 90, required = 45, words = 200, minWords = 50, blocks = emptyList())
        val b = BriefingGenerator.generate(input(listOf(t))).bottleneckSummary
        assertTrue(b, b.contains("100% over"))
    }

    @Test
    fun bottleneckNeverBlamesOptionalNotes() {
        // Notes are optional: even an empty note is not called a bottleneck.
        val t = task(1, "Docs", logged = 30, required = 30, words = 0, minWords = 180, blocks = emptyList())
        val b = BriefingGenerator.generate(input(listOf(t))).bottleneckSummary
        assertTrue(b, !b.contains("words") && !b.contains("Notes"))
    }

    @Test
    fun trajectoryUsesCleanRate() {
        val t = task(1, "Auth", logged = 45, required = 45, words = 100, minWords = 50, blocks = emptyList())
        val out = BriefingGenerator.generate(input(listOf(t)))
        // 3 clean / 4 closed = 75%; 26 remaining → 3 + round(19.5) = 23 clean days.
        assertTrue(out.trajectory30d, out.trajectory30d.contains("75% clean"))
        assertTrue(out.trajectory30d, out.trajectory30d.contains("~23/30"))
        assertTrue(out.trajectory90d, out.trajectory90d.contains("Below 80%"))
    }

    @Test
    fun spendFeedbackAgainstDailyAllowance() {
        val t = task(1, "Auth", logged = 45, required = 45, words = 100, minWords = 50, blocks = emptyList())
        // Budget ₹22,000; ₹4,000 spent before today; 22 days left incl. today → ₹818 allowance.
        val under = BriefingGenerator.generate(input(listOf(t), budget = 22_000_00, today = 500_00, month = 4_500_00))
        assertTrue(under.spendFeedback, under.spendFeedback.startsWith("₹500 spent today") && under.spendFeedback.contains("under"))

        val over = BriefingGenerator.generate(input(listOf(t), budget = 22_000_00, today = 2_000_00, month = 6_000_00))
        assertTrue(over.spendFeedback, over.spendFeedback.contains("over today's"))
    }
}
