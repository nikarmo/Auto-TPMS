package io.github.nikarmo.autotpms.draw

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import io.github.nikarmo.autotpms.core.Sample
import io.github.nikarmo.autotpms.core.Severity
import io.github.nikarmo.autotpms.core.VehicleType
import io.github.nikarmo.autotpms.core.Wheel
import kotlin.math.max
import kotlin.math.min

/** Everything the wheel page says about one wheel, already formatted. */
class WheelInfo(
    val name: String, val value: String, val unit: String, val status: String, val severity: Severity,
    val target: String, val targetKpa: Double, val facts: List<Pair<String, String>>, val history: List<Sample>,
)

/**
 * The phone's pages redrawn for the car: large type, always dark, sized to whatever [RectF] the host leaves free.
 * [dp] is the number of pixels in a dp.
 */
object CarArt {
    private val c = ArtColors.Dark
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private fun text(color: Int, size: Float, align: Paint.Align = Paint.Align.LEFT, face: Typeface = Typeface.SANS_SERIF) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            textAlign = align
            typeface = face
        }

    private fun Canvas.fitted(value: String, x: Float, y: Float, width: Float, p: Paint) {
        val w = p.measureText(value)
        if (w > width) p.textSize *= width / w
        drawText(value, x, y, p)
    }

    /** The same navy light sinking into black as on the phone's pages. */
    fun background(canvas: Canvas, width: Float, height: Float) = canvas.drawPaint(Paint(Paint.DITHER_FLAG).apply {
        shader = RadialGradient(
            width / 2, 0f, max(height, width * 0.6f), intArrayOf(0xFF15223A.toInt(), 0xFF0B1423.toInt(), Color.BLACK),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
    })

    private fun compact(area: RectF, dp: Float) = min(area.height(), area.width()) < 170 * dp
    private fun isRight(w: Wheel, type: VehicleType) = w == Wheel.FR || w == Wheel.RR || type == VehicleType.MOTORCYCLE
    private fun severityColor(l: WheelLabel) = when {
        l.severity >= Severity.WARNING -> c.of(l.severity)
        l.quiet -> c.muted
        else -> c.ink
    }

    /** Where the vehicle goes: in the middle of what its name at the top and the spare's reading leave free. */
    private fun vehicle(area: RectF, spare: Boolean): RectF {
        val above = 0.17f
        val below = if (spare) 0.13f else 0f
        val h = min(area.height() * 0.96f / (1 + above + below), area.width() * 0.95f)
        val top = (area.top + h * above + area.bottom - h * (1 + below)) / 2
        return RectF(area.centerX() - h * 0.3f, top, area.centerX() + h * 0.3f, top + h)
    }

    /** The vehicle under its [name], with a reading beside every wheel. Where it would get too small, just the readings. */
    fun monitor(canvas: Canvas, area: RectF, type: VehicleType, name: String, labels: List<WheelLabel>, dp: Float, bodyCover: Int) {
        val wheels = labels.filter { it.wheel != Wheel.SPARE }
        if (wheels.isNotEmpty() && compact(area, dp)) return readings(canvas, area, type, wheels)
        val spare = labels.find { it.wheel == Wheel.SPARE }
        val vehicle = vehicle(area, spare != null)
        val h = vehicle.height()
        val half = min(area.width(), h * 1.2f) / 2
        val x = area.centerX()
        val top = vehicle.top
        val severities = labels.associate { it.wheel to it.severity }
        VehicleArt.glow(canvas, vehicle, type, severities, c, h * 1.15f)
        VehicleArt.draw(canvas, vehicle, type, severities, c.copy(bodyCover = bodyCover))
        val size = h * 0.14f
        // At the very top and flush with the readings on the left, like the title of a page on the phone.
        canvas.fitted(name, x - half, area.top + h * 0.075f, half * 2, text(c.ink, h * 0.1f, face = Typeface.DEFAULT_BOLD))
        wheels.forEach {
            val right = isRight(it.wheel, type)
            val align = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            reading(canvas, it, if (right) x + half else x - half, top + h * VehicleArt.wheelY(it.wheel, type), half - h * 0.24f, size, align)
        }
        if (spare != null) canvas.fitted(
            listOf(spare.name, spare.value, spare.detail).filter { it.isNotEmpty() }.joinToString("  "),
            x, top + h * 1.12f, area.width(), text(severityColor(spare), size * 0.45f, Paint.Align.CENTER, medium),
        )
    }

    private fun reading(canvas: Canvas, l: WheelLabel, x: Float, y: Float, width: Float, size: Float, align: Paint.Align) {
        canvas.fitted(l.value, x, y + size * 0.1f, width, text(severityColor(l), size, align, medium))
        canvas.fitted(l.detail, x, y + size * 0.64f, width, text(c.muted, size * 0.42f, align))
    }

    private fun readings(canvas: Canvas, area: RectF, type: VehicleType, wheels: List<WheelLabel>) {
        val columns = if (type == VehicleType.CAR) 2 else 1
        val size = min(area.height() * 0.26f, area.width() * 0.17f)
        wheels.forEach {
            val column = if (columns == 2 && isRight(it.wheel, type)) 1 else 0
            val x = area.left + area.width() * (column + 0.5f) / columns
            val y = area.top + area.height() * (if (it.wheel.isFront) 0.25f else 0.75f)
            reading(canvas, it, x, y, area.width() / columns * 0.9f, size, Paint.Align.CENTER)
        }
    }

    /** Which wheel a tap on [monitor] is meant for: the nearest one. */
    fun wheelAt(area: RectF, type: VehicleType, spare: Boolean, x: Float, y: Float): Wheel? = when {
        !area.contains(x, y) -> null
        y < vehicle(area, spare).centerY() -> if (type == VehicleType.CAR && x > area.centerX()) Wheel.FR else Wheel.FL
        else -> if (type == VehicleType.CAR && x > area.centerX()) Wheel.RR else Wheel.RL
    }

    /** One wheel: the reading, what it means, its history and the remaining facts. */
    fun wheel(canvas: Canvas, area: RectF, info: WheelInfo, dp: Float) {
        val big = min(area.height() * 0.2f, area.width() * 0.26f)
        val small = max(big * 0.24f, 14 * dp)
        val tint = if (info.severity >= Severity.WARNING) c.of(info.severity) else c.ink
        if (info.severity >= Severity.WARNING) {
            VehicleArt.light(canvas, area.left + big, area.top + big, min(area.width(), area.height()) * 0.9f, tint, c.glow * 2 / 3)
        }
        var y = area.top + small
        canvas.fitted(info.name, area.left, y, area.width(), text(c.muted, small * 1.15f))
        y += big * 0.95f
        val value = text(tint, big, face = medium)
        canvas.drawText(info.value, area.left, y, value)
        canvas.drawText(info.unit, area.left + value.measureText(info.value) + big * 0.14f, y, text(c.muted, big * 0.32f))
        y += small * 2.1f
        canvas.fitted(info.status, area.left, y, area.width(), text(c.of(info.severity), small * 1.25f, face = medium))

        val bottom = area.bottom - small * 3.1f
        y += small * 1.9f
        val window = TrendArt.window(info.history)
        if (window != null && bottom - y > small * 4) {
            canvas.fitted("--- ${info.target}", area.right, y, area.width(), text(c.muted, small * 0.85f, Paint.Align.RIGHT))
            TrendArt.draw(
                canvas, RectF(area.left, y + small * 0.4f, area.right, bottom), window,
                TrendArt.range(listOf(window), listOf(info.targetKpa)), info.targetKpa, c, small * 0.85f / 11,
            )
        }
        // One size for all columns, set by the longest text.
        val column = area.width() / info.facts.size
        val label = text(c.muted, small * 0.85f)
        val fact = text(c.ink, small * 1.1f, face = medium)
        val fit = min(1f, column * 0.92f / info.facts.maxOf { max(label.measureText(it.first), fact.measureText(it.second)) })
        label.textSize *= fit
        fact.textSize *= fit
        info.facts.forEachIndexed { i, (name, value) ->
            canvas.drawText(name, area.left + i * column, area.bottom - small * 1.5f, label)
            canvas.drawText(value, area.left + i * column, area.bottom - small * 0.2f, fact)
        }
    }
}
