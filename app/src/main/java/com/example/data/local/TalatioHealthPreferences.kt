package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.TalatioConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.healthDataStore by preferencesDataStore(name = "talatio_health_prefs")

data class HealthSettings(
    val refreshIntervalHours: Int = TalatioConstants.DEFAULT_REFRESH_INTERVAL_HOURS,
    val maxChannelsCap: Int = TalatioConstants.DEFAULT_MAX_CHANNELS_CAP,
    val logoCacheBudgetMb: Int = TalatioConstants.DEFAULT_LOGO_CACHE_BUDGET_MB,
    val castingEnabled: Boolean = true,
    val lastAutoRefreshEpochMs: Long = 0L
)

class TalatioHealthPreferences(private val context: Context) {

    private object Keys {
        val REFRESH_INTERVAL_HOURS = intPreferencesKey("refresh_interval_hours")
        val MAX_CHANNELS_CAP = intPreferencesKey("max_channels_cap")
        val LOGO_CACHE_BUDGET_MB = intPreferencesKey("logo_cache_budget_mb")
        val CASTING_ENABLED = booleanPreferencesKey("casting_enabled")
        val LAST_AUTO_REFRESH_MS = longPreferencesKey("last_auto_refresh_ms")
    }

    val settingsFlow: Flow<HealthSettings> = context.healthDataStore.data.map { prefs ->
        HealthSettings(
            refreshIntervalHours = (prefs[Keys.REFRESH_INTERVAL_HOURS]
                ?: TalatioConstants.DEFAULT_REFRESH_INTERVAL_HOURS).coerceIn(1, 48),
            maxChannelsCap = (prefs[Keys.MAX_CHANNELS_CAP]
                ?: TalatioConstants.DEFAULT_MAX_CHANNELS_CAP).coerceIn(200, 50_000),
            logoCacheBudgetMb = (prefs[Keys.LOGO_CACHE_BUDGET_MB]
                ?: TalatioConstants.DEFAULT_LOGO_CACHE_BUDGET_MB).coerceIn(16, 256),
            castingEnabled = prefs[Keys.CASTING_ENABLED] ?: true,
            lastAutoRefreshEpochMs = prefs[Keys.LAST_AUTO_REFRESH_MS] ?: 0L
        )
    }

    suspend fun getCurrent(): HealthSettings = settingsFlow.first()

    suspend fun setRefreshIntervalHours(hours: Int) {
        context.healthDataStore.edit { it[Keys.REFRESH_INTERVAL_HOURS] = hours.coerceIn(1, 48) }
    }

    suspend fun setMaxChannelsCap(cap: Int) {
        context.healthDataStore.edit { it[Keys.MAX_CHANNELS_CAP] = cap.coerceIn(200, 50_000) }
    }

    suspend fun setLogoCacheBudgetMb(mb: Int) {
        context.healthDataStore.edit { it[Keys.LOGO_CACHE_BUDGET_MB] = mb.coerceIn(16, 256) }
    }

    suspend fun setCastingEnabled(enabled: Boolean) {
        context.healthDataStore.edit { it[Keys.CASTING_ENABLED] = enabled }
    }

    suspend fun setLastAutoRefreshEpochMs(epochMs: Long) {
        context.healthDataStore.edit { it[Keys.LAST_AUTO_REFRESH_MS] = epochMs }
    }
}
