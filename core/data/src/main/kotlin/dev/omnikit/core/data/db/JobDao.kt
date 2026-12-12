package dev.omnikit.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): JobEntity?

    @Query("SELECT * FROM jobs WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<JobEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: JobEntity)

    @Query("UPDATE jobs SET status = :status, progress = :progress WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        status: JobStatus,
        progress: Float?,
    )

    @Query(
        "UPDATE jobs SET status = :status, progress = 1.0, outputUrisJson = :outputUrisJson, " +
            "outputSummary = :outputSummary, error = NULL, finishedAt = :finishedAt WHERE id = :id",
    )
    suspend fun markDone(
        id: String,
        status: JobStatus = JobStatus.DONE,
        outputUrisJson: String,
        outputSummary: String?,
        finishedAt: Long,
    )

    @Query("UPDATE jobs SET status = :status, error = :error, finishedAt = :finishedAt WHERE id = :id")
    suspend fun markFailed(
        id: String,
        status: JobStatus = JobStatus.FAILED,
        error: String,
        finishedAt: Long,
    )

    @Query("UPDATE jobs SET status = :status, finishedAt = :finishedAt WHERE id = :id")
    suspend fun markCancelled(
        id: String,
        status: JobStatus = JobStatus.CANCELLED,
        finishedAt: Long,
    )

    @Query("DELETE FROM jobs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM jobs WHERE status IN ('DONE', 'FAILED', 'CANCELLED')")
    suspend fun clearCompleted()
}
