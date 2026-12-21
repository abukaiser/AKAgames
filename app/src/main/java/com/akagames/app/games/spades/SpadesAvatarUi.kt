package com.akagames.app.games.spades

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlin.math.max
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

/** Turns the photo at [uri] into a small square avatar, or null if it can't be read. */
internal fun photoAvatar(context: Context, uri: Uri): String? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    // Read it only as large as needed, then cut the middle square and shrink it.
    var sample = 1
    while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= PHOTO_PX) sample *= 2
    val full = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val side = min(full.width, full.height)
    val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
    val small = Bitmap.createScaledBitmap(square, PHOTO_PX, PHOTO_PX, true)
    var quality = 80
    while (true) {
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val avatar = SpadesAvatar.photo(out.toByteArray())
        if (avatar.length <= SpadesAvatar.MAX || quality <= 30) return avatar.takeIf { it.length <= SpadesAvatar.MAX }
        quality = max(30, quality - 15)
    }
    @Suppress("UNREACHABLE_CODE")
    null
}.getOrNull()

private const val PHOTO_PX = 96

/** The words [AvatarDialog] shows, so a game with its own languages can pass its own. */
internal data class AvatarLabels(
    val title: String = "Your picture",
    val photo: String = "Choose a photo",
    val cancel: String = "Cancel",
    val none: String = "No picture",
    val face: (String) -> String = { "Face $it" },
)

/** Choose your picture: a photo from the phone, one of the drawn faces, or none. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AvatarDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit, labels: AvatarLabels = AvatarLabels()) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photoAvatar(context, uri)?.let(onPick)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(labels.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth().testTag("spades_avatar_photo"),
                ) { Text(labels.photo) }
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
