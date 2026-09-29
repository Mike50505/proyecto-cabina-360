package com.cabina360.operator.ui

import android.net.Uri
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.capture.CaptureSettings
import com.cabina360.operator.data.capture.PendingCapture
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.remote.EventDto
import com.cabina360.operator.data.remote.EventTypeDto
import com.cabina360.operator.data.video.AudioLibraryItem
import com.cabina360.operator.data.templates.EventTemplate

class EventViewModel(private val container: AppContainer, private val eventId: String) : ViewModel() {
    private val eventRepository = container.eventRepository
    private val syncRepository = container.syncRepository
    val event = container.captureRepository.observeEvent(eventId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val videos = container.captureRepository.observeVideos(eventId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val uploads = container.uploadTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _savingSettings = MutableStateFlow(false)
    val savingSettings = _savingSettings.asStateFlow()
    private val _settingsSaved = MutableStateFlow(false)
    val settingsSaved = _settingsSaved.asStateFlow()
    private val _settingsError = MutableStateFlow<String?>(null)
    val settingsError = _settingsError.asStateFlow()
    private val _eventDetails = MutableStateFlow<EventDto?>(null)
    val eventDetails = _eventDetails.asStateFlow()
    private val _eventTypes = MutableStateFlow<List<EventTypeDto>>(emptyList())
    val eventTypes = _eventTypes.asStateFlow()
    private val _importedAudio = MutableStateFlow<Pair<String, String>?>(null)
    val importedAudio = _importedAudio.asStateFlow()
    private val _importingAudio = MutableStateFlow(false)
    val importingAudio = _importingAudio.asStateFlow()
    private val _audioLibrary = MutableStateFlow<List<AudioLibraryItem>>(emptyList())
    val audioLibrary = _audioLibrary.asStateFlow()
    private val _templates = MutableStateFlow<List<EventTemplate>>(emptyList())
    val templates = _templates.asStateFlow()
    private val _savingTemplate = MutableStateFlow(false)
    val savingTemplate = _savingTemplate.asStateFlow()
    private val _templateMessage = MutableStateFlow<String?>(null)
    val templateMessage = _templateMessage.asStateFlow()
    private val _importedCover = MutableStateFlow<String?>(null)
    val importedCover = _importedCover.asStateFlow()
    private val _importingCover = MutableStateFlow(false)
    val importingCover = _importingCover.asStateFlow()
    private val _videoActionId = MutableStateFlow<String?>(null)
    val videoActionId = _videoActionId.asStateFlow()
    private val _videoActionError = MutableStateFlow<String?>(null)
    val videoActionError = _videoActionError.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { eventRepository.details(eventId) }
                .onSuccess { _eventDetails.value = it }
                .onFailure { _settingsError.value = it.message ?: "No se pudo cargar el evento." }
            runCatching { eventRepository.eventTypes() }
                .onSuccess { _eventTypes.value = it }
            _audioLibrary.value = container.audioAssetStore.list()
            _templates.value = container.eventTemplateStore.list()
        }
    }

    suspend fun refreshVideoStatuses() {
        runCatching { syncRepository.refreshEventStatuses(eventId) }
    }

    fun update(draft: EventSetupDraft, brandingAssetId: String) = viewModelScope.launch {
        if (draft.name.isBlank() || draft.typeId.isBlank()) {
            _settingsError.value = "Completa el nombre y la categoría."
            return@launch
        }
        _savingSettings.value = true
        _settingsError.value = null
        runCatching {
            eventRepository.update(
                eventId,
                draft.name,
                draft.typeId,
                draft.settings(brandingAssetId),
            )
        }
            .onSuccess { _settingsSaved.value = true }
            .onFailure { _settingsError.value = it.message ?: "No se pudo actualizar la configuración." }
        _savingSettings.value = false
    }

    fun importAudio(uri: Uri) = viewModelScope.launch {
        _importingAudio.value = true
        _settingsError.value = null
        runCatching { container.audioAssetStore.import(uri) }
            .onSuccess {
                _importedAudio.value = it.id to it.name
                _audioLibrary.value = container.audioAssetStore.list()
            }
            .onFailure { _settingsError.value = it.message ?: "No se pudo importar el audio." }
        _importingAudio.value = false
    }

    fun toggleAudioFavorite(id: String) = viewModelScope.launch {
        _audioLibrary.value = container.audioAssetStore.toggleFavorite(id)
    }

