package com.akagames.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.akagames.app.theme.AppFont
import com.akagames.app.theme.ColorTheme
import com.akagames.app.theme.InterfaceStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RepositoriesTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Opens a store on [file], runs [block], then closes the store so the file can be reopened. */
    private fun <T> withStore(file: File, block: suspend (androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) -> T): T =
        runBlocking {
            val job = Job()
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
            try { block(store) } finally { job.cancelAndJoin() }
        }

    @Test fun `score direction picks the better value`() {
        assertTrue(ScoreDirection.HigherIsBetter.isBetter(5, null))
        assertTrue(ScoreDirection.HigherIsBetter.isBetter(6, 5))
        assertFalse(ScoreDirection.HigherIsBetter.isBetter(5, 5))
        assertFalse(ScoreDirection.HigherIsBetter.isBetter(4, 5))
        assertTrue(ScoreDirection.LowerIsBetter.isBetter(30, null))
        assertTrue(ScoreDirection.LowerIsBetter.isBetter(20, 30))
        assertFalse(ScoreDirection.LowerIsBetter.isBetter(30, 30))
        assertFalse(ScoreDirection.LowerIsBetter.isBetter(31, 30))
    }

    @Test fun `bests keep the right direction per game`() {
        val file = File(tmp.root, "records.preferences_pb")
        withStore(file) { ds ->
            val repo = RecordsRepository(ds)
            assertTrue(repo.submitResult("snake", 10, ScoreDirection.HigherIsBetter))
            assertFalse(repo.submitResult("snake", 7, ScoreDirection.HigherIsBetter))
            assertTrue(repo.submitResult("snake", 12, ScoreDirection.HigherIsBetter))
            assertTrue(repo.submitResult("memory", 14, ScoreDirection.LowerIsBetter))
            assertFalse(repo.submitResult("memory", 20, ScoreDirection.LowerIsBetter))
            assertTrue(repo.submitResult("memory", 11, ScoreDirection.LowerIsBetter))
            assertEquals(mapOf("snake" to 12, "memory" to 11), repo.bests.first())
        }
    }

    @Test fun `one picture for every game with friends`() = withStore(File(tmp.root, "pictures.preferences_pb")) { ds ->
        val repo = GamePrefsRepository(ds)
        suspend fun picture(game: String) = repo.prefs(game).first()["avatar"]
        val games = listOf("spades", "hazari", "carrom", "chess", "ludo")
        assertTrue(games.all { picture(it) == null })
        // Chosen in one game by an earlier version: the others show it, unless they have their own.
        repo.setAll("hazari", mapOf("avatar" to "f:rosa"))
        repo.setAll("carrom", mapOf("avatar" to "f:dev"))
        assertEquals(listOf("f:rosa", "f:rosa", "f:dev", "f:rosa", "f:rosa"), games.map { picture(it) })
        assertNull(picture("snake"))
        repo.set("chess", "avatar", "f:hank")
        assertTrue(games.all { picture(it) == "f:hank" })
        repo.set("spades", "avatar", "")
        assertTrue(games.all { picture(it) == "" })
        // Everything else stays with its game.
        repo.set("chess", "name", "Abu")
        assertNull(repo.prefs("spades").first()["name"])
        assertNull(picture("snake"))
    }

    @Test fun `records and settings survive reopening the files`() {
        val records = File(tmp.root, "records.preferences_pb")
        val settings = File(tmp.root, "settings.preferences_pb")
        withStore(records) { ds ->
            val repo = RecordsRepository(ds)
            repo.submitResult("numberslide", 25, ScoreDirection.LowerIsBetter)
            repo.markPlayed("numberslide")
        }
        withStore(settings) { ds ->
            val repo = SettingsRepository(ds)
            repo.setThemeMode(ThemeMode.Dark)
            repo.setLibraryLayout(LibraryLayout.List)
            repo.setHaptics(false)
            repo.setConfirmLeave(false)
            repo.setReduceMotion(true)
            repo.setInterfaceStyle(InterfaceStyle.Aurora)
            repo.setColorTheme(ColorTheme.Emerald)
            repo.setFont(AppFont.Serif)
            repo.setFontSize(130)
            repo.toggleFavorite("spades")
            repo.setActiveGames(setOf("carrom", "spades"))
            repo.toggleFavorite("moto")
            repo.toggleFavorite("moto")
        }
        // "Relaunch": brand-new DataStore instances over the same files.
        withStore(records) { ds ->
            val repo = RecordsRepository(ds)
            assertEquals(mapOf("numberslide" to 25), repo.bests.first())
            assertEquals("numberslide", repo.recentGameId.first())
        }
        withStore(settings) { ds ->
            assertEquals(
                AppSettings(
                    ThemeMode.Dark, LibraryLayout.List, haptics = false, confirmLeave = false, reduceMotion = true,
                    interfaceStyle = InterfaceStyle.Aurora, colorTheme = ColorTheme.Emerald,
                    font = AppFont.Serif, fontSize = 130, favorites = setOf("spades"),
                    activeGames = setOf("carrom", "spades"),
                ),
                SettingsRepository(ds).settings.first(),
            )
        }
    }

    @Test fun `an update keeps the games that were unlocked, and locks only what was never opened`() {
        val file = File(tmp.root, "settings.preferences_pb")
        val everything = setOf("spades", "carrom", "chess", "snake", "ludo")
        // Four games unlocked in one version; the next one brings a new game and starts on the same file.
        withStore(file) { SettingsRepository(it).setActiveGames(setOf("spades", "carrom", "chess", "snake")) }
        withStore(file) {
            val repo = SettingsRepository(it)
            repo.unlockIfNeverChosen(everything)
            assertEquals(setOf("spades", "carrom", "chess", "snake"), repo.settings.first().activeGames)
            // Switching them all off is a choice too.
            repo.setActiveGames(emptySet())
            repo.unlockIfNeverChosen(everything)
            assertEquals(emptySet<String>(), repo.settings.first().activeGames)
        }
    }

    @Test fun `games played before there was a lock are found by what they left behind`() = withStore(File(tmp.root, "old.preferences_pb")) { ds ->
        val prefs = GamePrefsRepository(ds)
        val settings = SettingsRepository(ds)
        assertEquals("a new install", emptySet<String>(), prefs.gamesInUse())
        settings.unlockIfNeverChosen(prefs.gamesInUse())
        assertEquals(emptySet<String>(), settings.settings.first().activeGames)
        prefs.set("chess", "avatar", "f:dev")
        assertEquals("the shared picture is no sign of play", emptySet<String>(), prefs.gamesInUse())
        prefs.set("chess", "level", "3")
        prefs.setAll("snake", mapOf("save" to "x=1"))
        assertEquals(setOf("chess", "snake"), prefs.gamesInUse())
        settings.unlockIfNeverChosen(prefs.gamesInUse())
        assertEquals(setOf("chess", "snake"), settings.settings.first().activeGames)
    }

    @Test fun `appearance defaults keep the original look and odd font sizes fall back`() {
        val settings = File(tmp.root, "settings.preferences_pb")
        withStore(settings) { ds ->
            val repo = SettingsRepository(ds)
            val defaults = repo.settings.first()
            assertEquals(InterfaceStyle.Flat, defaults.interfaceStyle)
            assertEquals(ColorTheme.AkaGames, defaults.colorTheme)
            assertEquals(AppFont.Inter, defaults.font)
            assertEquals(100, defaults.fontSize)
            repo.setFontSize(115)
            assertEquals(115, repo.settings.first().fontSize)
            repo.setFontSize(400)
            assertEquals(100, repo.settings.first().fontSize)
        }
    }

    @Test fun `clearing records keeps settings`() {
        val records = File(tmp.root, "records.preferences_pb")
        val settings = File(tmp.root, "settings.preferences_pb")
        runBlocking {
            val job = Job()
            val scope = CoroutineScope(Dispatchers.IO + job)
            val recordsRepo = RecordsRepository(PreferenceDataStoreFactory.create(scope = scope) { records })
            val settingsRepo = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { settings })
            settingsRepo.setThemeMode(ThemeMode.Light)
            settingsRepo.setLibraryLayout(LibraryLayout.List)
            recordsRepo.submitResult("snake", 9, ScoreDirection.HigherIsBetter)
            recordsRepo.markPlayed("snake")

            recordsRepo.clearAll()

            assertEquals(emptyMap<String, Int>(), recordsRepo.bests.first())
            assertNull(recordsRepo.recentGameId.first())
            assertEquals(AppSettings(ThemeMode.Light, LibraryLayout.List), settingsRepo.settings.first())
            job.cancelAndJoin()
        }
    }

    @Test fun `defaults are system theme and grid layout`() {
        withStore(File(tmp.root, "settings.preferences_pb")) { ds ->
            assertEquals(
                AppSettings(ThemeMode.System, LibraryLayout.Grid, haptics = true, confirmLeave = true, reduceMotion = false),
                SettingsRepository(ds).settings.first(),
            )
        }
    }

    @Test fun `game options are kept per game and survive a reopen`() {
        val file = File(tmp.root, "settings.preferences_pb")
        withStore(file) { ds ->
            val prefs = GamePrefsRepository(ds)
            assertEquals(emptyMap<String, String>(), prefs.prefs("skypatrol").first())
            prefs.set("skypatrol", "difficulty", "Hard")
            prefs.set("skypatrol", "sound", "off")
            prefs.set("spades", "target", "500")
        }
        withStore(file) { ds ->
            val prefs = GamePrefsRepository(ds)
            assertEquals(mapOf("difficulty" to "Hard", "sound" to "off"), prefs.prefs("skypatrol").first())
            assertEquals(mapOf("target" to "500"), prefs.prefs("spades").first())
            // App settings in the same file are unaffected.
            assertEquals(ThemeMode.System, SettingsRepository(ds).settings.first().themeMode)
        }
    }

    @Test fun `a damaged file starts afresh instead of failing every time the app opens`() {
        val file = File(tmp.root, "settings.preferences_pb").apply { writeBytes(ByteArray(64) { 0xFF.toByte() }) }
        runBlocking {
            val job = Job()
            val store = PreferenceDataStoreFactory.create(StartAfresh, scope = CoroutineScope(Dispatchers.IO + job)) { file }
            assertEquals(AppSettings(), SettingsRepository(store).settings.first())
            SettingsRepository(store).setHaptics(false)
            job.cancelAndJoin()
        }
        withStore(file) { assertFalse(SettingsRepository(it).settings.first().haptics) }
    }
}
