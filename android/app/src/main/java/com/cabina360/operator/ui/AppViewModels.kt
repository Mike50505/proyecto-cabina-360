package com.cabina360.operator.ui

import android.net.Uri
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.local.LocalEvent
import com.cabina360.operator.data.remote.CreateEventRequest
import com.cabina360.operator.data.remote.EventTypeDto
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.remote.SessionProfile
import com.cabina360.operator.data.remote.SubscriptionDto
import com.cabina360.operator.domain.FormValidation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.time.Instant
import kotlinx.serialization.json.Json
import com.cabina360.operator.data.video.OverlayTemplate
import com.cabina360.operator.data.video.AudioLibraryItem
import com.cabina360.operator.data.templates.EventTemplate

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val profile: SessionProfile) : AuthState
}

class AuthViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state = _state.asStateFlow()
    private val _working = MutableStateFlow(false)
    val working = _working.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _resetMessage = MutableStateFlow<String?>(null)
    val resetMessage = _resetMessage.asStateFlow()

    init {
        viewModelScope.launch {
            if (!container.authRepository.hasSession) {
                _state.value = AuthState.SignedOut
                return@launch
            }
            _state.value = runCatching { AuthState.SignedIn(container.authRepository.profile()) }
                .getOrElse { AuthState.SignedOut }
        }
    }

    fun login(email: String, password: String) = viewModelScope.launch {
        FormValidation.login(email, password)?.let {
            _error.value = it
            return@launch
        }
        _working.value = true
        _error.value = null
        runCatching { container.authRepository.login(email, password) }
            .onSuccess { _state.value = AuthState.SignedIn(it) }
            .onFailure { _error.value = it.readableMessage("No fue posible iniciar sesión.") }
        _working.value = false
    }

    fun googleLogin(idToken: String) = viewModelScope.launch {
        _working.value = true
        _error.value = null
        runCatching { container.authRepository.googleLogin(idToken) }
            .onSuccess { _state.value = AuthState.SignedIn(it) }
            .onFailure { _error.value = it.readableMessage("No se pudo iniciar sesión con Google.") }
        _working.value = false
    }

    fun googleLoginError(message: String) {
        _error.value = message
    }

    fun register(email: String, password: String, confirmation: String, firstName: String, lastName: String, operatorName: String) = viewModelScope.launch {
        _working.value = true
        _error.value = null
        if (email.trim().contains("@").not() || firstName.isBlank() || operatorName.isBlank() || password.length < 8 || password != confirmation) {
            _error.value = "Revisa los datos: correo, nombre, operador y contraseñas."
            _working.value = false
            return@launch
        }
        runCatching {
            container.authRepository.register(email, password, confirmation, firstName, lastName, operatorName)
            container.authRepository.login(email, password)
        }.onSuccess { _state.value = AuthState.SignedIn(it) }
            .onFailure { _error.value = it.readableMessage("No se pudo crear la cuenta.") }
        _working.value = false
    }

    fun logout() = viewModelScope.launch {
        _working.value = true
        container.authRepository.logout()
        _state.value = AuthState.SignedOut
        _working.value = false
    }

    fun updateProfile(firstName: String, lastName: String) = viewModelScope.launch {
        _working.value = true
        _error.value = null
        runCatching { container.authRepository.updateProfile(firstName, lastName) }
            .onSuccess { _state.value = AuthState.SignedIn(it) }
            .onFailure { _error.value = it.readableMessage("No se pudo actualizar el perfil.") }
        _working.value = false
    }

    fun changePassword(current: String, next: String, confirmation: String) = viewModelScope.launch {
        _working.value = true
        _error.value = null
        runCatching { container.authRepository.changePassword(current, next, confirmation) }
            .onFailure { _error.value = it.readableMessage("No se pudo cambiar la contraseña.") }
        _working.value = false
    }

    fun requestPasswordReset(email: String) = viewModelScope.launch {
        _working.value = true
        _error.value = null
        _resetMessage.value = null
        runCatching { container.authRepository.requestPasswordReset(email) }
            .onSuccess { _resetMessage.value = "Si el correo está registrado, recibirás instrucciones para restablecer la contraseña." }
            .onFailure { _error.value = it.readableMessage("No se pudo solicitar el restablecimiento.") }
        _working.value = false
    }
}

data class HomeState(
    val events: List<LocalEvent> = emptyList(),
    val refreshing: Boolean = false,
    val error: String? = null,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    val events: StateFlow<List<LocalEvent>> = container.eventRepository.observeEvents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        _refreshing.value = true
        runCatching { container.eventRepository.refresh() }
            .onFailure { _error.value = it.readableMessage("Sin conexión. Se muestran los datos guardados.") }
            .onSuccess { _error.value = null }
        _refreshing.value = false
    }
}

