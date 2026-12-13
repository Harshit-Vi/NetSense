package com.netsense.rci.ui.insights

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.netsense.rci.map.CellSummariesRepository
import com.netsense.rci.map.MapLoadState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class InsightsUiState(
    val prefix: String = "tu9k2",
    val loadState: MapLoadState = MapLoadState.Loading,
)

/** ViewModel for Area Insights screen with SavedStateHandle prefix retention. */
class InsightsViewModel(
    private val repository: CellSummariesRepository,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        InsightsUiState(prefix = savedStateHandle[KEY_INSIGHTS_PREFIX] ?: "tu9k2")
    )
    val uiState: StateFlow<InsightsUiState> = _uiState.asStateFlow()

    fun load(prefix: String = _uiState.value.prefix) {
        savedStateHandle[KEY_INSIGHTS_PREFIX] = prefix
        _uiState.update { it.copy(prefix = prefix, loadState = repository.loadPrefix(prefix)) }
    }

    companion object {
        private const val KEY_INSIGHTS_PREFIX = "insights_prefix"
    }
}
