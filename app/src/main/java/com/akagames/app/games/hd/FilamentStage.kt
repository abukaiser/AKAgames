package com.akagames.app.games.hd

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.akagames.app.BuildConfig
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.Gltfio
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Whether this device can draw with Google Filament. */
internal object Filament3D {
    /** For checks off the phone, which draw with a software Vulkan driver. */
    @VisibleForTesting
    internal var backend: Engine.Backend? = null

    private const val PREFS = "moto3d"
    private const val STARTING = "starting"
    /** The version of the app that 3D closed. (Up to 1.1.79 this was a plain yes under "broken", never cleared.) */
    private const val BROKEN = "broken_version"
    private var checked: Boolean? = null

    /**
     * True once Filament's native libraries have loaded: never on a test JVM, nor on a phone that
     * lacks them, nor on one where an earlier start never reached its first frame (the app was
     * killed by the graphics driver), so that phone stays on the classic drawing until the app is
     * updated. The marks are written with commit(), so they are on disk before a crash could stop the app.
     */
    @SuppressLint("ApplySharedPref")
    fun available(context: Context): Boolean = checked ?: run {
        val ok = !crashedBefore(context) && Build.FINGERPRINT != "robolectric" && try {
            Filament.init()
            Gltfio.init()
            true
        } catch (t: Throwable) {
            false
        }
        checked = ok
        ok
    }

    /**
     * True if starting 3D has closed this [version] of the app before. A new version tries once more:
     * it may bring a fix, and a phone wrongly marked is not left without 3D for good.
     */
    @VisibleForTesting
    @SuppressLint("ApplySharedPref")
    internal fun crashedBefore(context: Context, version: Int = BuildConfig.VERSION_CODE): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(STARTING, false)) {
            prefs.edit().putInt(BROKEN, version).putBoolean(STARTING, false).commit()
        }
        return prefs.getInt(BROKEN, 0) == version
    }

    /**
     * Marks a start in progress; [started] clears it once a frame has been drawn, or the start was
     * given up without a crash (the screen closed, or the player left the app while it was loading).
     */
    @SuppressLint("ApplySharedPref")
    fun starting(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(STARTING, true).commit()
    }

    fun started(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(STARTING, false).apply()
    }

    /** The kinds of 3D screen that failed since the app started: they show the classic drawing until it restarts. */
    private val gaveUp = HashSet<String>()

    /** Why 3D last stopped, for the Graphics setting; null while it has not. */
    var problem: String? = null
        private set

    internal fun report(stage: FilamentStage, why: String) {
        gaveUp += stage.kind
        problem = why
    }

    internal fun gaveUpOn(stage: FilamentStage) = stage.kind in gaveUp

    @VisibleForTesting
    internal fun forget() {
        gaveUp.clear()
        problem = null
    }

    /** The note under the Graphics setting: what 3D does, or why this phone is showing the classic drawing. */
    fun graphicsNote(hd: Boolean): String = when {
        !hd -> "Lighter drawing for older phones"
        problem != null -> "3D stopped on a screen ($problem): that screen uses the classic drawing until the app restarts"
        else -> "Full 3D with light and shadow"
    }
}

/**
 * The one Filament engine every 3D screen draws with. A screen that opens takes it before the one
 * it replaces lets go, and the engine is only shut down when no screen holds it: two engines on a
 * phone share one graphics connection, and shutting one down could leave the other drawing black.
 */
internal object SharedEngine {
    private var engine: Engine? = null
    private var users = 0

    fun take(): Engine {
        val e = engine ?: (Filament3D.backend?.let { Engine.create(it) } ?: Engine.create()).also { engine = it }
        users++
        return e
    }

    fun give(e: Engine) {
        if (e !== engine) return
        users--
        if (users == 0) {
            engine = null
            e.destroy()
        }
    }
}

/**
 * The shared Filament engine drawing into one TextureView, a frame at a time on the main thread. Subclasses
 * build their scene in [setUp], move it in [update] and free what they made in [tearDown].
 *
 * If anything goes wrong, [failed] is set and drawing stops; the screen then falls back to the
 * classic renderer.
 */
internal abstract class FilamentStage(protected val context: Context) : UiHelper.RendererCallback, Choreographer.FrameCallback {
    val engine: Engine = SharedEngine.take()
    protected val renderer: Renderer = engine.createRenderer()
    protected val scene: Scene = engine.createScene()
    protected val view: View = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    protected val camera: Camera = engine.createCamera(cameraEntity)

    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private var swapChain: SwapChain? = null
    private var surfaceView: TextureView? = null
    private var running = false
    private var ready = false
    private var destroyed = false
    private var drawn = false
    private var frames = 0
    private var skipped = 0
    /** When the stage last began waiting for its first frame; 0 once one is drawn. */
    private var waitingSince = 0L
    private var blackRows = 0
    private var rowsBack = 0
    private val main = Handler(Looper.getMainLooper())