    fun importCover(uri: Uri) = importCover { container.brandingAssetStore.import(uri) }

    fun importCover(bitmap: Bitmap) = importCover { container.brandingAssetStore.import(bitmap) }

    private fun importCover(importer: suspend () -> String) = viewModelScope.launch {
        _importingCover.value = true
        _settingsError.value = null
        runCatching { importer() }
            .onSuccess { _importedCover.value = it }
            .onFailure { _settingsError.value = it.message ?: "No se pudo importar la portada." }
        _importingCover.value = false
    }

    fun saveTemplate(name: String, draft: EventSetupDraft) = viewModelScope.launch {
        _savingTemplate.value = true
        _templateMessage.value = null
        runCatching { container.eventTemplateStore.save(name, draft.settings()) }
            .onSuccess {
                _templates.value = it
                _templateMessage.value = "Plantilla guardada."
            }
            .onFailure { _templateMessage.value = it.message ?: "No se pudo guardar la plantilla." }
        _savingTemplate.value = false
    }

    fun deleteTemplate(id: String) = viewModelScope.launch {
        runCatching { container.eventTemplateStore.delete(id) }
            .onSuccess {
                _templates.value = it
                _templateMessage.value = "Plantilla eliminada."
            }
            .onFailure { _templateMessage.value = it.message ?: "No se pudo eliminar la plantilla." }
    }

    fun approveVideo(videoId: String) = viewModelScope.launch {
        _videoActionId.value = videoId
        _videoActionError.value = null
        runCatching { container.captureRepository.approve(videoId) }
            .onFailure { _videoActionError.value = it.message ?: "No se pudo aceptar la captura." }
        _videoActionId.value = null
    }

    fun deleteVideo(video: com.cabina360.operator.data.local.LocalVideo) = viewModelScope.launch {
        _videoActionId.value = video.id
        _videoActionError.value = null
        runCatching {
            container.syncCoordinator.cancel(video.id)
            val wasUploaded = video.uploadedAt != null || video.uploadState == "UPLOADED" ||
                video.status in setOf("UPLOADED", "PROCESSING", "READY", "EXPIRED", "PENDING_DELETE")
            if (wasUploaded) container.syncRepository.deleteRemote(video.id)
            container.syncRepository.forgetUpload(video.id)
            container.captureRepository.discard(video.id, releaseToken = !wasUploaded)
        }.onFailure { _videoActionError.value = it.message ?: "No se pudo eliminar el video." }
        _videoActionId.value = null
    }

    fun clearVideoActionError() { _videoActionError.value = null }

    fun retryVideo(videoId: String) = viewModelScope.launch {
        _videoActionId.value = videoId
        _videoActionError.value = null
        runCatching { container.captureRepository.retryDelivery(videoId) }
            .onFailure { _videoActionError.value = it.message ?: "No se pudo reintentar la entrega." }
        _videoActionId.value = null
    }
}

enum class CapturePhase { INITIALIZING, READY, COUNTDOWN, RECORDING, SAVING, REVIEW, SAVED, ERROR }

data class CaptureUiState(
    val phase: CapturePhase = CapturePhase.INITIALIZING,
    val settings: CaptureSettings = CaptureSettings(),
    val countdown: Int? = null,
    val elapsedMs: Long = 0,
    val error: String? = null,
    val publicUrl: String? = null,
    val video: com.cabina360.operator.data.local.LocalVideo? = null,
    val working: Boolean = false,
)

