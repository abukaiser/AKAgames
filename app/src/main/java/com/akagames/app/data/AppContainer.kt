package com.akagames.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.akagames.app.sound.SoundPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlin.random.Random

/**
 * What to do with a stored file that can't be read any more (the phone lost power while writing it,
 * say): start again with an empty one. Without this the app would close itself on every launch.
 */
internal val StartAfresh = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }

/**
 * Small manual dependency container. Records and settings live in two separate DataStore files
 * so that "Reset game records" can never touch theme or layout preferences.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val settingsStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = StartAfresh,
        scope = ioScope,
        produceFile = { appContext.preferencesDataStoreFile("settings") },
    )
    private val recordsStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = StartAfresh,
        scope = ioScope,
        produceFile = { appContext.preferencesDataStoreFile("records") },
    )

    val settings = SettingsRepository(settingsStore)
    val records = RecordsRepository(recordsStore)
    val gamePrefs = GamePrefsRepository(settingsStore)

    /** Sound effects for the games, prepared in the background on first use. */
    val sounds: SoundPlayer by lazy { SoundPlayer(appContext, ioScope) }

    /**
     * For writes that must finish even after the screen that started them has closed, such as saving a
     * game on the way out. One at a time, in the order they were started, so an older value (or a save
     * that has since been cleared) never lands on top of a newer one.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val background: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /**
     * Games someone has been playing stay open to them. Until 1.1.75 no game was locked, so a phone
     * updated from before then has played games but no choice of Active Games; it must not find them
     * locked. A new install has played nothing, so there everything starts locked.
     */
    suspend fun keepPlayedGamesOpen(known: Set<String>) {
        val played = records.bests.first().keys + setOfNotNull(records.recentGameId.first()) + gamePrefs.gamesInUse()
        settings.unlockIfNeverChosen(played intersect known)
    }

    /** Source of randomness for shuffles and spawns. Tests may replace it with a seeded instance. */
    var random: Random = Random.Default
}
