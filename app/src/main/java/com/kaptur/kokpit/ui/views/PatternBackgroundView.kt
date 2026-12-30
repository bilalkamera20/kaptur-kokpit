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
import com.kaptur.kokpit.data.ThemePalette

/**
 * Rich dynamic vector cockpit backdrop tailored to ALL 7 themes:
 * - copper     : Warm molten copper corner flares, brushed micro-lines, chamfered circuit rails
 * - gold       : Champagne diagonal satin beams & fine diamond filigree
 * - speedlines : Aerodynamic tapered electric-cyan motion streaks & horizon glow
 * - tire       : Dual-edge motorsport chevron tread arcs & crimson ambient aura
 * - quilted    : Luxury leather diamond stitching with subtle metallic specular pins
 * - carbon     : Crisp 2x2 twill carbon-fiber weave with diagonal glossy sheen
 * - polka      : Graduated halftone metallic dot matrix with radial plum/coral aura
 */
class PatternBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var palette: ThemePalette? = null
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val patPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val accentLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun applyTheme(theme: ThemePalette) {
        palette = theme
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = palette ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Base deep luxury gradient
        bgPaint.shader = LinearGradient(0f, 0f, w * 0.2f, h, p.bgTop, p.bgBottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Top-center subtle metallic light pool + bottom-right warm accent glow
        glowPaint.shader = RadialGradient(
            w * 0.5f, -h * 0.08f, w * 0.65f,
            intArrayOf(UiFactory.withAlpha(p.accent, 42), Color.TRANSPARENT),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        glowPaint.shader = RadialGradient(
            w * 0.14f, h * 0.16f, w * 0.34f,
            intArrayOf(UiFactory.withAlpha(p.accentBright, 26), Color.TRANSPARENT),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, glowPaint)

        glowPaint.shader = RadialGradient(
            w * 0.88f, h * 0.86f, w * 0.42f,
            intArrayOf(UiFactory.withAlpha(p.accentSecondary, 20), Color.TRANSPARENT),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, glowPaint)
        glowPaint.shader = null

        patPaint.color = p.patternColor
        patPaint.strokeWidth = 1.6f
        patPaint.style = Paint.Style.STROKE

        when (p.patternType) {
            "copper" -> drawCopper(canvas, w, h, p)
            "speedlines" -> drawSpeedlines(canvas, w, h, p)
            "tire" -> drawTireTracks(canvas, w, h, p)
            "quilted" -> drawQuilted(canvas, w, h, p)
            "carbon" -> drawCarbonWeave(canvas, w, h, p)
            "polka" -> drawPolkaHalftone(canvas, w, h, p)
            else -> drawLuxuryGold(canvas, w, h, p)
        }

        // Subtle dark corner vignette for deep automotive cockpit contrast
        glowPaint.shader = RadialGradient(
            w * 0.5f, h * 0.5f, maxOf(w, h) * 0.72f,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#55000000")),
            floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, glowPaint)
        glowPaint.shader = null
    }

    private fun drawCopper(canvas: Canvas, w: Float, h: Float, p: ThemePalette) {
        // Horizontal brushed copper hairline sheen
        patPaint.color = UiFactory.withAlpha(p.accent, 14)
        patPaint.strokeWidth = 1f
        var y = 0f
        while (y < h) {
            canvas.drawLine(0f, y, w, y, patPaint)
            y += 14f
        }
        // Subtle chamfered corner tech lines matching the mockup header/frame
        accentLinePaint.strokeWidth = 1.6f
        accentLinePaint.color = UiFactory.withAlpha(p.accentBright, 34)
        val inset = 12f
        val cut = 34f
        val cornerPath = Path().apply {
            moveTo(inset, cut + inset)
            lineTo(inset + cut, inset)
            lineTo(w - inset - cut, inset)
            lineTo(w - inset, inset + cut)
            moveTo(w - inset, h - inset - cut)
            lineTo(w - inset - cut, h - inset)
            lineTo(inset + cut, h - inset)
            lineTo(inset, h - inset - cut)
        }
        canvas.drawPath(cornerPath, accentLinePaint)
        // Diagonal copper luster beam
        glowPaint.shader = LinearGradient(
            0f, h * 0.25f, w * 0.85f, h * 0.7f,
            intArrayOf(Color.TRANSPARENT, UiFactory.withAlpha(p.accent, 18), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, glowPaint)
        glowPaint.shader = null
    }

    private fun drawSpeedlines(canvas: Canvas, w: Float, h: Float, p: ThemePalette) {
        var y = -h * 0.2f
        var idx = 0
        while (y < h * 1.25f) {
            patPaint.strokeWidth = if (idx % 4 == 0) 2.6f else 1.2f
            patPaint.color = UiFactory.withAlpha(if (idx % 3 == 0) p.accentBright else p.accent, if (idx % 4 == 0) 34 else 18)
            canvas.drawLine(0f, y, w, y - h * 0.22f, patPaint)
            y += 30f
            idx++
        }
    }

    private fun drawTireTracks(canvas: Canvas, w: Float, h: Float, p: ThemePalette) {
        patPaint.style = Paint.Style.FILL
        patPaint.color = UiFactory.withAlpha(p.accent, 22)
        val segH = 26f
        val gap = 16f
        listOf(w * 0.08f, w * 0.90f).forEach { cx ->
            var y = 0f
            while (y < h + segH) {
                val leftTread = Path().apply {
                    moveTo(cx - 46f, y)
                    lineTo(cx - 6f, y + segH * 0.65f)
                    lineTo(cx - 6f, y + segH)
                    lineTo(cx - 46f, y + segH * 0.35f)
                    close()
                }
                val rightTread = Path().apply {
                    moveTo(cx + 46f, y + 10f)
                    lineTo(cx + 6f, y + 10f + segH * 0.65f)
                    lineTo(cx + 6f, y + 10f + segH)
                    lineTo(cx + 46f, y + 10f + segH * 0.35f)
                    close()
                }
                canvas.drawPath(leftTread, patPaint)
                canvas.drawPath(rightTread, patPaint)
                y += segH + gap
            }
        }
    }

    private fun drawQuilted(canvas: Canvas, w: Float, h: Float, p: ThemePalette) {
        val step = 64f
        patPaint.color = UiFactory.withAlpha(p.accent, 22)
        patPaint.strokeWidth = 1.4f
        var x = -h
        while (x < w + h) {
            canvas.drawLine(x, 0f, x + h, h, patPaint)
            canvas.drawLine(x + h, 0f, x, h, patPaint)
            x += step
        }
        // Subtle metallic intersection dots
        patPaint.style = Paint.Style.FILL
        patPaint.color = UiFactory.withAlpha(p.accentBright, 32)
        var ry = 0f
        while (ry <= h) {
            var rx = 0f
            while (rx <= w) {
                canvas.drawCircle(rx, ry, 2.2f, patPaint)
                rx += step
            }
            ry += step * 0.5f
        }
    }

    private fun drawCarbonWeave(canvas: Canvas, w: Float, h: Float, p: ThemePalette) {
        patPaint.style = Paint.Style.FILL
        val cell = 14f
        var y = 0f
        var row = 0
        while (y < h) {
            var x = if (row % 2 == 0) 0f else cell
            while (x < w) {
                patPaint.color = UiFactory.withAlpha(p.accent, if (row % 2 == 0) 24 else 14)
                canvas.drawRect(x, y, x + cell - 2f, y + cell * 0.55f, patPaint)
                patPaint.color = UiFactory.withAlpha(Color.WHITE, 9)
                canvas.drawRect(x + cell, y, x + cell * 2f - 2f, y + cell * 0.55f, patPaint)
                x += cell * 2f
            }
            y += cell * 0.7f
            row++
        }
    }

    private fun drawPolkaHalftone(canvas: Canvas, w: Float, h: Float, p: ThemePalette) {
        patPaint.style = Paint.Style.FILL
        val step = 38f
        var y = 18f
        var row = 0
        while (y < h) {
            var x = if (row % 2 == 0) 18f else 37f
            val distY = kotlin.math.abs(y - h * 0.5f) / (h * 0.5f)
            while (x < w) {
                val distX = kotlin.math.abs(x - w * 0.5f) / (w * 0.5f)
                val edge = ((distX + distY) * 0.5f).coerceIn(0f, 1f)
                val rad = 1.6f + edge * 3.8f
                patPaint.color = UiFactory.withAlpha(if (row % 3 == 0) p.accentSecondary else p.accent, (18 + edge * 28).toInt())
                canvas.drawCircle(x, y, rad, patPaint)
                x += step
            }
            y += step
            row++
        }
    }

    private fun drawLuxuryGold(canvas: Canvas, w: Float, h: Float, p: ThemePalette) {
        patPaint.color = UiFactory.withAlpha(p.accent, 22)
        var x = -h * 0.2f
        var idx = 0
        while (x < w + h) {
            patPaint.strokeWidth = if (idx % 3 == 0) 2.2f else 1f
            canvas.drawLine(x, 0f, x - h * 0.55f, h, patPaint)
            x += 72f
            idx++
        }
        accentLinePaint.strokeWidth = 1.2f
        accentLinePaint.color = UiFactory.withAlpha(p.accentBright, 26)
        canvas.drawLine(24f, h * 0.14f, w - 24f, h * 0.14f, accentLinePaint)
    }
}
