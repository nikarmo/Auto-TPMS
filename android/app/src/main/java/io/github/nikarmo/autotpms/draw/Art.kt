package io.github.nikarmo.autotpms.draw

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import io.github.nikarmo.autotpms.core.Sample
import io.github.nikarmo.autotpms.core.Severity
import io.github.nikarmo.autotpms.core.VehicleType
import io.github.nikarmo.autotpms.core.Wheel
import java.text.DateFormat
import java.util.Date
import kotlin.math.max
import kotlin.math.min

/** Colours used by the drawings, which are shared by the phone (Compose) and the car (bitmaps). */
data class ArtColors(
    val ink: Int, val muted: Int, val grid: Int, val ok: Int, val warning: Int, val critical: Int, val accent: Int,
    /** Vehicle: paint from nose to tail, windows, tyres, faint edges, lamps and the shadow underneath. */
    val paintTop: Int, val paintBottom: Int, val glass: Int, val tyre: Int, val edge: Int,
    val headlamp: Int, val tailLamp: Int, val shadow: Int,
    /** Strength of the light spilling from a wheel in trouble, 0-255. */
    val glow: Int,
) {
    fun of(s: Severity) = when (s) {
        Severity.OK -> ok
        Severity.UNKNOWN -> muted
        Severity.WARNING -> warning
        Severity.CRITICAL -> critical
    }

    companion object {
        val Dark = ArtColors(
            ink = 0xFFF1F3F8.toInt(), muted = 0xFF98A0AF.toInt(), grid = 0xFF303540.toInt(),
            ok = 0xFF4CD08E.toInt(), warning = 0xFFFBB315.toInt(), critical = 0xFFFF6B68.toInt(), accent = 0xFF8AB4F8.toInt(),
            paintTop = 0xFF303949.toInt(), paintBottom = 0xFF1A202B.toInt(), glass = 0xFF0A0E15.toInt(), tyre = 0xFF343C4A.toInt(),
            edge = 0x48AAB6C8, headlamp = 0xFF64718A.toInt(), tailLamp = 0xFF7A373B.toInt(), shadow = 0x00000000, glow = 112,
        )
        val Light = ArtColors(
            ink = 0xFF14171D.toInt(), muted = 0xFF626A78.toInt(), grid = 0xFFE1E4EB.toInt(),
            ok = 0xFF12834C.toInt(), warning = 0xFFB26A00.toInt(), critical = 0xFFD0302F.toInt(), accent = 0xFF1A66D0.toInt(),
            paintTop = 0xFFFFFFFF.toInt(), paintBottom = 0xFFE7EAF1.toInt(), glass = 0xFFAFBCD0.toInt(), tyre = 0xFFB9C1CE.toInt(),
            edge = 0x487C889C, headlamp = 0xFFC3CDDC.toInt(), tailLamp = 0xFFD99A9A.toInt(), shadow = 0x4A8B98B0, glow = 64,
        )
    }
}

class WheelLabel(val wheel: Wheel, val value: String, val detail: String, val severity: Severity)

private val bold = Typeface.create("sans-serif", Typeface.BOLD)

