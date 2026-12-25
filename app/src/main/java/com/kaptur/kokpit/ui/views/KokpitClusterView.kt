package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

/**
 * Curved BMW Live / M Kokpit dual-gauge overlay frame matching Photos 4, 8, 9:
 * Left arc: 0-260 km/h speed arc | Right arc: 0-8 RPM arc + live digital km/h readout!
 */
class KokpitClusterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var speedKmh: Float = 0f
        set(value) { field = value.coerceIn(0f, 260f); invalidate() }

    var accentColor: Int = Color.parseColor("#E2B857")
        set(value) { field = value; invalidate() }

    var secondaryColor: Int = Color.parseColor("#28C8F0")
        set(value) { field = value; invalidate() }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B8C4D8"); textAlign = Paint.Align.CENTER }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w < 120f || h < 100f) return

        // Outer curved cluster border
        val pad = 10f
        strokePaint.color = Color.parseColor("#AAFFFFFF")
        strokePaint.strokeWidth = 3f
        val rect = RectF(pad, pad, w - pad, h - pad)
        canvas.drawRoundRect(rect, h * 0.42f, h * 0.42f, strokePaint)

        // Left speed progress arc
        val leftArc = RectF(pad + 14f, pad + 18f, pad + w * 0.46f, h - pad - 18f)
        strokePaint.strokeWidth = 8f
        strokePaint.color = Color.parseColor("#33FFFFFF")
        canvas.drawArc(leftArc, 130f, 100f, false, strokePaint)
        strokePaint.color = secondaryColor
        canvas.drawArc(leftArc, 230f - (speedKmh / 260f) * 100f, (speedKmh / 260f) * 100f + 2f, false, strokePaint)

        // Right RPM aesthetic arc
        val rpmFrac = ((speedKmh / 260f) * 0.85f + 0.12f).coerceIn(0.12f, 0.96f)
        val rightArc = RectF(w - pad - w * 0.46f, pad + 18f, w - pad - 14f, h - pad - 18f)
        strokePaint.color = Color.parseColor("#33FFFFFF")
        canvas.drawArc(rightArc, 310f, 100f, false, strokePaint)
        strokePaint.color = if (rpmFrac > 0.78f) Color.parseColor("#EF4444") else accentColor
        canvas.drawArc(rightArc, 310f, rpmFrac * 100f, false, strokePaint)

        // Speed readout on right inner edge
        textPaint.textSize = (h * 0.19f).coerceIn(24f, 64f)
        canvas.drawText(speedKmh.toInt().toString(), w * 0.86f, h * 0.50f, textPaint)
        subPaint.textSize = (h * 0.055f).coerceIn(11f, 20f)
        canvas.drawText("km/s", w * 0.86f, h * 0.57f, subPaint)

        // Left speed marks
        subPaint.textSize = (h * 0.05f).coerceIn(10f, 18f)
        listOf(0, 60, 120, 180, 260).forEachIndexed { idx, v ->
            val y = h * 0.80f - idx * (h * 0.15f)
            val x = w * 0.07f + (if (idx in 1..3) -6f else 12f)
            canvas.drawText(v.toString(), x, y, subPaint)
        }
        // Right RPM marks
        listOf(0, 2, 4, 6, 8).forEachIndexed { idx, v ->
            val y = h * 0.80f - idx * (h * 0.15f)
            val x = w * 0.93f - (if (idx in 1..3) -6f else 12f)
            subPaint.color = if (v >= 7) Color.parseColor("#EF4444") else Color.parseColor("#B8C4D8")
            canvas.drawText(v.toString(), x, y, subPaint)
        }
        subPaint.color = Color.parseColor("#B8C4D8")
    }
}
