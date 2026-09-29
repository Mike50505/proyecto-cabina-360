package com.cabina360.operator.ui

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.data.remote.EventDto
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.video.OverlayTemplate
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PersonalizeEventState(
    val loading: Boolean = true,
    val currentPreset: EventRecordingPreset? = null,
    val savedPresets: List<EventRecordingPreset> = emptyList(),
    val isDirty: Boolean = false,
    val isSaving: Boolean = false,
    val importing: Boolean = false,
    val showMusicTrim: Boolean = false,
    val musicDurationMs: Long = 0L,
    val message: String? = null,
    val error: String? = null,
    val recordingReadyPresetId: String? = null,
)

class PersonalizeEventViewModel(
    private val container: AppContainer,
    private val eventId: String,
) : ViewModel() {
    private val repository = container.recordingPresetRepository
    private val _state = MutableStateFlow(PersonalizeEventState())
    val state = _state.asStateFlow()
    private var eventDetails: EventDto? = null
    private var draftJob: Job? = null
    private var musicBeforeImport: Pair<EventRecordingPreset, Boolean>? = null

    init {
        viewModelScope.launch {
            repository.observeSaved(eventId).collect { presets ->
                _state.value = _state.value.copy(savedPresets = presets)
            }
        }
        viewModelScope.launch {
            val detailsResult = runCatching { container.eventRepository.details(eventId) }
            eventDetails = detailsResult.getOrNull()
            val restored = repository.getDraft(eventId)
            val initial = hydrate(restored ?: eventDetails?.settings?.toRecordingPreset(eventId)
                ?: EventRecordingPreset.defaults(eventId)
            )
            _state.value = _state.value.copy(
                loading = false,
                currentPreset = initial,
                isDirty = restored != null,
                error = detailsResult.exceptionOrNull()?.message ?: detailsResult.exceptionOrNull()?.let { "Se cargó la configuración local sin conexión." },
            )
            updateMusicDuration(initial.musicPath)
        }
    }

    fun update(transform: (EventRecordingPreset) -> EventRecordingPreset) {
        val current = _state.value.currentPreset ?: return
        val updated = transform(current).copy(updatedAt = Instant.now().toString())
        _state.value = _state.value.copy(currentPreset = updated, isDirty = true, message = null, error = null)
        persistDraftSoon(updated)
    }

    fun newPreset() {
        val preset = EventRecordingPreset.defaults(eventId)
        _state.value = _state.value.copy(currentPreset = preset, isDirty = false, message = null, error = null)
        viewModelScope.launch { repository.clearDraft(eventId) }
    }

    fun selectPreset(id: String) = viewModelScope.launch {
        repository.get(id)?.takeIf { it.eventId == eventId }?.let(::hydrate)?.let { preset ->
            _state.value = _state.value.copy(currentPreset = preset, isDirty = false, message = null, error = null)
            repository.clearDraft(eventId)
            updateMusicDuration(preset.musicPath)
        }
    }

    fun deleteCurrent() = viewModelScope.launch {
        val current = _state.value.currentPreset ?: return@launch
        if (_state.value.savedPresets.any { it.id == current.id }) repository.delete(current.id)
        repository.clearDraft(eventId)
        _state.value = _state.value.copy(
            currentPreset = EventRecordingPreset.defaults(eventId),
            isDirty = false,
            message = "Configuración eliminada.",
            error = null,
        )
    }

    fun reset() {
        val current = _state.value.currentPreset ?: return
        val reset = EventRecordingPreset.defaults(eventId).copy(id = current.id, name = current.name, createdAt = current.createdAt)
        _state.value = _state.value.copy(currentPreset = reset, isDirty = true, message = null, error = null)
        persistDraftSoon(reset)
    }

    fun discardChanges() {
        val current = _state.value.currentPreset ?: return
        val saved = _state.value.savedPresets.firstOrNull { it.id == current.id }
        val replacement = saved ?: EventRecordingPreset.defaults(eventId)
        _state.value = _state.value.copy(currentPreset = replacement, isDirty = false, error = null)
        viewModelScope.launch { repository.clearDraft(eventId) }
    }

    fun importMusic(uri: Uri) = viewModelScope.launch {
        musicBeforeImport = _state.value.currentPreset?.let { it to _state.value.isDirty }
        _state.value = _state.value.copy(importing = true, error = null)
        runCatching { container.audioAssetStore.import(uri) }
            .onSuccess { imported ->
                val file = container.audioAssetStore.fileFor(imported.id)
                val duration = mediaDuration(file.absolutePath)
                update { preset ->
                    preset.copy(
                        musicAssetId = imported.id,
                        musicPath = file.absolutePath,
                        musicName = imported.name,
                        musicStartMs = 0L,
                        musicEndMs = duration,
                    )
                }
                _state.value = _state.value.copy(importing = false, showMusicTrim = true, musicDurationMs = duration)
            }
            .onFailure {
                musicBeforeImport = null
                _state.value = _state.value.copy(importing = false, error = it.message ?: "No se pudo importar la música.")
            }
    }

    fun showMusicTrim() {
        val preset = _state.value.currentPreset ?: return
        if (preset.musicPath != null) _state.value = _state.value.copy(showMusicTrim = true)
    }

    fun confirmMusicTrim(startMs: Long, endMs: Long) {
        update { it.copy(musicStartMs = startMs, musicEndMs = endMs) }
        musicBeforeImport = null
        _state.value = _state.value.copy(showMusicTrim = false)
    }

    fun dismissMusicTrim() {
        val previous = musicBeforeImport
        musicBeforeImport = null
        if (previous == null) {
            _state.value = _state.value.copy(showMusicTrim = false)
            return
        }
        draftJob?.cancel()
        val (preset, wasDirty) = previous
        _state.value = _state.value.copy(
            currentPreset = preset,
            isDirty = wasDirty,
            showMusicTrim = false,
            musicDurationMs = preset.musicPath?.let(::mediaDuration) ?: 0L,
        )
        viewModelScope.launch {
            if (wasDirty) repository.saveDraft(preset) else repository.clearDraft(eventId)
        }
    }

    fun removeMusic() {
        musicBeforeImport = null
        update { it.copy(musicAssetId = null, musicPath = null, musicName = null, musicStartMs = null, musicEndMs = null) }
    }

    fun importImage(uri: Uri, target: ImageTarget) = viewModelScope.launch {
        _state.value = _state.value.copy(importing = true, error = null)
        runCatching { container.brandingAssetStore.import(uri) }
            .onSuccess { id ->
                val path = container.brandingAssetStore.fileFor(id).absolutePath
                update { preset ->
                    when (target) {
                        ImageTarget.OVERLAY -> preset.copy(overlayId = id, overlayPath = path)
                        ImageTarget.COVER -> preset.copy(coverImageId = id, coverImagePath = path)
                        ImageTarget.FINAL -> preset.copy(finalImageId = id, finalImagePath = path)
                    }
                }
                _state.value = _state.value.copy(importing = false)
            }
            .onFailure { _state.value = _state.value.copy(importing = false, error = it.message ?: "No se pudo importar la imagen.") }
    }

    fun updateOverlay(template: OverlayTemplate) = update { preset ->
        preset.copy(
            overlayTemplate = template,
            overlayId = preset.overlayId ?: if (template.elements.isNotEmpty() || template.frameAsset != "NONE") "design:${preset.id}" else null,
        )
    }

    fun removeOverlay() = update { it.copy(overlayId = null, overlayPath = null, overlayTemplate = OverlayTemplate()) }
    fun removeImage(target: ImageTarget) = update { preset ->
        when (target) {
            ImageTarget.OVERLAY -> preset.copy(overlayId = null, overlayPath = null, overlayTemplate = OverlayTemplate())
            ImageTarget.COVER -> preset.copy(coverImageId = null, coverImagePath = null)
            ImageTarget.FINAL -> preset.copy(finalImageId = null, finalImagePath = null)
        }
    }

    fun save(name: String? = null, startRecording: Boolean = false) = viewModelScope.launch {
        val current = _state.value.currentPreset ?: return@launch
        val normalized = (name ?: current.name).trim().replace(Regex("\\s+"), " ").take(50)
        val preset = current.copy(name = normalized, updatedAt = Instant.now().toString())
        val duplicate = _state.value.savedPresets.any { it.id != preset.id && it.name.equals(normalized, true) }
        val validation = if (duplicate) "Ya existe una configuración con ese nombre." else preset.validationError()
        if (validation != null) {
            _state.value = _state.value.copy(error = validation)
            return@launch
        }
        _state.value = _state.value.copy(isSaving = true, error = null, currentPreset = preset)
        runCatching { repository.save(preset) }
            .onFailure {
                _state.value = _state.value.copy(isSaving = false, error = it.message ?: "No se pudo guardar la configuración.")
                return@launch
            }
        val synced = runCatching {
            val details = eventDetails ?: container.eventRepository.details(eventId).also { eventDetails = it }
            container.eventRepository.update(
                eventId,
                details.name,
                details.eventType,
                preset.toEventSettings(details.settings),
            )
        }.isSuccess
        _state.value = _state.value.copy(
            isSaving = false,
            isDirty = false,
            currentPreset = preset,
            message = if (synced) "Configuración guardada correctamente" else "Configuración guardada en el dispositivo; sincronización pendiente.",
            recordingReadyPresetId = if (startRecording) preset.id else null,
        )
    }

    fun clearRecordingNavigation() { _state.value = _state.value.copy(recordingReadyPresetId = null) }
    fun clearFeedback() { _state.value = _state.value.copy(message = null, error = null) }

    private fun persistDraftSoon(preset: EventRecordingPreset) {
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(250)
            repository.saveDraft(preset)
        }
    }

    private fun updateMusicDuration(path: String?) {
        _state.value = _state.value.copy(musicDurationMs = path?.let(::mediaDuration) ?: 0L)
    }

    private fun hydrate(preset: EventRecordingPreset): EventRecordingPreset {
        val musicPath = preset.musicPath ?: preset.musicAssetId
            ?.let(container.audioAssetStore::fileFor)
            ?.takeIf { it.isFile }
            ?.absolutePath
        fun imagePath(current: String?, id: String?): String? = current ?: id
            ?.let(container.brandingAssetStore::fileFor)
            ?.takeIf { it.isFile }
            ?.absolutePath
        return preset.copy(
            musicPath = musicPath,
            overlayPath = imagePath(preset.overlayPath, preset.overlayId?.takeIf { it.length == 64 }),
            coverImagePath = imagePath(preset.coverImagePath, preset.coverImageId),
            finalImagePath = imagePath(preset.finalImagePath, preset.finalImageId),
        )
    }

    private fun mediaDuration(path: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            retriever.release()
        }
    }
}

