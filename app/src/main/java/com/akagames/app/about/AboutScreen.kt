package com.akagames.app.about

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Grid3x3
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Grid4x4
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.akagames.app.BuildConfig
import com.akagames.app.GameRegistry
import com.akagames.app.R
import com.akagames.app.settings.DeveloperInfo
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import com.akagames.app.ui.AppLogo
import kotlinx.coroutines.launch

/** Developer photo: square with slightly rounded corners so the whole picture is visible. */
@Composable
fun DeveloperAvatar(size: Dp) {
    val shape = RoundedCornerShape(size / 10)
    Image(
        painter = painterResource(R.drawable.developer_photo),
        contentDescription = "Photo of ${DeveloperInfo.NAME}",
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), shape),
    )
}

private fun openEmail(context: Context, subject: String): Boolean = try {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(DeveloperInfo.EMAIL))
        putExtra(Intent.EXTRA_SUBJECT, subject)
    }
    context.startActivity(intent)
    true
} catch (e: ActivityNotFoundException) {
    false
}

private fun copyEmail(context: Context) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("email", DeveloperInfo.EMAIL))
}

private data class Feature(val icon: ImageVector, val title: String, val text: String)

private val FEATURES = listOf(
    Feature(Icons.Filled.Grid3x3, "Tic-Tac-Toe", "Play against a friend on the same phone, or against the phone."),
    Feature(Icons.Filled.Style, "Memory Match", "Flip cards and find every pair in as few moves as you can."),
    Feature(Icons.Filled.Apps, "Number Slide", "Slide the tiles back into order in the fewest moves."),
    Feature(Icons.Filled.Grid4x4, "Block Escape", "Slide the wooden blocks aside to free the red block, across 60 levels in five packs."),
    Feature(Icons.Filled.AutoAwesome, "Glow Grid", "Drop glowing pieces on the board and burst whole rows and columns, for the best score or through endless Quest levels."),
    Feature(Icons.AutoMirrored.Filled.DirectionsRun, "Skyline Sprint", "Run over the rooftops in 3D: jump, slide and dodge, collect coins, unlock six characters and finish three missions a day."),
    Feature(Icons.Filled.Flight, "Sky Patrol", "Fly through eight levels of enemy waves and bosses, each with its own scenery, on Easy, Normal or Hard."),
    Feature(Icons.Filled.DirectionsCar, "Highway Dash", "Drive a busy highway in 3D, from the cockpit or behind the car, and score bonus points for close passes."),
    Feature(Icons.Filled.TwoWheeler, "Moto Rush", "Ride a motorbike through traffic over your own handlebars, in four places and three modes, and collect twelve bikes."),
    Feature(Icons.Filled.Egg, "Egg Catcher", "Catch the eggs rolling from four hen coops in a farmyard take on the old handheld games, with a gentle Game A and a hard Game B."),
    Feature(Icons.Filled.Casino, "Spades", "The classic card game: pick your partner and rivals from a cast of characters, bid your tricks and beat the other pair. With undo, stats and house rules."),
    Feature(Icons.Filled.Adjust, "Carrom", "Flick the striker and pocket your coins on a real-feeling board: Classic, Freestyle and Disc Pool, against the computer, on one phone or with 2 to 4 friends on Wi-Fi."),
    Feature(Icons.Filled.Extension, "Chess", "The full game against the computer at seven levels, or with a friend on Wi-Fi, with clocks, hints and your past games to replay."),
    Feature(Icons.Filled.Casino, "Ludo", "Race your four tokens home with 2 to 4 players: against the computer, on one phone, or with friends on Wi-Fi, with emoji to tease them."),
    Feature(Icons.Filled.EmojiEvents, "Personal bests", "Your best results are saved for every game, with a Play again shortcut on the home screen."),
    Feature(Icons.Filled.DarkMode, "Your way", "Find games by category or search, light, dark or system theme, grid or list library, vibration and calmer animations."),
    Feature(Icons.Filled.SystemUpdate, "Updates", "Check for updates inside the app. New versions install over the old one and keep your scores."),
)

/** Settings › About AKAgames & the developer (and ⋮ › About). */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .defaultMinSize(minHeight = 64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Text("About", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp).semantics { heading() })
            }
            val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AppLogo(132.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("AKAgames", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${GameRegistry.all.size} games in one small, free app. Every game works offline, with no account, ads or tracking. " +
                            "The internet is used only when you tap Check for updates; playing with friends talks only to phones on your Wi-Fi.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 560.dp),
                    )
                }

                InfoCard {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            "What AKAgames offers",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { heading() },
                        )
                        FEATURES.forEach { FeatureRow(it) }
                    }
                }

                InfoCard {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "About the developer",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { heading() },
                        )
                        Spacer(Modifier.height(16.dp))
                        DeveloperAvatar(240.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "Developed by: ${DeveloperInfo.NAME}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("E-mail: ${DeveloperInfo.EMAIL}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false))
                            IconButton(onClick = {
                                copyEmail(context)
                                scope.launch { snackbar.showSnackbar("E-mail address copied") }
                            }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy e-mail address", modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(shape = RoundedCornerShape(8.dp), onClick = {
                            if (!openEmail(context, "AKAgames ${BuildConfig.VERSION_NAME} feedback")) {
                                copyEmail(context)
                                scope.launch { snackbar.showSnackbar("No e-mail app found. The address was copied instead.") }
                            }
                        }) {
                            Icon(Icons.Filled.Email, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Send an e-mail")
                        }
                    }
                }

                InfoCard {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Privacy", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Your scores and settings stay on this phone. No ads, no analytics, no account needed, and nothing is ever uploaded. " +
                                "The internet is used only for Settings › Updates › Check for updates, when you tap it. " +
                                "Play with friends connects only to phones on the same Wi-Fi or hotspot, and sends only the game, your name and the picture you chose.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "AKAgames is a free game app built for private use.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    "AKAgames • Developed by ${DeveloperInfo.NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
    }
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp).stylePanel(currentLook(), MaterialTheme.shapes.large),
    ) {
        Box(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun FeatureRow(feature: Feature) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Icon(feature.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(feature.title, style = MaterialTheme.typography.titleSmall)
            Text(feature.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
