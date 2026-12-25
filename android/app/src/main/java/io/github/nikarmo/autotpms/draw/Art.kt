package io.github.nikarmo.autotpms.draw

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ComposeShader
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
import io.github.nikarmo.autotpms.core.Config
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
    /** Vehicle: paint and its light end, windows, small parts, edges (drawn faintly) and the shadow underneath. */
    val body: Int, val sheen: Int, val glass: Int, val bodyEdge: Int, val line: Int, val shadow: Int,
    /** Strength of the light spilling from a wheel in trouble, 0-255, and the lip of the arch around it. */
    val glow: Int, val arch: Int,
    /** See [Config.bodyCover]. */
    val bodyCover: Int = Config().bodyCover,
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
            body = 0xFF20252F.toInt(), sheen = 0xFF6E7885.toInt(), glass = 0xFF35435C.toInt(), bodyEdge = 0xFF4A5264.toInt(),
            line = 0xFFD5DEE8.toInt(), shadow = 0x00000000, glow = 112, arch = 0xFF3B414C.toInt(),
        )
        val Light = ArtColors(
            ink = 0xFF14171D.toInt(), muted = 0xFF626A78.toInt(), grid = 0xFFE1E4EB.toInt(),
            ok = 0xFF12834C.toInt(), warning = 0xFFB26A00.toInt(), critical = 0xFFD0302F.toInt(), accent = 0xFF1A66D0.toInt(),
            body = 0xFFF0F2F7.toInt(), sheen = 0xFFFFFFFF.toInt(), glass = 0xFFC5D3EA.toInt(), bodyEdge = 0xFFB4BBC9.toInt(),
            line = 0xFF566070.toInt(), shadow = 0x4A8B98B0, glow = 64, arch = 0xFFC3C9D3.toInt(),
        )
    }
}

/** [quiet] marks a reading too old to be trusted. */
class WheelLabel(
    val wheel: Wheel, val name: String, val value: String, val detail: String, val severity: Severity, val quiet: Boolean = false,
)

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

/**
 * Background of the car pictures, clipping whatever comes on top. Android Auto may report day mode and still
 * put them on a dark surface, so they bring their own instead of guessing. Always pair it with [ArtColors.Dark].
 */
