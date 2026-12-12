# AKAgames

A collection of lightweight offline games for Android, built with Kotlin, Jetpack Compose and Material 3.

| Library (dark) | List view | Light theme | Tic-Tac-Toe | Snake |
|---|---|---|---|---|
| ![](docs/screenshots/dark_home_grid.png) | ![](docs/screenshots/dark_home_list.png) | ![](docs/screenshots/light_home_grid.png) | ![](docs/screenshots/dark_ttt_result.png) | ![](docs/screenshots/dark_snake.png) |

The screenshots are rendered by the Robolectric `LayoutTest` (see [Testing](#testing)).

## Games

| Game | Rules | Personal best |
|---|---|---|
| **Tic-Tac-Toe** | 3×3 board. "Vs Computer" (you are X) or "Two Players" on one phone. The computer takes an immediate win, then blocks an immediate loss, and otherwise picks a random legal cell. | — |
| **Memory Match** | 4×4 board of 8 shuffled pairs. One move per pair attempt; mismatches show briefly while input is locked. | Fewest moves |
| **Snake** | 16×16 grid with swipe and D-pad controls. Turns are queued, so two quick inputs within one tick can't reverse the snake. Speed increases with score up to a cap. Filling the board counts as a win. | Highest score |
| **Number Slide** | 3×3 sliding puzzle. Boards are shuffled with random legal moves from the solved state, so every board can be solved. | Fewest moves |
| **Sky Patrol** | Vertical air shooter on a 100×140 field, advanced in fixed 1/60 s steps. Drag to fly; the plane fires by itself. Waves of scouts (fast), fighters (weave and aim at you) and bombers (tough, three-way spreads) grow and speed up. Drag or, with Controls › Tilt, tilt the phone to fly (the hold at Start/Resume is level). Enemy health grows 40% per level and enemies can't be hit until on screen. Power-ups raise the gun level (1–4), add homing missiles (M, 1–3), bring two wingmen matching your plane (blue token; a second one repairs them and doubles their guns for 20 s; bullets wear them down, 15 points with 0.5 s of safety after each hit, a hit on the plane counting two and a missile six, and a crash into a bomber or boss downs them at once), or repair; a hit costs a gun and missile level; bombers (from level 3) and damaged bosses (from level 2) fire homing missiles that can be shot down; a hit costs a life and a gun level and gives a short shield. Three lives. Difficulty rises level by level up to level 8 (enemy speed 0.88× → 1.75×, spawn and fire rates, bullet speed, more fighters and bombers per wave; scouts shoot from level 5, bombers steer at you with five-way spreads from level 7). Each level is four waves and then a boss (health scaling with level and difficulty, three attack phases: aimed bursts, fans, rotating rings); shooting it down gives 500 × level points, a gun power-up and a repair, and starts the next level with new scenery (eight scenes, then they repeat: six scrolling map pictures, Green Valley, Golden Desert, Harbor City, Emerald Islands, River Canyon and Frozen North, from `res/drawable-nodpi/sky_bg_*.webp`, prepared to repeat seamlessly, then the drawn Volcano Ridge and Edge of Space). The gear opens settings: Easy/Normal/Hard (enemy health, speed, arrival and fire rates, bullet speed, boss health and shield time; each level has its own best), three planes, full screen (immersive, one-line HUD, a taller field up to 100×240), sounds and volume. | Highest score |
| **Spades** | Four-seat partnership card game: you (South) and North against West and East, played by the computer. Everyone bids 1–13 tricks or Nil (the app suggests a bid). Follow suit if you can; spades are trumps and can't be led until broken. Team bid made: 10 per trick plus 1 per bag; missed: −10 per trick. Nil scores ±100. Ten bags cost 100. Play to 200, 300 or 500; a team at −200 loses. The gear opens settings: game speed, target, suggested bid, sounds and volume. Cards are dealt, played and gathered with animations, and a score sheet follows each hand. | Games won |
| **Sudoku** | 9×9 puzzle in Easy (40 clues), Medium (32) or Hard (26). Puzzles are generated on the phone: a random full grid, then digits are removed only while exactly one solution remains. Notes, erase, three hints, a clock that pauses with the app, and three mistakes end the round. | Fastest time per difficulty |

## App features

- **Home:** shows every registered game in a grid (two columns when there's room, one on narrow screens or with large text) or a list. The layout choice is saved. A "Play again" entry opens the most recent game, and each card shows its personal best.
- **Game screen:** every game shares one layout: a header with Back, the title, How to play and Restart; stats; a short hint; the board in the centre; controls near the bottom. When a round ends, a panel shows the result with **Play again** and **Back to games**.
- **Confirmation:** Back or Restart asks before discarding a round in progress (this can be turned off in Settings). After a round ends they act immediately.
- **Lifecycle:** each game's state lives in a view model scoped to its screen. The round survives brief backgrounding. Snake pauses when the app leaves the foreground and stays paused until you press Resume. Timers and computer moves are cancelled on restart and when you leave the game.
- **⋮ menu:** the home screen's ⋮ button opens Settings, or jumps straight to its Appearance, Games, Game records or Updates section, or to About.
- **Settings:** grouped into categories, each with an accent badge and its rows on one card:
  - *Appearance:* Light, Dark or System theme (System is the default) and **Reduce animations**.
  - *Games:* grid or list library, **Vibration** (a light tap when you touch a board, a buzz when a round ends) and **Confirm before leaving a round**.
  - *Game records:* every game's personal best, and **Reset game records** with confirmation. Resetting clears bests and the recent game but keeps all settings. Records and settings are stored in two separate DataStore files.
  - *Updates:* **Check for updates** and **Version history**.
  - *About:* the About page and the version.
- **About:** the app's features, privacy, and the developer's photo, e-mail (copy or send) and name.
- **In-app updates:** **Check for updates** reads `latest.json` from the newest release in `abukaiser/AKAgames-releases` (falling back to the GitHub API), downloads the signed APK with progress, checks it is AKAgames, and hands it to Android's installer. Android asks once to allow installing from AKAgames, and only accepts an APK signed with the same key. Scores and settings are kept. After an update, the app shows once what is new.
- **Accessibility:** touch targets are at least 48 dp. Icon buttons and board elements have content descriptions. X/O and memory symbols use distinct shapes, so colour isn't needed to tell them apart. Flips, moves and results animate briefly, and the animations are skipped when the system's "Remove animations" setting or the app's **Reduce animations** setting is on.
- **Offline:** every game works offline, with no login, ads or analytics. The `INTERNET` and `REQUEST_INSTALL_PACKAGES` permissions are used only when the player taps **Check for updates**.

> **Before publishing on Google Play,** remove the in-app updater (`update/`, `ui/updates/`, the Updates rows in Settings, the two permissions and the `FileProvider` in the manifest). Play updates apps itself and doesn't allow apps that install their own updates.

## Toolchain

| Component | Version |
|---|---|
| JDK | 17 or newer (built here with OpenJDK 21; the Robolectric tests for SDK 35 need JDK 21) |
| Gradle (wrapper) | 8.14.3 |
| Android Gradle Plugin | 8.10.1 |
| Kotlin / Compose compiler plugin | 2.1.21 |
| Compose BOM | 2025.06.00 (Material 3) |
| Navigation Compose | 2.9.0 |
| Lifecycle | 2.9.1 |
| DataStore Preferences | 1.1.7 |
| Coroutines | 1.10.2 |
| compileSdk / targetSdk / minSdk | 35 / 35 / 26 |
| Android SDK packages | `platforms;android-35`, `build-tools;35.0.0`, `platform-tools` |
| Robolectric (JVM UI tests) | 4.15.1 |

All versions are pinned in `gradle/libs.versions.toml`.

## Setup in Android Studio

1. Install a recent Android Studio (Meerkat 2024.3.2 or newer supports AGP 8.10) with Android SDK Platform 35.
2. **File → Open** and choose this folder. Android Studio generates `local.properties` with your SDK path.
3. Set the Gradle JDK to 17+ (**Settings → Build, Execution, Deployment → Build Tools → Gradle**). Use JDK 21 if you want to run the Robolectric tests.
4. Select the `app` run configuration and run it on a device or emulator. The app is portrait-only.

## Command-line build

```bash
export ANDROID_HOME=/path/to/Android/sdk     # or create local.properties with sdk.dir=...
./gradlew assembleDebug                      # build the debug APK
./gradlew testDebugUnitTest                  # rule, view-model, storage and Robolectric UI tests
./gradlew lintDebug                          # Android lint
./gradlew installDebug                       # install on a connected device
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Changing the application ID

The default ID is `com.akagames.app`. Change `akagames.applicationId` in `gradle.properties`, or override it for one build:

```bash
./gradlew assembleDebug -Pakagames.applicationId=com.example.mygames
```

The Kotlin package and `namespace` stay `com.akagames.app`, so no source files need to change.

## Releases

`.github/workflows/release.yml` runs on every push to `main`, and can also be started from the **Actions** tab with **Run workflow**. It runs the tests and lint, builds the app, and publishes a GitHub release named after `versionName` in `app/build.gradle.kts` (for example `v1.0.3`).

Releases are published in the public repository **[abukaiser/AKAgames-releases](https://github.com/abukaiser/AKAgames-releases/releases)**, which is also where the in-app updater looks. The workflow's built-in token can only write to this repository, so publishing there needs one more secret:

| Secret | Value |
|---|---|
| `RELEASES_TOKEN` | A fine-grained personal access token (GitHub → **Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token**) with **Repository access: Only select repositories → AKAgames-releases** and **Repository permissions → Contents: Read and write**. |

Without `RELEASES_TOKEN`, the workflow publishes the release in this repository instead and shows a warning, and the in-app updater won't see it. Tokens expire: when it does, generate a new one and replace the secret.

- **With signing secrets set:** the release gets a signed, minified `AKAgames-<version>.apk` for direct installs and `AKAgames-<version>.aab` for Google Play.
- **Without them:** it attaches the debug APK, `AKAgames-<version>-debug.apk`.

Each release also gets `latest.json` (version, notes from `app/src/main/assets/whats_new.md`, APK URL and size), which the in-app updater reads.

If a release for the version already exists, for example one you created by hand, the workflow doesn't recreate it. It only attaches any of its files the release is missing. Every run also keeps its files as a downloadable build artifact.

To ship a new version:
1. Bump `versionName` and `versionCode` in `app/build.gradle.kts`. Google Play requires `versionCode` to increase with every upload.
2. Add a `## <version>` section at the top of `app/src/main/assets/whats_new.md`. It's shown in Version history, in the update dialog and after updating; a test checks it matches `versionName`.
3. Optionally add `release-notes/v<version>.md`. Without it, GitHub generates notes from the merged pull requests.
4. Merge to `main`.

### Release signing

**1. Create an upload key** once, on your own computer:

```bash
keytool -genkeypair -v -keystore akagames-release.jks -alias akagames \
  -keyalg RSA -keysize 2048 -validity 10000
```

Back up the `.jks` file and both passwords somewhere safe and private. Never commit them; `.gitignore` already excludes `*.jks`, `*.keystore` and `keystore.properties`. If you lose the key, you can't publish updates signed with it.

**2. Add four repository secrets** under **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Output of `base64 -w0 akagames-release.jks` (on macOS: `base64 -i akagames-release.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | The keystore password |
| `ANDROID_KEY_ALIAS` | The key alias, e.g. `akagames` |
| `ANDROID_KEY_PASSWORD` | The key password (often the same as the keystore password) |

No repository *variables* are needed. On the next push to `main`, or a manual **Run workflow**, the workflow decodes the key into the runner's temporary folder, signs the build, verifies the APK signature with `apksigner`, and deletes the key file.

**To sign release builds locally,** copy `keystore.properties.example` to `keystore.properties`, fill it in, and run `./gradlew assembleRelease bundleRelease`. The outputs are `app/build/outputs/apk/release/app-release.apk` and `app/build/outputs/bundle/release/app-release.aab`. Without signing values, `assembleRelease` produces `app-release-unsigned.apk`. You can also set the `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD` environment variables instead of using the file.

For Google Play, enrol in **Play App Signing** and upload the `.aab`. Google then holds the app signing key, and your key serves as the upload key.

## Project structure

Single `app` module, organised by feature:

```
app/src/main/java/com/akagames/app/
├── AkaGamesApplication.kt     # creates the AppContainer
├── MainActivity.kt            # edge-to-edge, theme and settings, the activity-scoped UpdateViewModel
├── GameRegistry.kt            # ← the list of games (id, title, description, artwork, accent, record, screen)
├── data/                      # DataStore repositories: settings, records (ScoreDirection), AppContainer
├── navigation/AppNavHost.kt   # home, settings?section=…, about, and one "game/{gameId}" route resolved via the registry
├── theme/                     # colours, per-game accents, typography, shapes, reduced-motion flag
├── sound/                     # SfxSynth (sound effects synthesised in code) · SoundPlayer (SoundPool)
├── ui/                        # shared GameScaffold, game settings popup, sound/immersive helpers, ⋮ AppMenu, settings/haptics locals, icons, helpers
│   └── updates/               # UpdateViewModel, update / version history / "was updated" dialogs
├── home/                      # library grid/list, Play again, layout toggle
├── settings/                  # Settings screen and its building blocks (categories, rows, chips)
├── about/                     # About page: features, developer, privacy
├── update/                    # UpdateLogic (pure Kotlin) and AppUpdater (download, installer)
└── games/
    ├── tictactoe/             # TicTacToeRules (pure Kotlin) · ViewModel · Screen
    ├── memory/                # MemoryRules · MemorySymbols · ViewModel · Screen
    ├── snake/                 # SnakeRules · ViewModel (game loop) · Screen (Canvas)
    ├── numberslide/           # NumberSlideRules · ViewModel · Screen
    ├── sudoku/                # SudokuRules (generator, solver, moves) · ViewModel (clock) · Screen
    ├── skypatrol/             # SkyRules (fixed-step simulation) · ViewModel (game loop) · Screen (Canvas)
    └── spades/                # SpadesRules (deal, bids, tricks, scoring) · SpadesAi · ViewModel · Screen
```

Each game keeps its rules in a pure Kotlin `*Rules` object with no Android dependencies. Its view model owns timers and the round state and writes results through the `GameRecordStore` interface. Its screen renders the state inside `GameScaffold`.

## Registering another game

Adding a game doesn't require changes to the home screen, navigation or the existing games. Here is an example "Lights Out" game:

**1. Create the game package** `games/lightsout/` with rules, a view model and a screen:

```kotlin
// games/lightsout/LightsOutGame.kt
package com.akagames.app.games.lightsout

object LightsOutGame {
    const val ID = "lightsout"          // stable: used for navigation and stored records

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { LightsOutViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = listOf("Tap a light to toggle it and its neighbours.", "Turn every light off."),
            roundActive = ui.moves > 0 && !ui.solved,
            result = if (ui.solved) RoundResult(ResultKind.Win, "Lights out!", "Solved in ${pluralMoves(ui.moves)}.") else null,
            onRestart = vm::restart,
            onExit = onExit,
            hint = "Turn every light off.",
            stats = { StatChip("Moves", ui.moves.toString(), accent) },
        ) { side ->
            LightsOutBoard(ui, accent, side, vm::onTap)   // your board composable, sized to `side`
        }
    }
}
```

In the view model, call `records.markPlayed(LightsOutGame.ID)` in `init`. When a round is completed, call `records.submitResult(LightsOutGame.ID, moves, ScoreDirection.LowerIsBetter)`. Cancel any coroutine jobs in `restart()`; `viewModelScope` cancels the rest automatically when the player leaves.

**2. Add artwork:** an original vector drawable, for example `res/drawable/art_lightsout.xml` (120×120 viewport).

**3. Add one entry** to `GameRegistry.all`:

```kotlin
GameDefinition(
    id = LightsOutGame.ID,
    title = "Lights Out",
    description = "Switch off every light.",
    artwork = R.drawable.art_lightsout,
    accent = Accents.Pink,                        // or a new GameAccent(onDark, onLight)
    record = RecordSpec(ScoreDirection.LowerIsBetter) { "Best: ${pluralMoves(it)}" },
    content = { onExit -> LightsOutGame.Screen(onExit) },
),
```

The game now appears in the grid, the list and "Play again", opens through the shared `game/{gameId}` route, and stores its best under `best_lightsout`. Use `record = null` for games without a meaningful personal best.

**4. Add tests:** a `LightsOutRulesTest` for the rules. `AppFlowTest.everyGameLaunchesFromGridAndListAndReturns` iterates over the registry, so it covers launching the new game automatically.

## Testing

`./gradlew testDebugUnitTest` runs 172 JVM tests:

- **Rules:** Tic-Tac-Toe (all 8 lines, draws, a win on the ninth move, opponent win/block/legal moves), Memory Match (move counting, mismatch lock, completion), Snake (reversal and same-tick double-turn protection, wall/self collision, moving into the tail's cell, food spawning only on empty cells, filling the board, speed cap), Number Slide (legal moves only, 2,000 shuffled boards checked for solvability with an inversion-parity check, BFS-solved boards).
- **View models** with virtual time: the computer's move is cancelled by restart or by leaving the screen, the memory mismatch delay is cancelled by restart, and Snake pause/resume, rapid restarts and leaving the screen leave no game loop running.
- **Sky Patrol:** no movement before Start or while paused, the field bounds, automatic fire per gun level, wave growth and caps, scoring and wave progression with an auto-pilot, seeded reproducibility, hits, shields, power-ups and game over; the loop stops on pause, game over and leaving the screen; difficulty ordering, the taller full-screen field, per-difficulty bests and the sounds for each event; the boss warning, arrival, attack phases, hits, ramming, defeat bonus and next level; an auto-pilot beating the first bosses; the difficulty ramp from level 1 to 8, scouts shooting from level 5 and bombers steering from level 7; player and enemy missiles (homing, damage, being shot down), score popups and the boss type for each scene; wingmen (none until the token, worn down by bullets and missiles with a short grace after each hit, downed by crashes, repaired and boosted by another token), enemy health per level, no hits before planes are on screen, and tilt steering (`SkyTiltTest`, with a simulated motion sensor); and every level's scenery and boss drawn on screen (`SkySceneryTest`, which also writes screenshots).
- **Sudoku:** generated puzzles have exactly one solution at the clue count, seeded generation is repeatable, the solver rejects contradictions, entries, notes, erasing, mistakes, hints, the clock (pause, resume, stop on solve or loss) and best times per difficulty; a full round is also played through the UI.
- **Spades:** the deal, bidding order, following suit, leading spades only once broken, trick winners, scoring (made and missed bids, bags and the 10-bag penalty, nil), game over at the target or −200 (a tie plays on), the next deal; computer players finish whole games with legal moves and beat random play; the view model plays the other seats until your turn, counts wins, applies the target and speed settings, picks sounds for table events, and a full hand is played through the UI.
- **Updates:** version comparison, choosing the signed APK over a debug build, parsing `whats_new.md` (and that it starts with the current version), sizes.
- **Sound:** every effect renders to a short, normalised, repeatable clip with a valid WAV header.
- **Storage:** per-game options, score direction per game, persistence across freshly opened DataStore instances (simulated relaunch), and resetting records while keeping settings.
- **Robolectric UI flows** (`AppFlowTest`): every game launches from both the grid and the list and returns to the library. Each game plays a full round through the UI: Tic-Tac-Toe win and draw, Memory Match completed, Number Slide solved with BFS, Snake game over. The tests also cover Back/Restart confirmation, the computer's reply, Snake pausing when the app is backgrounded, the D-pad and reversal protection, personal bests and layout surviving activity recreation, the ⋮ menu opening Settings sections and About, the settings theme, game options and reset flow, leaving a round without confirmation when that option is off, and the Sky Patrol and Spades settings popups (difficulty, plane, full screen, sound, target, speed, bid hint).
- **Layout** (`LayoutTest`): regular (411 dp), narrow (320 dp) and 2× font-scale configurations in dark and light themes. It checks the column count, 48 dp header touch targets, the minimum board size, that controls don't overlap the board and stay on screen, and that the result panel fits. It also writes screenshots to `app/build/screenshots/`.
