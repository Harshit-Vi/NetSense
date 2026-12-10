package com.netsense.rci.ui.map

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.netsense.rci.map.CellSummariesRepository
import com.netsense.rci.map.MapLoadState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MapUiState(
    val prefix: String = "tu9k",
    val networkFilter: String? = null,
    val loadState: MapLoadState = MapLoadState.Loading,
)

/** ViewModel for Connectivity Map screen with SavedStateHandle prefix persistence. */
class MapViewModel(
    private val repository: CellSummariesRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MapUiState(prefix = savedStateHandle[KEY_PREFIX] ?: "tu9k")
    )
    val uiState: StateFlow<MapUiState> = _uiState.asStateFlow()

    fun setPrefix(prefix: String) {
        savedStateHandle[KEY_PREFIX] = prefix
        _uiState.update { it.copy(prefix = prefix) }
    }

    fun setNetworkFilter(networkType: String?) {
        _uiState.update { it.copy(networkFilter = networkType) }
    }

    fun loadArea() {
        val currentPrefix = _uiState.value.prefix
        _uiState.update { it.copy(loadState = MapLoadState.Loading) }
        val result = repository.loadPrefix(currentPrefix, _uiState.value.networkFilter)
        _uiState.update { it.copy(loadState = result) }
    }

    companion object {
        private const val KEY_PREFIX = "map_prefix"
    }
}
