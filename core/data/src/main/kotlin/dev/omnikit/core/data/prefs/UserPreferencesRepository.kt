package dev.omnikit.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.omniDataStore: DataStore<Preferences> by preferencesDataStore(name = "omnikit_prefs")

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

data class UserPreferences(
    val onboardingDone: Boolean = false,
    val crashReportsEnabled: Boolean = true,
    val analyticsEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val outputSubfolder: String = "Slabkit",
)

@Singleton
class UserPreferencesRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private object Keys {
            val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
            val CRASH_REPORTS = booleanPreferencesKey("crash_reports_enabled")
            val ANALYTICS = booleanPreferencesKey("analytics_enabled")
            val THEME_MODE = stringPreferencesKey("theme_mode")
            val OUTPUT_SUBFOLDER = stringPreferencesKey("output_subfolder")
        }

        val preferences: Flow<UserPreferences> =
            context.omniDataStore.data.map { prefs ->
                val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
                val theme = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.SYSTEM)
                UserPreferences(
                    onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
                    crashReportsEnabled = prefs[Keys.CRASH_REPORTS] ?: true,
                    analyticsEnabled = prefs[Keys.ANALYTICS] ?: true,
                    themeMode = theme,
                    outputSubfolder = prefs[Keys.OUTPUT_SUBFOLDER]?.takeIf { it.isNotBlank() } ?: "Slabkit",
                )
            }

        suspend fun completeOnboarding(
            crashReportsEnabled: Boolean,
            analyticsEnabled: Boolean,
        ) {
            context.omniDataStore.edit { prefs ->
                prefs[Keys.ONBOARDING_DONE] = true
                prefs[Keys.CRASH_REPORTS] = crashReportsEnabled
                prefs[Keys.ANALYTICS] = analyticsEnabled
            }
        }

        suspend fun setCrashReportsEnabled(enabled: Boolean) {
            context.omniDataStore.edit { it[Keys.CRASH_REPORTS] = enabled }
        }

        suspend fun setAnalyticsEnabled(enabled: Boolean) {
            context.omniDataStore.edit { it[Keys.ANALYTICS] = enabled }
        }

        suspend fun setThemeMode(mode: ThemeMode) {
            context.omniDataStore.edit { it[Keys.THEME_MODE] = mode.name }
        }

        suspend fun setOutputSubfolder(subfolder: String) {
            val sanitized = subfolder.trim().replace(Regex("[^A-Za-z0-9_\\- ]"), "").ifBlank { "Slabkit" }
            context.omniDataStore.edit { it[Keys.OUTPUT_SUBFOLDER] = sanitized }
        }
    }
