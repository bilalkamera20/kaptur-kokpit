package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.data.Themes
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure dynamic vector "NAVİGASYON" hero card matching BOTH attached Bakır mockups 1:1
 * and transforming sky, mountains, road & glowing route ribbon across ALL 7 themes!
 */
class DynamicVectorNavCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var theme: ThemePalette = Themes.ALL.first()
        set(value) { field = value; invalidate() }

    var bearingDeg: Float = 28f
        set(value) { field = value; invalidate() }

    var streetName: String = ""
        set(value) { field = value; invalidate() }

    private var animPhase = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)

    private val ticker = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            animPhase += 0.08f
            invalidate()
            postDelayed(this, 40L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(ticker)
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 60f || h < 60f) return
        val t = theme

        val corner = UiFactory.dp(context, 14f).toFloat()
        val clip = Path().apply {
            addRoundRect(RectF(2f, 2f, w - 2f, h - 2f), corner, corner, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clip)

        val horizonY = h * 0.56f

        // 1. Deep Twilight-to-Sunset Sky
        p.shader = LinearGradient(
            0f, 0f, 0f, horizonY,
            intArrayOf(t.navSkyTop, UiFactory.blend(t.navSkyTop, t.navSkyHorizon, 0.55f), t.navSkyHorizon),
            floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, horizonY + 8f, p)
        p.shader = null

        // Sun glow behind winding horizon
        val sunCx = w * 0.38f
        p.shader = RadialGradient(
            sunCx, horizonY, min(w, h) * 0.42f,
            intArrayOf(Color.parseColor("#B8FFF1C4"), UiFactory.withAlpha(t.navSkyHorizon, 100), Color.TRANSPARENT),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(sunCx, horizonY, min(w, h) * 0.42f, p)
        p.shader = null

        // Soft dramatic clouds
        p.color = UiFactory.withAlpha(Color.WHITE, 34)
        canvas.drawOval(RectF(w * 0.05f, h * 0.34f, w * 0.42f, h * 0.48f), p)
        canvas.drawOval(RectF(w * 0.56f, h * 0.24f, w * 0.98f, h * 0.40f), p)

        // 2. Distant Layered Mountain Ridges
        val farMtn = Path().apply {
            moveTo(0f, horizonY)
            lineTo(w * 0.16f, h * 0.42f)
            lineTo(w * 0.34f, h * 0.52f)
            lineTo(w * 0.52f, h * 0.40f)
            lineTo(w * 0.72f, h * 0.49f)
            lineTo(w * 0.88f, h * 0.38f)
            lineTo(w, h * 0.46f)
            lineTo(w, horizonY + 12f)
            lineTo(0f, horizonY + 12f)
            close()
        }
        p.color = t.navHillFar
        canvas.drawPath(farMtn, p)

        // 3. Rolling Foreground Hills
        val hillRight = Path().apply {
            moveTo(w * 0.32f, horizonY)
            quadTo(w * 0.65f, h * 0.42f, w, h * 0.48f)
            lineTo(w, h)
            lineTo(w * 0.28f, h)
            close()
        }
        p.shader = LinearGradient(w * 0.6f, h * 0.46f, w * 0.7f, h, t.navHillNear, Color.parseColor("#0C2014"), Shader.TileMode.CLAMP)
        canvas.drawPath(hillRight, p)
        p.shader = null

        val hillLeft = Path().apply {
            moveTo(0f, h * 0.47f)
            quadTo(w * 0.22f, h * 0.46f, w * 0.40f, horizonY + 4f)
            lineTo(w * 0.28f, h)
            lineTo(0f, h)
            close()
        }
        p.color = UiFactory.blend(t.navHillNear, Color.BLACK, 0.35f)
        canvas.drawPath(hillLeft, p)

        // Stylized mini map grid patch on right hill
        val mapPatch = Path().apply {
            moveTo(w * 0.62f, h * 0.60f)
            lineTo(w * 0.94f, h * 0.56f)
            lineTo(w * 0.99f, h * 0.84f)
            lineTo(w * 0.54f, h * 0.88f)
            close()
        }
        p.color = Color.parseColor("#3B8C3B")
        canvas.drawPath(mapPatch, p)
        s.color = Color.parseColor("#A8E6A3")
        s.strokeWidth = 2f
        s.pathEffect = null
        canvas.drawLine(w * 0.64f, h * 0.64f, w * 0.92f, h * 0.76f, s)
        canvas.drawLine(w * 0.74f, h * 0.58f, w * 0.84f, h * 0.86f, s)

        // 4. Sweeping Perspective Asphalt Highway
        val roadPath = Path().apply {
            moveTo(w * 0.36f, horizonY)
            quadTo(w * 0.46f, h * 0.66f, w * 0.14f, h)
            lineTo(w * 0.68f, h)
            quadTo(w * 0.56f, h * 0.66f, w * 0.42f, horizonY)
            close()
        }
        p.shader = LinearGradient(0f, horizonY, 0f, h, Color.parseColor("#374151"), Color.parseColor("#111318"), Shader.TileMode.CLAMP)
        canvas.drawPath(roadPath, p)
        p.shader = null

        // Highway left guardrail
        s.color = Color.parseColor("#94A3B8")
        s.strokeWidth = 3f
        val rail = Path().apply {
            moveTo(w * 0.35f, horizonY + 8f)
            quadTo(w * 0.44f, h * 0.68f, w * 0.10f, h)
        }
        canvas.drawPath(rail, s)

        // Yellow centerline & white shoulders
        s.color = Color.parseColor("#FACC15")
        s.strokeWidth = (w * 0.008f).coerceIn(2.5f, 5f)
        val center = Path().apply {
            moveTo(w * 0.39f, horizonY + 4f)
            quadTo(w * 0.50f, h * 0.67f, w * 0.40f, h)
        }
        canvas.drawPath(center, s)

        s.color = Color.parseColor("#CCFFFFFF")
        s.strokeWidth = 2f
        val rightEdge = Path().apply {
            moveTo(w * 0.42f, horizonY + 4f)
            quadTo(w * 0.55f, h * 0.67f, w * 0.64f, h)
        }
        canvas.drawPath(rightEdge, s)

        // 5. Glowing Animated Navigation Route Ribbon (sweeping right to bottom-right)
        val route = Path().apply {
            moveTo(w * 0.85f, h * 0.56f)
            cubicTo(w * 0.72f, h * 0.68f, w * 0.90f, h * 0.76f, w * 0.76f, h * 0.86f)
            cubicTo(w * 0.68f, h * 0.92f, w * 0.72f, h * 0.98f, w * 0.66f, h * 1.02f)
        }
        // Wide outer neon glow
        s.color = UiFactory.withAlpha(t.navRouteGlow, 110)
        s.strokeWidth = (min(w, h) * 0.055f).coerceIn(10f, 22f)
        canvas.drawPath(route, s)
        // Core bright route
        s.color = t.navRouteGlow
        s.strokeWidth = (min(w, h) * 0.025f).coerceIn(4f, 10f)
        canvas.drawPath(route, s)
        // Animated white flow pulse along route
        s.color = Color.WHITE
        s.strokeWidth = (min(w, h) * 0.012f).coerceIn(2f, 4f)
        s.pathEffect = DashPathEffect(floatArrayOf(18f, 24f), -animPhase * 16f)
        canvas.drawPath(route, s)
        s.pathEffect = null

        // 6. 3D Glossy Red Location Pin with subtle floating bounce
        val bounce = sin(animPhase * 1.6f) * (h * 0.012f)
        val pinX = w * 0.86f
        val pinY = h * 0.52f + bounce
        val pinR = (min(w, h) * 0.11f).coerceIn(16f, 34f)
        // Pin target ring on ground
        s.color = UiFactory.withAlpha(t.navRouteGlow, 180)
        s.strokeWidth = 2.5f
        canvas.drawOval(RectF(pinX - pinR * 0.55f, h * 0.56f - pinR * 0.18f, pinX + pinR * 0.55f, h * 0.56f + pinR * 0.18f), s)
        // Teardrop pin body
        val pin = Path().apply {
            moveTo(pinX, pinY + pinR * 1.15f)
            cubicTo(pinX - pinR * 1.05f, pinY + pinR * 0.25f, pinX - pinR, pinY - pinR * 0.9f, pinX, pinY - pinR * 0.9f)
            cubicTo(pinX + pinR, pinY - pinR * 0.9f, pinX + pinR * 1.05f, pinY + pinR * 0.25f, pinX, pinY + pinR * 1.15f)
            close()
        }
        p.shader = LinearGradient(pinX - pinR, pinY - pinR, pinX + pinR, pinY + pinR, Color.parseColor("#FF4A4A"), Color.parseColor("#B91C1C"), Shader.TileMode.CLAMP)
        canvas.drawPath(pin, p)
        p.shader = null
        p.color = Color.parseColor("#660000")
        canvas.drawCircle(pinX, pinY - pinR * 0.16f, pinR * 0.36f, p)

        // 7. Beveled Circular Compass Emblem (left upper-center)
        val compR = (min(w, h) * 0.19f).coerceIn(26f, 56f)
        val compCx = w * 0.24f
        val compCy = h * 0.33f
        p.shader = RadialGradient(compCx, compCy, compR, intArrayOf(Color.parseColor("#2A1B0E"), Color.parseColor("#F0080503")), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        cDrawCircle(canvas, compCx, compCy, compR, p)
        p.shader = null
        s.shader = LinearGradient(compCx - compR, compCy - compR, compCx + compR, compCy + compR, t.accentBright, t.accent, Shader.TileMode.CLAMP)
        s.strokeWidth = (compR * 0.11f).coerceAtLeast(3f)
        canvas.drawCircle(compCx, compCy, compR * 0.94f, s)
        s.shader = null

        // Rotating 3D faceted golden/theme navigation arrow
        canvas.save()
        canvas.translate(compCx, compCy)
        canvas.rotate(bearingDeg)
        val ar = compR * 0.72f
        val leftFacet = Path().apply {
            moveTo(0f, -ar)
            lineTo(-ar * 0.65f, ar * 0.70f)
            lineTo(0f, ar * 0.28f)
            close()
        }
        val rightFacet = Path().apply {
            moveTo(0f, -ar)
            lineTo(ar * 0.65f, ar * 0.70f)
            lineTo(0f, ar * 0.28f)
            close()
        }
        p.color = t.accentBright
        canvas.drawPath(leftFacet, p)
        p.color = t.accent
        canvas.drawPath(rightFacet, p)
        canvas.restore()

        // 8. Top Header "NAVİGASYON" + Large Bold White Title "Navigasyon"
        txt.textAlign = Paint.Align.CENTER
        txt.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        txt.color = t.accentBright
        txt.textSize = (h * 0.075f).coerceIn(13f, 26f)
        txt.setShadowLayer(8f, 0f, 2f, Color.BLACK)
        canvas.drawText("NAVİGASYON", w * 0.5f, h * 0.115f, txt)

        txt.textAlign = Paint.Align.LEFT
        txt.color = Color.WHITE
        txt.textSize = (min(w, h) * 0.155f).coerceIn(18f, 44f)
        canvas.drawText("Navigasyon", compCx + compR * 1.18f, compCy + txt.textSize * 0.30f, txt)
        txt.clearShadowLayer()

        // Subtle live street badge bottom-left if geocoded
        if (streetName.isNotBlank() && streetName != "Konum aranıyor..." && streetName != "Mevcut Yol") {
            txt.textAlign = Paint.Align.LEFT
            txt.textSize = (h * 0.044f).coerceIn(10f, 15f)
            txt.color = Color.parseColor("#F5EBE0")
            val badgeText = "📍 ${streetName.take(26)}"
            val tw = txt.measureText(badgeText)
            p.color = Color.parseColor("#AA090604")
            canvas.drawRoundRect(RectF(12f, h - txt.textSize - 18f, 28f + tw, h - 8f), 12f, 12f, p)
            canvas.drawText(badgeText, 20f, h - 13f, txt)
        }

        canvas.restore()
    }

    private fun cDrawCircle(c: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        c.drawCircle(cx, cy, r, paint)
    }
}
