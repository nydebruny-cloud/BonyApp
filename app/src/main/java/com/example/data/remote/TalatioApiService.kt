package com.example.data.remote

import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class LoginRequestDto(
    val email: String,
    val password: String,
    val deviceName: String = "Android Device"
)

@JsonClass(generateAdapter = true)
data class RegisterRequestDto(
    val email: String,
    val password: String,
    val displayName: String
)

@JsonClass(generateAdapter = true)
data class VerifyTwoFactorRequestDto(
    val tempToken: String,
    val code: String
)

@JsonClass(generateAdapter = true)
data class RefreshTokenRequestDto(
    val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class UpdateProfileRequestDto(
    val displayName: String
)

@JsonClass(generateAdapter = true)
data class TwoFactorCodeRequestDto(
    val code: String
)

@JsonClass(generateAdapter = true)
data class CheckoutRequestDto(
    val plan: String
)

@JsonClass(generateAdapter = true)
data class CreateVideoRequestDto(
    val title: String,
    val description: String,
    val category: String,
    val thumbnailUrl: String,
    val hlsUrl: String,
    val durationSec: Int,
    val releaseYear: Int,
    val maturityRating: String,
    val director: String,
    val originRegion: String,
    val audioLanguage: String,
    val isLiveStream: Boolean,
    val drmPolicy: String
)

@JsonClass(generateAdapter = true)
data class PublishToggleRequestDto(
    val published: Boolean
)

@JsonClass(generateAdapter = true)
data class UserDto(
    val id: String,
    val email: String,
    val displayName: String,
    val role: String = "user",
    val subscriptionActive: Boolean = false,
    val subscriptionPlan: String = "free",
    val subscriptionExpiresAt: String? = null,
    val twoFactorEnabled: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AuthResponseDto(
    val requiresTwoFactor: Boolean = false,
    val tempToken: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val user: UserDto? = null,
    val error: String? = null
)

@JsonClass(generateAdapter = true)
data class TwoFactorSetupResponseDto(
    val secret: String,
    val otpAuthUri: String,
    val backupCodes: List<String>
)

@JsonClass(generateAdapter = true)
data class RegisterCastSessionRequestDto(
    val deviceName: String,
    val platform: String = "Chromecast / Google TV",
    val mediaProtocol: String = "Chromecast"
)

@JsonClass(generateAdapter = true)
data class DeviceSessionDto(
    val id: String,
    val deviceName: String,
    val platform: String = "Android",
    val ipAddress: String = "0.0.0.0",
    val lastActiveAt: String,
    val isCurrent: Boolean = false,
    val isCastTarget: Boolean = false,
    val mediaProtocol: String = "Local"
)

@JsonClass(generateAdapter = true)
data class VideoDto(
    val id: String,
    val title: String,
    val description: String? = null,
    val category: String? = null,
    val thumbnailUrl: String? = null,
    val hlsUrl: String? = null,
    val playbackId: String? = null,
    val durationSec: Int? = null,
    val releaseYear: Int? = null,
    val maturityRating: String? = null,
    val director: String? = null,
    val featured: Boolean? = null,
    val trendingScore: Int? = null,
    val published: Boolean? = null,
    val drmPolicy: String? = null,
    val originRegion: String? = null,
    val audioLanguage: String? = null,
    val isLiveStream: Boolean? = null,
    val sourcePlaylist: String? = null,
    val httpUserAgent: String? = null,
    val httpReferrer: String? = null,
    val playlistUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class VideosDataWrapperDto(
    val videos: List<VideoDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class VideosResponseDto(
    val data: VideosDataWrapperDto? = null,
    val videos: List<VideoDto> = emptyList()
) {
    fun extractVideos(): List<VideoDto> = data?.videos ?: videos
}

@JsonClass(generateAdapter = true)
data class SubtitleDto(
    val language: String,
    val label: String,
    val url: String
)

@JsonClass(generateAdapter = true)
data class DrmDto(
    val policy: String = "signed_hls",
    val licenseUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class StreamResponseDto(
    val videoId: String,
    val streamUrl: String,
    val expires: Long,
    val token: String,
    val isLiveStream: Boolean = false,
    val drm: DrmDto = DrmDto(),
    val subtitles: List<SubtitleDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class CheckoutResponseDto(
    val checkoutUrl: String? = null,
    val activated: Boolean = false,
    val plan: String = "yearly",
    val user: UserDto? = null
)

@JsonClass(generateAdapter = true)
data class InvoiceDto(
    val id: String,
    val date: String,
    val planName: String,
    val amountLabel: String,
    val status: String
)

@JsonClass(generateAdapter = true)
data class StreamAccessLogDto(
    val id: String,
    val userEmail: String,
    val videoTitle: String,
    val platform: String,
    val ipAddress: String,
    val status: String,
    val timestamp: String
)

@JsonClass(generateAdapter = true)
data class AdminOverviewDto(
    val totalVideos: Int = 0,
    val liveChannels: Int = 0,
    val vodFilms: Int = 0,
    val activeSubscribers: Int = 0,
    val streamsLast24h: Int = 0,
    val blockedRequests: Int = 0,
    val recentLogs: List<StreamAccessLogDto> = emptyList()
)

interface TalatioApiService {
    @POST("api/auth/register")
    suspend fun register(@Body body: RegisterRequestDto): Response<AuthResponseDto>

    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<AuthResponseDto>

    @POST("api/auth/2fa/verify")
    suspend fun verifyTwoFactor(@Body body: VerifyTwoFactorRequestDto): Response<AuthResponseDto>

    @POST("api/auth/refresh")
    suspend fun refreshToken(@Body body: RefreshTokenRequestDto): Response<AuthResponseDto>

    @GET("api/auth/me")
    suspend fun getMe(): Response<UserDto>

    @PATCH("api/auth/me")
    suspend fun updateProfile(@Body body: UpdateProfileRequestDto): Response<UserDto>

    @GET("api/auth/sessions")
    suspend fun getSessions(): Response<List<DeviceSessionDto>>

    @POST("api/auth/sessions/cast")
    suspend fun registerCastSession(@Body body: RegisterCastSessionRequestDto): Response<DeviceSessionDto>

    @DELETE("api/auth/sessions/{id}")
    suspend fun revokeSession(@Path("id") sessionId: String): Response<Unit>

    @POST("api/auth/2fa/setup")
    suspend fun setupTwoFactor(): Response<TwoFactorSetupResponseDto>

    @POST("api/auth/2fa/enable")
    suspend fun enableTwoFactor(@Body body: TwoFactorCodeRequestDto): Response<Unit>

    @POST("api/auth/2fa/disable")
    suspend fun disableTwoFactor(@Body body: TwoFactorCodeRequestDto): Response<Unit>

    @GET("api/catalog")
    suspend fun getCatalog(): Response<VideosResponseDto>

    @GET("api/videos")
    suspend fun getVideos(): Response<VideosResponseDto>

    @POST("api/videos")
    suspend fun createVideo(@Body body: CreateVideoRequestDto): Response<VideoDto>

    @PATCH("api/videos/{id}")
    suspend fun setVideoPublished(
        @Path("id") videoId: String,
        @Body body: PublishToggleRequestDto
    ): Response<VideoDto>

    @GET("api/stream/{videoId}")
    suspend fun requestStream(
        @Path("videoId") videoId: String,
        @Query("renew") renew: Boolean = false,
        @Header("x-client-platform") clientPlatform: String = "mobile"
    ): Response<StreamResponseDto>

    @POST("api/billing/checkout")
    suspend fun checkout(@Body body: CheckoutRequestDto): Response<CheckoutResponseDto>

    @GET("api/billing/invoices")
    suspend fun getInvoices(): Response<List<InvoiceDto>>

    @GET("api/admin/overview")
    suspend fun getAdminOverview(): Response<AdminOverviewDto>
}
