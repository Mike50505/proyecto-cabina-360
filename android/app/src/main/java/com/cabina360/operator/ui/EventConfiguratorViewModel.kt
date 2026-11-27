package com.cabina360.operator.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.data.remote.CreateEventRequest
import com.cabina360.operator.data.remote.EventTypeDto
import com.cabina360.operator.data.templates.EventTemplate
import com.cabina360.operator.data.templates.VideoPreset
import com.cabina360.operator.data.video.AudioLibraryItem
import com.cabina360.operator.domain.FormValidation
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ImportTarget { COVER, LOGO, AUDIO }

data class EventConfiguratorState(
    val editing: Boolean = false,
    val loading: Boolean = true,
    val draft: EventSetupDraft = EventSetupDraft(),
    val savedDraft: EventSetupDraft? = null,
    val types: List<EventTypeDto> = emptyList(),
    val audioLibrary: List<AudioLibraryItem> = emptyList(),
    val templates: List<EventTemplate> = emptyList(),
    val legacyPresets: List<EventRecordingPreset> = emptyList(),
    val importing: ImportTarget? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val savedEventId: String? = null,
) {
    val isDirty: Boolean get() = !loading && draft != (savedDraft ?: EventSetupDraft())
}

/**
 * Un solo ViewModel para crear y editar eventos (antes había dos pantallas y dos modelos
 * distintos que se sobrescribían). `eventId == null` crea; con id, edita.
 */