    protected var width = 1
        private set
    protected var height = 1
        private set

    /** Set when drawing failed; the screen then shows the classic renderer instead. */
    var failed: Throwable? = null
        private set
    var onFailed: ((Throwable) -> Unit)? = null

    init {
        view.scene = scene
        view.camera = camera
    }

    /** Builds the scene. Called once, before the first frame. */
    protected abstract fun setUp()

    /** Moves the scene on for the frame at [frameTimeNanos]. */
    protected abstract fun update(frameTimeNanos: Long)

    /** Frees everything [setUp] made. */
    protected abstract fun tearDown()

    /** Views drawn over the main one this frame, each in its own part of the screen (mirrors, say). */
    protected open val overlays: List<View> get() = emptyList()

    /**
     * What a scene that is standing still shows (paused, say), or null while anything in it moves.
     * Once drawn it is left on the screen as it is, until this changes.
     */
    protected open val still: Any? get() = null
    private var stillAs: Any? = null
    private var stillFrames = 0

    /** Called when the drawing area changes size. */
    protected open fun resized(width: Int, height: Int) = Unit

    /** Which kind of 3D screen this is: one that failed shows the classic drawing until the app restarts. */
    internal open val kind: String get() = javaClass.name

    /** The view this stage draws into. For checks. */
    @VisibleForTesting
    internal val shownIn: TextureView? get() = surfaceView

    /**
     * Draws into [surface]. A TextureView is drawn in its place among the other views, so what
     * Filament draws is what shows: a SurfaceView is a separate layer behind the window, seen
     * through a hole the window must leave for it, and on some phones it stayed hidden.
     */
    fun attach(surface: TextureView) {
        surfaceView = surface
        uiHelper.renderCallback = this
        uiHelper.attachTo(surface)
    }

    fun resume() {
        if (running || destroyed) return
        running = true
        if (!drawn) Filament3D.starting(context)
        if (frames == 0) waitingSince = SystemClock.uptimeMillis()
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun pause() {
        // Android may close an app that is out of sight at any time: that says nothing about 3D.
        if (running && !drawn) Filament3D.started(context)
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    private fun fail(t: Throwable) {
        if (failed != null) return
        failed = t
        Filament3D.report(this, t.message ?: t.javaClass.simpleName)
        pause()
        onFailed?.invoke(t)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running || destroyed) return
        Choreographer.getInstance().postFrameCallback(this)
        if (waitingSince != 0L && SystemClock.uptimeMillis() - waitingSince > NO_FRAME_MS) {
            fail(IllegalStateException(noFrame()))
            return
        }
        val sc = swapChain ?: return
        if (!uiHelper.isReadyToRender) return
        try {
            if (!ready) {
                setUp()
                ready = true
                // Loading can take a while on a slow phone: the wait for a frame starts now.
                waitingSince = SystemClock.uptimeMillis()
            }
            val now = still
            if (now != stillAs) {
                stillAs = now
                stillFrames = 0
            }
            if (now != null && stillFrames >= STILL_FRAMES) return
            update(frameTimeNanos)
            if (!renderer.beginFrame(sc, frameTimeNanos)) {
                skipped++
            } else {
                renderer.render(view)
                for (v in overlays) renderer.render(v)
                frames++
                stillFrames++
                waitingSince = 0L
                if (frames == FIRST_LOOK || frames == SECOND_LOOK) lookForBlack()
                renderer.endFrame()
                if (!drawn) {
                    drawn = true
                    Filament3D.started(context)
                }
            }
        } catch (t: Throwable) {
            fail(t)
        }
    }

    /** Why no frame came, in a few words, for the Graphics setting. */
    private fun noFrame() = when {
        swapChain == null -> "no drawing surface"
        !uiHelper.isReadyToRender -> "surface not ready"
        !ready -> "scene not built"
        else -> "no frame drawn, $skipped skipped"
    }

    /**
     * Reads back two rows of the frame just drawn. A scene is never black from edge to edge, so if
     * both are, the phone's graphics driver is not showing what was drawn, and the screen falls back
     * to the classic drawing rather than stay black.
     */
    private fun lookForBlack() {
        blackRows = 0
        rowsBack = 0
        val w = width
        for (y in intArrayOf(height * 2 / 5, height * 3 / 5)) {
            val row = ByteBuffer.allocateDirect(w * 4).order(ByteOrder.nativeOrder())
            val back = Texture.PixelBufferDescriptor(row, Texture.Format.RGBA, Texture.Type.UBYTE, 1, 0, 0, w, main) {
                if (isBlack(row, w)) blackRows++
                if (++rowsBack == 2 && blackRows == 2 && !destroyed) fail(IllegalStateException("3D frames come out black"))
            }
            renderer.readPixels(0, y, w, 1, back)
        }
    }

    override fun onNativeWindowChanged(surface: Surface) {
        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags or SwapChainFlags.CONFIG_READABLE)
        surfaceView?.display?.let { displayHelper.attach(renderer, it) }
        stillFrames = 0
    }

