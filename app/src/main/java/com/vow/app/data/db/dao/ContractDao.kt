package com.vow.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.vow.app.data.db.entity.DailyPlanEntity
import com.vow.app.data.db.entity.DayStatus
import com.vow.app.data.db.entity.EmergencyOverrideEntity
import com.vow.app.data.db.entity.FutureBriefingEntity
import com.vow.app.data.db.entity.ThirtyDayContractEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ContractDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(contract: ThirtyDayContractEntity): Long

    @Update
    suspend fun update(contract: ThirtyDayContractEntity)

    @Query("SELECT * FROM contracts WHERE id = :id")
    suspend fun getById(id: Long): ThirtyDayContractEntity?

    /** The most recently created contract is the active one. */
    @Query("SELECT * FROM contracts ORDER BY createdAt DESC, id DESC LIMIT 1")
    fun observeActive(): Flow<ThirtyDayContractEntity?>

    @Query("SELECT * FROM contracts ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun getActive(): ThirtyDayContractEntity?

    /** Freezes the contract and pins Day 1 to [startDate] (epoch day). Returns rows changed. */
    @Query(
        "UPDATE contracts SET isFrozen = 1, frozenAt = :frozenAt, startDate = :startDate " +
            "WHERE id = :id AND isFrozen = 0",
    )
    suspend fun freeze(id: Long, frozenAt: Long, startDate: Long): Int

    /** Deletes only an unfrozen contract. Returns rows deleted. */
    @Query("DELETE FROM contracts WHERE id = :id AND isFrozen = 0")
    suspend fun deleteIfNotFrozen(id: Long): Int
}

@Dao
interface DailyPlanDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(plans: List<DailyPlanEntity>): List<Long>

    @Query("SELECT * FROM daily_plans WHERE contractId = :contractId ORDER BY dayNumber ASC")
    fun observeForContract(contractId: Long): Flow<List<DailyPlanEntity>>

    @Query("SELECT * FROM daily_plans WHERE contractId = :contractId AND dayNumber = :dayNumber")
    fun observeDay(contractId: Long, dayNumber: Int): Flow<DailyPlanEntity?>

    @Query("SELECT * FROM daily_plans WHERE contractId = :contractId AND dayNumber = :dayNumber")
    suspend fun getDay(contractId: Long, dayNumber: Int): DailyPlanEntity?

    @Query("SELECT * FROM daily_plans WHERE id = :id")
    suspend fun getById(id: Long): DailyPlanEntity?

    @Query("SELECT * FROM daily_plans WHERE id = :id")
    fun observeById(id: Long): Flow<DailyPlanEntity?>

    @Query("SELECT * FROM daily_plans WHERE contractId = :contractId ORDER BY dayNumber ASC")
    suspend fun getForContract(contractId: Long): List<DailyPlanEntity>

    @Query(
        "UPDATE daily_plans SET status = :status, completedAt = :completedAt, xpAwarded = :xpAwarded " +
            "WHERE id = :id",
    )
    suspend fun setOutcome(id: Long, status: DayStatus, completedAt: Long?, xpAwarded: Int)

    @Query("UPDATE daily_plans SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: DayStatus)

    @Query("SELECT COALESCE(SUM(xpAwarded), 0) FROM daily_plans WHERE contractId = :contractId")
    fun observeTotalXp(contractId: Long): Flow<Int>
}

@Dao
interface EmergencyOverrideDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(override: EmergencyOverrideEntity): Long

    @Query("SELECT * FROM emergency_overrides WHERE contractId = :contractId ORDER BY dayNumber ASC")
    fun observeForContract(contractId: Long): Flow<List<EmergencyOverrideEntity>>
}

@Dao
interface FutureBriefingDao {

    /** One briefing per (contract, day); regenerating replaces it. */
    @Upsert
    suspend fun upsert(briefing: FutureBriefingEntity)

    @Query("SELECT * FROM future_briefings WHERE contractId = :contractId AND dayNumber = :dayNumber")
    suspend fun get(contractId: Long, dayNumber: Int): FutureBriefingEntity?

    @Query("SELECT * FROM future_briefings WHERE contractId = :contractId AND dayNumber = :dayNumber")
    fun observe(contractId: Long, dayNumber: Int): Flow<FutureBriefingEntity?>

    @Query("SELECT * FROM future_briefings WHERE contractId = :contractId ORDER BY dayNumber DESC LIMIT 1")
    fun observeLatest(contractId: Long): Flow<FutureBriefingEntity?>
}