enum class ImageTarget { OVERLAY, COVER, FINAL }

private fun EventRecordingPreset.toEventSettings(base: EventSettingsDto) = base.copy(
    captureMode = captureMode,
    durationSeconds = recordingDurationSeconds,
    effectMode = if (boomerangEnabled) "BOOMERANG" else "NORMAL",
    speedFactor = 1f,
    speedEffect = speedEffect,
    speedSegments = speedSegments,
    design = overlayTemplate,
    overlayAssetId = overlayId?.takeIf { it.matches(Regex("^[a-f0-9]{64}$")) }.orEmpty(),
    audioAssetId = musicAssetId.orEmpty(),
    audioName = musicName.orEmpty(),
    audioStartSeconds = (musicStartMs ?: 0L) / 1_000f,
    audioEndSeconds = (musicEndMs ?: 0L) / 1_000f,
    coverAssetId = coverImageId.orEmpty(),
    finalAssetId = finalImageId.orEmpty(),
    boomerangEnabled = boomerangEnabled,
    motionSensorEnabled = motionSensorEnabled,
)

private fun EventSettingsDto.toRecordingPreset(eventId: String) = EventRecordingPreset.defaults(eventId).copy(
    captureMode = captureMode,
    speedEffect = speedEffect,
    speedSegments = speedSegments.ifEmpty { com.cabina360.operator.data.presets.equalSpeedSegments(listOf(if (effectMode == "SLOW_MOTION") speedFactor else 1f)) },
    overlayId = overlayAssetId.ifBlank { null },
    overlayTemplate = design,
    musicAssetId = audioAssetId.ifBlank { null },
    musicName = audioName.ifBlank { null },
    musicStartMs = (audioStartSeconds * 1_000).toLong().takeIf { audioAssetId.isNotBlank() },
    musicEndMs = (audioEndSeconds * 1_000).toLong().takeIf { it > 0 },
    coverImageId = coverAssetId.ifBlank { null },
    finalImageId = finalAssetId.ifBlank { null },
    recordingDurationSeconds = durationSeconds.coerceIn(EventRecordingPreset.MIN_DURATION_SECONDS, EventRecordingPreset.MAX_DURATION_SECONDS),
    boomerangEnabled = boomerangEnabled || effectMode == "BOOMERANG",
    motionSensorEnabled = motionSensorEnabled,
)

class PersonalizeEventViewModelFactory(
    private val container: AppContainer,
    private val eventId: String,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        PersonalizeEventViewModel(container, eventId) as T
}
