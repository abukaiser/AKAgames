package com.akagames.app.games.hd

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A 3D screen given a new key (City Missions' next mission, a new Moto Rush ride) gets a new stage
 * drawing into a new SurfaceView, not the old view left showing the old stage's last frame. Needs
 * Filament for the computer; see [RenderCheckKit].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SurfaceKeyCheck {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class EmptyStage(context: Context) : FilamentStage(context) {
        override fun setUp() = Unit
        override fun update(frameTimeNanos: Long) = Unit
        override fun tearDown() = Unit
    }

    @Test
    fun aNewKeyGetsANewSurface() {
        assumeTrue(RenderCheckKit.jni != null)
        RenderCheckKit.load()
        var mission by mutableIntStateOf(1)
        val stages = ArrayList<EmptyStage>()
        // Held at "started", so the stages never begin their endless frame loop.
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.STARTED }
        }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                FilamentSurface(
                    key = mission,
                    create = { ctx -> EmptyStage(ctx).also { stages += it } },
                    onFailed = {},
                )
            }
        }
        compose.waitForIdle()
        assertEquals(1, stages.size)
        val first = stages[0].shownIn
        assertNotNull(first)
        mission = 2
        compose.waitForIdle()
        assertEquals(2, stages.size)
        val second = stages[1].shownIn
        assertNotNull("the new stage draws into a view", second)
        assertNotSame("the new stage has a view of its own", first, second)
        compose.activityRule.scenario.onActivity { it.setContentView(android.view.View(it)) }
        compose.waitForIdle()
    }

    /**
     * A stage that never gets a frame on screen (here: the view never gets a surface) gives up after
     * a few seconds, so the screen shows the classic drawing instead of staying black; and the same
     * kind of screen goes straight to the classic drawing after that.
     */
    @Test
    fun noFrameFallsBackToClassic() {
        assumeTrue(RenderCheckKit.jni != null)
        RenderCheckKit.load()
        Filament3D.forget()
        var round by mutableIntStateOf(1)
        val failedRounds = ArrayList<Int>()
        compose.setContent {
            val now = round
            FilamentSurface(
                key = now,
                create = { ctx -> EmptyStage(ctx) },
                onFailed = { failedRounds += now },
            )
        }
        compose.waitForIdle()
        assertEquals(listOf(1), failedRounds)
        assertEquals("no drawing surface", Filament3D.problem)
        assertTrue(Filament3D.graphicsNote(true).startsWith("3D stopped on a screen (no drawing surface)"))
        round = 2
        compose.waitForIdle()
        assertEquals(listOf(1, 2), failedRounds)
        compose.activityRule.scenario.onActivity { it.setContentView(android.view.View(it)) }
        compose.waitForIdle()
        Filament3D.forget()
    }
}