private fun paint(color: Int, stroke: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    if (stroke > 0) {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
}

private fun withAlpha(color: Int, alpha: Int) = (color and 0xFFFFFF) or (alpha shl 24)

object VehicleArt {
    // Drawn on a 120 x 220 grid, scaled to fit.
    private const val W = 120f
    private const val H = 220f

    private fun wheelRect(w: Wheel, type: VehicleType) = when {
        type == VehicleType.MOTORCYCLE && w == Wheel.FL -> RectF(53f, 6f, 67f, 62f)
        type == VehicleType.MOTORCYCLE -> RectF(51f, 156f, 69f, 214f)
        w == Wheel.FL -> RectF(12f, 35f, 24f, 66f)
        w == Wheel.FR -> RectF(96f, 35f, 108f, 66f)
        w == Wheel.RL -> RectF(12f, 151f, 24f, 182f)
        w == Wheel.RR -> RectF(96f, 151f, 108f, 182f)
        else -> RectF(47f, 167f, 73f, 193f)
    }

    private fun scale(b: RectF) = min(b.width() / W, b.height() / H)

    /** Middle of a wheel's height as a fraction of the picture's height, for placing its reading beside it. */
    fun wheelY(w: Wheel, type: VehicleType) = wheelRect(w, type).centerY() / H

    /**
     * Light spilling from every wheel in trouble, meant to go under the vehicle drawn into the same [bounds].
     * Nothing is drawn while all is well.
     */
    fun glow(canvas: Canvas, bounds: RectF, type: VehicleType, severities: Map<Wheel, Severity>, c: ArtColors, radius: Float) {
        val k = scale(bounds)
        severities.filterValues { it >= Severity.WARNING }.forEach { (w, s) ->
            val r = wheelRect(w, type)
            val x = bounds.centerX() + (r.centerX() - W / 2) * k
            val y = bounds.centerY() + (r.centerY() - H / 2) * k
            val color = c.of(s)
            canvas.drawCircle(x, y, radius, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                shader = RadialGradient(
                    x, y, radius,
                    intArrayOf(withAlpha(color, c.glow), withAlpha(color, c.glow * 2 / 5), withAlpha(color, c.glow / 9), withAlpha(color, 0)),
                    floatArrayOf(0f, 0.4f, 0.72f, 1f), Shader.TileMode.CLAMP,
                )
            })
        }
    }

    fun draw(canvas: Canvas, bounds: RectF, type: VehicleType, severities: Map<Wheel, Severity>, c: ArtColors) {
        val scale = scale(bounds)
        canvas.save()
        canvas.translate(bounds.centerX() - W * scale / 2, bounds.centerY() - H * scale / 2)
        canvas.scale(scale, scale)
        if (type == VehicleType.CAR) drawShadow(canvas, c)
        severities.filterKeys { it != Wheel.SPARE }.forEach { (w, s) -> drawWheel(canvas, wheelRect(w, type), s, c) }
        if (type == VehicleType.CAR) drawCar(canvas, c) else drawMotorcycle(canvas, c)
        severities[Wheel.SPARE]?.let {
            val r = wheelRect(Wheel.SPARE, type)
            val color = if (it >= Severity.WARNING) c.of(it) else c.muted
            canvas.drawOval(r, paint(withAlpha(color, 50)))
            canvas.drawOval(r, paint(color, 2f))
            canvas.drawCircle(r.centerX(), r.centerY(), 5f, paint(color, 1.4f))
        }
        canvas.restore()
    }

    /** A plain tyre that lights up only when something is wrong. */
    private fun drawWheel(canvas: Canvas, r: RectF, s: Severity, c: ArtColors) {
        if (s >= Severity.WARNING) canvas.drawRoundRect(r, 5f, 5f, paint(c.of(s)).apply { maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawRoundRect(r, 5f, 5f, paint(if (s >= Severity.WARNING) c.of(s) else c.tyre))
    }

    /** Draws [path] and its mirror image across the car's centre line. */
    private fun mirrored(canvas: Canvas, p: Paint, path: Path.() -> Unit) {
        val half = Path().apply(path)
        canvas.drawPath(half, p)
        canvas.save()
        canvas.scale(-1f, 1f, W / 2, 0f)
        canvas.drawPath(half, p)
        canvas.restore()
    }

    private val carBody = Path().apply {
        moveTo(42f, 8f)
        quadTo(60f, 6.5f, 78f, 8f)
        cubicTo(90f, 12f, 100f, 19f, 102.5f, 29f)
        cubicTo(105f, 42f, 103.5f, 58f, 103f, 74f)
        cubicTo(102.5f, 100f, 102.5f, 120f, 103f, 142f)
        cubicTo(104.5f, 155f, 104.5f, 166f, 103f, 176f)
        cubicTo(100.5f, 188f, 97f, 197f, 93f, 204f)
        quadTo(60f, 216f, 27f, 204f)
        cubicTo(23f, 197f, 19.5f, 188f, 17f, 176f)
        cubicTo(15.5f, 166f, 15.5f, 155f, 17f, 142f)
        cubicTo(17.5f, 120f, 17.5f, 100f, 17f, 74f)
        cubicTo(16.5f, 58f, 15f, 42f, 17.5f, 29f)
        cubicTo(20f, 19f, 30f, 12f, 42f, 8f)
        close()
    }

    private fun drawShadow(canvas: Canvas, c: ArtColors) {
        if (c.shadow ushr 24 == 0) return
        canvas.save()
        canvas.translate(0f, 4f)
        canvas.drawPath(carBody, paint(c.shadow).apply { maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL) })
        canvas.restore()
    }

    /** Matte and nearly without lines: paint against dark windows is what makes the shape. */
    private fun drawCar(canvas: Canvas, c: ArtColors) {
        // Mirrors sit behind the body.
        mirrored(canvas, paint(c.tyre)) {
            moveTo(21f, 76f); cubicTo(16f, 77f, 10f, 80f, 9f, 84f); cubicTo(10f, 87f, 14f, 86f, 21f, 82f); close()
        }
        canvas.drawPath(carBody, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, 8f, 0f, 210f, c.paintTop, c.paintBottom, Shader.TileMode.CLAMP)
        })
        canvas.drawPath(carBody, paint(c.edge, 0.6f))
        mirrored(canvas, paint(withAlpha(c.edge, 34), 0.6f)) { moveTo(41f, 11f); cubicTo(35f, 22f, 31f, 36f, 29f, 58f) }

        canvas.drawPath(Path().apply {
            moveTo(25f, 70f); quadTo(60f, 48f, 95f, 70f); lineTo(86f, 93f); quadTo(60f, 87f, 34f, 93f); close()
            moveTo(34f, 165f); quadTo(60f, 170f, 86f, 165f); lineTo(84f, 190f); quadTo(60f, 196f, 36f, 190f); close()
        }, paint(c.glass))
        mirrored(canvas, paint(c.glass)) {
            moveTo(24.5f, 74f); lineTo(32f, 94f); lineTo(32f, 172f); lineTo(29f, 172f); cubicTo(25f, 150f, 24f, 110f, 24.5f, 74f); close()
        }
        mirrored(canvas, paint(c.headlamp)) {
            moveTo(22.5f, 27f); cubicTo(25.5f, 19.5f, 31f, 15f, 38f, 12f); lineTo(36f, 15f); cubicTo(31f, 17.5f, 27f, 21f, 24.5f, 26f); close()
        }
        mirrored(canvas, paint(c.tailLamp)) {
            moveTo(27f, 201f); cubicTo(31f, 204.5f, 37f, 206f, 43f, 207f); lineTo(43f, 205f); cubicTo(38f, 204f, 33f, 202.5f, 28.5f, 199.5f); close()
        }
    }

    private fun drawMotorcycle(canvas: Canvas, c: ArtColors) {
        canvas.drawPath(Path().apply { moveTo(28f, 74f); quadTo(60f, 50f, 92f, 74f) }, paint(c.tyre, 5f))
        val body = Path().apply {
            moveTo(60f, 48f); cubicTo(80f, 60f, 78f, 100f, 74f, 124f); cubicTo(72f, 150f, 70f, 172f, 60f, 180f)
            cubicTo(50f, 172f, 48f, 150f, 46f, 124f); cubicTo(42f, 100f, 40f, 60f, 60f, 48f); close()
        }
        canvas.drawPath(body, paint(c.paintTop))
        canvas.drawPath(body, paint(c.edge, 0.8f))
        canvas.drawPath(Path().apply { moveTo(50f, 122f); quadTo(60f, 116f, 70f, 122f); lineTo(64f, 168f); quadTo(60f, 172f, 56f, 168f); close() }, paint(c.glass))
        canvas.drawLine(54f, 54f, 66f, 54f, paint(c.headlamp, 3f))
    }

    /** Square dashboard picture for the car screen: vehicle in the middle, a reading beside every wheel. */
    fun dashboard(size: Int, type: VehicleType, labels: List<WheelLabel>, c: ArtColors): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val u = size / 480f
        val vehicle = RectF(140 * u, 10 * u, 340 * u, 470 * u)
        val severities = labels.associate { it.wheel to it.severity }
        if (severities.values.any { it >= Severity.WARNING }) {
            glow(canvas, vehicle, type, severities, c, 250 * u)
            // The glow has to die out before the edge of the picture, or the bitmap shows as a square.
            feather(canvas, size.toFloat(), 110 * u)
        }
        draw(canvas, vehicle, type, severities, c)
        labels.filter { it.wheel != Wheel.SPARE }.forEach { l ->
            val right = l.wheel == Wheel.FR || l.wheel == Wheel.RR || type == VehicleType.MOTORCYCLE
            val x = if (right) 478 * u else 2 * u
            val y = (if (l.wheel.isFront) 128 else 340) * u
            val align = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            val value = paint(if (l.severity >= Severity.WARNING) c.of(l.severity) else c.ink).apply {
                typeface = bold
                textSize = 58 * u
                textAlign = align
            }
            fit(value, l.value, 134 * u)
            canvas.drawText(l.value, x, y, value)
            canvas.drawText(l.detail, x, y + 36 * u, paint(c.muted).apply { textSize = 28 * u; textAlign = align })
        }
        return bmp
    }

    private fun feather(canvas: Canvas, size: Float, margin: Float) {
        val stops = floatArrayOf(0f, margin / size, 1 - margin / size, 1f)
        val mask = intArrayOf(0, -0x1000000, -0x1000000, 0)
        listOf(size to 0f, 0f to size).forEach { (x, y) ->
            canvas.drawRect(0f, 0f, size, size, Paint().apply {
                shader = LinearGradient(0f, 0f, x, y, mask, stops, Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            })
        }
    }

    private fun fit(p: Paint, text: String, width: Float) {
        val w = p.measureText(text)
        if (w > width) p.textSize *= width / w
    }

    /** Ring gauge for one wheel; the tick marks the recommended pressure. */
    fun gauge(size: Int, value: String, unit: String, kpa: Double?, target: Double, severity: Severity, c: ArtColors): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val u = size / 100f
        val r = RectF(9 * u, 9 * u, 91 * u, 91 * u)
        fun sweep(k: Double) = (k / (target * 1.5) * 270).coerceIn(0.0, 270.0).toFloat()
        canvas.drawArc(r, 135f, 270f, false, paint(c.grid, 9 * u))
        if (kpa != null && kpa > 0) canvas.drawArc(r, 135f, sweep(kpa), false, paint(c.of(severity), 9 * u))
        canvas.save()
        canvas.rotate(135f + sweep(target), 50 * u, 50 * u)
        canvas.drawLine(84 * u, 50 * u, 98 * u, 50 * u, paint(c.ink, 2.5f * u))
        canvas.restore()
        val text = paint(c.ink).apply { typeface = bold; textSize = 27 * u; textAlign = Paint.Align.CENTER }
        fit(text, value, 60 * u)
        canvas.drawText(value, 50 * u, 58 * u, text)
        canvas.drawText(unit, 50 * u, 74 * u, paint(c.muted).apply { textSize = 12 * u; textAlign = Paint.Align.CENTER })
        return bmp
    }
}

