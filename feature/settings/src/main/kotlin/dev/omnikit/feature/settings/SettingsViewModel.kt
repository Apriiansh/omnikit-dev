package dev.omnikit.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.omnikit.core.data.prefs.ThemeMode
import dev.omnikit.core.data.prefs.UserPreferences
import dev.omnikit.core.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val prefsRepo: UserPreferencesRepository,
    ) : ViewModel() {
        val preferences: StateFlow<UserPreferences> =
            prefsRepo.preferences.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                UserPreferences(),
            )

        fun setThemeMode(mode: ThemeMode) {
            viewModelScope.launch { prefsRepo.setThemeMode(mode) }
        }

        fun setOutputSubfolder(folder: String) {
            viewModelScope.launch { prefsRepo.setOutputSubfolder(folder) }
        }

        fun setCrashReports(enabled: Boolean) {
            viewModelScope.launch { prefsRepo.setCrashReportsEnabled(enabled) }
        }

        fun setAnalytics(enabled: Boolean) {
            viewModelScope.launch { prefsRepo.setAnalyticsEnabled(enabled) }
        }
    }
