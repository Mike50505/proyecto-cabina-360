package com.cabina360.operator.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import com.cabina360.operator.data.video.OverlayTemplate
import com.cabina360.operator.data.presets.SpeedSegment

@Serializable data class LoginRequest(val email: String, val password: String)
@Serializable data class GoogleLoginRequest(@SerialName("id_token") val idToken: String)
@Serializable data class RegisterRequest(
    val email: String,
    val password: String,
    @SerialName("confirm_password") val confirmPassword: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String = "",
    @SerialName("operator_name") val operatorName: String,
)
@Serializable data class RefreshRequest(val refresh: String)
@Serializable data class LogoutRequest(val refresh: String)
@Serializable data class UpdateProfileRequest(
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
)
@Serializable data class ChangePasswordRequest(
    @SerialName("current_password") val currentPassword: String,
    @SerialName("new_password") val newPassword: String,
    @SerialName("confirm_password") val confirmPassword: String,
)
@Serializable data class PasswordResetRequest(val email: String)
@Serializable data class PasswordChangeResponse(val detail: String? = null, val access: String? = null, val refresh: String? = null)
@Serializable data class TokenResponse(val access: String, val refresh: String? = null)
@Serializable data class UserDto(
    val id: String,
    val email: String,
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
)
@Serializable data class OperatorDto(val id: String, val name: String, val role: String, val phone: String = "")
@Serializable data class LoginResponse(
    val access: String,
    val refresh: String,
    val user: UserDto,
    val operator: OperatorDto,
)

@Serializable data class EventTypeDto(val id: String, val code: String, val name: String, val icon: String = "")
@Serializable data class EventSettingsDto(
    @SerialName("capture_mode") val captureMode: String = "360",
    val resolution: String = "1080p",
    @SerialName("camera_id") val cameraId: String = "back-main",
    @SerialName("bitrate_mode") val bitrateMode: String = "AUTOMATIC",
    val bitrate: Int? = null,
    @SerialName("duration_seconds") val durationSeconds: Int = 8,
    @SerialName("frame_rate") val frameRate: Int = 30,
    @SerialName("countdown_seconds") val countdownSeconds: Int = 3,
    val orientation: String = "PORTRAIT",
    @SerialName("effect_mode") val effectMode: String = "NORMAL",
    @SerialName("speed_factor") val speedFactor: Float = 1.0f,
    @SerialName("speed_effect") val speedEffect: String = "normal",
    @SerialName("speed_segments") val speedSegments: List<SpeedSegment> = emptyList(),
    @SerialName("overlay_text") val overlayText: String = "",
    @SerialName("overlay_x") val overlayX: Float = 0.0f,
    @SerialName("overlay_y") val overlayY: Float = -0.82f,
    @SerialName("overlay_scale") val overlayScale: Float = 0.55f,
    @SerialName("overlay_opacity") val overlayOpacity: Float = 0.92f,
    @SerialName("overlay_font") val overlayFont: String = "SANS",
    @SerialName("overlay_color") val overlayColor: String = "#FFFFFF",
    val sticker: String = "NONE",
    @SerialName("sticker_x") val stickerX: Float = 0.72f,
    @SerialName("sticker_y") val stickerY: Float = 0.72f,
    @SerialName("sticker_scale") val stickerScale: Float = 0.35f,
    @SerialName("frame_style") val frameStyle: String = "NONE",
    val design: OverlayTemplate = OverlayTemplate(),
    @SerialName("overlay_asset_id") val overlayAssetId: String = "",
    @SerialName("cover_asset_id") val coverAssetId: String = "",
    @SerialName("final_asset_id") val finalAssetId: String = "",
    @SerialName("overlay_image_x") val overlayImageX: Float = 0.72f,
    @SerialName("overlay_image_y") val overlayImageY: Float = -0.72f,
    @SerialName("overlay_image_scale") val overlayImageScale: Float = 0.22f,
    @SerialName("overlay_image_opacity") val overlayImageOpacity: Float = 0.92f,
    @SerialName("audio_asset_id") val audioAssetId: String = "",
    @SerialName("audio_name") val audioName: String = "",
    @SerialName("audio_music_volume") val audioMusicVolume: Float = 0.7f,
    @SerialName("audio_mic_volume") val audioMicVolume: Float = 0.85f,
    @SerialName("audio_start_seconds") val audioStartSeconds: Float = 0f,
    @SerialName("audio_end_seconds") val audioEndSeconds: Float = 0f,
    @SerialName("audio_fade_in_seconds") val audioFadeInSeconds: Float = 0.5f,
    @SerialName("audio_fade_out_seconds") val audioFadeOutSeconds: Float = 0.8f,
    @SerialName("boomerang_enabled") val boomerangEnabled: Boolean = false,
    @SerialName("motion_sensor_enabled") val motionSensorEnabled: Boolean = false,
)
@Serializable data class CreateEventRequest(
    val name: String,
    val description: String = "",
    @SerialName("event_type") val eventType: String,
    @SerialName("event_date") val eventDate: String,
    val settings: EventSettingsDto = EventSettingsDto(),
    @SerialName("token_pool_size") val tokenPoolSize: Int = 10,
)
@Serializable data class UpdateEventRequest(
    val name: String,
    @SerialName("event_type") val eventType: String,
    val settings: EventSettingsDto,
)
@Serializable data class OfflineEventRequest(
    @SerialName("client_id") val clientId: String,
    @SerialName("capture_grant") val grant: String,
    @SerialName("recorded_at") val recordedAt: String,
    val name: String,
    val description: String,
    @SerialName("event_type") val typeCode: String,
    @SerialName("event_date") val eventDate: String,
    val settings: EventSettingsDto,
    @SerialName("token_pool_size") val tokenPoolSize: Int,
)
@Serializable data class EventDto(
    val id: String,
    val name: String,
    val description: String = "",
    @SerialName("event_type") val eventType: String,
    @SerialName("event_type_detail") val eventTypeDetail: EventTypeDto,
    @SerialName("event_date") val eventDate: String,
    val status: String,
    val settings: EventSettingsDto,
    @SerialName("public_url") val publicUrl: String,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("reserved_video_tokens") val reservedVideoTokens: List<ReservedVideoTokenDto> = emptyList(),
    @SerialName("available_branding_asset_ids") val availableBrandingAssetIds: List<String> = emptyList(),
)
@Serializable data class BrandingAssetDto(
    @SerialName("asset_id") val assetId: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("size_bytes") val sizeBytes: Long,
)
@Serializable data class ReservedVideoTokenDto(
    val id: String,
    @SerialName("public_token") val publicToken: String,
    @SerialName("public_url") val publicUrl: String,
    val status: String,
)
@Serializable data class ReserveTokensRequest(val quantity: Int)

