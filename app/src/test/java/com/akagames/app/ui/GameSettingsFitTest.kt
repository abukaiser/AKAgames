package com.akagames.app.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every choice name in a game's settings shows whole on a narrow phone with large text. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-port-xhdpi")
class GameSettingsFitTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun choiceNamesAreNeverCutOff() {
        RuntimeEnvironment.setFontScale(1.5f)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForTag("game_library")
            compose.openGameFromLibrary("hazari", grid = true)
            compose.waitForTag("hazari_home")
            compose.onNodeWithTag("hazari_settings").performClick()
            compose.waitForTag("hazari_priority")
            val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasAnyAncestor(hasTestTag("game_settings")), useUnmergedTree = true).fetchSemanticsNodes()
            val names = texts.map { node ->
                val name = node.config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()
                val layout = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!(layout)
                val r = layout.first()
                // Every letter is laid out, and within the width the text was given (a pixel of rounding aside).
                assertEquals("\"$name\" is cut off", name.length, r.getLineEnd(r.lineCount - 1))
                for (line in 0 until r.lineCount) assertTrue("\"$name\" is cut off", r.getLineRight(line) <= r.size.width + 1f)
                name
            }
            assertTrue("$names", names.containsAll(listOf("Normal", "No limit", "Counter-clockwise")))
        }
    }
}
