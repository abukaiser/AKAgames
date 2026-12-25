package com.akagames.app

import android.app.Application
import com.akagames.app.data.AppContainer
import kotlinx.coroutines.launch

class AkaGamesApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.background.launch { container.keepPlayedGamesOpen(GameRegistry.all.map { it.id }.toSet()) }
    }
}