/** Pressure over time for one wheel: a single line, the recommended pressure as a dashed reference. */
object TrendArt {
    private const val SPAN_MS = 3 * 3_600_000L
    private const val GAP_MS = 45 * 60_000L

    class Window(val from: Long, val to: Long, val samples: List<Sample>)

    /** Last three hours of driving, or less when there is less to show. */
    fun window(history: List<Sample>): Window? {
        val end = history.lastOrNull()?.time ?: return null
        val samples = history.filter { it.time >= end - SPAN_MS }
        return Window(min(samples.first().time, end - 60_000), end, samples)
    }

    /** Common scale, so that wheels drawn next to each other can be compared. */
    fun range(windows: List<Window>, targets: List<Double>): ClosedFloatingPointRange<Double> {
        val all = windows.flatMap { w -> w.samples.map { it.kpa } } + targets
        val lo = all.min()
        val hi = all.max()
        val pad = max((hi - lo) * 0.12, 8.0)
        return (lo - pad).coerceAtLeast(0.0)..(hi + pad)
    }

    fun draw(
        canvas: Canvas, bounds: RectF, window: Window, range: ClosedFloatingPointRange<Double>, target: Double,
        c: ArtColors, u: Float, selected: Sample? = null,
    ) {
        val label = paint(c.muted).apply { textSize = 11 * u }
        val plot = RectF(bounds.left, bounds.top + 6 * u, bounds.right, bounds.bottom - 18 * u)
        fun x(t: Long) = plot.left + (t - window.from).toFloat() / (window.to - window.from) * plot.width()
        fun y(k: Double) = plot.bottom - ((k - range.start) / (range.endInclusive - range.start)).toFloat() * plot.height()

        canvas.drawLine(plot.left, plot.bottom, plot.right, plot.bottom, paint(c.grid, u))
        canvas.drawLine(plot.left, y(target), plot.right, y(target), paint(c.muted, u).apply {
            strokeCap = Paint.Cap.BUTT
            pathEffect = DashPathEffect(floatArrayOf(4 * u, 4 * u), 0f)
        })

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, plot.top, 0f, plot.bottom, withAlpha(c.accent, 56), withAlpha(c.accent, 0), Shader.TileMode.CLAMP)
        }
        // Silence longer than GAP_MS is left blank instead of being bridged with an invented line.
        val runs = mutableListOf<MutableList<Sample>>()
        window.samples.forEach { s ->
            if (runs.isEmpty() || s.time - runs.last().last().time > GAP_MS) runs += mutableListOf(s) else runs.last() += s
        }
        runs.forEach { run ->
            val line = Path()
            run.forEachIndexed { i, s -> if (i == 0) line.moveTo(x(s.time), y(s.kpa)) else line.lineTo(x(s.time), y(s.kpa)) }
            canvas.drawPath(Path(line).apply { lineTo(x(run.last().time), plot.bottom); lineTo(x(run.first().time), plot.bottom); close() }, fill)
            canvas.drawPath(line, paint(c.accent, 2 * u))
        }
        val mark = selected ?: window.samples.last()
        if (selected != null) canvas.drawLine(x(mark.time), plot.top, x(mark.time), plot.bottom, paint(c.muted, u))
        val mx = x(mark.time).coerceIn(plot.left + 5 * u, plot.right - 5 * u)
        canvas.drawCircle(mx, y(mark.kpa), 6 * u, paint(c.paintBottom))
        canvas.drawCircle(mx, y(mark.kpa), 4 * u, paint(c.accent))

        val time = DateFormat.getTimeInstance(DateFormat.SHORT)
        canvas.drawText(time.format(Date(window.from)), plot.left, bounds.bottom - 3 * u, label)
        label.textAlign = Paint.Align.RIGHT
        canvas.drawText(time.format(Date(window.to)), plot.right, bounds.bottom - 3 * u, label)
    }

    fun bitmap(size: Int, history: List<Sample>, target: Double, c: ArtColors): Bitmap? {
        val window = window(history) ?: return null
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pad = size * 0.04f
        draw(Canvas(bmp), RectF(pad, size * 0.15f, size - pad, size * 0.85f), window, range(listOf(window), listOf(target)), target, c, size / 220f)
        return bmp
    }
}
