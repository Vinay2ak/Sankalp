package com.vow.app.data.db.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = DailyPlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["dailyPlanId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("dailyPlanId")],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dailyPlanId: Long,
    val title: String,
    val position: Int,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * One ordered Notion-style block. [position] is dense (0..n-1) within a task;
 * [content] holds the block's text; [payloadJson] holds type-specific settings
 * (checklist items, code language, timer minutes, callout tone).
 */
@Entity(
    tableName = "task_blocks",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["taskId", "position"])],
)
data class TaskBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val type: BlockType,
    val position: Int,
    val content: String = "",
    val isChecked: Boolean = false,
    val payloadJson: String = "{}",
    val updatedAt: Long,
)

/**
 * Proof-of-Work gate: exactly one per task. [isVerified] is derived by the repository from
 * the other columns and is never set directly by UI, so there is no 1-tap checkbox.
 */
@Entity(
    tableName = "proof_gates",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["taskId"], unique = true)],
)
data class ProofGateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val requiredFocusMinutes: Int,
    val loggedFocusMinutes: Int = 0,
    val minWordCount: Int,
    val currentWordCount: Int = 0,
    val requiresArtifact: Boolean = false,
    val artifactUri: String? = null,
    val isVerified: Boolean = false,
    val verifiedAt: Long? = null,
) {
    /**
     * Pure rule: the focus time is done (and the photo, if one was asked for). Notes are
     * optional: [currentWordCount] / [minWordCount] are tracked and shown, never required.
     */
    fun meetsRequirements(): Boolean =
        loggedFocusMinutes >= requiredFocusMinutes &&
            (!requiresArtifact || !artifactUri.isNullOrBlank())
}

/** A task with its blocks and its gate. Blocks are sorted by the repository. */
data class TaskWithDetails(
    @Embedded val task: TaskEntity,
    @Relation(parentColumn = "id", entityColumn = "taskId")
    val blocks: List<TaskBlockEntity>,
    @Relation(parentColumn = "id", entityColumn = "taskId")
    val gate: ProofGateEntity?,
)
