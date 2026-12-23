package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.kaptur.kokpit.data.ThemePalette

/**
 * Draws sleek automotive cockpit background gradient + theme pattern
 * (Speed lines, tire track diagonals, carbon weave, quilted diamonds, polka dots, subtle gold sheen).
 */
class PatternBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var palette: ThemePalette? = null
    private val bgPaint = Paint()
    private val patPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun applyTheme(theme: ThemePalette) {
        palette = theme
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = palette ?: return
        val w = width.toFloat()
        val h = height.toFloat()

        bgPaint.shader = LinearGradient(0f, 0f, 0f, h, p.bgTop, p.bgBottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        patPaint.color = p.patternColor
        patPaint.strokeWidth = 2f
        patPaint.style = Paint.Style.STROKE

        when (p.patternType) {
            "speedlines" -> {
                var y = -h * 0.2f
                while (y < h * 1.2f) {
                    canvas.drawLine(0f, y, w, y - h * 0.18f, patPaint)
                    y += 38f
                }
            }
            "tire" -> {
                patPaint.strokeWidth = 4f
                var x = -h
                while (x < w + h) {
                    canvas.drawLine(x, 0f, x + h * 0.55f, h, patPaint)
                    canvas.drawLine(x + 14f, 0f, x + 14f + h * 0.55f, h, patPaint)
                    x += 72f
                }
            }
            "quilted" -> {
                val step = 56f
                var x = -h
                while (x < w + h) {
                    canvas.drawLine(x, 0f, x + h, h, patPaint)
                    canvas.drawLine(x + h, 0f, x, h, patPaint)
                    x += step
                }
            }
            "carbon" -> {
                patPaint.style = Paint.Style.FILL
                val s = 18f
                var y = 0f
                var row = 0
                while (y < h) {
                    var x = if (row % 2 == 0) 0f else s
                    while (x < w) {
                        canvas.drawRect(x, y, x + s - 2f, y + s * 0.5f, patPaint)
                        x += s * 2f
                    }
                    y += s * 0.7f
                    row++
                }
            }
            "polka" -> {
                patPaint.style = Paint.Style.FILL
                val step = 42f
                var y = 16f
                var row = 0
                while (y < h) {
                    var x = if (row % 2 == 0) 16f else 37f
                    while (x < w) {
                        canvas.drawCircle(x, y, 3.5f, patPaint)
                        x += step
                    }
                    y += step
                    row++
                }
            }
            else -> {
                // Subtle luxury gold diagonal sheen lines
                var x = 0f
                while (x < w + h) {
                    canvas.drawLine(x, 0f, x - h * 0.6f, h, patPaint)
                    x += 88f
                }
            }
        }
    }
}
