package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/**
 * Curved BMW Live / M Kokpit dual-gauge overlay frame — upgraded to adapt dynamically
 * with metallic gradient bezels across all 7 cockpit themes!
 */
class KokpitClusterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var speedKmh: Float = 0f
        set(value) { field = value.coerceIn(0f, 240f); invalidate() }

    var accentColor: Int = Color.parseColor("#E59348")
        set(value) { field = value; invalidate() }

    var accentBrightColor: Int = Color.parseColor("#FFD29B")
        set(value) { field = value; invalidate() }

    var secondaryColor: Int = Color.parseColor("#38BDF8")
        set(value) { field = value; invalidate() }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D8C7B5"); textAlign = Paint.Align.CENTER }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w < 120f || h < 100f) return

        val pad = 10f
        strokePaint.shader = LinearGradient(0f, 0f, w, h, accentBrightColor, accentColor, Shader.TileMode.CLAMP)
        strokePaint.strokeWidth = 3.2f
        val rect = RectF(pad, pad, w - pad, h - pad)
        canvas.drawRoundRect(rect, h * 0.42f, h * 0.42f, strokePaint)
        strokePaint.shader = null

        // Left speed progress arc
        val leftArc = RectF(pad + 14f, pad + 18f, pad + w * 0.46f, h - pad - 18f)
        strokePaint.strokeWidth = 8.5f
        strokePaint.color = UiFactory.withAlpha(accentColor, 55)
        canvas.drawArc(leftArc, 130f, 100f, false, strokePaint)
        strokePaint.color = secondaryColor
        val sFrac = (speedKmh / 240f).coerceIn(0f, 1f)
        canvas.drawArc(leftArc, 230f - sFrac * 100f, sFrac * 100f + 2f, false, strokePaint)

        // Right RPM aesthetic arc
        val rpmFrac = (sFrac * 0.85f + 0.12f).coerceIn(0.12f, 0.96f)
        val rightArc = RectF(w - pad - w * 0.46f, pad + 18f, w - pad - 14f, h - pad - 18f)
        strokePaint.color = UiFactory.withAlpha(accentColor, 55)
        canvas.drawArc(rightArc, 310f, 100f, false, strokePaint)
        strokePaint.color = if (rpmFrac > 0.78f) Color.parseColor("#EF4444") else accentBrightColor
        canvas.drawArc(rightArc, 310f, rpmFrac * 100f, false, strokePaint)

        // Speed readout
        textPaint.textSize = (h * 0.19f).coerceIn(24f, 64f)
        textPaint.color = accentBrightColor
        canvas.drawText(speedKmh.toInt().toString(), w * 0.86f, h * 0.50f, textPaint)
        subPaint.textSize = (h * 0.055f).coerceIn(11f, 20f)
        subPaint.color = Color.parseColor("#F5EBE0")
        canvas.drawText("km/s", w * 0.86f, h * 0.57f, subPaint)

        subPaint.textSize = (h * 0.05f).coerceIn(10f, 18f)
        listOf(0, 60, 120, 180, 240).forEachIndexed { idx, v ->
            val y = h * 0.80f - idx * (h * 0.15f)
            val x = w * 0.07f + (if (idx in 1..3) -6f else 12f)
            canvas.drawText(v.toString(), x, y, subPaint)
        }
        listOf(0, 2, 4, 6, 8).forEachIndexed { idx, v ->
            val y = h * 0.80f - idx * (h * 0.15f)
            val x = w * 0.93f - (if (idx in 1..3) -6f else 12f)
            subPaint.color = if (v >= 7) Color.parseColor("#EF4444") else Color.parseColor("#EFE5DA")
            canvas.drawText(v.toString(), x, y, subPaint)
        }
    }
}
