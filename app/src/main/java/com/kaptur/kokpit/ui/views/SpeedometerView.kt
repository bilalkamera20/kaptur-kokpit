package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Custom Canvas speedometer supporting:
 * - STYLE_ARC: Sporty glowing circular gauge (matching Photo 2 & 6)
 * - STYLE_CHEVRON: Angular M-style chevron speed gauge (matching Photo 1)
 * - STYLE_LINEAR: Horizontal digital bar gauge (matching Photo 3)
 */
class SpeedometerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var speedKmh: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 260f)
            invalidate()
        }

    var compass: String = "K"
        set(value) {
            field = value
            invalidate()
        }

    var accentColor: Int = Color.parseColor("#E2B857")
        set(value) {
            field = value
            invalidate()
        }

    var secondaryColor: Int = Color.parseColor("#28C8F0")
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
        color = Color.parseColor("#33FFFFFF")
    }
    private val fgArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#AAFFFFFF")
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCFFFFFF")
        textAlign = Paint.Align.CENTER
    }
    private val speedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9DA8BD")
        textAlign = Paint.Align.CENTER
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
        val stroke = size * 0.065f
        val radius = size * 0.41f
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        bgArcPaint.strokeWidth = stroke
        canvas.drawArc(oval, 135f, 270f, false, bgArcPaint)

        val sweep = (speedKmh / 260f) * 270f
        fgArcPaint.strokeWidth = stroke
        fgArcPaint.shader = LinearGradient(
            oval.left, oval.bottom, oval.right, oval.top,
            secondaryColor, accentColor, Shader.TileMode.CLAMP
        )
        canvas.drawArc(oval, 135f, sweep.coerceAtLeast(3f), false, fgArcPaint)

        // Inner subtle ring
        bgArcPaint.strokeWidth = stroke * 0.18f
        val innerR = radius * 0.78f
        canvas.drawCircle(cx, cy, innerR, bgArcPaint)

        // Ticks every 20 km/h
        labelPaint.textSize = size * 0.068f
        tickPaint.strokeWidth = 2.5f
        for (v in 0..260 step 20) {
            val angleDeg = 135.0 + (v / 260.0) * 270.0
            val rad = Math.toRadians(angleDeg)
            val isMajor = v % 40 == 0
            val r1 = radius - stroke * 0.85f
            val r2 = r1 - (if (isMajor) size * 0.048f else size * 0.025f)
            tickPaint.color = if (v <= speedKmh) accentColor else Color.parseColor("#66FFFFFF")
            canvas.drawLine(
                cx + (r1 * cos(rad)).toFloat(), cy + (r1 * sin(rad)).toFloat(),
                cx + (r2 * cos(rad)).toFloat(), cy + (r2 * sin(rad)).toFloat(),
                tickPaint
            )
            if (isMajor && size >= 140f) {
                val rl = radius - stroke * 0.85f - size * 0.115f
                canvas.drawText(
                    v.toString(),
                    cx + (rl * cos(rad)).toFloat(),
                    cy + (rl * sin(rad)).toFloat() + labelPaint.textSize * 0.35f,
                    labelPaint
                )
            }
        }

        // Needle glow tip
        val nAngle = Math.toRadians(135.0 + (speedKmh / 260.0) * 270.0)
        needlePaint.color = accentColor
        needlePaint.strokeWidth = stroke * 0.42f
        val nr1 = radius * 0.65f
        val nr2 = radius + stroke * 0.15f
        canvas.drawLine(
            cx + (nr1 * cos(nAngle)).toFloat(), cy + (nr1 * sin(nAngle)).toFloat(),
            cx + (nr2 * cos(nAngle)).toFloat(), cy + (nr2 * sin(nAngle)).toFloat(),
            needlePaint
        )

        // Speed readout
        speedTextPaint.textSize = size * 0.27f
        canvas.drawText(speedKmh.toInt().toString(), cx, cy + size * 0.07f, speedTextPaint)
        unitPaint.textSize = size * 0.078f
        canvas.drawText("km/s", cx, cy + size * 0.17f, unitPaint)

        // Compass pill
        unitPaint.color = secondaryColor
        unitPaint.textSize = size * 0.085f
        canvas.drawText(compass, cx, cy + radius * 0.82f, unitPaint)
        unitPaint.color = Color.parseColor("#9DA8BD")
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
        bgArcPaint.color = Color.parseColor("#35FFFFFF")
        canvas.drawPath(outer, bgArcPaint)

        val frac = (speedKmh / 260f).coerceIn(0f, 1f)
        val innerPath = Path().apply {
            moveTo(tipX + w * 0.10f, topY + 6f)
            lineTo(leftX + w * 0.10f, midY)
            lineTo(tipX + w * 0.10f, botY - 6f)
        }
        fgArcPaint.strokeWidth = 18f
        fgArcPaint.shader = LinearGradient(0f, botY, 0f, topY, secondaryColor, accentColor, Shader.TileMode.CLAMP)
        fgArcPaint.alpha = (90 + (165 * frac)).toInt()
        canvas.drawPath(innerPath, fgArcPaint)
        fgArcPaint.alpha = 255

        speedTextPaint.textSize = h * 0.34f
        canvas.drawText(speedKmh.toInt().toString(), w * 0.65f, midY + h * 0.10f, speedTextPaint)
        unitPaint.textSize = h * 0.10f
        canvas.drawText("km/s  •  $compass", w * 0.65f, midY + h * 0.24f, unitPaint)

        // Speed marks
        labelPaint.textSize = h * 0.08f
        labelPaint.textAlign = Paint.Align.RIGHT
        val marks = listOf(0, 60, 100, 180, 260)
        marks.forEachIndexed { idx, v ->
            val y = botY - (idx.toFloat() / (marks.size - 1)) * (botY - topY)
            canvas.drawText(v.toString(), leftX + w * 0.02f, y + 6f, labelPaint)
        }
        labelPaint.textAlign = Paint.Align.CENTER
    }

    private fun drawLinear(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 60f || h < 20f) return
        val left = h * 1.45f
        val right = w - 16f
        val barTop = h * 0.20f
        val barBot = h * 0.60f

        speedTextPaint.textSize = h * 0.56f
        speedTextPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(speedKmh.toInt().toString(), 8f, h * 0.58f, speedTextPaint)
        unitPaint.textSize = h * 0.26f
        unitPaint.textAlign = Paint.Align.LEFT
        unitPaint.color = secondaryColor
        canvas.drawText("km/s", 10f, h * 0.88f, unitPaint)
        unitPaint.color = Color.parseColor("#9DA8BD")
        speedTextPaint.textAlign = Paint.Align.CENTER
        unitPaint.textAlign = Paint.Align.CENTER

        // Segmented horizontal bars
        val segs = 26
        val segGap = 4f
        val segW = ((right - left) - segGap * (segs - 1)) / segs
        val litCount = ((speedKmh / 260f) * segs).toInt()
        for (i in 0 until segs) {
            val sx = left + i * (segW + segGap)
            fillPaint.color = when {
                i < litCount && i >= 20 -> Color.parseColor("#EF4444")
                i < litCount -> accentColor
                else -> Color.parseColor("#24FFFFFF")
            }
            canvas.drawRoundRect(sx, barTop, sx + segW, barBot, 4f, 4f, fillPaint)
        }

        // Yellow marker line at current speed
        val markerX = left + (speedKmh / 260f) * (right - left)
        needlePaint.color = Color.parseColor("#FDE047")
        needlePaint.strokeWidth = 4f
        canvas.drawLine(markerX, barTop - 4f, markerX, barBot + 4f, needlePaint)

        labelPaint.textSize = h * 0.23f
        for (v in 0..260 step 40) {
            val x = left + (v / 260f) * (right - left)
            canvas.drawText(v.toString(), x, h * 0.90f, labelPaint)
        }
    }

    companion object {
        const val STYLE_ARC = 0
        const val STYLE_CHEVRON = 1
        const val STYLE_LINEAR = 2
    }
}
