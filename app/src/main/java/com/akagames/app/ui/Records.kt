package com.akagames.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.AkaGamesApplication
import com.akagames.app.data.AppContainer
import kotlinx.coroutines.flow.map

@Composable
fun appContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as AkaGamesApplication).container }
}

/** The stored personal best for [gameId], or null if none exists yet. */
@Composable
fun rememberBest(gameId: String): State<Int?> {
    val records = appContainer().records
    val flow = remember(records, gameId) { records.bests.map { it[gameId] } }
    return flow.collectAsStateWithLifecycle(initialValue = null)
}
