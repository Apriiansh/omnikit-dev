package dev.omnikit.core.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import dev.omnikit.core.detect.Tool

enum class JobStatus {
    QUEUED,
    RUNNING,
    DONE,
    FAILED,
    CANCELLED,
}

@Entity(tableName = "jobs")
data class JobEntity(
    @PrimaryKey val id: String,
    val tool: Tool,
    val status: JobStatus,
    val title: String,
    val inputJson: String,
    val optionsJson: String,
    val progress: Float? = null,
    val outputUrisJson: String? = null,
    val outputSummary: String? = null,
    val error: String? = null,
    val createdAt: Long,
    val finishedAt: Long? = null,
)

class OmniTypeConverters {
    @TypeConverter
    fun fromTool(tool: Tool): String = tool.name

    @TypeConverter
    fun toTool(value: String): Tool = Tool.valueOf(value)

    @TypeConverter
    fun fromStatus(status: JobStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): JobStatus = JobStatus.valueOf(value)
}
