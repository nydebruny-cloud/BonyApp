package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val id: String,
    val email: String,
    val displayName: String,
    val role: String = "user",
    val subscriptionActive: Boolean = false,
    val subscriptionPlan: String = "free",
    val subscriptionExpiresAt: String? = null,
    val twoFactorEnabled: Boolean = false
) {
    val isAdmin: Boolean get() = role.equals("admin", ignoreCase = true)
}

@Serializable
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val user: UserProfile,
    val isStandaloneMode: Boolean = false
)

sealed interface LoginOutcome {
    data class Authenticated(val session: AuthSession) : LoginOutcome
    data class TwoFactorRequired(val tempToken: String, val email: String) : LoginOutcome
    data class Error(val message: String) : LoginOutcome
}

@Serializable
data class TwoFactorSetupInfo(
    val secret: String,
    val otpAuthUri: String,
    val backupCodes: List<String>
)

@Serializable
data class ActiveDeviceSession(
    val id: String,
    val deviceName: String,
    val platform: String,
    val ipAddress: String,
    val lastActiveAt: String,
    val isCurrent: Boolean = false,
    val isCastTarget: Boolean = false,
    val mediaProtocol: String = "Local"
)

@Serializable
data class InvoiceRecord(
    val id: String,
    val date: String,
    val planName: String,
    val amountLabel: String,
    val status: String
)

@Serializable
data class SubscriptionPlan(
    val id: String,
    val name: String,
    val priceLabel: String,
    val periodLabel: String,
    val badge: String,
    val description: String,
    val features: List<String>,
    val highlighted: Boolean = false
)

@Serializable
data class StreamAccessLog(
    val id: String,
    val userEmail: String,
    val videoTitle: String,
    val platform: String,
    val ipAddress: String,
    val status: String,
    val timestamp: String
)

@Serializable
data class AdminOverview(
    val totalVideos: Int,
    val liveChannels: Int,
    val vodFilms: Int,
    val activeSubscribers: Int,
    val streamsLast24h: Int,
    val blockedRequests: Int,
    val recentLogs: List<StreamAccessLog>
)

data class PasswordStrengthResult(
    val score: Float,
    val label: String,
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecial: Boolean
) {
    val isValid: Boolean
        get() = hasMinLength && hasUppercase && hasLowercase && hasDigit && hasSpecial
}
