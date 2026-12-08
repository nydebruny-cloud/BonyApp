package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class CatalogueRoute(val initialSourceKey: String = "all")

@Serializable
data object LiveTvRoute

@Serializable
data object ProfileRoute

@Serializable
data class VideoPlayerRoute(val videoId: String)

@Serializable
data object LoginRoute

@Serializable
data object RegisterRoute

@Serializable
data class VerifyTwoFactorRoute(val tempToken: String, val email: String)

@Serializable
data object SetupTwoFactorRoute

@Serializable
data object PricingRoute

@Serializable
data object AdminDashboardRoute

@Serializable
data object NetworkErrorRoute

@Serializable
data object DiagnosticsRoute

@Serializable
data object AppHealthRoute
