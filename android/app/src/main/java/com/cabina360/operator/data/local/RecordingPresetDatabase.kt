package com.cabina360.operator.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "recording_presets",
    indices = [androidx.room.Index("eventId")],
)
data class RecordingPresetRecord(
    @PrimaryKey val id: String,
    val eventId: String,
    val name: String,
    val captureMode: String,
    val payloadJson: String,
    val isDraft: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Dao
interface RecordingPresetDao {
    @Query("SELECT * FROM recording_presets WHERE eventId = :eventId AND isDraft = 0 ORDER BY updatedAt DESC")
    fun observeSaved(eventId: String): Flow<List<RecordingPresetRecord>>

    @Query("SELECT * FROM recording_presets WHERE id = :id LIMIT 1")
    suspend fun get(id: String): RecordingPresetRecord?

    @Query("SELECT * FROM recording_presets WHERE eventId = :eventId AND isDraft = 1 LIMIT 1")
    suspend fun getDraft(eventId: String): RecordingPresetRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: RecordingPresetRecord)

    @Query("DELETE FROM recording_presets WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM recording_presets WHERE eventId = :eventId AND isDraft = 1")
    suspend fun deleteDraft(eventId: String)
}
