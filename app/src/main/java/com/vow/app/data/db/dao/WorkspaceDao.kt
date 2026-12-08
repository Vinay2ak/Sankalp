package com.vow.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.vow.app.data.db.entity.ProofGateEntity
import com.vow.app.data.db.entity.TaskBlockEntity
import com.vow.app.data.db.entity.TaskEntity
import com.vow.app.data.db.entity.TaskWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskEntity?

    @Query("SELECT COALESCE(MAX(position), -1) FROM tasks WHERE dailyPlanId = :dailyPlanId")
    suspend fun maxPosition(dailyPlanId: Long): Int

    @Query("UPDATE tasks SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long)

    @Transaction
    @Query("SELECT * FROM tasks WHERE dailyPlanId = :dailyPlanId ORDER BY position ASC")
    fun observeForDay(dailyPlanId: Long): Flow<List<TaskWithDetails>>

    @Transaction
    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeTask(id: Long): Flow<TaskWithDetails?>

    @Transaction
    @Query("SELECT * FROM tasks WHERE dailyPlanId = :dailyPlanId ORDER BY position ASC")
    suspend fun getForDay(dailyPlanId: Long): List<TaskWithDetails>
}

@Dao
interface TaskBlockDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(block: TaskBlockEntity): Long

    @Update
    suspend fun update(block: TaskBlockEntity)

    @Update
    suspend fun updateAll(blocks: List<TaskBlockEntity>)

    @Query("DELETE FROM task_blocks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM task_blocks WHERE id = :id")
    suspend fun getById(id: Long): TaskBlockEntity?

    @Query("SELECT * FROM task_blocks WHERE taskId = :taskId ORDER BY position ASC")
    suspend fun getForTask(taskId: Long): List<TaskBlockEntity>

    @Query("SELECT * FROM task_blocks WHERE taskId = :taskId ORDER BY position ASC")
    fun observeForTask(taskId: Long): Flow<List<TaskBlockEntity>>
}

@Dao
interface ProofGateDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(gate: ProofGateEntity): Long

    @Update
    suspend fun update(gate: ProofGateEntity)

    @Query("SELECT * FROM proof_gates WHERE taskId = :taskId")
    suspend fun getForTask(taskId: Long): ProofGateEntity?

    @Query("SELECT * FROM proof_gates WHERE taskId = :taskId")
    fun observeForTask(taskId: Long): Flow<ProofGateEntity?>

    @Query("SELECT COUNT(*) FROM tasks WHERE dailyPlanId = :dailyPlanId")
    suspend fun countTasks(dailyPlanId: Long): Int

    @Query(
        "SELECT COUNT(*) FROM proof_gates g INNER JOIN tasks t ON g.taskId = t.id " +
            "WHERE t.dailyPlanId = :dailyPlanId AND g.isVerified = 1",
    )
    suspend fun countVerified(dailyPlanId: Long): Int

    /** Focus minutes of verified tasks, each capped at what the task asked for. */
    @Query(
        "SELECT COALESCE(SUM(MIN(g.loggedFocusMinutes, g.requiredFocusMinutes)), 0) FROM proof_gates g " +
            "INNER JOIN tasks t ON g.taskId = t.id WHERE t.dailyPlanId = :dailyPlanId AND g.isVerified = 1",
    )
    suspend fun verifiedFocusMinutes(dailyPlanId: Long): Int
}