private fun panel(canvas: Canvas, size: Float, radius: Float = size * 0.07f) {
    canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, size, size), radius, radius, Path.Direction.CW) })
    canvas.drawPaint(Paint(Paint.DITHER_FLAG).apply {
        shader = RadialGradient(
            size / 2, 0f, size * 1.1f, intArrayOf(0xFF16233B.toInt(), 0xFF0D1626.toInt(), 0xFF070B12.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
    })
}

object VehicleArt {
    // Drawn on a 120 x 220 grid, scaled to fit.
    private const val W = 120f
    private const val H = 220f

    private fun wheelRect(w: Wheel, type: VehicleType) = when {
        type == VehicleType.MOTORCYCLE && w == Wheel.FL -> RectF(53f, 6f, 67f, 62f)
        type == VehicleType.MOTORCYCLE -> RectF(51f, 156f, 69f, 214f)
        w == Wheel.FL -> RectF(19f, 32.5f, 32.5f, 65.5f)
        w == Wheel.FR -> RectF(87.5f, 32.5f, 101f, 65.5f)
        w == Wheel.RL -> RectF(19f, 150.5f, 32.5f, 183.5f)
        w == Wheel.RR -> RectF(87.5f, 150.5f, 101f, 183.5f)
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
            light(canvas, x, y, radius, c.of(s), c.glow)
        }
    }

    /** A soft round light of [alpha] at its brightest. */
    fun light(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int, alpha: Int) =
        canvas.drawCircle(x, y, radius, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = RadialGradient(
                x, y, radius,
                intArrayOf(withAlpha(color, alpha), withAlpha(color, alpha * 2 / 5), withAlpha(color, alpha / 9), withAlpha(color, 0)),
                floatArrayOf(0f, 0.4f, 0.72f, 1f), Shader.TileMode.CLAMP,
            )
        })

    fun draw(canvas: Canvas, bounds: RectF, type: VehicleType, severities: Map<Wheel, Severity>, c: ArtColors) {
        val scale = scale(bounds)
        canvas.save()
        canvas.translate(bounds.centerX() - W * scale / 2, bounds.centerY() - H * scale / 2)
        canvas.scale(scale, scale)
        val wheels = severities.filterKeys { it != Wheel.SPARE }
        if (type == VehicleType.CAR) {
            drawShadow(canvas, c)
            // Wheels are hidden under the bodywork; one in trouble shines through it.
            val lit = wheels.filterValues { it >= Severity.WARNING }
            lit.forEach { (w, s) -> drawWheel(canvas, wheelRect(w, type), 2.8f, s, c) }
            if (lit.isEmpty()) drawCar(canvas, c) else drawCarOver(canvas, lit.keys.map { wheelRect(it, type) }, c)
        } else {
            wheels.forEach { (w, s) -> drawWheel(canvas, wheelRect(w, type), 5f, s, c) }
            drawMotorcycle(canvas, c)
        }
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
    private fun drawWheel(canvas: Canvas, r: RectF, corner: Float, s: Severity, c: ArtColors) {
        if (s >= Severity.WARNING) canvas.drawRoundRect(r, corner, corner, paint(c.of(s)).apply { maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawRoundRect(r, corner, corner, paint(if (s >= Severity.WARNING) c.of(s) else c.bodyEdge))
    }

    /** The car with its bodywork turned to tinted glass around [wheels], which stay underneath in their arches. */
    private fun drawCarOver(canvas: Canvas, wheels: List<RectF>, c: ArtColors) {
        val hole = withAlpha(0, 255 * (100 - c.bodyCover) / 100)
        canvas.saveLayer(null, null)
        drawCar(canvas, c)
        wheels.forEach { r ->
            canvas.save()
            canvas.translate(r.centerX(), r.centerY())
            canvas.scale(1f, r.height() / r.width() * 0.72f)
            val radius = r.width() * 2f
            canvas.drawCircle(0f, 0f, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    0f, 0f, radius, intArrayOf(hole, hole, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            })
            canvas.restore()
        }
        canvas.restore()
        // The lip of the wheel arch and the outline of the car lie on top of the light.
        canvas.save()
        canvas.clipPath(carBody)
        wheels.forEach { r ->
            val arch = RectF(r).apply { inset(-3.2f, -4f) }
            canvas.drawRoundRect(arch, 7f, 7f, paint(c.arch, 0.9f))
        }
        canvas.restore()
        canvas.drawPath(carBody, paint(withAlpha(c.line, 40), 0.8f))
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
        // Kept from under the car, where it would show through the bodywork above a lit wheel.
        canvas.clipOutPath(carBody)
        canvas.translate(0f, 4f)
        canvas.drawPath(carBody, paint(c.shadow).apply { maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL) })
        canvas.restore()
    }

    private fun paintwork(top: Float, bottom: Float, c: ArtColors) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, top, 0f, bottom, c.sheen, c.body, Shader.TileMode.CLAMP)
    }

    private fun drawCar(canvas: Canvas, c: ArtColors) {
        // Faint on purpose: the shading should carry the shape, not the lines.
        val edge = paint(withAlpha(c.line, 62), 0.7f)
        val soft = paint(withAlpha(c.line, 34), 0.6f)
        // Mirrors sit behind the body.
        mirrored(canvas, paint(c.bodyEdge)) {
            moveTo(21f, 76f); cubicTo(17f, 77f, 11f, 80f, 10f, 84f); cubicTo(10f, 87f, 14f, 87f, 21f, 82f); close()
        }
        canvas.drawPath(carBody, paint(c.body))

        // Bonnet: light runs along the windscreen edge and fades towards the nose. The rings are centred
        // so that the first one (radius 63) matches the curve of the glass.
        val alongGlass = RadialGradient(
            W / 2, 121f, 110f,
            intArrayOf(withAlpha(c.sheen, 150), withAlpha(c.sheen, 150), withAlpha(c.sheen, 65), withAlpha(c.sheen, 0)),
            floatArrayOf(0f, 63f / 110, 80f / 110, 1f), Shader.TileMode.CLAMP,
        )
        val towardsWings = LinearGradient(
            18f, 0f, 102f, 0f, intArrayOf(0, -0x1000000, -0x1000000, 0), floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.save()
        canvas.clipPath(carBody)
        canvas.drawRect(0f, 0f, W, 72f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = ComposeShader(alongGlass, towardsWings, PorterDuff.Mode.DST_IN)
        })
        canvas.restore()
        mirrored(canvas, soft) { moveTo(41f, 11f); cubicTo(35f, 22f, 31f, 36f, 29f, 58f) }

        // Glasshouse: windscreen, roof, rear window
        canvas.drawPath(Path().apply {
            moveTo(25f, 70f); quadTo(60f, 48f, 95f, 70f); lineTo(86f, 93f); quadTo(60f, 87f, 34f, 93f); close()
        }, paint(c.glass))
        canvas.drawPath(Path().apply { moveTo(23f, 70f); quadTo(60f, 46f, 97f, 70f) }, edge)
        val roof = Path().apply {
            moveTo(34f, 93f); quadTo(60f, 87f, 86f, 93f); lineTo(86f, 165f); quadTo(60f, 170f, 34f, 165f); close()
        }
        canvas.drawPath(roof, paintwork(88f, 160f, c))
        canvas.drawPath(roof, soft)
        canvas.drawPath(Path().apply {
            moveTo(34f, 165f); quadTo(60f, 170f, 86f, 165f); lineTo(86f, 192f); quadTo(60f, 198f, 34f, 192f); close()
        }, paint(c.glass))
        canvas.drawPath(Path().apply { moveTo(34f, 165f); quadTo(60f, 170f, 86f, 165f) }, edge)
        canvas.drawPath(Path().apply { moveTo(34f, 192f); quadTo(60f, 198f, 86f, 192f) }, edge)

        // Roof rails and side windows
        mirrored(canvas, paint(c.glass)) {
            moveTo(24.5f, 74f); lineTo(32f, 94f); lineTo(32f, 172f); lineTo(29f, 172f); cubicTo(25f, 150f, 24f, 110f, 24.5f, 74f); close()
        }
        mirrored(canvas, edge) { moveTo(23f, 70f); cubicTo(28f, 78f, 33f, 88f, 34f, 98f); lineTo(34f, 192f) }
        mirrored(canvas, edge) { moveTo(23f, 72f); cubicTo(22f, 110f, 23.5f, 148f, 29.5f, 173f) }

        canvas.drawPath(carBody, paint(withAlpha(c.line, 72), 0.8f))
    }

    private fun drawMotorcycle(canvas: Canvas, c: ArtColors) {
        canvas.drawPath(Path().apply { moveTo(28f, 74f); quadTo(60f, 50f, 92f, 74f) }, paint(c.bodyEdge, 5f))
        val body = Path().apply {
            moveTo(60f, 48f); cubicTo(80f, 60f, 78f, 100f, 74f, 124f); cubicTo(72f, 150f, 70f, 172f, 60f, 180f)
            cubicTo(50f, 172f, 48f, 150f, 46f, 124f); cubicTo(42f, 100f, 40f, 60f, 60f, 48f); close()
        }
        canvas.drawPath(body, paint(c.body))
        canvas.drawPath(body, paint(c.bodyEdge, 1.2f))
        canvas.drawPath(Path().apply { moveTo(50f, 122f); quadTo(60f, 116f, 70f, 122f); lineTo(64f, 168f); quadTo(60f, 172f, 56f, 168f); close() }, paint(c.glass))
        canvas.drawLine(54f, 54f, 66f, 54f, paint(c.accent, 3f))
    }

    /** Square dashboard picture for the car screen: vehicle in the middle, a reading beside every wheel. */
    fun dashboard(size: Int, type: VehicleType, name: String, labels: List<WheelLabel>, c: ArtColors): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val u = size / 480f
        panel(canvas, size.toFloat())
        val title = paint(c.ink).apply { typeface = bold; textSize = 36 * u }
        fit(title, name, 436 * u)
        canvas.drawText(name, 22 * u, 52 * u, title)
        val vehicle = RectF(140 * u, 74 * u, 340 * u, 462 * u)
        val severities = labels.associate { it.wheel to it.severity }
        glow(canvas, vehicle, type, severities, c, 280 * u)
        draw(canvas, vehicle, type, severities, c)
        labels.filter { it.wheel != Wheel.SPARE }.forEach { l ->
            val right = l.wheel == Wheel.FR || l.wheel == Wheel.RR || type == VehicleType.MOTORCYCLE
            val x = if (right) 458 * u else 22 * u
            val y = (if (l.wheel.isFront) 168 else 358) * u
            val align = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            val value = paint(if (l.severity >= Severity.WARNING) c.of(l.severity) else c.ink).apply {
                typeface = bold
                textSize = 58 * u
                textAlign = align
            }
            fit(value, l.value, 118 * u)
            canvas.drawText(l.value, x, y, value)
            canvas.drawText(l.detail, x, y + 36 * u, paint(c.muted).apply { textSize = 28 * u; textAlign = align })
        }
        return bmp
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
        panel(canvas, size.toFloat(), radius = size / 2f)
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
        canvas.drawCircle(mx, y(mark.kpa), 6 * u, paint(c.body))
        canvas.drawCircle(mx, y(mark.kpa), 4 * u, paint(c.accent))

        val time = DateFormat.getTimeInstance(DateFormat.SHORT)
        canvas.drawText(time.format(Date(window.from)), plot.left, bounds.bottom - 3 * u, label)
        label.textAlign = Paint.Align.RIGHT
        canvas.drawText(time.format(Date(window.to)), plot.right, bounds.bottom - 3 * u, label)
    }

    fun bitmap(size: Int, history: List<Sample>, target: Double, c: ArtColors): Bitmap? {
        val window = window(history) ?: return null
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pad = size * 0.07f
        val canvas = Canvas(bmp)
        panel(canvas, size.toFloat())
        draw(canvas, RectF(pad, size * 0.15f, size - pad, size * 0.85f), window, range(listOf(window), listOf(target)), target, c, size / 220f)
        return bmp
    }
}
