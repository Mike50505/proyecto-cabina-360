package com.cabina360.operator.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.capture.CaptureSettings
import com.cabina360.operator.data.capture.PendingCapture
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class EventViewModel(private val container: AppContainer, private val eventId: String) : ViewModel() {
    private val syncRepository = container.syncRepository
    val event = container.captureRepository.observeEvent(eventId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val videos = container.captureRepository.observeVideos(eventId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val uploads = container.uploadTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _videoActionId = MutableStateFlow<String?>(null)
    val videoActionId = _videoActionId.asStateFlow()
    private val _videoActionError = MutableStateFlow<String?>(null)
    val videoActionError = _videoActionError.asStateFlow()

    suspend fun refreshVideoStatuses() {
        runCatching { syncRepository.refreshEventStatuses(eventId) }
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
        runCatching { discardVideoEverywhere(container, video.id) }
            .onFailure { _videoActionError.value = it.message ?: "No se pudo eliminar el video." }
        _videoActionId.value = null
    }

    fun clearVideoActionError() { _videoActionError.value = null }

    private val _finishingEvent = MutableStateFlow(false)
    val finishingEvent = _finishingEvent.asStateFlow()

    fun finishEvent() = viewModelScope.launch {
        if (_finishingEvent.value) return@launch
        _finishingEvent.value = true
        try {
            container.eventRepository.finish(eventId)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _videoActionError.value = error.readableMessage("No se pudo finalizar el evento.")
        } finally {
            _finishingEvent.value = false
        }
    }

    private val _deletingEvent = MutableStateFlow(false)
    val deletingEvent = _deletingEvent.asStateFlow()

    /** Elimina el evento y sus videos; `onDone` se llama solo si todo salió bien. */
    fun deleteEvent(onDone: () -> Unit) = viewModelScope.launch {
        _deletingEvent.value = true
        _videoActionError.value = null
        runCatching {
            container.eventRepository.delete(eventId)
            container.captureRepository.forgetEvent(eventId)
        }.onSuccess { onDone() }
            .onFailure {
                _videoActionError.value = if (it is retrofit2.HttpException && it.code() == 403) {
                    "Solo el propietario de la cuenta puede eliminar eventos."
                } else {
                    it.readableMessage("No se pudo eliminar el evento.")
                }
            }
        _deletingEvent.value = false
    }

    fun retryVideo(videoId: String) = viewModelScope.launch {
        _videoActionId.value = videoId
        _videoActionError.value = null
        runCatching { container.captureRepository.retryDelivery(videoId) }
            .onFailure { _videoActionError.value = it.message ?: "No se pudo reintentar la entrega." }
        _videoActionId.value = null
    }

    fun retryFailedVideos() = viewModelScope.launch {
        val failed = videos.value.filter { it.processingState == "FAILED" || it.uploadState == "FAILED" }
        failed.forEach { video ->
            runCatching { container.captureRepository.retryDelivery(video.id) }
                .onFailure { _videoActionError.value = it.message ?: "No se pudo reintentar la entrega." }
        }
    }
}

/**
 * Borra una captura del dispositivo y, si alguna parte llegó al servidor, también su copia
 * remota (y con ella su enlace público). Lee el estado más reciente después de detener el
 * trabajo en segundo plano para no dejar en el servidor una toma descartada.
 */
internal suspend fun discardVideoEverywhere(container: AppContainer, videoId: String) {
    container.syncCoordinator.cancel(videoId)
    val video = container.captureRepository.observeVideo(videoId).first() ?: return
    val reachedServer = video.uploadedAt != null || container.syncRepository.hasUploadSession(video.id) ||
        video.uploadState in setOf("UPLOADING", "VERIFYING", "UPLOADED") ||
        video.status in setOf("UPLOADED", "PROCESSING", "READY", "EXPIRED", "PENDING_DELETE")
    if (reachedServer) {
        try {
            container.syncRepository.deleteRemote(video.id)
        } catch (error: Exception) {
            // Sin red no se puede borrar la copia remota: se reanuda la entrega para que el
            // video no quede detenido a medias y el operador pueda intentarlo de nuevo.
            when {
                video.processingState in setOf("PENDING", "PROCESSING") -> container.syncCoordinator.enqueueProcessing(video.id)
                video.processingState == "COMPLETED" && video.uploadState in setOf("PENDING", "UPLOADING", "VERIFYING") ->
                    container.syncCoordinator.enqueueUpload(video.id)
            }
            throw error
        }
    }
    container.syncRepository.forgetUpload(video.id)
    container.captureRepository.discard(video.id, releaseToken = !reachedServer)
}

/**
 * Después de grabar ya no se muestra la toma cruda: el video pasa directo a PROCESSING
 * (efectos y música) y, cuando existe la versión final, a FINAL_REVIEW, donde se acepta
 * o se repite viendo el resultado con efectos.
 */
enum class CapturePhase { INITIALIZING, READY, PREPARING, COUNTDOWN, RECORDING, SAVING, PROCESSING, FINAL_REVIEW, SAVED, ERROR }

data class CaptureUiState(
    val phase: CapturePhase = CapturePhase.INITIALIZING,
    val settings: CaptureSettings = CaptureSettings(),
    val countdown: Int? = null,
    val elapsedMs: Long = 0,
    val error: String? = null,
    val publicUrl: String? = null,
    val video: com.cabina360.operator.data.local.LocalVideo? = null,
    val working: Boolean = false,
    val availableStorageBytes: Long = Long.MAX_VALUE,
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
    private var accepted = false

    init {
        viewModelScope.launch {
            val settings = container.captureRepository.settings(eventId, presetId)
            val availableStorage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                container.captureRepository.availableBytes()
            }
            _state.value = CaptureUiState(
                phase = CapturePhase.READY,
                settings = settings,
                availableStorageBytes = availableStorage,
            )
        }
    }

    fun refreshAvailableStorage() = viewModelScope.launch {
        val available = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            container.captureRepository.availableBytes()
        }
        _state.value = _state.value.copy(availableStorageBytes = available)
    }

    fun begin(onReadyToRecord: (PendingCapture) -> Unit) {
        if (_state.value.phase !in setOf(CapturePhase.READY, CapturePhase.SAVED, CapturePhase.ERROR)) return
        if (countdownJob?.isActive == true) return
        _state.value = _state.value.copy(phase = CapturePhase.PREPARING, countdown = null, error = null)
        countdownJob = viewModelScope.launch {
            runCatching { container.captureRepository.prepare(eventId) }
                .onFailure {
                    _state.value = _state.value.copy(phase = CapturePhase.ERROR, error = it.message ?: "No se pudo preparar la grabación.")
                }
                .onSuccess { capture ->
                    pending = capture
                    var recordingStarted = false
                    try {
                        val seconds = _state.value.settings.countdown_seconds
                        for (remaining in seconds downTo 1) {
                            _state.value = _state.value.copy(phase = CapturePhase.COUNTDOWN, countdown = remaining, error = null)
                            delay(1_000)
                        }
                        _state.value = _state.value.copy(phase = CapturePhase.RECORDING, countdown = null, elapsedMs = 0)
                        onReadyToRecord(capture)
                        recordingStarted = true
                    } finally {
                        if (!recordingStarted) withContext(NonCancellable) {
                            pending = null
                            container.captureRepository.discard(capture.id)
                        }
                    }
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
                runCatching {
                    val saved = container.captureRepository.complete(eventId, capture, _state.value.elapsedMs)
                    // Primero se procesa en el teléfono (efectos y música); se sube cuando se acepta.
                    container.captureRepository.startProcessing(saved.id)
                }
                    .onSuccess { video ->
                        _state.value = _state.value.copy(
                            phase = CapturePhase.PROCESSING,
                            error = null,
                            publicUrl = video.publicUrl,
                            video = video,
                            working = false,
                        )
                        observeVideo(video.id)
                        pollRemoteStatus(video.id)
                    }
                    .onFailure { _state.value = _state.value.copy(phase = CapturePhase.ERROR, error = it.message) }
            }
            pending = null
        }
    }

    /**
     * Acepta el resultado final (o deja de esperarlo): libera la subida y pasa a la pantalla del QR.
     * Si aún se procesa, se subirá en cuanto termine.
     */
    fun accept() {
        val video = _state.value.video ?: return
        if (_state.value.working) return
        accepted = true
        _state.value = _state.value.copy(phase = CapturePhase.SAVED, error = null)
        viewModelScope.launch { releaseUpload(video.id) }
    }

    private suspend fun releaseUpload(videoId: String) {
        runCatching { container.captureRepository.approve(videoId) }
    }

    fun retake() {
        val video = _state.value.video ?: return
        if (_state.value.working) return
        // Se detiene la observación primero para que la toma descartada no salte a la vista final.
        videoJob?.cancel()
        statusJob?.cancel()
        viewModelScope.launch {
            _state.value = _state.value.copy(working = true, error = null)
            // La toma pudo haberse subido ya (para generar el efecto final): se borra en ambos lados.
            runCatching { discardVideoEverywhere(container, video.id) }
                .onSuccess { readyAgain() }
                .onFailure {
                    _state.value = _state.value.copy(
                        working = false,
                        error = "No se pudo descartar la toma. Revisa la conexión e inténtalo de nuevo.",
                    )
                    observeVideo(video.id)
                    pollRemoteStatus(video.id)
                }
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
        accepted = false
        _state.value = _state.value.copy(
            phase = CapturePhase.READY,
            elapsedMs = 0,
            error = null,
            publicUrl = null,
            video = null,
            working = false,
        )
        refreshAvailableStorage()
    }

    private fun observeVideo(videoId: String) {
        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            container.captureRepository.observeVideo(videoId).collectLatest { video ->
                if (video != null) {
                    // Si se aceptó justo cuando terminaba el procesamiento, la subida pudo quedar en espera.
                    if (accepted && video.processingState == "COMPLETED" && video.uploadState == "AWAITING_APPROVAL") {
                        releaseUpload(video.id)
                    }
                    val current = _state.value
                    val finalReady = current.phase == CapturePhase.PROCESSING && video.finalPreviewSource() != FinalPreviewSource.NONE
                    _state.value = current.copy(
                        video = video,
                        publicUrl = video.publicUrl,
                        phase = if (finalReady) CapturePhase.FINAL_REVIEW else current.phase,
                    )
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
