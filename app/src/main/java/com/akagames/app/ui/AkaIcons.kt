package com.akagames.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A few standard UI glyphs that are not part of material-icons-core, drawn on a 24dp grid. */
object AkaIcons {
    val GridView: ImageVector by lazy {
        icon("GridView") {
            moveTo(3f, 3f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
            moveTo(13f, 3f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
            moveTo(3f, 13f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
            moveTo(13f, 13f); horizontalLineToRelative(8f); verticalLineToRelative(8f); horizontalLineToRelative(-8f); close()
        }
    }

    val ViewList: ImageVector by lazy {
        icon("ViewList") {
            moveTo(3f, 4f); horizontalLineToRelative(4f); verticalLineToRelative(4f); horizontalLineToRelative(-4f); close()
            moveTo(9f, 4f); horizontalLineToRelative(12f); verticalLineToRelative(4f); horizontalLineToRelative(-12f); close()
            moveTo(3f, 10f); horizontalLineToRelative(4f); verticalLineToRelative(4f); horizontalLineToRelative(-4f); close()
            moveTo(9f, 10f); horizontalLineToRelative(12f); verticalLineToRelative(4f); horizontalLineToRelative(-12f); close()
            moveTo(3f, 16f); horizontalLineToRelative(4f); verticalLineToRelative(4f); horizontalLineToRelative(-4f); close()
            moveTo(9f, 16f); horizontalLineToRelative(12f); verticalLineToRelative(4f); horizontalLineToRelative(-12f); close()
        }
    }

    /** Wide stacked banners: the home screen's banner layout. */
    val ViewBanners: ImageVector by lazy {
        icon("ViewBanners") {
            moveTo(3f, 4f); horizontalLineToRelative(18f); verticalLineToRelative(7f); horizontalLineToRelative(-18f); close()
            moveTo(3f, 13f); horizontalLineToRelative(18f); verticalLineToRelative(7f); horizontalLineToRelative(-18f); close()
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            moveTo(6f, 5f); horizontalLineToRelative(4f); verticalLineToRelative(14f); horizontalLineToRelative(-4f); close()
            moveTo(14f, 5f); horizontalLineToRelative(4f); verticalLineToRelative(14f); horizontalLineToRelative(-4f); close()
        }
    }

    val Help: ImageVector by lazy {
        icon("Help") {
            // Ring
            moveTo(12f, 2f)
            arcToRelative(10f, 10f, 0f, true, true, 0f, 20f)
            arcToRelative(10f, 10f, 0f, true, true, 0f, -20f)
            close()
            moveTo(12f, 4f)
            arcToRelative(8f, 8f, 0f, true, false, 0f, 16f)
            arcToRelative(8f, 8f, 0f, true, false, 0f, -16f)
            close()
            // Question mark
            moveTo(9f, 9.5f)
            curveTo(9f, 7.6f, 10.3f, 6.5f, 12f, 6.5f)
            curveTo(13.8f, 6.5f, 15f, 7.6f, 15f, 9.2f)
            curveTo(15f, 11.4f, 13f, 11.6f, 13f, 13.5f)
            horizontalLineTo(11f)
            curveTo(11f, 10.8f, 13f, 10.6f, 13f, 9.3f)
            curveTo(13f, 8.7f, 12.6f, 8.4f, 12f, 8.4f)
            curveTo(11.4f, 8.4f, 11f, 8.8f, 11f, 9.5f)
            close()
            moveTo(11f, 15f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
        }
    }

    private fun icon(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .apply { path(fill = SolidColor(Color.Black), pathBuilder = block) }
            .build()
}