data class CreateEventState(
    val types: List<EventTypeDto> = emptyList(),
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: String? = null,
    val created: Boolean = false,
    val brandingAssetId: String = "",
    val importingBranding: Boolean = false,
    val audioAssetId: String = "",
    val audioName: String = "",
    val importingAudio: Boolean = false,
    val audioLibrary: List<AudioLibraryItem> = emptyList(),
    val templates: List<EventTemplate> = emptyList(),
    val savingTemplate: Boolean = false,
    val templateMessage: String? = null,
    val coverAssetId: String = "",
    val importingCover: Boolean = false,
)

data class EventSetupDraft(
    val name: String = "",
    val typeId: String = "",
    val durationSeconds: Int = 8,
    val resolution: String = "1080p",
    val cameraId: String = "back-main",
    val countdownSeconds: Int = 3,
    val bitrateMbps: Int = 12,
    val effectMode: String = "NORMAL_SLOW_REVERSE",
    val overlayText: String = "",
    val overlayX: Float = 0f,
    val overlayY: Float = -0.72f,
    val overlayScale: Float = 0.55f,
    val overlayFont: String = "SANS",
    val overlayColor: String = "#FFFFFF",
    val sticker: String = "NONE",
    val stickerX: Float = 0.72f,
    val stickerY: Float = 0.72f,
    val stickerScale: Float = 0.35f,
    val frameStyle: String = "NONE",
    val design: OverlayTemplate = OverlayTemplate(),
    val audioAssetId: String = "",
    val audioName: String = "",
    val audioMusicVolume: Float = 0.7f,
    val audioMicVolume: Float = 0.85f,
    val audioStartSeconds: Float = 0f,
    val audioFadeInSeconds: Float = 0.5f,
    val audioFadeOutSeconds: Float = 0.8f,
    val coverAssetId: String = "",
) {
    fun settings(brandingAssetId: String = "") = EventSettingsDto(
        resolution = resolution,
        cameraId = cameraId,
        bitrateMode = "ADVANCED",
        bitrate = bitrateMbps * 1_000_000,
        durationSeconds = durationSeconds,
        countdownSeconds = countdownSeconds,
        effectMode = effectMode,
        speedFactor = if (effectMode == "SLOW_MOTION") 0.5f else 1f,
        overlayText = overlayText.trim(),
        overlayX = overlayX,
        overlayY = overlayY,
        overlayScale = overlayScale,
        overlayFont = overlayFont,
        overlayColor = overlayColor,
        sticker = sticker,
        stickerX = stickerX,
        stickerY = stickerY,
        stickerScale = stickerScale,
        frameStyle = frameStyle,
        design = design,
        overlayAssetId = brandingAssetId,
        audioAssetId = audioAssetId,
        audioName = audioName,
        audioMusicVolume = audioMusicVolume,
        audioMicVolume = audioMicVolume,
        audioStartSeconds = audioStartSeconds,
        audioFadeInSeconds = audioFadeInSeconds,
        audioFadeOutSeconds = audioFadeOutSeconds,
        coverAssetId = coverAssetId,
    )
}

class CreateEventViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CreateEventState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { container.eventRepository.eventTypes() }
                .onSuccess { _state.value = _state.value.copy(types = it, loading = false) }
                .onFailure { _state.value = _state.value.copy(loading = false, error = it.readableMessage("No se pudieron cargar los tipos de evento.")) }
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(audioLibrary = container.audioAssetStore.list())
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(templates = container.eventTemplateStore.list())
        }
    }

    fun create(draft: EventSetupDraft) = viewModelScope.launch {
        FormValidation.event(draft.name, draft.typeId)?.let {
            _state.value = _state.value.copy(error = it)
            return@launch
        }
        _state.value = _state.value.copy(saving = true, error = null)
        runCatching {
            container.eventRepository.create(
                CreateEventRequest(
                    draft.name.trim(),
                    eventType = draft.typeId,
                    eventDate = Instant.now().toString(),
                    settings = draft.settings(_state.value.brandingAssetId),
                ),
            )
        }.onSuccess {
            _state.value = _state.value.copy(saving = false, created = true)
        }.onFailure {
            _state.value = _state.value.copy(saving = false, error = it.readableMessage("No se pudo crear el evento."))
        }
    }

    fun importBranding(uri: Uri) = viewModelScope.launch {
        _state.value = _state.value.copy(importingBranding = true, error = null)
        runCatching { container.brandingAssetStore.import(uri) }
            .onSuccess { assetId ->
                _state.value = _state.value.copy(
                    brandingAssetId = assetId,
                    importingBranding = false,
                )
            }
            .onFailure {
                _state.value = _state.value.copy(
                    importingBranding = false,
                    error = it.message ?: "No se pudo importar el logo.",
                )
            }
    }

    fun removeBranding() {
        _state.value = _state.value.copy(brandingAssetId = "")
    }

    fun importCover(uri: Uri) = importCover { container.brandingAssetStore.import(uri) }

    fun importCover(bitmap: Bitmap) = importCover { container.brandingAssetStore.import(bitmap) }

    private fun importCover(importer: suspend () -> String) = viewModelScope.launch {
        _state.value = _state.value.copy(importingCover = true, error = null)
        runCatching { importer() }
            .onSuccess { _state.value = _state.value.copy(coverAssetId = it, importingCover = false) }
            .onFailure { _state.value = _state.value.copy(importingCover = false, error = it.message ?: "No se pudo importar la portada.") }
    }

    fun removeCover() {
        _state.value = _state.value.copy(coverAssetId = "")
    }

    fun importAudio(uri: Uri) = viewModelScope.launch {
        _state.value = _state.value.copy(importingAudio = true, error = null)
        runCatching { container.audioAssetStore.import(uri) }
            .onSuccess { audio ->
                _state.value = _state.value.copy(
                    audioAssetId = audio.id,
                    audioName = audio.name,
                    importingAudio = false,
                    audioLibrary = container.audioAssetStore.list(),
                )
            }
            .onFailure { error ->
                _state.value = _state.value.copy(importingAudio = false, error = error.message ?: "No se pudo importar el audio.")
            }
    }

    fun removeAudio() {
        _state.value = _state.value.copy(audioAssetId = "", audioName = "")
    }

    fun toggleAudioFavorite(id: String) = viewModelScope.launch {
        _state.value = _state.value.copy(audioLibrary = container.audioAssetStore.toggleFavorite(id))
    }

    fun saveTemplate(name: String, draft: EventSetupDraft) = viewModelScope.launch {
        _state.value = _state.value.copy(savingTemplate = true, templateMessage = null)
        runCatching { container.eventTemplateStore.save(name, draft.settings()) }
            .onSuccess { templates ->
                _state.value = _state.value.copy(
                    templates = templates,
                    savingTemplate = false,
                    templateMessage = "Plantilla guardada.",
                )
            }
            .onFailure { error ->
                _state.value = _state.value.copy(
                    savingTemplate = false,
                    templateMessage = error.message ?: "No se pudo guardar la plantilla.",
                )
            }
    }

    fun deleteTemplate(id: String) = viewModelScope.launch {
        runCatching { container.eventTemplateStore.delete(id) }
            .onSuccess { _state.value = _state.value.copy(templates = it, templateMessage = "Plantilla eliminada.") }
            .onFailure { _state.value = _state.value.copy(templateMessage = it.message ?: "No se pudo eliminar la plantilla.") }
    }
}

data class SubscriptionState(val loading: Boolean = true, val data: SubscriptionDto? = null, val error: String? = null)

class SubscriptionViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(SubscriptionState())
    val state = _state.asStateFlow()
    init { refresh() }
    fun refresh() = viewModelScope.launch {
        _state.value = _state.value.copy(loading = true, error = null)
        runCatching { container.subscriptionRepository.get() }
            .onSuccess { _state.value = SubscriptionState(loading = false, data = it) }
            .onFailure { _state.value = SubscriptionState(loading = false, error = it.readableMessage("No se pudo consultar el plan.")) }
    }
}

class AccountViewModel(private val container: AppContainer) : ViewModel() {
    val uploadOnMobile = container.preferences.uploadOnMobileData
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val retentionDays = container.preferences.localRetentionDays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 7)
    val language = container.preferences.language
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "es")
    val kioskMode = container.preferences.kioskMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    fun setUploadOnMobile(enabled: Boolean) = viewModelScope.launch {
        container.preferences.setUploadOnMobileData(enabled)
    }
    fun setRetentionDays(days: Int) = viewModelScope.launch { container.preferences.setLocalRetentionDays(days) }
    fun setLanguage(language: String) = viewModelScope.launch { container.preferences.setLanguage(language) }
    fun setKioskMode(enabled: Boolean) = viewModelScope.launch { container.preferences.setKioskMode(enabled) }
}

class AppViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(AuthViewModel::class.java) -> AuthViewModel(container)
        modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(container)
        modelClass.isAssignableFrom(CreateEventViewModel::class.java) -> CreateEventViewModel(container)
        modelClass.isAssignableFrom(SubscriptionViewModel::class.java) -> SubscriptionViewModel(container)
        modelClass.isAssignableFrom(AccountViewModel::class.java) -> AccountViewModel(container)
        else -> error("ViewModel no registrado: ${modelClass.name}")
    } as T
}

private val errorJson = Json { ignoreUnknownKeys = true }

private fun Throwable.readableMessage(fallback: String): String = when (this) {
    is HttpException -> {
        val serverMessage = response()?.errorBody()?.string()?.let { body ->
            runCatching {
                errorJson.decodeFromString<com.cabina360.operator.data.remote.ApiErrorEnvelope>(body)
                    .error.message
            }.getOrNull()
        }
        serverMessage?.takeIf { it.isNotBlank() && it != "La solicitud no pudo procesarse." }
            ?: when (code()) {
                400 -> "Revisa los datos e inténtalo de nuevo."
                401 -> "La sesión o las credenciales no son válidas."
                403 -> "Tu plan no permite realizar esta acción."
                else -> fallback
            }
    }
    else -> fallback
}
