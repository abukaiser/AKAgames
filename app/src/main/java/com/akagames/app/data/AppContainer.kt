package com.akagames.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.random.Random

/**
 * Small manual dependency container. Records and settings live in two separate DataStore files
 * so that "Reset game records" can never touch theme or layout preferences.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val settingsStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = ioScope,
        produceFile = { appContext.preferencesDataStoreFile("settings") },
    )
    private val recordsStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = ioScope,
        produceFile = { appContext.preferencesDataStoreFile("records") },
    )

    val settings = SettingsRepository(settingsStore)
    val records = RecordsRepository(recordsStore)

    /** Source of randomness for shuffles and spawns. Tests may replace it with a seeded instance. */
    var random: Random = Random.Default
}