@Serializable data class UploadCreateRequest(
    @SerialName("video_uuid") val videoUuid: String,
    @SerialName("event_uuid") val eventUuid: String,
    @SerialName("public_video_token") val publicVideoToken: String?,
    @SerialName("original_filename") val originalFilename: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    val sha256: String,
    @SerialName("mime_type") val mimeType: String = "video/mp4",
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("processing_config") val processingConfig: UploadProcessingConfigDto = UploadProcessingConfigDto(),
    @SerialName("capture_grant") val captureGrant: String? = null,
    @SerialName("captured_at") val capturedAt: String? = null,
    @SerialName("trial_slot") val trialSlot: String? = null,
)
@Serializable data class UploadProcessingConfigDto(
    @SerialName("effect_mode") val effectMode: String = "NORMAL",
    @SerialName("preserve_audio") val preserveAudio: Boolean = false,
    val bitrate: Int? = null,
)
@Serializable data class UploadPartDto(
    val number: Int,
    val offset: Long,
    @SerialName("size_bytes") val sizeBytes: Long,
    val sha256: String,
)
@Serializable data class UploadedVideoDto(
    val id: String,
    val status: String,
    @SerialName("public_token") val publicToken: String,
    @SerialName("public_url") val publicUrl: String,
)

@Serializable data class VideoDto(
    val id: String,
    val status: String,
    @SerialName("public_token") val publicToken: String,
    @SerialName("public_url") val publicUrl: String,
    @SerialName("expected_size_bytes") val expectedSizeBytes: Long = 0,
    @SerialName("received_bytes") val receivedBytes: Long = 0,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)
@Serializable data class UploadSessionDto(
    val id: String,
    val video: UploadedVideoDto,
    val status: String,
    @SerialName("expected_size_bytes") val expectedSizeBytes: Long,
    @SerialName("part_size_bytes") val partSizeBytes: Int,
    @SerialName("received_bytes") val receivedBytes: Long,
    @SerialName("received_parts") val receivedParts: List<UploadPartDto> = emptyList(),
    @SerialName("error_code") val errorCode: String = "",
)

@Serializable data class UsageDto(
    @SerialName("events_this_month") val eventsThisMonth: Int = 0,
    @SerialName("storage_bytes") val storageBytes: Long = 0,
    @SerialName("active_devices") val activeDevices: Int = 0,
)
@Serializable data class PlanDto(
    val code: String,
    val name: String,
    val price: String,
    val currency: String,
    @SerialName("max_events_per_month") val maxEventsPerMonth: Int,
    @SerialName("retention_days") val retentionDays: Int,
    @SerialName("max_storage_bytes") val maxStorageBytes: Long,
    @SerialName("max_devices") val maxDevices: Int,
    @SerialName("branding_enabled") val brandingEnabled: Boolean,
    @Serializable(with = PlanFeaturesSerializer::class) val features: List<String> = emptyList(),
    @SerialName("billing_days") val billingDays: Int = 30,
)

internal object PlanFeaturesSerializer : KSerializer<List<String>> {
    private val list = ListSerializer(String.serializer())
    override val descriptor = list.descriptor
    override fun serialize(encoder: Encoder, value: List<String>) = encoder.encodeSerializableValue(list, value)

    override fun deserialize(decoder: Decoder): List<String> =
        when (val value = (decoder as JsonDecoder).decodeJsonElement()) {
            is JsonArray -> value.filterIsInstance<JsonPrimitive>().filter { it.isString }.map { it.content }
            is JsonObject -> value.filterValues { (it as? JsonPrimitive)?.booleanOrNull == true }
                .keys.map { it.replace('_', ' ') }
            else -> emptyList()
        }
}

@Serializable data class StoreDto(val whatsapp: String = "", val plans: List<PlanDto> = emptyList())
@Serializable data class CatalogAssetDto(val filename: String, val kind: String, val title: String, val category: String)
@Serializable data class SubscriptionDto(
    val id: String? = null,
    val status: String,
    val provider: String? = null,
    @SerialName("starts_at") val startsAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("grants_access") val grantsAccess: Boolean,
    val plan: PlanDto? = null,
    val usage: UsageDto = UsageDto(),
)

@Serializable data class ApiErrorEnvelope(val error: ApiErrorBody)
@Serializable data class ApiErrorBody(val code: String, val message: String)

@Serializable data class SessionProfile(val user: UserDto, val operator: OperatorDto)

@Serializable data class ProfileResponse(val user: UserDto, val operator: OperatorDto)

@Serializable data class InstallationRequest(@SerialName("installation_id") val installationId: String)
@Serializable data class OfflineAccessResponse(
    val grant: String,
    @SerialName("public_key") val publicKey: String,
    val subscription: SubscriptionDto,
)
