package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Upgraded dynamic vector speedometer matching Bakır & all 7 themes:
 * - STYLE_ARC     : Brushed-metal circular dial (0-240 km/s), glow bezel, redline 200-240, live needle
 * - STYLE_CHEVRON : Angular M-style chevron speed gauge
 * - STYLE_LINEAR  : Top bar digital speed readout + segmented glowing bar (0..240 km/s)
 */
class SpeedometerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var speedKmh: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 240f)
            invalidate()
        }

    var compass: String = "K"
        set(value) {
            field = value
            invalidate()
        }

    var accentColor: Int = Color.parseColor("#E59348")
        set(value) {
            field = value
            invalidate()
        }

    var accentBrightColor: Int = Color.parseColor("#FFD29B")
        set(value) {
            field = value
            invalidate()
        }

    var secondaryColor: Int = Color.parseColor("#38BDF8")
        set(value) {
            field = value
            invalidate()
        }

    var trackColor: Int = Color.parseColor("#3E2212")
        set(value) {
            field = value
            invalidate()
        }

    var labelColor: Int = Color.parseColor("#F5EBE0")
        set(value) {
            field = value
            invalidate()
        }

    var unitColor: Int = Color.parseColor("#D4B89B")
        set(value) {
            field = value
            invalidate()
        }

    var watermarkMode: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var style: Int = STYLE_ARC
        set(value) {
            field = value
            invalidate()
        }

    private val bgArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fgArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F5EBE0")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val speedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D4B89B")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        when (style) {
            STYLE_LINEAR -> drawLinear(canvas)
            STYLE_CHEVRON -> drawChevron(canvas)
            else -> drawArc(canvas)
        }
    }

    private fun drawArc(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val size = min(w, h)
        if (size < 20f) return
        val cx = w / 2f
        val cy = h / 2f
        val outerR = size * 0.485f

        // Theme-tinted transparent face when the dial is used as a watermark.
        fillPaint.shader = RadialGradient(
            cx, cy, outerR,
            intArrayOf(
                if (watermarkMode) UiFactory.withAlpha(accentColor, 34)
                else UiFactory.blend(Color.parseColor("#180E08"), accentColor, 0.22f),
                if (watermarkMode) UiFactory.withAlpha(accentColor, 6) else Color.parseColor("#EE0A0604")
            ),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, outerR, fillPaint)
        fillPaint.shader = null

        if (watermarkMode) {
            labelPaint.textAlign = Paint.Align.CENTER
            labelPaint.textSize = (size * 0.09f).coerceAtLeast(8f)
            labelPaint.color = UiFactory.withAlpha(accentBrightColor, 34)
            canvas.drawText("KAPTUR", cx, cy - size * 0.17f, labelPaint)
        }

        // Outer luminous bezel rings
        bgArcPaint.shader = LinearGradient(
            cx - outerR, cy - outerR, cx + outerR, cy + outerR,
            accentBrightColor, accentColor, Shader.TileMode.CLAMP
        )
        bgArcPaint.strokeWidth = (size * 0.022f).coerceAtLeast(2f)
        bgArcPaint.alpha = if (watermarkMode) 150 else 225
        canvas.drawCircle(cx, cy, outerR - bgArcPaint.strokeWidth, bgArcPaint)
        bgArcPaint.shader = null

        bgArcPaint.color = UiFactory.withAlpha(accentColor, 95)
        bgArcPaint.strokeWidth = (size * 0.01f).coerceAtLeast(1.2f)
        canvas.drawCircle(cx, cy, outerR * 0.90f, bgArcPaint)

        // Speed arc track (135° to 405°)
        val stroke = (size * 0.045f).coerceAtLeast(3f)
        val radius = size * 0.405f
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        bgArcPaint.color = UiFactory.withAlpha(trackColor, if (watermarkMode) 105 else 200)
        bgArcPaint.strokeWidth = stroke
        canvas.drawArc(oval, 135f, 270f, false, bgArcPaint)

        val frac = (speedKmh / 240f).coerceIn(0f, 1f)
        val sweep = frac * 270f
        fgArcPaint.strokeWidth = stroke
        fgArcPaint.shader = LinearGradient(
            oval.left, oval.bottom, oval.right, oval.top,
            accentColor, if (speedKmh >= 195f) Color.parseColor("#EF4444") else accentBrightColor,
            Shader.TileMode.CLAMP
        )
        fgArcPaint.alpha = if (watermarkMode) 220 else 255
        canvas.drawArc(oval, 135f, sweep.coerceAtLeast(4f), false, fgArcPaint)
        fgArcPaint.shader = null
        fgArcPaint.alpha = 255

        // Ticks every 10 km/s, major every 40 km/s (0, 40, 80, 120, 160, 200, 240)
        labelPaint.textSize = (size * 0.072f).coerceIn(8f, 18f)
        for (v in 0..240 step 10) {
            val angleDeg = 135.0 + (v / 240.0) * 270.0
            val rad = Math.toRadians(angleDeg)
            val isMajor = v % 40 == 0
            val isMid = v % 20 == 0
            val isRed = v >= 200
            val r1 = radius + stroke * 0.1f
            val r2 = r1 - when {
                isMajor -> size * 0.055f
                isMid -> size * 0.036f
                else -> size * 0.02f
            }
            tickPaint.strokeWidth = if (isMajor) 2.5f else 1.4f
            tickPaint.color = when {
                v <= speedKmh -> accentBrightColor
                isRed -> Color.parseColor("#EF4444")
                isMajor -> Color.parseColor("#F5E6D3")
                else -> Color.parseColor("#88F5E6D3")
            }
            if (watermarkMode) tickPaint.color = UiFactory.withAlpha(tickPaint.color, 210)
            canvas.drawLine(
                cx + (r1 * cos(rad)).toFloat(), cy + (r1 * sin(rad)).toFloat(),
                cx + (r2 * cos(rad)).toFloat(), cy + (r2 * sin(rad)).toFloat(),
                tickPaint
            )
            if (isMajor && size >= 110f) {
                val rl = radius - size * 0.105f
                labelPaint.color = UiFactory.withAlpha(
                    if (isRed) Color.parseColor("#FF7A7A") else labelColor,
                    if (watermarkMode) 215 else 255
                )
                canvas.drawText(
                    v.toString(),
                    cx + (rl * cos(rad)).toFloat(),
                    cy + (rl * sin(rad)).toFloat() + labelPaint.textSize * 0.36f,
                    labelPaint
                )
            }
        }

        // Inner dark ring around digital center
        val innerR = radius * 0.56f
        fillPaint.color = if (watermarkMode) UiFactory.withAlpha(accentColor, 36) else Color.parseColor("#B0080503")
        canvas.drawCircle(cx, cy, innerR, fillPaint)
        bgArcPaint.strokeWidth = 1.6f
        bgArcPaint.color = UiFactory.withAlpha(accentColor, if (watermarkMode) 90 else 140)
        canvas.drawCircle(cx, cy, innerR, bgArcPaint)

        // Needle glowing pointer
        val nAngle = Math.toRadians(135.0 + frac * 270.0)
        needlePaint.color = UiFactory.withAlpha(accentBrightColor, if (watermarkMode) 230 else 255)
        needlePaint.strokeWidth = (size * 0.022f).coerceAtLeast(2.2f)
        val nr1 = innerR * 0.96f
        val nr2 = radius + stroke * 0.3f
        canvas.drawLine(
            cx + (nr1 * cos(nAngle)).toFloat(), cy + (nr1 * sin(nAngle)).toFloat(),
            cx + (nr2 * cos(nAngle)).toFloat(), cy + (nr2 * sin(nAngle)).toFloat(),
            needlePaint
        )

        // Digital readout center
        speedTextPaint.textSize = (size * 0.25f).coerceIn(14f, 54f)
        speedTextPaint.color = UiFactory.withAlpha(accentBrightColor, if (watermarkMode) 230 else 255)
        canvas.drawText(speedKmh.toInt().toString(), cx, cy + size * 0.06f, speedTextPaint)
        unitPaint.textSize = (size * 0.075f).coerceIn(7f, 16f)
        unitPaint.color = UiFactory.withAlpha(unitColor, if (watermarkMode) 220 else 255)
        canvas.drawText("km/s", cx, cy + size * 0.16f, unitPaint)
    }

    private fun drawChevron(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 40f || h < 40f) return
        val padY = h * 0.14f
        val topY = padY
        val midY = h * 0.5f
        val botY = h - padY
        val leftX = w * 0.16f
        val tipX = w * 0.30f

        val outer = Path().apply {
            moveTo(tipX, topY)
            lineTo(leftX, midY)
            lineTo(tipX, botY)
        }
        bgArcPaint.strokeWidth = 14f
        bgArcPaint.color = UiFactory.withAlpha(trackColor, 200)
        canvas.drawPath(outer, bgArcPaint)

        val frac = (speedKmh / 240f).coerceIn(0f, 1f)
        val innerPath = Path().apply {
            moveTo(tipX + w * 0.10f, topY + 6f)
            lineTo(leftX + w * 0.10f, midY)
            lineTo(tipX + w * 0.10f, botY - 6f)
        }
        fgArcPaint.strokeWidth = 18f
        fgArcPaint.shader = LinearGradient(0f, botY, 0f, topY, secondaryColor, accentColor, Shader.TileMode.CLAMP)
        fgArcPaint.alpha = (95 + (160 * frac)).toInt()
        canvas.drawPath(innerPath, fgArcPaint)
        fgArcPaint.shader = null
        fgArcPaint.alpha = 255

        speedTextPaint.textSize = h * 0.34f
        speedTextPaint.color = Color.WHITE
        canvas.drawText(speedKmh.toInt().toString(), w * 0.65f, midY + h * 0.10f, speedTextPaint)
        unitPaint.textSize = h * 0.10f
        unitPaint.color = Color.parseColor("#E6D8C8")
        canvas.drawText("km/s  •  $compass", w * 0.65f, midY + h * 0.24f, unitPaint)

        labelPaint.textSize = h * 0.08f
        labelPaint.textAlign = Paint.Align.RIGHT
        val marks = listOf(0, 60, 120, 180, 240)
        marks.forEachIndexed { idx, v ->
            val y = botY - (idx.toFloat() / (marks.size - 1)) * (botY - topY)
            canvas.drawText(v.toString(), leftX + w * 0.02f, y + 6f, labelPaint)
        }
        labelPaint.textAlign = Paint.Align.CENTER
    }

    /**
     * Top-bar sleek segmented bar gauge matching BOTH attached Bakır mockup images!
     * Landscape shows ticks: 0 20 40 60 80 100 120 140 160 180 200 220 240
     * Portrait (narrower width) auto-switches to: 0 40 80 120 160 200 240
     */
    private fun drawLinear(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 60f || h < 20f) return

        val compact = w < 380f
        val leftNumW = (h * (if (compact) 1.25f else 1.55f)).coerceAtMost(w * 0.24f)
        val barLeft = leftNumW + 8f
        val barRight = w - 10f
        val barTop = h * 0.16f
        val barBot = h * 0.62f

        // Numeric speed readout in bright secondary/cyan accent (matching mockup "0 / km/s")
        speedTextPaint.textSize = (h * 0.56f).coerceIn(13f, 34f)
        speedTextPaint.color = secondaryColor
        speedTextPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(speedKmh.toInt().toString(), leftNumW * 0.48f, h * 0.55f, speedTextPaint)
        unitPaint.textSize = (h * 0.24f).coerceIn(7f, 13f)
        unitPaint.color = secondaryColor
        unitPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("km/s", leftNumW * 0.48f, h * 0.86f, unitPaint)

        // Subtle glowing copper/accent trough behind segmented bar
        val troughRect = RectF(barLeft - 3f, barTop - 3f, barRight + 3f, barBot + 3f)
        fillPaint.color = UiFactory.withAlpha(trackColor, 145)
        canvas.drawRoundRect(troughRect, 5f, 5f, fillPaint)

        // Soft warm center glow matching the mockup ember glow
        fillPaint.shader = RadialGradient(
            (barLeft + barRight) * 0.5f, (barTop + barBot) * 0.5f, (barRight - barLeft) * 0.48f,
            intArrayOf(UiFactory.withAlpha(accentColor, 110), Color.TRANSPARENT),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(troughRect, 5f, 5f, fillPaint)
        fillPaint.shader = null

        val segs = if (compact) 24 else 48
        val segGap = if (compact) 2.5f else 2.2f
        val segW = (((barRight - barLeft) - segGap * (segs - 1)) / segs).coerceAtLeast(1.5f)
        val litCount = ((speedKmh / 240f) * segs).toInt()
        for (i in 0 until segs) {
            val sx = barLeft + i * (segW + segGap)
            val norm = i.toFloat() / segs
            val centerEmber = (1f - kotlin.math.abs(norm - 0.5f) * 2f).coerceIn(0f, 1f)
            fillPaint.color = when {
                i < litCount && norm >= 0.82f -> Color.parseColor("#EF4444")
                i < litCount -> UiFactory.blend(accentColor, accentBrightColor, norm * 0.7f)
                else -> UiFactory.blend(UiFactory.withAlpha(trackColor, 200), UiFactory.withAlpha(accentColor, 160), centerEmber * 0.65f)
            }
            canvas.drawRoundRect(sx, barTop, sx + segW, barBot, 2f, 2f, fillPaint)
        }

        // Active speed indicator marker
        if (speedKmh > 0f) {
            val markerX = barLeft + (speedKmh / 240f) * (barRight - barLeft)
        needlePaint.color = UiFactory.withAlpha(accentBrightColor, if (watermarkMode) 230 else 255)
            needlePaint.strokeWidth = 3f
            canvas.drawLine(markerX, barTop - 3f, markerX, barBot + 3f, needlePaint)
        }

        // Scale numbers
        val step = if (compact) 40 else 20
        labelPaint.textSize = (h * (if (compact) 0.21f else 0.22f)).coerceIn(7f, 12f)
        labelPaint.color = Color.parseColor("#EFE5DA")
        labelPaint.textAlign = Paint.Align.CENTER
        for (v in 0..240 step step) {
            val x = barLeft + (v / 240f) * (barRight - barLeft)
            canvas.drawText(v.toString(), x, h * 0.90f, labelPaint)
        }
    }

    companion object {
        const val STYLE_ARC = 0
        const val STYLE_CHEVRON = 1
        const val STYLE_LINEAR = 2
    }
}
