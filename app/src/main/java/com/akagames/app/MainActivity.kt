package com.akagames.app

import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.navigation.AppNavHost
import com.akagames.app.theme.AkaGamesTheme
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.StyleBackdrop
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.updates.UpdateViewModel
import com.akagames.app.ui.updates.UpdateDialog
import com.akagames.app.ui.updates.UpdatedNoticeDialog

class MainActivity : ComponentActivity() {
    private val updates: UpdateViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The volume keys control the game sounds.
        volumeControlStream = AudioManager.STREAM_MUSIC
        val settingsFlow = (application as AkaGamesApplication).container.settings.settings
        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val loaded = settings ?: return@setContent
            AkaGamesTheme(
                themeMode = loaded.themeMode,
                reduceMotion = loaded.reduceMotion,
                style = loaded.interfaceStyle,
                colorTheme = loaded.colorTheme,
                font = loaded.font,
                fontSize = loaded.fontSize,
            ) {
                val dark = LocalDarkTheme.current
                val scrim = MaterialTheme.colorScheme.background.toArgb()
                DisposableEffect(dark) {
                    val style = if (dark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, scrim)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose {}
                }
                // The style's backdrop (glows, sheen, carbon...) sits behind every screen.
                StyleBackdrop(Modifier.fillMaxSize())
                // Surface supplies onBackground as the default content colour for all text and icons.
                Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
                    CompositionLocalProvider(LocalAppSettings provides loaded) {
                        AppNavHost(updates = updates)
                    }
                    // Once after an update: "AKAgames was updated" with what is new.
                    val updatedTo by updates.updatedTo.collectAsStateWithLifecycle()
                    updatedTo?.let { notes -> UpdatedNoticeDialog(notes, updates::dismissUpdatedNotice) }
                    // Check automatically: once on opening, and the update dialog only if there is a new version.
                    LaunchedEffect(loaded.autoUpdateCheck) { if (loaded.autoUpdateCheck) updates.checkOnOpen() }
                    val foundOnOpen by updates.foundOnOpen.collectAsStateWithLifecycle()
                    if (foundOnOpen && updatedTo == null) UpdateDialog(updates, updates::closeFoundOnOpen)
                }
            }
        }
    }
}