    override fun onDetachedFromSurface() {
        displayHelper.detach()
        swapChain?.let {
            engine.destroySwapChain(it)
            engine.flushAndWait()
        }
        swapChain = null
    }

    override fun onResized(width: Int, height: Int) {
        stillFrames = 0
        this.width = width.coerceAtLeast(1)
        this.height = height.coerceAtLeast(1)
        view.viewport = Viewport(0, 0, this.width, this.height)
        resized(this.width, this.height)
    }

    /**
     * For checks off the phone: draws [frames] frames into an offscreen [w] × [h] image, calling
     * [before] ahead of each, and returns the last frame as RGBA rows from the bottom up.
     */
    @VisibleForTesting
    internal fun renderOffscreen(w: Int, h: Int, frames: Int, before: (Int) -> Unit = {}): ByteBuffer {
        val sc = engine.createSwapChain(w, h, SwapChainFlags.CONFIG_READABLE)
        onResized(w, h)
        if (!ready) {
            setUp()
            ready = true
        }
        val out = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        var t = 1_000_000_000L
        for (i in 0 until frames) {
            before(i)
            update(t)
            if (renderer.beginFrame(sc, t)) {
                renderer.render(view)
                for (v in overlays) renderer.render(v)
                if (i == frames - 1) {
                    renderer.readPixels(0, 0, w, h, Texture.PixelBufferDescriptor(out, Texture.Format.RGBA, Texture.Type.UBYTE))
                }
                renderer.endFrame()
            }
            engine.flushAndWait()
            t += 16_666_667L
        }
        engine.destroySwapChain(sc)
        engine.flushAndWait()
        return out
    }

    fun destroy() {
        if (destroyed) return
        pause()
        destroyed = true
        // Closed normally, so a start that never drew a frame was not a crash.
        Filament3D.started(context)
        uiHelper.detach()
        try {
            engine.flushAndWait()
            if (ready) tearDown()
        } catch (_: Throwable) {
        }
        displayHelper.detach()
        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = null
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        SharedEngine.give(engine)
    }

    companion object {
        /** The frames read back to check the picture is not black: about one and ten seconds in. */
        private const val FIRST_LOOK = 60
        private const val SECOND_LOOK = 600

        /** Frames drawn of a scene standing still before it is left alone: a second or so, for what settles or is still being loaded. */
        private const val STILL_FRAMES = 90

        /** How long to wait for the first frame before showing the classic drawing instead. */
        private const val NO_FRAME_MS = 4_000L

        /** True if every pixel of the RGBA [row], [w] wide, is black or nearly so. */
        @VisibleForTesting
        internal fun isBlack(row: ByteBuffer, w: Int): Boolean {
            for (i in 0 until w * 4) {
                if (i % 4 == 3) continue
                if ((row.get(i).toInt() and 0xFF) > 3) return false
            }
            return true
        }
    }
}

/**
 * Shows a [FilamentStage] made by [create]. Calls [onFailed] if Filament cannot start or later
 * fails to draw, so the caller can show something else instead.
 */
@Composable
internal fun <T : FilamentStage> FilamentSurface(
    key: Any?,
    create: (Context) -> T,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
    onStage: (T) -> Unit = {},
) {
    // A new key gets a new stage and a new TextureView for it: kept, the old view would stay tied
    // to the old stage, showing its last frame while the new one draws nowhere.
    key(key) {
        FilamentSurfaceFor(key, create, onFailed, modifier, onStage)
    }
}

@Composable
private fun <T : FilamentStage> FilamentSurfaceFor(
    key: Any?,
    create: (Context) -> T,
    onFailed: () -> Unit,
    modifier: Modifier,
    onStage: (T) -> Unit,
) {
    val context = LocalContext.current
    val failedNow by rememberUpdatedState(onFailed)
    var broken by remember(key) { mutableStateOf(false) }
    val stage = remember(key) {
        var started: Context? = null
        try {
            val app = context.applicationContext ?: context
            Filament3D.starting(app)
            started = app
            create(app).let { stage ->
                // Failed here before since the app started: straight to the classic drawing.
                // (Closing it clears the start mark.)
                if (Filament3D.gaveUpOn(stage)) {
                    stage.destroy()
                    null
                } else {
                    stage
                }
            }
        } catch (t: Throwable) {
            // It said no without closing the app: the next start may try again.
            started?.let(Filament3D::started)
            null
        }
    }
    if (stage == null || broken) {
        LaunchedEffect(key) { failedNow() }
        return
    }
    onStage(stage)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(stage, lifecycle) {
        stage.onFailed = { broken = true }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> stage.resume()
                Lifecycle.Event.ON_PAUSE -> stage.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) stage.resume()
        onDispose {
            lifecycle.removeObserver(observer)
            stage.destroy()
        }
    }
    AndroidView(factory = { ctx -> TextureView(ctx).also { stage.attach(it) } }, modifier = modifier)
}
