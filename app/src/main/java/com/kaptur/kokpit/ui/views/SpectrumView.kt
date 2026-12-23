package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Multi-style audio spectrum visualizer (tap to cycle Winamp styles!):
 * 0 = Küresel Orb
 * 1 = Winamp Klasik Barlar (Green/Yellow/Red with peak hold!)
 * 2 = Winamp Dalga (Neon Oscilloscope)
 * 3 = Ayna Spektrum (Symmetric Dual Bars)
 * 4 = Daire Ekolayzer (Circular Winamp EQ)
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

    var visualizerStyle: Int = STYLE_ORB
        set(value) {
            field = ((value % STYLE_COUNT) + STYLE_COUNT) % STYLE_COUNT
            invalidate()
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
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 5f }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val peaks = FloatArray(24) { 0.1f }
    private val stars = List(36) { Triple(Random.nextFloat(), Random.nextFloat(), 1.5f + Random.nextFloat() * 3.0f) }

    fun cycleStyle(): String {
        visualizerStyle = (visualizerStyle + 1) % STYLE_COUNT
        return styleName(visualizerStyle)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        when (visualizerStyle) {
            STYLE_WINAMP_BARS -> drawWinampBars(canvas)
            STYLE_WAVE -> drawWave(canvas)
            STYLE_MIRROR -> drawMirrorBars(canvas)
            STYLE_CIRCULAR_EQ -> drawCircularEq(canvas)
            else -> drawOrb(canvas)
        }
        if (isAnimating) {
            phase += 0.095f
            postInvalidateOnAnimation()
        }
    }

    private fun drawOrb(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f; val cy = h / 2f
        val maxR = min(w, h) * 0.44f
        if (maxR < 12f) return
        val pulse = if (isAnimating) (sin(phase.toDouble()).toFloat() * 0.08f + 1.0f) else 1.0f

        stars.forEachIndexed { idx, (sx, sy, sr) ->
            val twinkle = if (isAnimating) (0.4f + 0.6f * ((sin(phase * 1.3 + idx) + 1.0) / 2.0)).toFloat() else 0.35f
            dotPaint.color = Color.argb((twinkle * 180).toInt(), 210, 240, 255)
            canvas.drawCircle(cx + (sx - 0.5f) * w * 0.9f, cy + (sy - 0.5f) * h * 0.9f, sr, dotPaint)
        }
        for (i in 1..4) {
            val r = maxR * (0.42f + i * 0.145f) * (if (i % 2 == 0) pulse else 1f + (1f - pulse) * 0.7f)
            ringPaint.strokeWidth = if (i == 1) 4f else 2.2f
            ringPaint.color = primaryColor
            ringPaint.alpha = (210 - i * 40).coerceIn(40, 220)
            canvas.drawCircle(cx, cy, r, ringPaint)
        }
        val bars = 40
        for (i in 0 until bars) {
            val ang = (i.toFloat() / bars) * Math.PI * 2.0
            val amp = if (isAnimating) (0.25f + 0.75f * abs(sin(phase * 2.2 + i * 0.55))).toFloat() else 0.14f
            val r1 = maxR * 0.44f; val r2 = r1 + maxR * 0.24f * amp
            barPaint.color = if (i % 4 == 0) secondaryColor else primaryColor
            barPaint.alpha = if (isAnimating) 210 else 80
            canvas.drawLine(
                cx + (r1 * cos(ang)).toFloat(), cy + (r1 * sin(ang)).toFloat(),
                cx + (r2 * cos(ang)).toFloat(), cy + (r2 * sin(ang)).toFloat(),
                barPaint
            )
        }
        val orbR = maxR * 0.36f * pulse
        orbPaint.shader = RadialGradient(cx, cy, orbR, intArrayOf(Color.WHITE, primaryColor, Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, orbR, orbPaint)
        orbPaint.shader = null
        orbPaint.color = Color.argb(230, 230, 250, 255)
        canvas.drawCircle(cx, cy, orbR * 0.36f, orbPaint)
    }

    private fun drawWinampBars(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val padX = w * 0.06f; val padY = h * 0.12f
        val barCount = 22
        val gap = 6f
        val usableW = w - padX * 2f
        val usableH = h - padY * 2f
        val bw = ((usableW - gap * (barCount - 1)) / barCount).coerceAtLeast(4f)
        val segCount = 14
        val segGap = 4f
        val segH = ((usableH - segGap * (segCount - 1)) / segCount).coerceAtLeast(3f)

        for (i in 0 until barCount) {
            val rawAmp = if (isAnimating) {
                (0.18f + 0.80f * abs(sin(phase * 1.9 + i * 0.42) * cos(phase * 0.8 - i * 0.17))).toFloat()
            } else 0.12f
            if (rawAmp > peaks[i]) peaks[i] = rawAmp else peaks[i] = (peaks[i] - 0.018f).coerceAtLeast(rawAmp)

            val lit = (rawAmp * segCount).toInt().coerceIn(1, segCount)
            val peakSeg = (peaks[i] * segCount).toInt().coerceIn(0, segCount - 1)
            val x = padX + i * (bw + gap)

            for (s in 0 until segCount) {
                val y = h - padY - (s + 1) * segH - s * segGap
                fillPaint.color = when {
                    s < lit && s >= 11 -> Color.parseColor("#EF4444") // red peak
                    s < lit && s >= 7 -> Color.parseColor("#FACC15")  // yellow mid
                    s < lit -> Color.parseColor("#22C55E")            // classic Winamp green
                    s == peakSeg && isAnimating -> Color.WHITE
                    else -> Color.parseColor("#18FFFFFF")
                }
                canvas.drawRoundRect(x, y, x + bw, y + segH, 3f, 3f, fillPaint)
            }
        }
    }

    private fun drawWave(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cy = h / 2f
        val ampMax = h * 0.34f
        wavePaint.shader = LinearGradient(0f, 0f, w, 0f, primaryColor, secondaryColor, Shader.TileMode.CLAMP)

        for (layer in 0..2) {
            val path = Path()
            val steps = 80
            for (i in 0..steps) {
                val x = (i.toFloat() / steps) * w
                val norm = i.toFloat() / steps
                val env = sin(norm * Math.PI).toFloat()
                val freq = 3.5 + layer * 1.4
                val spd = if (isAnimating) phase * (2.1 - layer * 0.4) else layer * 0.5f
                val y = cy + sin(norm * Math.PI * 2 * freq + spd).toFloat() * ampMax * env * (if (isAnimating) 1f - layer * 0.2f else 0.12f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            wavePaint.strokeWidth = (6f - layer * 1.5f).coerceAtLeast(2f)
            wavePaint.alpha = 235 - layer * 65
            canvas.drawPath(path, wavePaint)
        }
        wavePaint.shader = null
    }

    private fun drawMirrorBars(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cy = h / 2f
        val padX = w * 0.06f
        val count = 28
        val gap = 5f
        val bw = ((w - padX * 2f - gap * (count - 1)) / count).coerceAtLeast(4f)
        for (i in 0 until count) {
            val distCenter = abs(i - (count - 1) / 2f) / (count / 2f)
            val env = 1f - distCenter * 0.55f
            val amp = if (isAnimating) (0.15f + 0.82f * abs(sin(phase * 2.4 + i * 0.35))).toFloat() * env else 0.08f
            val halfH = (h * 0.42f * amp).coerceAtLeast(4f)
            val x = padX + i * (bw + gap)
            fillPaint.shader = LinearGradient(x, cy - halfH, x, cy + halfH, secondaryColor, primaryColor, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(x, cy - halfH, x + bw, cy + halfH, 6f, 6f, fillPaint)
        }
        fillPaint.shader = null
    }

    private fun drawCircularEq(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f; val cy = h / 2f
        val baseR = min(w, h) * 0.24f
        val maxLen = min(w, h) * 0.22f
        val bars = 48
        barPaint.strokeWidth = (min(w, h) * 0.018f).coerceAtLeast(3f)
        for (i in 0 until bars) {
            val ang = (i.toFloat() / bars) * Math.PI * 2.0 + (if (isAnimating) phase * 0.25 else 0.0)
            val amp = if (isAnimating) (0.16f + 0.84f * abs(sin(phase * 2.6 + i * 0.45))).toFloat() else 0.12f
            val r1 = baseR
            val r2 = baseR + maxLen * amp
            barPaint.color = when {
                amp > 0.78f -> Color.parseColor("#EF4444")
                i % 3 == 0 -> secondaryColor
                else -> primaryColor
            }
            canvas.drawLine(
                cx + (r1 * cos(ang)).toFloat(), cy + (r1 * sin(ang)).toFloat(),
                cx + (r2 * cos(ang)).toFloat(), cy + (r2 * sin(ang)).toFloat(),
                barPaint
            )
        }
        ringPaint.strokeWidth = 3f
        ringPaint.color = primaryColor
        ringPaint.alpha = 180
        canvas.drawCircle(cx, cy, baseR * 0.92f, ringPaint)
    }

    companion object {
        const val STYLE_ORB = 0
        const val STYLE_WINAMP_BARS = 1
        const val STYLE_WAVE = 2
        const val STYLE_MIRROR = 3
        const val STYLE_CIRCULAR_EQ = 4
        const val STYLE_COUNT = 5

        fun styleName(style: Int): String = when (style) {
            STYLE_WINAMP_BARS -> "Winamp Klasik Bar"
            STYLE_WAVE -> "Winamp Dalga"
            STYLE_MIRROR -> "Ayna Spektrum"
            STYLE_CIRCULAR_EQ -> "Daire Ekolayzer"
            else -> "Küresel Orb"
        }
    }
}