class CaptureViewModel(
    private val container: AppContainer,
    private val eventId: String,
    private val presetId: String? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(CaptureUiState())
    val state = _state.asStateFlow()
    private var pending: PendingCapture? = null
    private var countdownJob: Job? = null
    private var videoJob: Job? = null
    private var statusJob: Job? = null

    init {
        viewModelScope.launch {
            val settings = container.captureRepository.settings(eventId, presetId)
            _state.value = CaptureUiState(phase = CapturePhase.READY, settings = settings)
        }
    }

    fun begin(onReadyToRecord: (PendingCapture) -> Unit) {
        if (_state.value.phase !in setOf(CapturePhase.READY, CapturePhase.SAVED, CapturePhase.ERROR)) return
        countdownJob = viewModelScope.launch {
            runCatching { container.captureRepository.prepare(eventId) }
                .onFailure {
                    _state.value = _state.value.copy(phase = CapturePhase.ERROR, error = it.message ?: "No se pudo preparar la grabación.")
                }
                .onSuccess { capture ->
                    pending = capture
                    val seconds = _state.value.settings.countdown_seconds
                    if (seconds > 0) {
                        for (remaining in seconds downTo 1) {
                            _state.value = _state.value.copy(phase = CapturePhase.COUNTDOWN, countdown = remaining, error = null)
                            delay(1_000)
                        }
                    }
                    _state.value = _state.value.copy(phase = CapturePhase.RECORDING, countdown = null, elapsedMs = 0)
                    onReadyToRecord(capture)
                }
        }
    }

    fun progress(durationNanos: Long) {
        _state.value = _state.value.copy(elapsedMs = durationNanos / 1_000_000)
    }

    fun saving() { _state.value = _state.value.copy(phase = CapturePhase.SAVING) }

    fun finalized(hasError: Boolean, errorMessage: String? = null) {
        val capture = pending ?: return
        viewModelScope.launch {
            if (hasError) {
                container.captureRepository.fail(eventId, capture, errorMessage ?: "CameraX no pudo finalizar el video.")
                _state.value = _state.value.copy(phase = CapturePhase.ERROR, error = errorMessage ?: "No se pudo guardar el video.")
            } else {
                runCatching { container.captureRepository.complete(eventId, capture, _state.value.elapsedMs) }
                    .onSuccess { video ->
                        _state.value = _state.value.copy(
                            phase = CapturePhase.REVIEW,
                            error = null,
                            publicUrl = video.publicUrl,
                            video = video,
                        )
                    }
                    .onFailure { _state.value = _state.value.copy(phase = CapturePhase.ERROR, error = it.message) }
            }
            pending = null
        }
    }

    fun accept() {
        val video = _state.value.video ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true, error = null)
            runCatching { container.captureRepository.approve(video.id) }
                .onSuccess { approved ->
                    _state.value = _state.value.copy(phase = CapturePhase.SAVED, working = false, video = approved)
                    observeVideo(approved.id)
                    pollRemoteStatus(approved.id)
                }
                .onFailure { _state.value = _state.value.copy(working = false, error = it.message ?: "No se pudo aceptar la captura.") }
        }
    }

    fun retake() {
        val video = _state.value.video ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true, error = null)
            runCatching {
                container.syncCoordinator.cancel(video.id)
                container.captureRepository.discard(video.id)
            }.onSuccess {
                videoJob?.cancel()
                statusJob?.cancel()
                readyAgain()
            }.onFailure { _state.value = _state.value.copy(working = false, error = it.message ?: "No se pudo descartar la captura.") }
        }
    }

    fun retryDelivery() {
        val video = _state.value.video ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true, error = null)
            runCatching { container.captureRepository.retryDelivery(video.id) }
                .onSuccess { _state.value = _state.value.copy(working = false) }
                .onFailure { _state.value = _state.value.copy(working = false, error = it.message ?: "No se pudo reintentar la entrega.") }
        }
    }

    fun readyAgain() {
        videoJob?.cancel()
        statusJob?.cancel()
        _state.value = _state.value.copy(
            phase = CapturePhase.READY,
            elapsedMs = 0,
            error = null,
            publicUrl = null,
            video = null,
            working = false,
        )
    }

    private fun observeVideo(videoId: String) {
        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            container.captureRepository.observeVideo(videoId).collectLatest { video ->
                if (video != null) {
                    _state.value = _state.value.copy(video = video, publicUrl = video.publicUrl)
                }
            }
        }
    }

    private fun pollRemoteStatus(videoId: String) {
        statusJob?.cancel()
        statusJob = viewModelScope.launch {
            while (true) {
                val video = _state.value.video
                if (video?.uploadState == "UPLOADED") {
                    runCatching { container.syncRepository.refreshStatus(videoId) }
                    if (_state.value.video?.status in setOf("READY", "EXPIRED", "DELETED", "PENDING_DELETE")) break
                }
                delay(3_000)
            }
        }
    }

    override fun onCleared() {
        countdownJob?.cancel()
        videoJob?.cancel()
        statusJob?.cancel()
        super.onCleared()
    }
}

class EventViewModelFactory(
    private val container: AppContainer,
    private val eventId: String,
    private val capture: Boolean = false,
    private val presetId: String? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = if (capture) {
        CaptureViewModel(container, eventId, presetId) as T
    } else {
        EventViewModel(container, eventId) as T
    }
}
