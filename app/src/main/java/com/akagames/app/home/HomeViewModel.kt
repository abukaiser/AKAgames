package com.akagames.app.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.LibraryLayout
import com.akagames.app.data.RecordsRepository
import com.akagames.app.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val layout: LibraryLayout = LibraryLayout.Grid,
    val bests: Map<String, Int> = emptyMap(),
    val recentGameId: String? = null,
    val favorites: Set<String> = emptySet(),
)

class HomeViewModel(
    private val settings: SettingsRepository,
    records: RecordsRepository,
) : ViewModel() {
    val state: StateFlow<HomeUiState> = combine(
        settings.settings,
        records.bests,
        records.recentGameId,
    ) { s, bests, recent -> HomeUiState(s.libraryLayout, bests, recent, s.favorites) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun setLayout(layout: LibraryLayout) {
        viewModelScope.launch { settings.setLibraryLayout(layout) }
    }

    fun toggleFavorite(gameId: String) {
        viewModelScope.launch { settings.toggleFavorite(gameId) }
    }
}
