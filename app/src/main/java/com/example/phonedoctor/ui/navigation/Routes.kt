package com.example.phonedoctor.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe Navigation Compose routes.
@Serializable data object HomeRoute
@Serializable data object ChargingRoute
@Serializable data object ChecksRoute
@Serializable data object HistoryRoute
@Serializable data object SettingsRoute
@Serializable data class SessionDetailRoute(val sessionId: Long, val openTag: Boolean = false)
@Serializable data class CheckModuleRoute(val module: String)
@Serializable data class CheckHistoryRoute(val type: String)
