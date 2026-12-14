package com.akagames.app.games.moto.hd

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
    private const val BROKEN = "broken"
    private var checked: Boolean? = null

    /**
     * True once Filament's native libraries have loaded: never on a test JVM, nor on a phone that
     * lacks them, nor on one where an earlier start never reached its first frame (the app was
     * killed by the graphics driver), so that phone stays on the classic drawing. The marks are
     * written with commit(), so they are on disk before a crash could stop the app.
     */
    @SuppressLint("ApplySharedPref")
    fun available(context: Context): Boolean = checked ?: run {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(STARTING, false)) {
            prefs.edit().putBoolean(BROKEN, true).putBoolean(STARTING, false).commit()
        }
        val ok = Build.FINGERPRINT != "robolectric" && !prefs.getBoolean(BROKEN, false) && try {
            Filament.init()
            Gltfio.init()
            true
        } catch (t: Throwable) {
            false
        }
        checked = ok
        ok
    }

    /** Marks a start in progress; [started] clears it once a frame has been drawn. */
    @SuppressLint("ApplySharedPref")
    fun starting(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(STARTING, true).commit()
    }

    fun started(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(STARTING, false).apply()
    }
}

/**
 * One Filament engine drawing into one SurfaceView, a frame at a time on the main thread. Subclasses
 * build their scene in [setUp], move it in [update] and free what they made in [tearDown].
 *
 * If anything goes wrong, [failed] is set and drawing stops; the screen then falls back to the
 * classic renderer.
 */
internal abstract class FilamentStage(protected val context: Context) : UiHelper.RendererCallback, Choreographer.FrameCallback {
    val engine: Engine = Filament3D.backend?.let { Engine.create(it) } ?: Engine.create()
    protected val renderer: Renderer = engine.createRenderer()
    protected val scene: Scene = engine.createScene()
    protected val view: View = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    protected val camera: Camera = engine.createCamera(cameraEntity)

    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private var swapChain: SwapChain? = null
    private var surfaceView: SurfaceView? = null
    private var running = false
    private var ready = false
    private var destroyed = false
    private var drawn = false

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

    /** Called when the drawing area changes size. */
    protected open fun resized(width: Int, height: Int) = Unit

    fun attach(surface: SurfaceView) {
        surfaceView = surface
        uiHelper.renderCallback = this
        uiHelper.attachTo(surface)
    }

    fun resume() {
        if (running || destroyed) return
        running = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun pause() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    private fun fail(t: Throwable) {
        if (failed != null) return
        failed = t
        pause()
        onFailed?.invoke(t)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running || destroyed) return
        Choreographer.getInstance().postFrameCallback(this)
        val sc = swapChain ?: return
        if (!uiHelper.isReadyToRender) return
        try {
            if (!ready) {
                setUp()
                ready = true
            }
            update(frameTimeNanos)
            if (renderer.beginFrame(sc, frameTimeNanos)) {
                renderer.render(view)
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

    override fun onNativeWindowChanged(surface: Surface) {
        swapChain?.let { engine.destroySwapChain(it) }
        swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
        surfaceView?.display?.let { displayHelper.attach(renderer, it) }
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
        engine.destroy()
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
    val context = LocalContext.current
    val failedNow by rememberUpdatedState(onFailed)
    var broken by remember(key) { mutableStateOf(false) }
    val stage = remember(key) {
        try {
            val app = context.applicationContext ?: context
            Filament3D.starting(app)
            create(app)
        } catch (t: Throwable) {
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
    AndroidView(factory = { ctx -> SurfaceView(ctx).also { stage.attach(it) } }, modifier = modifier)
}