class EventConfiguratorViewModel(
    private val container: AppContainer,
    private val eventId: String?,
) : ViewModel() {
    private val _state = MutableStateFlow(EventConfiguratorState(editing = eventId != null))
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val types = runCatching { container.eventRepository.eventTypes() }
            val audio = container.audioAssetStore.list()
            val templates = container.eventTemplateStore.list()
            var draft = EventSetupDraft()
            var error = types.exceptionOrNull()?.readableMessage("No se pudieron cargar las categorías.")
            if (eventId != null) {
                runCatching { container.eventRepository.details(eventId) }
                    .onSuccess { event -> draft = event.settings.toDraft().copy(name = event.name, typeId = event.eventType) }
                    .onFailure { error = it.readableMessage("No se pudo cargar el evento. Revisa la conexión.") }
            }
            _state.value = _state.value.copy(
                loading = false,
                draft = draft,
                savedDraft = draft,
                types = types.getOrDefault(emptyList()),
                audioLibrary = audio,
                templates = templates,
                error = error,
            )
        }
        if (eventId != null) {
            viewModelScope.launch {
                container.recordingPresetRepository.observeSaved(eventId).collect { presets ->
                    _state.value = _state.value.copy(legacyPresets = presets)
                }
            }
        }
    }

    fun update(transform: (EventSetupDraft) -> EventSetupDraft) {
        _state.value = _state.value.copy(draft = transform(_state.value.draft), error = null)
    }

    fun clearFeedback() {
        _state.value = _state.value.copy(message = null, error = null)
    }

    fun importCover(uri: Uri) = importImage(ImportTarget.COVER) { container.brandingAssetStore.import(uri) }
    fun importCover(bitmap: Bitmap) = importImage(ImportTarget.COVER) { container.brandingAssetStore.import(bitmap) }
    fun importLogo(uri: Uri) = importImage(ImportTarget.LOGO) { container.brandingAssetStore.import(uri) }

    private fun importImage(target: ImportTarget, importer: suspend () -> String) = viewModelScope.launch {
        _state.value = _state.value.copy(importing = target, error = null)
        runCatching { importer() }
            .onSuccess { id ->
                update { if (target == ImportTarget.COVER) it.copy(coverAssetId = id) else it.copy(logoAssetId = id) }
                _state.value = _state.value.copy(importing = null)
            }
            .onFailure { _state.value = _state.value.copy(importing = null, error = it.message ?: "No se pudo importar la imagen.") }
    }

    /** Importa una canción y la deja seleccionada desde el inicio; el recorte se ajusta después. */
    fun importAudio(uri: Uri) = viewModelScope.launch {
        _state.value = _state.value.copy(importing = ImportTarget.AUDIO, error = null)
        runCatching { container.audioAssetStore.import(uri) }
            .onSuccess { audio ->
                update { it.copy(audioAssetId = audio.id, audioName = audio.name, audioStartSeconds = 0f, audioEndSeconds = 0f) }
                _state.value = _state.value.copy(importing = null, audioLibrary = container.audioAssetStore.list())
            }
            .onFailure { _state.value = _state.value.copy(importing = null, error = it.message ?: "No se pudo importar la música.") }
    }

    fun selectAudio(item: AudioLibraryItem) = update {
        it.copy(audioAssetId = item.id, audioName = item.name, audioStartSeconds = 0f, audioEndSeconds = 0f)
    }

    fun removeAudio() = update { it.copy(audioAssetId = "", audioName = "", audioStartSeconds = 0f, audioEndSeconds = 0f) }

    fun toggleFavorite(id: String) = viewModelScope.launch {
        _state.value = _state.value.copy(audioLibrary = container.audioAssetStore.toggleFavorite(id))
    }

    fun audioFilePath(draft: EventSetupDraft = _state.value.draft): String? =
        draft.audioAssetId.takeIf(String::isNotBlank)
            ?.let(container.audioAssetStore::fileFor)
            ?.takeIf { it.isFile }
            ?.absolutePath

    fun imagePath(assetId: String): String? =
        assetId.takeIf(String::isNotBlank)
            ?.let(container.brandingAssetStore::fileFor)
            ?.takeIf { it.isFile }
            ?.absolutePath

    fun applyQuickPreset(preset: VideoPreset) = update(preset::applyTo)

    fun applyTemplate(template: EventTemplate) {
        update { it.applyTemplate(template.settings) }
        _state.value = _state.value.copy(message = "Plantilla “${template.name}” aplicada.")
    }

    fun applyLegacyPreset(preset: EventRecordingPreset) {
        update { draft -> draft.applyTemplate(preset.toEventSettings(draft.settings())) }
        _state.value = _state.value.copy(message = "Configuración “${preset.name.ifBlank { "sin nombre" }}” aplicada.")
    }

    fun saveTemplate(name: String) = viewModelScope.launch {
        runCatching { container.eventTemplateStore.save(name, _state.value.draft.settings()) }
            .onSuccess { _state.value = _state.value.copy(templates = it, message = "Plantilla guardada.") }
            .onFailure { _state.value = _state.value.copy(error = it.message ?: "No se pudo guardar la plantilla.") }
    }

    fun deleteTemplate(id: String) = viewModelScope.launch {
        runCatching { container.eventTemplateStore.delete(id) }
            .onSuccess { _state.value = _state.value.copy(templates = it, message = "Plantilla eliminada.") }
            .onFailure { _state.value = _state.value.copy(error = it.message ?: "No se pudo eliminar la plantilla.") }
    }

    fun save() = viewModelScope.launch {
        val draft = _state.value.draft
        FormValidation.event(draft.name, draft.typeId)?.let {
            _state.value = _state.value.copy(error = it)
            return@launch
        }
        _state.value = _state.value.copy(saving = true, error = null)
        runCatching {
            if (eventId == null) {
                container.eventRepository.create(
                    CreateEventRequest(
                        draft.name.trim(),
                        eventType = draft.typeId,
                        eventDate = Instant.now().toString(),
                        settings = draft.settings(),
                    ),
                )
            } else {
                container.eventRepository.update(eventId, draft.name.trim(), draft.typeId, draft.settings())
            }
        }.onSuccess { event ->
            _state.value = _state.value.copy(saving = false, savedDraft = draft, savedEventId = event.id)
        }.onFailure {
            _state.value = _state.value.copy(
                saving = false,
                error = it.readableMessage(if (eventId == null) "No se pudo crear el evento." else "No se pudieron guardar los cambios."),
            )
        }
    }
}

class EventConfiguratorViewModelFactory(
    private val container: AppContainer,
    private val eventId: String?,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = EventConfiguratorViewModel(container, eventId) as T
}
