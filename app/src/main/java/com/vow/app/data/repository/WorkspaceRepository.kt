package com.vow.app.data.repository

import androidx.room.withTransaction
import com.vow.app.data.db.VowDatabase
import com.vow.app.data.db.entity.BlockType
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.ProofGateEntity
import com.vow.app.data.db.entity.TaskBlockEntity
import com.vow.app.data.db.entity.TaskEntity
import com.vow.app.data.db.entity.TaskWithDetails
import com.vow.app.data.model.BlockPayloads
import com.vow.app.data.model.ChecklistItem
import com.vow.app.data.model.ChecklistPayload
import com.vow.app.data.model.TimerPayload
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tasks, Notion-style blocks and their Proof-of-Work gates.
 *
 * Contract rules enforced here:
 * - Every task gets exactly one gate, with at least 1 focus minute and 1 word required.
 * - A gate is verified only through [verifyTask], which refuses until logged focus, word
 *   count and the optional photo all meet the requirements, and only on an ARMED day.
 *   Falling back below a requirement (for example deleting notes) revokes verification.
 * - Once a day is ARMED its tasks cannot be deleted. Once closed (UNLOCKED or SCARRED)
 *   nothing in it can change.
 */
@Singleton
class WorkspaceRepository @Inject constructor(
    private val db: VowDatabase,
    private val clock: Clock,
) {
    private val taskDao = db.taskDao()
    private val blockDao = db.taskBlockDao()
    private val gateDao = db.proofGateDao()
    private val planDao = db.dailyPlanDao()

    fun observeTasksForDay(dailyPlanId: Long): Flow<List<TaskWithDetails>> =
        taskDao.observeForDay(dailyPlanId).map { tasks -> tasks.map { it.sortedBlocks() } }

    fun observeTask(taskId: Long): Flow<TaskWithDetails?> =
        taskDao.observeTask(taskId).map { it?.sortedBlocks() }

    suspend fun getTasksForDay(dailyPlanId: Long): List<TaskWithDetails> =
        taskDao.getForDay(dailyPlanId).map { it.sortedBlocks() }

    suspend fun createTask(
        dailyPlanId: Long,
        title: String,
        requiredFocusMinutes: Int,
        minWordCount: Int,
        requiresArtifact: Boolean,
        windowStartMin: Int? = null,
        windowEndMin: Int? = null,
        points: List<String> = emptyList(),
        noteColor: Int = 0,
    ): Long {
        require(title.isNotBlank()) { "title must not be blank" }
        require(requiredFocusMinutes >= MIN_FOCUS_MINUTES) { "requiredFocusMinutes must be >= $MIN_FOCUS_MINUTES" }
        require(minWordCount >= MIN_WORDS) { "minWordCount must be >= $MIN_WORDS" }

        return db.withTransaction {
            val plan = planDao.getById(dailyPlanId) ?: throw VowRuleViolation.NotFound("Daily plan $dailyPlanId")
            if (plan.status.isClosed()) throw VowRuleViolation.DayClosed(plan.dayNumber)

            val now = clock.millis()
            val taskId = taskDao.insert(
                TaskEntity(
                    dailyPlanId = dailyPlanId,
                    title = title.trim(),
                    position = taskDao.maxPosition(dailyPlanId) + 1,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            gateDao.insert(
                ProofGateEntity(
                    taskId = taskId,
                    requiredFocusMinutes = requiredFocusMinutes,
                    minWordCount = minWordCount,
                    requiresArtifact = requiresArtifact,
                ),
            )
            // Every task starts with a focus timer sized to its gate and an empty note, plus a
            // proof block when a photo is required.
            blockDao.insert(
                TaskBlockEntity(
                    taskId = taskId,
                    type = BlockType.TIMER,
                    position = 0,
                    payloadJson = BlockPayloads.encodeTimer(TimerPayload(
                            plannedMinutes = requiredFocusMinutes,
                            windowStartMin = windowStartMin,
                            windowEndMin = windowEndMin,
                            windowDay = if (windowStartMin != null) java.time.LocalDate.now(clock).toEpochDay() else null,
                        )),
                    updatedAt = now,
                ),
            )
            var pos = 1
            val cleanPoints = points.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleanPoints.isNotEmpty()) {
                blockDao.insert(
                    TaskBlockEntity(
                        taskId = taskId,
                        type = BlockType.CHECKLIST,
                        position = pos++,
                        payloadJson = BlockPayloads.encodeChecklist(
                            com.vow.app.data.model.ChecklistPayload(cleanPoints.map { com.vow.app.data.model.ChecklistItem(it) }, noteColor),
                        ),
                        updatedAt = now,
                    ),
                )
            }
            blockDao.insert(TaskBlockEntity(taskId = taskId, type = BlockType.TEXT, position = pos++, updatedAt = now))
            if (requiresArtifact) {
                blockDao.insert(TaskBlockEntity(taskId = taskId, type = BlockType.PROOF, position = pos, updatedAt = now))
            }
            taskId
        }
    }

    suspend fun renameTask(taskId: Long, title: String) {
        require(title.isNotBlank()) { "title must not be blank" }
        db.withTransaction {
            val task = requireOpenTask(taskId)
            taskDao.update(task.copy(title = title.trim(), updatedAt = clock.millis()))
        }
    }

    suspend fun deleteTask(taskId: Long) {
        db.withTransaction {
            val task = taskDao.getById(taskId) ?: throw VowRuleViolation.NotFound("Task $taskId")
            val plan = planDao.getById(task.dailyPlanId)
                ?: throw VowRuleViolation.NotFound("Daily plan ${task.dailyPlanId}")
            if (plan.status != DayStatus.LOCKED) throw VowRuleViolation.TaskListLocked(plan.dayNumber)
            taskDao.delete(taskId)
        }
    }

    /**
     * Quits a task on an armed day. The day ends, and the blocked apps are released, once no
     * unfinished task is left: with 0 XP when no task remains, or unlocked normally when every
     * remaining task is already done.
     */
    suspend fun quitTask(taskId: Long): QuitOutcome = db.withTransaction {
        val task = taskDao.getById(taskId) ?: throw VowRuleViolation.NotFound("Task $taskId")
        val plan = planDao.getById(task.dailyPlanId)
            ?: throw VowRuleViolation.NotFound("Daily plan ${task.dailyPlanId}")
        if (plan.status.isClosed()) throw VowRuleViolation.DayClosed(plan.dayNumber)
        taskDao.delete(taskId)
        val outcome = QuitRule.after(
            remainingTasks = gateDao.countTasks(plan.id),
            verifiedTasks = gateDao.countVerified(plan.id),
            verifiedFocusMinutes = gateDao.verifiedFocusMinutes(plan.id),
        )
        if (plan.status == DayStatus.ARMED) {
            val now = clock.millis()
            when (outcome) {
                QuitOutcome.DayEnded -> planDao.setOutcome(plan.id, DayStatus.SCARRED, now, xpAwarded = 0)
                is QuitOutcome.DayDone -> planDao.setOutcome(plan.id, DayStatus.UNLOCKED, now, outcome.xp)
                is QuitOutcome.TasksLeft -> Unit
            }
        }
        outcome
    }

    /** Inserts a block at [position] (clamped), shifting later blocks down. Returns the block id. */
    suspend fun addBlock(
        taskId: Long,
        type: BlockType,
        position: Int? = null,
        content: String = "",
        payloadJson: String? = null,
    ): Long = db.withTransaction {
        requireOpenTask(taskId)
        val now = clock.millis()
        val existing = blockDao.getForTask(taskId)
        val target = (position ?: existing.size).coerceIn(0, existing.size)

        val shifted = existing.filter { it.position >= target }.map { it.copy(position = it.position + 1) }
        if (shifted.isNotEmpty()) blockDao.updateAll(shifted)

        val id = blockDao.insert(
            TaskBlockEntity(
                taskId = taskId,
                type = type,
                position = target,
                content = content,
                payloadJson = payloadJson ?: BlockPayloads.defaultFor(type),
                updatedAt = now,
            ),
        )
        afterContentChange(taskId, now)
        id
    }

    /** Slash-command conversion. Text carries over between text-like types. */
    suspend fun convertBlock(blockId: Long, newType: BlockType) {
        db.withTransaction {
            val block = blockDao.getById(blockId) ?: throw VowRuleViolation.NotFound("Block $blockId")
            requireOpenTask(block.taskId)
            if (block.type == newType) return@withTransaction
            val now = clock.millis()
            val keepsText = newType.countsTowardWords && newType != BlockType.CHECKLIST
            val payload = when (newType) {
                BlockType.CHECKLIST -> BlockPayloads.encodeChecklist(
                    ChecklistPayload(listOf(ChecklistItem(text = block.content.trim()))),
                )
                else -> BlockPayloads.defaultFor(newType)
            }
            blockDao.update(
                block.copy(
                    type = newType,
                    content = when {
                        newType == BlockType.CHECKLIST -> block.content.trim()
                        keepsText -> block.content
                        else -> ""
                    },
                    isChecked = false,
                    payloadJson = payload,
                    updatedAt = now,
                ),
            )
            afterContentChange(block.taskId, now)
        }
    }

    suspend fun updateBlockContent(blockId: Long, content: String) {
        db.withTransaction {
            val block = blockDao.getById(blockId) ?: throw VowRuleViolation.NotFound("Block $blockId")
            requireOpenTask(block.taskId)
            if (block.content == content) return@withTransaction
            val now = clock.millis()
            blockDao.update(block.copy(content = content, updatedAt = now))
            afterContentChange(block.taskId, now)
        }
    }

    suspend fun updateBlockPayload(blockId: Long, payloadJson: String) {
        db.withTransaction {
            val block = blockDao.getById(blockId) ?: throw VowRuleViolation.NotFound("Block $blockId")
            requireOpenTask(block.taskId)
            val now = clock.millis()
            blockDao.update(block.copy(payloadJson = payloadJson, updatedAt = now))
            taskDao.touch(block.taskId, now)
        }
    }

    /** Saves checklist items; their text counts toward the note word count. */
    suspend fun updateChecklist(blockId: Long, payload: ChecklistPayload) {
        db.withTransaction {
            val block = blockDao.getById(blockId) ?: throw VowRuleViolation.NotFound("Block $blockId")
            require(block.type == BlockType.CHECKLIST) { "Block $blockId is not a checklist" }
            requireOpenTask(block.taskId)
            val now = clock.millis()
            blockDao.update(
                block.copy(
                    payloadJson = BlockPayloads.encodeChecklist(payload),
                    content = payload.items.joinToString("\n") { it.text },
                    updatedAt = now,
                ),
            )
            afterContentChange(block.taskId, now)
        }
    }

    /** Toggles a TODO note item. Note-taking only: it never affects the gate. */
    suspend fun setBlockChecked(blockId: Long, checked: Boolean) {
        db.withTransaction {
            val block = blockDao.getById(blockId) ?: throw VowRuleViolation.NotFound("Block $blockId")
            require(block.type == BlockType.TODO) { "Only TODO blocks can be checked" }
            requireOpenTask(block.taskId)
            val now = clock.millis()
            blockDao.update(block.copy(isChecked = checked, updatedAt = now))
            taskDao.touch(block.taskId, now)
        }
    }

    suspend fun moveBlock(blockId: Long, newPosition: Int) {
        db.withTransaction {
            val block = blockDao.getById(blockId) ?: throw VowRuleViolation.NotFound("Block $blockId")
            requireOpenTask(block.taskId)
            val ordered = blockDao.getForTask(block.taskId).toMutableList()
            val from = ordered.indexOfFirst { it.id == blockId }
            val moved = ordered.removeAt(from)
            ordered.add(newPosition.coerceIn(0, ordered.size), moved)
            renumber(ordered)
            taskDao.touch(block.taskId, clock.millis())
        }
    }

    suspend fun deleteBlock(blockId: Long) {
        db.withTransaction {
            val block = blockDao.getById(blockId) ?: throw VowRuleViolation.NotFound("Block $blockId")
            requireOpenTask(block.taskId)
            blockDao.delete(blockId)
            renumber(blockDao.getForTask(block.taskId))
            afterContentChange(block.taskId, clock.millis())
        }
    }

    /**
     * Ends a Focus Timer session atomically: stores the timer's new (stopped) payload and
     * credits [creditedMinutes] to the task's gate in one transaction.
     */
    suspend fun finishFocusSession(timerBlockId: Long, stoppedPayloadJson: String, creditedMinutes: Int) {
        require(creditedMinutes >= 0) { "creditedMinutes must not be negative" }
        db.withTransaction {
            val block = blockDao.getById(timerBlockId) ?: throw VowRuleViolation.NotFound("Block $timerBlockId")
            require(block.type == BlockType.TIMER) { "Block $timerBlockId is not a timer" }
            requireOpenTask(block.taskId)
            val now = clock.millis()
            blockDao.update(block.copy(payloadJson = stoppedPayloadJson, updatedAt = now))
            if (creditedMinutes > 0) {
                val gate = gateDao.getForTask(block.taskId)
                    ?: throw VowRuleViolation.NotFound("Gate for task ${block.taskId}")
                reevaluateAndSave(gate.copy(loggedFocusMinutes = gate.loggedFocusMinutes + creditedMinutes))
            }
            taskDao.touch(block.taskId, now)
        }
    }

    /** Credits focus time from a completed (or stopped) Focus Timer session. */
    suspend fun logFocusMinutes(taskId: Long, minutes: Int) {
        require(minutes > 0) { "minutes must be positive" }
        db.withTransaction {
            requireOpenTask(taskId)
            val gate = gateDao.getForTask(taskId) ?: throw VowRuleViolation.NotFound("Gate for task $taskId")
            reevaluateAndSave(gate.copy(loggedFocusMinutes = gate.loggedFocusMinutes + minutes))
        }
    }

    suspend fun attachProofArtifact(taskId: Long, artifactUri: String) {
        require(artifactUri.isNotBlank()) { "artifactUri must not be blank" }
        db.withTransaction {
            requireOpenTask(taskId)
            val gate = gateDao.getForTask(taskId) ?: throw VowRuleViolation.NotFound("Gate for task $taskId")
            reevaluateAndSave(gate.copy(artifactUri = artifactUri))
        }
    }

    /**
     * The only way a gate becomes verified. Refuses unless every requirement is met and the
     * task's day is on active duty. Returns the task's daily plan id.
     */
    suspend fun verifyTask(taskId: Long): Long = db.withTransaction {
        val task = requireOpenTask(taskId)
        val plan = planDao.getById(task.dailyPlanId)
            ?: throw VowRuleViolation.NotFound("Daily plan ${task.dailyPlanId}")
        if (plan.status != DayStatus.ARMED) throw VowRuleViolation.DayNotArmed(plan.dayNumber)
        val gate = gateDao.getForTask(taskId) ?: throw VowRuleViolation.NotFound("Gate for task $taskId")
        if (!gate.meetsRequirements()) throw VowRuleViolation.ProofRequirementsUnmet(task.title)
        if (!gate.isVerified) gateDao.update(gate.copy(isVerified = true, verifiedAt = clock.millis()))
        task.dailyPlanId
    }

    // ── internals ────────────────────────────────────────────────────────

    private suspend fun requireOpenTask(taskId: Long): TaskEntity {
        val task = taskDao.getById(taskId) ?: throw VowRuleViolation.NotFound("Task $taskId")
        val plan = planDao.getById(task.dailyPlanId)
            ?: throw VowRuleViolation.NotFound("Daily plan ${task.dailyPlanId}")
        if (plan.status.isClosed()) throw VowRuleViolation.DayClosed(plan.dayNumber)
        return task
    }

    private suspend fun afterContentChange(taskId: Long, now: Long) {
        taskDao.touch(taskId, now)
        val words = blockDao.getForTask(taskId)
            .filter { it.type.countsTowardWords }
            .sumOf { countWords(it.content) }
        val gate = gateDao.getForTask(taskId) ?: return
        if (gate.currentWordCount != words) reevaluateAndSave(gate.copy(currentWordCount = words))
    }

    /** Requirements can only revoke verification here; granting it is [verifyTask]'s job. */
    private suspend fun reevaluateAndSave(gate: ProofGateEntity) {
        val stillVerified = gate.isVerified && gate.meetsRequirements()
        gateDao.update(
            gate.copy(
                isVerified = stillVerified,
                verifiedAt = if (stillVerified) gate.verifiedAt else null,
            ),
        )
    }

    private suspend fun renumber(ordered: List<TaskBlockEntity>) {
        val changed = ordered.mapIndexedNotNull { index, b -> if (b.position != index) b.copy(position = index) else null }
        if (changed.isNotEmpty()) blockDao.updateAll(changed)
    }

    private fun TaskWithDetails.sortedBlocks() = copy(blocks = blocks.sortedBy { it.position })

    private fun DayStatus.isClosed() = this == DayStatus.UNLOCKED || this == DayStatus.SCARRED

    companion object {
        const val MIN_FOCUS_MINUTES = 1
        const val MIN_WORDS = 1
        private val WHITESPACE = Regex("\\s+")

        fun countWords(text: String): Int =
            if (text.isBlank()) 0 else text.trim().split(WHITESPACE).count { it.any(Char::isLetterOrDigit) }
    }
}
