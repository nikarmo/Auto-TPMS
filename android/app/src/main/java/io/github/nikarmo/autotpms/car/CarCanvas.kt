package io.github.nikarmo.autotpms.car

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.view.Surface
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.core.content.edit
import io.github.nikarmo.autotpms.BuildConfig
import io.github.nikarmo.autotpms.draw.CarArt

/** What a screen draws behind the host's card. [area] is the part the host leaves uncovered, [dp] the pixels in a dp. */
interface Scene {
    fun draw(canvas: Canvas, area: RectF, dp: Float)
    fun tap(area: RectF, x: Float, y: Float) {}
}

/**
 * The drawing surface Android Auto lends to apps with a map. Main thread only.
 *
 * Whether a host lends it to an app like this one is up to the host. When it does not, [available] turns false and
 * the screens fall back to plain templates; after two sessions in a row that never got a surface, until the next
 * version of the app, they start with those.
 */
class CarCanvas(private val car: CarContext) : SurfaceCallback {
    private val prefs = car.getSharedPreferences("car", Context.MODE_PRIVATE)
    private val attemptsKey = "attempts_${BuildConfig.VERSION_CODE}"
    private var surface: Surface? = null
    private var hardware = true
    private var width = 0
    private var height = 0
    private var dp = 1f
    private val visible = Rect()

    var available = car.carAppApiLevel >= 7 && prefs.getInt(attemptsKey, 0) < 2
        private set
    var received = false
        private set

    var scene: Scene? = null
        set(value) {
            field = value
            draw()
        }

    fun open() {
        if (!available) return
        // Written at once: if the host answers with a crash, nothing later gets a chance to run.
        prefs.edit(commit = true) { putInt(attemptsKey, prefs.getInt(attemptsKey, 0) + 1) }
        runCatching { car.getCarService(AppManager::class.java).setSurfaceCallback(this) }.onFailure { giveUp() }
    }

    fun giveUp() {
        available = false
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        if (surfaceContainer.surface !== surface) {
            surface?.release()
            hardware = true
        }
        surface = surfaceContainer.surface
        resize(surfaceContainer.width, surfaceContainer.height, surfaceContainer.dpi)
        if (!received) prefs.edit { remove(attemptsKey) }
        received = true
        draw()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible.set(visibleArea)
        draw()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        // The host may already have handed over the next one.
        if (surfaceContainer.surface == null || surfaceContainer.surface === surface) surface = null
        surfaceContainer.surface?.release()
    }

    override fun onClick(x: Float, y: Float) {
        scene?.tap(area(), x, y)
    }

    internal fun resize(width: Int, height: Int, dpi: Int) {
        this.width = width
        this.height = height
        dp = dpi.coerceAtLeast(120) / 160f
    }

    private fun area(): RectF {
        val free = Rect(0, 0, width, height)
        if (!visible.isEmpty && !free.intersect(visible)) free.set(0, 0, width, height)
        val margin = (min(free.width(), free.height()) * 0.06f).coerceIn(8 * dp, 28 * dp)
        return RectF(free).apply { inset(margin, margin) }
    }

    private fun min(a: Int, b: Int) = if (a < b) a else b

    fun draw() {
        val target = surface?.takeIf { it.isValid && width > 0 && height > 0 } ?: return
        // A surface must stay with the kind of canvas it was first locked with.
        val canvas = lock(target) ?: return
        try {
            paint(canvas)
        } finally {
            runCatching { target.unlockCanvasAndPost(canvas) }
        }
    }

    private fun lock(target: Surface): Canvas? {
        if (hardware) runCatching { return target.lockHardwareCanvas() }.onFailure { hardware = false }
        return runCatching { target.lockCanvas(null) }.getOrNull()
    }

    internal fun paint(canvas: Canvas) {
        CarArt.background(canvas, width.toFloat(), height.toFloat())
        scene?.draw(canvas, area(), dp)
    }
}
