package com.vow.app.data.repository

import androidx.room.withTransaction
import com.vow.app.data.db.VowDatabase
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.EmergencyOverrideEntity
import com.vow.app.data.db.entity.FutureBriefingEntity
import com.vow.app.data.db.entity.ThirtyDayContractEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Snapshot of where the user stands in the contract right now. */
data class ActiveDay(
    val contract: ThirtyDayContractEntity,
    val plan: DailyPlanEntity,
    /** Day number by the calendar (may be ahead of [plan] when a day is overdue). */
    val calendarDay: Int,
    val days: List<DailyPlanEntity>,
) {
    val isPlanning: Boolean get() = !contract.isFrozen
    val isOverdue: Boolean get() = contract.isFrozen && plan.dayNumber < calendarDay
}

/**
 * The 30-day contract, its day states, emergency overrides and future briefings.
 *
 * Day lifecycle: LOCKED → ARMED → UNLOCKED (all gates verified) or SCARRED (override).
 */
@Singleton
class LockRepository @Inject constructor(
    private val db: VowDatabase,
    private val clock: Clock,
) {
    private val contractDao = db.contractDao()
    private val planDao = db.dailyPlanDao()
    private val gateDao = db.proofGateDao()
    private val overrideDao = db.emergencyOverrideDao()
    private val briefingDao = db.futureBriefingDao()

    // ── Observation ──────────────────────────────────────────────────────

    fun observeActiveContract(): Flow<ThirtyDayContractEntity?> = contractDao.observeActive()

    fun observeDays(contractId: Long): Flow<List<DailyPlanEntity>> = planDao.observeForContract(contractId)

    fun observeDay(contractId: Long, dayNumber: Int): Flow<DailyPlanEntity?> =
        planDao.observeDay(contractId, dayNumber)

    fun observeTotalXp(contractId: Long): Flow<Int> = planDao.observeTotalXp(contractId)

    fun observeOverrides(contractId: Long): Flow<List<EmergencyOverrideEntity>> =
        overrideDao.observeForContract(contractId)

    fun observeLatestBriefing(contractId: Long): Flow<FutureBriefingEntity?> =
        briefingDao.observeLatest(contractId)

    fun observeRestrictedPackages(): Flow<Set<String>> = observeActiveContract()
        .map { c -> c?.let { JsonLists.decode(it.restrictedPackagesJson).toSet() } ?: emptySet() }
        .distinctUntilChanged()

    fun observeRestrictedDomains(): Flow<Set<String>> = observeActiveContract()
        .map { c -> c?.let { JsonLists.decode(it.restrictedDomainsJson).toSet() } ?: emptySet() }
        .distinctUntilChanged()

    // ── Contract setup (mutable only until frozen) ───────────────────────

    /** Creates a contract and its 30 LOCKED day rows. Returns the contract id. */
    suspend fun createContract(
        goal: String,
        startDate: LocalDate,
        lockWindowStart: Int,
        lockWindowEnd: Int,
        restrictedPackages: List<String>,
        restrictedDomains: List<String>,
    ): Long = db.withTransaction {
        val contractId = contractDao.insert(
            ThirtyDayContractEntity(
                goal = goal.trim(),
                startDate = startDate.toEpochDay(),
                lockWindowStart = lockWindowStart,
                lockWindowEnd = lockWindowEnd,
                restrictedPackagesJson = JsonLists.encode(normalizePackages(restrictedPackages)),
                restrictedDomainsJson = JsonLists.encode(normalizeDomains(restrictedDomains)),
                createdAt = clock.millis(),
            ),
        )
        planDao.insertAll(
            (1..DailyPlanEntity.CONTRACT_LENGTH_DAYS).map { DailyPlanEntity(contractId = contractId, dayNumber = it) },
        )
        contractId
    }

    suspend fun updateContractConfig(
        contractId: Long,
        goal: String,
        lockWindowStart: Int,
        lockWindowEnd: Int,
        restrictedPackages: List<String>,
        restrictedDomains: List<String>,
    ) {
        db.withTransaction {
            val current = contractDao.getById(contractId) ?: throw VowRuleViolation.NotFound("Contract $contractId")
            if (current.isFrozen) throw VowRuleViolation.PlanFrozen(contractId)
            contractDao.update(
                current.copy(
                    goal = goal.trim(),
                    lockWindowStart = lockWindowStart,
                    lockWindowEnd = lockWindowEnd,
                    restrictedPackagesJson = JsonLists.encode(normalizePackages(restrictedPackages)),
                    restrictedDomainsJson = JsonLists.encode(normalizeDomains(restrictedDomains)),
                ),
            )
        }
    }

    /**
     * Adds apps to the block list, even after the plan is frozen: a frozen contract may only
     * get stricter, so adding is allowed and removing never is.
     */
    suspend fun addBlockedApps(contractId: Long, packages: List<String>) {
        db.withTransaction {
            val current = contractDao.getById(contractId) ?: throw VowRuleViolation.NotFound("Contract $contractId")
            val merged = normalizePackages(JsonLists.decode(current.restrictedPackagesJson) + packages)
            contractDao.update(current.copy(restrictedPackagesJson = JsonLists.encode(merged)))
        }
    }

    /**
     * Takes apps off the block list. Callers decide when this is allowed (see
     * LockPolicy.canReleaseApps): only while today is not being enforced.
     */
    suspend fun removeBlockedApps(contractId: Long, packages: List<String>) {
        db.withTransaction {
            val current = contractDao.getById(contractId) ?: throw VowRuleViolation.NotFound("Contract $contractId")
            val kept = JsonLists.decode(current.restrictedPackagesJson) - packages.toSet()
            contractDao.update(current.copy(restrictedPackagesJson = JsonLists.encode(normalizePackages(kept))))
        }
    }

    /**
     * Plan-Freeze: locks configuration forever, pins Day 1 to [startDate], and puts Day 1 on
     * active duty. Day 1 must already have at least one task.
     */
    suspend fun armContract(contractId: Long, startDate: LocalDate = LocalDate.now(clock)) {
        db.withTransaction {
            val day1 = planDao.getDay(contractId, 1) ?: throw VowRuleViolation.NotFound("Day 1")
            if (gateDao.countTasks(day1.id) == 0) throw VowRuleViolation.EmptyPlan(1)
            if (contractDao.freeze(contractId, clock.millis(), startDate.toEpochDay()) == 0) {
                contractDao.getById(contractId) ?: throw VowRuleViolation.NotFound("Contract $contractId")
                throw VowRuleViolation.PlanFrozen(contractId)
            }
            planDao.setStatus(day1.id, DayStatus.ARMED)
        }
    }

    /** Deletes a contract that has not been armed. A frozen contract can never be deleted. */
    suspend fun deleteContract(contractId: Long) {
        if (contractDao.deleteIfNotFrozen(contractId) == 0) {
            contractDao.getById(contractId) ?: throw VowRuleViolation.NotFound("Contract $contractId")
            throw VowRuleViolation.PlanFrozen(contractId)
        }
    }

    fun observePlan(dailyPlanId: Long): Flow<DailyPlanEntity?> = planDao.observeById(dailyPlanId)

    suspend fun getPlan(dailyPlanId: Long): DailyPlanEntity? = planDao.getById(dailyPlanId)

    suspend fun getContract(contractId: Long): ThirtyDayContractEntity? = contractDao.getById(contractId)

    suspend fun getDays(contractId: Long): List<DailyPlanEntity> = planDao.getForContract(contractId)

    /** True when the day has a task whose proof gate is not verified yet. */
    suspend fun hasUnfinishedTasks(dailyPlanId: Long): Boolean =
        gateDao.countVerified(dailyPlanId) < gateDao.countTasks(dailyPlanId)

    /** True when the day has at least one task and every gate on it is verified. */
    suspend fun allGatesVerified(dailyPlanId: Long): Boolean {
        val total = gateDao.countTasks(dailyPlanId)
        return total > 0 && gateDao.countVerified(dailyPlanId) == total
    }

    /**
     * The day the user should be working on right now.
     * - Unfrozen contract: Day 1 (planning).
     * - Frozen: the earliest ARMED day. An unfinished day stays on duty past midnight.
     *   Otherwise the calendar day, which may already be closed.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeActiveDay(): Flow<ActiveDay?> = contractDao.observeActive().flatMapLatest { contract ->
        if (contract == null) {
            flowOf(null)
        } else {
            planDao.observeForContract(contract.id).map { days -> resolveActiveDay(contract, days) }
        }
    }

    private fun resolveActiveDay(contract: ThirtyDayContractEntity, days: List<DailyPlanEntity>): ActiveDay? {
        if (days.isEmpty()) return null
        val calendarDay = calendarDayFor(contract)
        val plan = when {
            !contract.isFrozen -> days.first()
            else -> days.firstOrNull { it.status == DayStatus.ARMED } ?: days[calendarDay - 1]
        }
        return ActiveDay(contract = contract, plan = plan, calendarDay = calendarDay, days = days)
    }

    private fun calendarDayFor(contract: ThirtyDayContractEntity): Int {
        if (!contract.isFrozen) return 1
        val today = LocalDate.now(clock)
        return dayNumberOn(contract, today)
            ?: if (today.toEpochDay() < contract.startDate) 1 else DailyPlanEntity.CONTRACT_LENGTH_DAYS
    }

    /**
     * Midnight rollover, done lazily whenever the app looks at the contract: arms the next
     * LOCKED day up to today's calendar day, as long as the day before it is closed.
     */
    suspend fun syncRollover() {
        db.withTransaction {
            val contract = contractDao.getActive() ?: return@withTransaction
            if (!contract.isFrozen) return@withTransaction
            val calendarDay = calendarDayFor(contract)
            val days = planDao.getForContract(contract.id).toMutableList()
            val now = clock.millis()
            for (d in 1..calendarDay) {
                var current = days[d - 1]
                if (d > 1 && current.status == DayStatus.LOCKED) {
                    val previous = days[d - 2]
                    val previousClosed = previous.status == DayStatus.UNLOCKED || previous.status == DayStatus.SCARRED
                    if (!previousClosed) break
                    planDao.setStatus(current.id, DayStatus.ARMED)
                    current = current.copy(status = DayStatus.ARMED)
                    days[d - 1] = current
                }
                // A past day left with no tasks has nothing to finish: close it (0 XP) so it
                // stops holding the lock and the next day can start.
                if (current.status == DayStatus.ARMED && d < calendarDay && gateDao.countTasks(current.id) == 0) {
                    planDao.setOutcome(current.id, DayStatus.SCARRED, now, xpAwarded = 0)
                    current = current.copy(status = DayStatus.SCARRED)
                    days[d - 1] = current
                }
            }
        }
    }

    fun observeBriefing(contractId: Long, dayNumber: Int): Flow<FutureBriefingEntity?> =
        briefingDao.observe(contractId, dayNumber)

    /** Puts Day [dayNumber] (2..30) on active duty. The previous day must be closed. */
    suspend fun armDay(contractId: Long, dayNumber: Int) {
        require(dayNumber in 2..DailyPlanEntity.CONTRACT_LENGTH_DAYS) { "dayNumber must be 2..30" }
        db.withTransaction {
            val previous = planDao.getDay(contractId, dayNumber - 1)
                ?: throw VowRuleViolation.NotFound("Day ${dayNumber - 1}")
            if (previous.status != DayStatus.UNLOCKED && previous.status != DayStatus.SCARRED) {
                throw VowRuleViolation.PreviousDayOpen(dayNumber)
            }
            val day = planDao.getDay(contractId, dayNumber) ?: throw VowRuleViolation.NotFound("Day $dayNumber")
            if (day.status == DayStatus.LOCKED) planDao.setStatus(day.id, DayStatus.ARMED)
        }
    }

    // ── Day outcomes ─────────────────────────────────────────────────────

    /**
     * Closes an ARMED day as UNLOCKED. Every task on it needs a verified proof gate, and the
     * day needs at least one task. Returns the XP awarded.
     */
    suspend fun completeDay(contractId: Long, dayNumber: Int): Int = db.withTransaction {
        val day = planDao.getDay(contractId, dayNumber) ?: throw VowRuleViolation.NotFound("Day $dayNumber")
        if (day.status != DayStatus.ARMED) throw VowRuleViolation.DayNotArmed(dayNumber)

        val total = gateDao.countTasks(day.id)
        val verified = gateDao.countVerified(day.id)
        if (total == 0 || verified < total) throw VowRuleViolation.GatesIncomplete(verified, total)

        // 1 XP per focus minute done: 1 hour = 60 XP, 2 hours = 120 XP.
        val xp = gateDao.verifiedFocusMinutes(day.id) * XP_PER_MINUTE
        planDao.setOutcome(day.id, DayStatus.UNLOCKED, clock.millis(), xp)
        xp
    }

    /**
     * Emergency Override: allowed only after the 120-second countdown that began at
     * [countdownStartedAt], and only with the exact statement typed. Scars the day and awards 0 XP.
     */
    suspend fun emergencyOverride(
        contractId: Long,
        dayNumber: Int,
        typedStatement: String,
        countdownStartedAt: Long,
    ) {
        val expected = overrideStatementFor(dayNumber)
        if (typedStatement.trim() != expected) throw VowRuleViolation.OverrideStatementMismatch(expected)

        val now = clock.millis()
        val elapsed = now - countdownStartedAt
        if (elapsed < OVERRIDE_COUNTDOWN_MILLIS) {
            throw VowRuleViolation.OverrideCountdownNotElapsed((OVERRIDE_COUNTDOWN_MILLIS - elapsed + 999) / 1000)
        }

        db.withTransaction {
            val day = planDao.getDay(contractId, dayNumber) ?: throw VowRuleViolation.NotFound("Day $dayNumber")
            if (day.status != DayStatus.ARMED) throw VowRuleViolation.DayNotArmed(dayNumber)
            overrideDao.insert(
                EmergencyOverrideEntity(
                    contractId = contractId,
                    dayNumber = dayNumber,
                    timestamp = now,
                    typedStatement = typedStatement.trim(),
                ),
            )
            planDao.setOutcome(day.id, DayStatus.SCARRED, now, xpAwarded = 0)
        }
    }

    suspend fun saveBriefing(
        contractId: Long,
        dayNumber: Int,
        tomorrowPriorities: List<String>,
        bottleneckSummary: String,
        trajectory30d: String,
        trajectory90d: String,
        spendFeedback: String,
    ) {
        val existingId = briefingDao.get(contractId, dayNumber)?.id ?: 0L
        briefingDao.upsert(
            FutureBriefingEntity(
                id = existingId,
                contractId = contractId,
                dayNumber = dayNumber,
                generatedAt = clock.millis(),
                tomorrowPrioritiesJson = JsonLists.encode(tomorrowPriorities),
                bottleneckSummary = bottleneckSummary,
                trajectory30d = trajectory30d,
                trajectory90d = trajectory90d,
                spendFeedback = spendFeedback,
            ),
        )
    }

    fun decodePriorities(briefing: FutureBriefingEntity): List<String> =
        JsonLists.decode(briefing.tomorrowPrioritiesJson)

    companion object {
        const val XP_PER_DAY = 100
        const val XP_PER_TASK = 25
        const val XP_PER_MINUTE = 1
        const val OVERRIDE_COUNTDOWN_MILLIS = 120_000L

        fun overrideStatementFor(dayNumber: Int) = "I AM BREAKING MY DAY $dayNumber CONTRACT"

        /** 1-based contract day for [date], or null when outside the 30-day span. */
        fun dayNumberOn(contract: ThirtyDayContractEntity, date: LocalDate): Int? {
            val offset = ChronoUnit.DAYS.between(LocalDate.ofEpochDay(contract.startDate), date)
            val day = offset + 1
            return if (day in 1..DailyPlanEntity.CONTRACT_LENGTH_DAYS.toLong()) day.toInt() else null
        }

        /** True when [minuteOfDay] falls inside the lock window (which may wrap past midnight). */
        fun isWithinLockWindow(contract: ThirtyDayContractEntity, minuteOfDay: Int): Boolean =
            isWithinLockWindow(contract.lockWindowStart, contract.lockWindowEnd, minuteOfDay)

        /** Same rule on raw minutes, for hot paths that hold no entity. */
        fun isWithinLockWindow(start: Int, end: Int, minuteOfDay: Int): Boolean {
            return when {
                start == end -> true
                start < end -> minuteOfDay in start until end
                else -> minuteOfDay >= start || minuteOfDay < end
            }
        }

        fun normalizePackages(packages: List<String>): List<String> =
            packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()

        /** "https://www.YouTube.com/shorts" → "youtube.com". */
        fun normalizeDomains(domains: List<String>): List<String> =
            domains.map { raw ->
                raw.trim().lowercase()
                    .substringAfter("://")
                    .substringBefore('/')
                    .substringBefore('?')
                    .substringBefore(':')
                    .removePrefix("www.")
                    .removePrefix("m.")
            }.filter { it.contains('.') }.distinct().sorted()
    }
}
