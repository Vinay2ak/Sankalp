package com.vow.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One 30-day training contract.
 *
 * - [startDate] is an ISO epoch day (`LocalDate.toEpochDay()`).
 * - [lockWindowStart] / [lockWindowEnd] are minutes after local midnight (0..1439).
 *   If end < start, the window wraps past midnight.
 * - [restrictedPackagesJson] / [restrictedDomainsJson] are JSON string arrays.
 * - Once [isFrozen] is true (Day 1 armed), configuration is immutable: the Plan-Freeze Contract.
 */
@Entity(tableName = "contracts")
data class ThirtyDayContractEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goal: String,
    val startDate: Long,
    val isFrozen: Boolean = false,
    val frozenAt: Long? = null,
    val lockWindowStart: Int,
    val lockWindowEnd: Int,
    val restrictedPackagesJson: String,
    val restrictedDomainsJson: String,
    val createdAt: Long,
) {
    init {
        require(goal.isNotBlank()) { "goal must not be blank" }
        require(lockWindowStart in 0..1439) { "lockWindowStart out of range: $lockWindowStart" }
        require(lockWindowEnd in 0..1439) { "lockWindowEnd out of range: $lockWindowEnd" }
    }
}

@Entity(
    tableName = "daily_plans",
    foreignKeys = [
        ForeignKey(
            entity = ThirtyDayContractEntity::class,
            parentColumns = ["id"],
            childColumns = ["contractId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["contractId", "dayNumber"], unique = true)],
)
data class DailyPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contractId: Long,
    val dayNumber: Int,
    val status: DayStatus = DayStatus.LOCKED,
    val completedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val xpAwarded: Int = 0,
) {
    init {
        require(dayNumber in 1..CONTRACT_LENGTH_DAYS) { "dayNumber must be 1..30, was $dayNumber" }
    }

    companion object {
        const val CONTRACT_LENGTH_DAYS = 30
    }
}

@Entity(
    tableName = "emergency_overrides",
    foreignKeys = [
        ForeignKey(
            entity = ThirtyDayContractEntity::class,
            parentColumns = ["id"],
            childColumns = ["contractId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["contractId", "dayNumber"], unique = true)],
)
data class EmergencyOverrideEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contractId: Long,
    val dayNumber: Int,
    val timestamp: Long,
    val typedStatement: String,
)

@Entity(
    tableName = "future_briefings",
    foreignKeys = [
        ForeignKey(
            entity = ThirtyDayContractEntity::class,
            parentColumns = ["id"],
            childColumns = ["contractId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["contractId", "dayNumber"], unique = true)],
)
data class FutureBriefingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contractId: Long,
    val dayNumber: Int,
    val generatedAt: Long,
    /** JSON string array of tomorrow's ordered priorities. */
    val tomorrowPrioritiesJson: String,
    val bottleneckSummary: String,
    val trajectory30d: String,
    val trajectory90d: String,
    val spendFeedback: String,
)
