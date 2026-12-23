package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated circular live spectrum analyzer matching the Radyom screen (Photo 2).
 */
class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var isAnimating: Boolean = false
        set(value) {
            field = value
            if (value) invalidate()
        }

    var primaryColor: Int = Color.parseColor("#28C8F0")
        set(value) {
            field = value
            invalidate()
        }

    var secondaryColor: Int = Color.parseColor("#E2B857")
        set(value) {
            field = value
            invalidate()
        }

    private var phase = 0f
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 5f
    }

    private val stars = List(36) {
        Triple(Random.nextFloat(), Random.nextFloat(), 1.5f + Random.nextFloat() * 3.0f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val maxR = min(w, h) * 0.44f
        if (maxR < 15f) return

        val pulse = if (isAnimating) (sin(phase.toDouble()).toFloat() * 0.08f + 1.0f) else 1.0f

        // Background ambient stars
        stars.forEachIndexed { idx, (sx, sy, sr) ->
            val twinkle = if (isAnimating) (0.4f + 0.6f * ((sin(phase * 1.3 + idx) + 1.0) / 2.0)).toFloat() else 0.35f
            dotPaint.color = Color.argb((twinkle * 180).toInt(), 210, 240, 255)
            val dx = (sx - 0.5f) * w * 0.9f
            val dy = (sy - 0.5f) * h * 0.9f
            canvas.drawCircle(cx + dx, cy + dy, sr, dotPaint)
        }

        // Concentric pulsing rings
        for (i in 1..4) {
            val r = maxR * (0.42f + i * 0.145f) * (if (i % 2 == 0) pulse else 1f + (1f - pulse) * 0.7f)
            ringPaint.strokeWidth = if (i == 1) 4f else 2.2f
            ringPaint.color = primaryColor
            ringPaint.alpha = (210 - i * 40).coerceIn(40, 220)
            canvas.drawCircle(cx, cy, r, ringPaint)
        }

        // Radial audio bars
        val bars = 40
        for (i in 0 until bars) {
            val ang = (i.toFloat() / bars) * Math.PI * 2.0
            val amp = if (isAnimating) {
                (0.25f + 0.75f * kotlin.math.abs(sin(phase * 2.2 + i * 0.55))).toFloat()
            } else {
                0.14f
            }
            val r1 = maxR * 0.44f
            val r2 = r1 + maxR * 0.24f * amp
            barPaint.color = if (i % 4 == 0) secondaryColor else primaryColor
            barPaint.alpha = if (isAnimating) 210 else 80
            canvas.drawLine(
                cx + (r1 * cos(ang)).toFloat(), cy + (r1 * sin(ang)).toFloat(),
                cx + (r2 * cos(ang)).toFloat(), cy + (r2 * sin(ang)).toFloat(),
                barPaint
            )
        }

        // Center glowing orb
        val orbR = maxR * 0.36f * pulse
        orbPaint.shader = RadialGradient(
            cx, cy, orbR,
            intArrayOf(Color.WHITE, primaryColor, Color.TRANSPARENT),
            floatArrayOf(0.0f, 0.55f, 1.0f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, orbR, orbPaint)

        // Bright inner core
        orbPaint.shader = null
        orbPaint.color = Color.argb(230, 230, 250, 255)
        canvas.drawCircle(cx, cy, orbR * 0.36f, orbPaint)

        if (isAnimating) {
            phase += 0.085f
            postInvalidateOnAnimation()
        }
    }
}
