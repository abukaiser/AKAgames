package com.akagames.app.games.spades

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * A player's picture: their photo, the drawn face they picked, a computer player's own face, or
 * the plain silhouette.
 */
@Composable
internal fun PlayerPicture(player: Player, accent: Color, modifier: Modifier) {
    val photo = remember(player.avatar) {
        SpadesAvatar.photoOf(player.avatar)?.let { b -> runCatching { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }
    }
    if (photo != null) {
        Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        val face = player.face ?: SpadesAvatar.faceOf(player.avatar)
        PlayerPortrait(face, if (face == null) YouBg else PortraitBg, accent, modifier)
    }
}

/** A player's own picture with a small camera on it: tapping it changes the picture. */
@Composable
internal fun PictureButton(player: Player, size: Dp, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Portrait(player, size, Gold, 2.dp)
        Box(
            Modifier.align(Alignment.BottomEnd).padding(2.dp).size(22.dp).clip(CircleShape).background(Gold),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color(0xFF1B1B1B), modifier = Modifier.size(14.dp)) }
    }
}

/** Turns the photo at [uri] into a small square avatar, the right way up, or null if it can't be read. */
internal fun photoAvatar(context: Context, uri: Uri): String? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    // Read it only as large as needed, then cut the middle square and shrink it.
    var sample = 1
    while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PHOTO_SIZES[0]) sample *= 2
    val full = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    // Cameras store a photo as the sensor saw it, with a note of how to turn it.
    val turn = runCatching {
        context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
    }.getOrNull()
    val side = min(full.width, full.height)
    val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side, upright(turn), true)
    // The sharpest that is small enough to send round a table.
    for (px in PHOTO_SIZES) {
        val small = Bitmap.createScaledBitmap(square, px, px, true)
        for (quality in PHOTO_QUALITIES) {
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, quality, out)
            SpadesAvatar.photo(out.toByteArray()).takeIf { it.length <= SpadesAvatar.MAX }?.let { return it }
        }
    }
    null
}.getOrNull()

/** The turn (and mirroring) that puts a photo with this EXIF [orientation] the right way up. */
private fun upright(orientation: Int?) = Matrix().apply {
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
    }
}

private val PHOTO_SIZES = listOf(192, 144, 96)
private val PHOTO_QUALITIES = listOf(85, 75, 65, 50)

/** The words [AvatarDialog] shows, so a game with its own languages can pass its own. */
internal data class AvatarLabels(
    val title: String = "Your picture",
    val photo: String = "Choose from gallery",
    val failed: String = "That photo couldn't be opened. Try another one.",
    val cancel: String = "Cancel",
    val none: String = "No picture",
    val face: (String) -> String = { "Face $it" },
)

/** Choose your picture: a photo from the phone, one of the drawn faces, or none. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AvatarDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit, labels: AvatarLabels = AvatarLabels()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            reading = true
            failed = false
            scope.launch {
                val avatar = withContext(Dispatchers.IO) { photoAvatar(context, uri) }
                reading = false
                if (avatar != null) onPick(avatar) else failed = true
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(labels.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        // A phone with no app to pick a photo with throws here.
                        failed = runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.isFailure
                    },
                    enabled = !reading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("spades_avatar_photo"),
                ) {
                    if (reading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(labels.photo)
                }
                if (failed) Text(labels.failed, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("spades_avatar_failed"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in SpadesPlayers.cast) {
                        val avatar = SpadesAvatar.face(p.id)
                        val picked = avatar == current
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(if (picked) 3.dp else 1.dp, if (picked) Gold else Color.Gray.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onPick(avatar) }
                                .testTag("spades_avatar_${p.id}")
                                .semantics { contentDescription = labels.face(p.name) },
                        ) {
                            PlayerPortrait(p.face, PortraitBg, Color.White, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(labels.cancel) } },
        dismissButton = { TextButton(onClick = { onPick("") }, modifier = Modifier.testTag("spades_avatar_none")) { Text(labels.none) } },
    )
}
