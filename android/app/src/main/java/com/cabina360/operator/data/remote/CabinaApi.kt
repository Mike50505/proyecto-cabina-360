package com.cabina360.operator.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Header
import retrofit2.http.PUT
import retrofit2.http.PATCH
import okhttp3.RequestBody
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Multipart
import retrofit2.http.Part
import retrofit2.http.Streaming
import retrofit2.http.DELETE

interface CabinaApi {
    @POST("api/v1/auth/login/") suspend fun login(@Body request: LoginRequest): LoginResponse
    @POST("api/v1/auth/google/") suspend fun googleLogin(@Body request: GoogleLoginRequest): LoginResponse
    @POST("api/v1/auth/register/") suspend fun register(@Body request: RegisterRequest): ProfileResponse
    @POST("api/v1/auth/logout/") suspend fun logout(@Body request: LogoutRequest)
    @GET("api/v1/auth/me/") suspend fun me(): ProfileResponse
    @PATCH("api/v1/auth/me/") suspend fun updateProfile(@Body request: UpdateProfileRequest): ProfileResponse
    @POST("api/v1/auth/password/") suspend fun changePassword(@Body request: ChangePasswordRequest): PasswordChangeResponse
    @POST("api/v1/auth/password/reset/") suspend fun requestPasswordReset(@Body request: PasswordResetRequest)
    @GET("api/v1/subscription/") suspend fun subscription(): SubscriptionDto
    @GET("api/v1/store/") suspend fun store(): StoreDto
    @GET("api/v1/design-catalog/") suspend fun designCatalog(): List<CatalogAssetDto>
    @Streaming
    @GET("api/v1/design-catalog/{id}/")
    suspend fun designAsset(@Path("id") id: String): Response<ResponseBody>
    @POST("api/v1/subscription/offline-access/")
    suspend fun offlineAccess(@Body installation: InstallationRequest): OfflineAccessResponse
    @GET("api/v1/event-types/") suspend fun eventTypes(): List<EventTypeDto>
    @GET("api/v1/events/") suspend fun events(): List<EventDto>
    @GET("api/v1/events/{id}/") suspend fun event(@Path("id") id: String): EventDto
    @POST("api/v1/events/") suspend fun createEvent(@Body request: CreateEventRequest): EventDto
    @POST("api/v1/events/sync/") suspend fun syncEvent(@Body request: OfflineEventRequest): EventDto
    @PATCH("api/v1/events/{id}/")
    suspend fun updateEvent(
        @Path("id") id: String,
        @Body request: UpdateEventRequest,
    ): EventDto
    @POST("api/v1/events/{id}/start/") suspend fun startEvent(@Path("id") id: String): EventDto
    @POST("api/v1/events/{id}/finish/") suspend fun finishEvent(@Path("id") id: String): EventDto
    @Multipart
    @PUT("api/v1/events/{id}/branding/{assetId}/")
    suspend fun putBrandingAsset(
        @Path("id") id: String,
        @Path("assetId") assetId: String,
        @Part file: MultipartBody.Part,
    ): BrandingAssetDto
    @Streaming
    @GET("api/v1/events/{id}/branding/{assetId}/")
    suspend fun brandingAsset(
        @Path("id") id: String,
        @Path("assetId") assetId: String,
    ): Response<ResponseBody>
    @POST("api/v1/events/{id}/video-tokens/reserve/")
    suspend fun reserveTokens(@Path("id") id: String, @Body request: ReserveTokensRequest): List<ReservedVideoTokenDto>
    @GET("api/v1/events/{id}/videos/") suspend fun eventVideos(@Path("id") id: String): List<VideoDto>
    @GET("api/v1/videos/{id}/") suspend fun video(@Path("id") id: String): VideoDto
    @DELETE("api/v1/events/{id}/") suspend fun deleteEvent(@Path("id") id: String): Response<Unit>
    @DELETE("api/v1/videos/{id}/") suspend fun deleteVideo(@Path("id") id: String): Response<Unit>
    @POST("api/v1/uploads/")
    suspend fun createUpload(@Header("Idempotency-Key") key: String, @Body request: UploadCreateRequest): UploadSessionDto
    @GET("api/v1/uploads/{id}/") suspend fun upload(@Path("id") id: String): UploadSessionDto
    @PUT("api/v1/uploads/{id}/parts/{number}/")
    suspend fun putUploadPart(
        @Path("id") id: String,
        @Path("number") number: Int,
        @Header("X-Part-SHA256") sha256: String,
        @Body body: RequestBody,
    ): UploadPartDto
    @POST("api/v1/uploads/{id}/complete/") suspend fun completeUpload(@Path("id") id: String): UploadSessionDto
}

interface RefreshApi {
    @POST("api/v1/auth/refresh/") suspend fun refresh(@Body request: RefreshRequest): TokenResponse
}
