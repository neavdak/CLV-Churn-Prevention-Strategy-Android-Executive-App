package com.example.mbaanalysis.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.mbaanalysis.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "mba_user_prefs")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val savedTargetFraction: Double = 0.10,
    val savedDiscountRate: Double = 0.15,
    val savedRetentionLift: Double = 0.40,
    val alertsEnabled: Boolean = false,
    val backendApiUrl: String = "http://10.0.2.2:8000",
)

data class CachedExecutiveKpis(
    val datasetLabel: String = "IBM Telco Churn",
    val revenueAtRiskFormatted: String = "$0",
    val netSavedFormatted: String = "$0",
    val vipAtRiskCount: Int = 0,
    val saveRateLabel: String = "Pending",
    val topVipCustomerId: String = "",
    val topVipRiskFormatted: String = "",
    val topVipAtRiskFormatted: String = "",
    val revision: Int = 0,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val TARGET_FRACTION = doublePreferencesKey("target_fraction")
        val DISCOUNT_RATE = doublePreferencesKey("discount_rate")
        val RETENTION_LIFT = doublePreferencesKey("retention_lift")
        val ALERTS_ENABLED = booleanPreferencesKey("alerts_enabled")
        val BACKEND_API_URL = stringPreferencesKey("backend_api_url")

        // Cached KPIs for Glance Home Widget & WorkManager Alerts
        val KPI_DATASET = stringPreferencesKey("kpi_dataset")
        val KPI_REV_AT_RISK = stringPreferencesKey("kpi_rev_at_risk")
        val KPI_NET_SAVED = stringPreferencesKey("kpi_net_saved")
        val KPI_VIP_COUNT = intPreferencesKey("kpi_vip_count")
        val KPI_SAVE_RATE = stringPreferencesKey("kpi_save_rate")
        val KPI_TOP_VIP_ID = stringPreferencesKey("kpi_top_vip_id")
        val KPI_TOP_VIP_RISK = stringPreferencesKey("kpi_top_vip_risk")
        val KPI_TOP_VIP_AT_RISK = stringPreferencesKey("kpi_top_vip_at_risk")
        val KPI_REVISION = intPreferencesKey("kpi_revision")
    }

    val settingsFlow: Flow<UserSettings> = context.userPrefsDataStore.data.map { prefs ->
        val mode = prefs[Keys.THEME_MODE]?.let { raw ->
            ThemeMode.entries.firstOrNull { it.name == raw }
        } ?: ThemeMode.SYSTEM
        UserSettings(
            themeMode = mode,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            savedTargetFraction = prefs[Keys.TARGET_FRACTION] ?: 0.10,
            savedDiscountRate = prefs[Keys.DISCOUNT_RATE] ?: 0.15,
            savedRetentionLift = prefs[Keys.RETENTION_LIFT] ?: 0.40,
            alertsEnabled = prefs[Keys.ALERTS_ENABLED] ?: false,
            backendApiUrl = prefs[Keys.BACKEND_API_URL] ?: "http://10.0.2.2:8000",
        )
    }

    suspend fun readCachedKpis(): CachedExecutiveKpis {
        val prefs = context.userPrefsDataStore.data.first()
        return CachedExecutiveKpis(
            datasetLabel = prefs[Keys.KPI_DATASET] ?: "IBM Telco Churn",
            revenueAtRiskFormatted = prefs[Keys.KPI_REV_AT_RISK] ?: "$0",
            netSavedFormatted = prefs[Keys.KPI_NET_SAVED] ?: "$0",
            vipAtRiskCount = prefs[Keys.KPI_VIP_COUNT] ?: 0,
            saveRateLabel = prefs[Keys.KPI_SAVE_RATE] ?: "Pending",
            topVipCustomerId = prefs[Keys.KPI_TOP_VIP_ID] ?: "",
            topVipRiskFormatted = prefs[Keys.KPI_TOP_VIP_RISK] ?: "",
            topVipAtRiskFormatted = prefs[Keys.KPI_TOP_VIP_AT_RISK] ?: "",
            revision = prefs[Keys.KPI_REVISION] ?: 0,
        )
    }

    suspend fun saveCachedKpis(kpis: CachedExecutiveKpis): Int {
        var nextRev = 1
        context.userPrefsDataStore.edit { prefs ->
            nextRev = (prefs[Keys.KPI_REVISION] ?: 0) + 1
            prefs[Keys.KPI_DATASET] = kpis.datasetLabel
            prefs[Keys.KPI_REV_AT_RISK] = kpis.revenueAtRiskFormatted
            prefs[Keys.KPI_NET_SAVED] = kpis.netSavedFormatted
            prefs[Keys.KPI_VIP_COUNT] = kpis.vipAtRiskCount
            prefs[Keys.KPI_SAVE_RATE] = kpis.saveRateLabel
            prefs[Keys.KPI_TOP_VIP_ID] = kpis.topVipCustomerId
            prefs[Keys.KPI_TOP_VIP_RISK] = kpis.topVipRiskFormatted
            prefs[Keys.KPI_TOP_VIP_AT_RISK] = kpis.topVipAtRiskFormatted
            prefs[Keys.KPI_REVISION] = nextRev
        }
        return nextRev
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.userPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setAlertsEnabled(enabled: Boolean) {
        context.userPrefsDataStore.edit { it[Keys.ALERTS_ENABLED] = enabled }
    }

    suspend fun setBackendApiUrl(url: String) {
        context.userPrefsDataStore.edit { it[Keys.BACKEND_API_URL] = url }
    }

    suspend fun saveAssumptions(targetFraction: Double, discountRate: Double, retentionLift: Double) {
        context.userPrefsDataStore.edit {
            it[Keys.TARGET_FRACTION] = targetFraction
            it[Keys.DISCOUNT_RATE] = discountRate
            it[Keys.RETENTION_LIFT] = retentionLift
        }
    }
}
