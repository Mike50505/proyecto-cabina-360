package com.cabina360.operator.data.presets

import com.cabina360.operator.data.local.RecordingPresetDao
import com.cabina360.operator.data.local.RecordingPresetRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class RecordingPresetRepository(private val dao: RecordingPresetDao) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    fun observeSaved(eventId: String): Flow<List<EventRecordingPreset>> =
        dao.observeSaved(eventId).map { records -> records.mapNotNull(::decode) }

    suspend fun get(id: String): EventRecordingPreset? = dao.get(id)?.let(::decode)
    suspend fun getDraft(eventId: String): EventRecordingPreset? = dao.getDraft(eventId)?.let(::decode)

    suspend fun save(preset: EventRecordingPreset) {
        dao.upsert(preset.toRecord(isDraft = false))
        dao.deleteDraft(preset.eventId)
    }

    suspend fun saveDraft(preset: EventRecordingPreset) {
        dao.deleteDraft(preset.eventId)
        dao.upsert(preset.copy(id = draftId(preset.eventId)).toRecord(isDraft = true))
    }

    suspend fun delete(id: String) = dao.delete(id)
    suspend fun clearDraft(eventId: String) = dao.deleteDraft(eventId)

    private fun EventRecordingPreset.toRecord(isDraft: Boolean) = RecordingPresetRecord(
        id = if (isDraft) draftId(eventId) else id,
        eventId = eventId,
        name = name,
        captureMode = captureMode,
        payloadJson = json.encodeToString(this),
        isDraft = isDraft,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun decode(record: RecordingPresetRecord): EventRecordingPreset? =
        runCatching { json.decodeFromString<EventRecordingPreset>(record.payloadJson) }
            .getOrNull()

    private fun draftId(eventId: String) = "draft:$eventId"
}
