package com.akagames.app

import android.app.Application
import com.akagames.app.data.AppContainer

class AkaGamesApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
