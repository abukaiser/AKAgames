package com.akagames.app.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import com.akagames.app.AkaGamesApplication
import com.akagames.app.data.AppContainer

/**
 * Creates a view model scoped to the current game destination. It survives configuration changes and
 * brief backgrounding, and is cleared (cancelling its coroutines) when the player leaves the game.
 */
@Composable
inline fun <reified VM : ViewModel> gameViewModel(crossinline create: (AppContainer) -> VM): VM =
    viewModel { create((this[APPLICATION_KEY] as AkaGamesApplication).container) }
