package io.github.nikarmo.autotpms.draw

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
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
class ArtColors(
    val ink: Int, val muted: Int, val grid: Int, val body: Int, val bodyEdge: Int, val glass: Int, val accent: Int,
    val ok: Int, val warning: Int, val critical: Int,
    /** Bright edges and the light end of the paint gradient on the car drawing. */
    val line: Int, val sheen: Int,
) {
    fun of(s: Severity) = when (s) {
        Severity.OK -> ok
        Severity.UNKNOWN -> muted
        Severity.WARNING -> warning
        Severity.CRITICAL -> critical
    }

    companion object {
        val Dark = ArtColors(
            0xFFF1F3F8.toInt(), 0xFF98A0AF.toInt(), 0xFF303540.toInt(), 0xFF20252F.toInt(), 0xFF4A5264.toInt(),
            0xFF35435C.toInt(), 0xFF8AB4F8.toInt(), 0xFF4CD08E.toInt(), 0xFFFBB315.toInt(), 0xFFFF6B68.toInt(),
            0xFFD5DEE8.toInt(), 0xFF6E7885.toInt(),
        )
        val Light = ArtColors(
            0xFF14171D.toInt(), 0xFF626A78.toInt(), 0xFFE1E4EB.toInt(), 0xFFF0F2F7.toInt(), 0xFFB4BBC9.toInt(),
            0xFFC5D3EA.toInt(), 0xFF1A66D0.toInt(), 0xFF12834C.toInt(), 0xFFB26A00.toInt(), 0xFFD0302F.toInt(),
            0xFF566070.toInt(), 0xFFFFFFFF.toInt(),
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
        w == Wheel.FL -> RectF(15f, 34f, 27f, 64f)
        w == Wheel.FR -> RectF(93f, 34f, 105f, 64f)
        w == Wheel.RL -> RectF(15f, 152f, 27f, 182f)
        w == Wheel.RR -> RectF(93f, 152f, 105f, 182f)
        else -> RectF(47f, 167f, 73f, 193f)
    }

    fun draw(canvas: Canvas, bounds: RectF, type: VehicleType, severities: Map<Wheel, Severity>, c: ArtColors) {
        val scale = min(bounds.width() / W, bounds.height() / H)
        canvas.save()
        canvas.translate(bounds.centerX() - W * scale / 2, bounds.centerY() - H * scale / 2)
        canvas.scale(scale, scale)
        val wheels = severities.filterKeys { it != Wheel.SPARE }
        if (type == VehicleType.CAR) {
            drawCar(canvas, c)
            wheels.forEach { (w, s) -> drawMarker(canvas, wheelRect(w, type), s, c) }
        } else {
            wheels.forEach { (w, s) -> drawWheel(canvas, wheelRect(w, type), s, c) }
            drawMotorcycle(canvas, c)
        }
        severities[Wheel.SPARE]?.let {
            val r = wheelRect(Wheel.SPARE, type)
            canvas.drawOval(r, paint(c.body))
            canvas.drawOval(r, paint(withAlpha(c.of(it), 70)))
            canvas.drawOval(r, paint(c.of(it), 2.4f))
            canvas.drawCircle(r.centerX(), r.centerY(), 5f, paint(c.of(it), 1.6f))
        }
        canvas.restore()
    }

    private fun drawWheel(canvas: Canvas, r: RectF, s: Severity, c: ArtColors) {
        val color = c.of(s)
        if (s >= Severity.WARNING) {
            canvas.drawRoundRect(RectF(r).apply { inset(-5f, -5f) }, 11f, 11f, paint(withAlpha(color, 60)))
        }
        canvas.drawRoundRect(r, 6f, 6f, paint(if (s == Severity.UNKNOWN) c.body else color))
        canvas.drawRoundRect(r, 6f, 6f, paint(color, 1.6f))
    }

    /** Arrow from the wheel towards its reading. The wheel itself only lights up when something is wrong. */
    private fun drawMarker(canvas: Canvas, r: RectF, s: Severity, c: ArtColors) {
        val color = c.of(s)
        if (s >= Severity.WARNING) {
            canvas.drawRoundRect(RectF(r).apply { inset(-4f, -4f) }, 9f, 9f, paint(withAlpha(color, 70)))
            canvas.drawRoundRect(r, 5f, 5f, paint(color))
        }
        val out = if (r.centerX() < W / 2) -1 else 1
        val x = W / 2 + out * 50f
        val arrow = Path().apply {
            moveTo(x + out * 10f, r.centerY())
            lineTo(x, r.centerY() - 6f)
            lineTo(x, r.centerY() + 6f)
            close()
        }
        canvas.drawPath(arrow, if (s == Severity.UNKNOWN) paint(color, 1.4f) else paint(color))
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

    private fun paintwork(top: Float, bottom: Float, c: ArtColors) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, top, 0f, bottom, c.sheen, c.body, Shader.TileMode.CLAMP)
    }

    private fun drawCar(canvas: Canvas, c: ArtColors) {
        // Faint on purpose: the shading should carry the shape, not the lines.
        val edge = paint(withAlpha(c.line, 95), 0.9f)
        val soft = paint(withAlpha(c.line, 45), 0.7f)
        val body = Path().apply {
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
        // Mirrors sit behind the body.
        mirrored(canvas, paint(c.bodyEdge)) {
            moveTo(21f, 76f); cubicTo(17f, 77f, 11f, 80f, 10f, 84f); cubicTo(10f, 87f, 14f, 87f, 21f, 82f); close()
        }
        canvas.drawPath(body, paint(c.body))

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
        canvas.clipPath(body)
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

        canvas.drawPath(body, paint(withAlpha(c.line, 105), 1f))
    }

    private fun drawMotorcycle(canvas: Canvas, c: ArtColors) {
        canvas.drawPath(Path().apply { moveTo(28f, 74f); quadTo(60f, 50f, 92f, 74f) }, paint(c.bodyEdge, 5f))
        val body = Path().apply {
            moveTo(60f, 48f); cubicTo(80f, 60f, 78f, 100f, 74f, 124f); cubicTo(72f, 150f, 70f, 172f, 60f, 180f)
            cubicTo(50f, 172f, 48f, 150f, 46f, 124f); cubicTo(42f, 100f, 40f, 60f, 60f, 48f); close()
        }
        canvas.drawPath(body, paint(c.body))
        canvas.drawPath(body, paint(c.bodyEdge, 1.6f))
        canvas.drawPath(Path().apply { moveTo(50f, 122f); quadTo(60f, 116f, 70f, 122f); lineTo(64f, 168f); quadTo(60f, 172f, 56f, 168f); close() }, paint(c.glass))
        canvas.drawLine(54f, 54f, 66f, 54f, paint(c.accent, 3f))
    }

    /** Square dashboard picture for the car screen: vehicle in the middle, a reading beside every wheel. */
    fun dashboard(size: Int, type: VehicleType, labels: List<WheelLabel>, c: ArtColors): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val u = size / 480f
        draw(canvas, RectF(140 * u, 10 * u, 340 * u, 470 * u), type, labels.associate { it.wheel to it.severity }, c)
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
        val pad = size * 0.04f
        draw(Canvas(bmp), RectF(pad, size * 0.15f, size - pad, size * 0.85f), window, range(listOf(window), listOf(target)), target, c, size / 220f)
        return bmp
    }
}
