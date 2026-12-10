package com.netsense.rci.ui.settings

import androidx.lifecycle.ViewModel
import com.netsense.rci.settings.SettingsStore
import com.netsense.rci.settings.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** ViewModel wrapping SettingsStore preferences and manual-sync cooldown state. */
class SettingsViewModel(
    private val settingsStore: SettingsStore,
) : ViewModel() {
    private val _settings = MutableStateFlow(settingsStore.load())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    fun setWifiOnly(enabled: Boolean) {
        settingsStore.setUploadWifiOnly(enabled)
        _settings.value = settingsStore.load()
    }

    fun setChargingOnly(enabled: Boolean) {
        settingsStore.setUploadChargingOnly(enabled)
        _settings.value = settingsStore.load()
    }

    fun setLowDataMode(enabled: Boolean) {
        settingsStore.setLowDataMode(enabled)
        _settings.value = settingsStore.load()
    }
}
