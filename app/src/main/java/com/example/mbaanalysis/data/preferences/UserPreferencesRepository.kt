package com.example.mbaanalysis.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.mbaanalysis.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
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
        )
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

    suspend fun saveAssumptions(targetFraction: Double, discountRate: Double, retentionLift: Double) {
        context.userPrefsDataStore.edit {
            it[Keys.TARGET_FRACTION] = targetFraction
            it[Keys.DISCOUNT_RATE] = discountRate
            it[Keys.RETENTION_LIFT] = retentionLift
        }
    }
}
