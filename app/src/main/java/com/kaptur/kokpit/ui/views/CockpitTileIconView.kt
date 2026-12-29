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
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Crisp custom vector icons for ALL 8 bottom cockpit tiles AND ALL 8 left sidebar icons.
 * Zero inconsistent emojis — 100% sharp resolution-independent Canvas artwork!
 */
class CockpitTileIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var iconType: String = ICON_TV
        set(value) { field = value; invalidate() }

    var accentColor: Int = Color.parseColor("#E59348")
        set(value) { field = value; invalidate() }

    var accentBrightColor: Int = Color.parseColor("#FFD29B")
        set(value) { field = value; invalidate() }

    var secondaryColor: Int = Color.parseColor("#38BDF8")
        set(value) { field = value; invalidate() }

    var weatherCondition: String = "Parçalı Bulutlu"
        set(value) { field = value; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val sz = min(w, h)
        if (sz < 10f) return
        val cx = w * 0.5f
        val cy = h * 0.5f

        p.shader = null
        s.shader = null

        when (iconType) {
            // Bottom tile glossy vector icons
            ICON_TV -> drawTileTv(canvas, cx, cy, sz)
            ICON_RADIO -> drawTileRadio(canvas, cx, cy, sz)
            ICON_YOUTUBE -> drawTileYoutube(canvas, cx, cy, sz)
            ICON_YM -> drawTileYm(canvas, cx, cy, sz)
            ICON_IPTV -> drawTileIptv(canvas, cx, cy, sz)
            ICON_MEDIA -> drawTileMedia(canvas, cx, cy, sz)
            ICON_WEATHER -> drawTileWeather(canvas, cx, cy, sz)
            ICON_PRAYER_MOSQUE -> drawTileMosque(canvas, cx, cy, sz)
            // Sidebar minimalist luminous icons
            SIDE_HOME -> drawSideHome(canvas, cx, cy, sz)
            SIDE_RADIO -> drawSideRadio(canvas, cx, cy, sz)
            SIDE_TV -> drawSideTv(canvas, cx, cy, sz)
            SIDE_NAV -> drawSideNav(canvas, cx, cy, sz)
            SIDE_MEDIA -> drawSideMedia(canvas, cx, cy, sz)
            SIDE_SETTINGS -> drawSideSettings(canvas, cx, cy, sz)
            SIDE_MIC -> drawSideMic(canvas, cx, cy, sz)
            SIDE_POWER -> drawSidePower(canvas, cx, cy, sz)
        }
    }

    private fun drawTileTv(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        // Rabbit-ear antennas
        s.color = accentBrightColor
        s.strokeWidth = 3f * u
        c.drawLine(cx - 8 * u, cy - 22 * u, cx - 26 * u, cy - 42 * u, s)
        c.drawLine(cx + 8 * u, cy - 22 * u, cx + 26 * u, cy - 42 * u, s)
        p.color = accentBrightColor
        c.drawCircle(cx - 26 * u, cy - 42 * u, 3f * u, p)
        c.drawCircle(cx + 26 * u, cy - 42 * u, 3f * u, p)

        // Outer retro metallic TV body
        val body = RectF(cx - 40 * u, cy - 24 * u, cx + 40 * u, cy + 32 * u)
        p.shader = LinearGradient(body.left, body.top, body.right, body.bottom, accentBrightColor, accentColor, Shader.TileMode.CLAMP)
        c.drawRoundRect(body, 10 * u, 10 * u, p)
        p.shader = null

        // Inner dark bezel
        val bezel = RectF(cx - 35 * u, cy - 19 * u, cx + 35 * u, cy + 27 * u)
        p.color = Color.parseColor("#1D140E")
        c.drawRoundRect(bezel, 7 * u, 7 * u, p)

        // Glowing cyan/blue TV screen
        val scr = RectF(cx - 30 * u, cy - 14 * u, cx + 17 * u, cy + 22 * u)
        p.shader = LinearGradient(scr.left, scr.top, scr.right, scr.bottom, Color.parseColor("#6EE7FF"), Color.parseColor("#0369A1"), Shader.TileMode.CLAMP)
        c.drawRoundRect(scr, 6 * u, 6 * u, p)
        p.shader = null
        // Specular screen sheen
        val sheen = Path().apply {
            moveTo(scr.left + 4 * u, scr.top + 3 * u)
            lineTo(scr.right - 14 * u, scr.top + 3 * u)
            lineTo(scr.left + 4 * u, scr.bottom - 10 * u)
            close()
        }
        p.color = Color.parseColor("#55FFFFFF")
        c.drawPath(sheen, p)

        // Knobs & speaker slots
        p.color = accentBrightColor
        c.drawCircle(cx + 26 * u, cy - 6 * u, 4.5f * u, p)
        c.drawCircle(cx + 26 * u, cy + 6 * u, 4.5f * u, p)
        p.color = accentColor
        for (i in 0..2) {
            c.drawRoundRect(cx + 20 * u, cy + (14 + i * 3.5f) * u, cx + 32 * u, cy + (16 + i * 3.5f) * u, u, u, p)
        }
        // Feet
        p.color = accentColor
        c.drawRoundRect(cx - 28 * u, cy + 31 * u, cx - 18 * u, cy + 36 * u, 2 * u, 2 * u, p)
        c.drawRoundRect(cx + 18 * u, cy + 31 * u, cx + 28 * u, cy + 36 * u, 2 * u, 2 * u, p)
    }

    private fun drawTileRadio(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        // Whip antenna
        s.color = accentBrightColor
        s.strokeWidth = 3f * u
        c.drawLine(cx - 26 * u, cy - 18 * u, cx + 30 * u, cy - 38 * u, s)
        p.color = accentBrightColor
        c.drawCircle(cx + 30 * u, cy - 38 * u, 3.2f * u, p)

        // Vintage radio housing
        val body = RectF(cx - 42 * u, cy - 20 * u, cx + 42 * u, cy + 30 * u)
        p.shader = LinearGradient(body.left, body.top, body.left, body.bottom, accentBrightColor, accentColor, Shader.TileMode.CLAMP)
        c.drawRoundRect(body, 9 * u, 9 * u, p)
        p.shader = null
        // Inner dark faceplate
        val inner = RectF(cx - 37 * u, cy - 15 * u, cx + 37 * u, cy + 25 * u)
        p.color = Color.parseColor("#1D1209")
        c.drawRoundRect(inner, 6 * u, 6 * u, p)
        // Frequency scale bar
        val scale = RectF(cx - 31 * u, cy - 9 * u, cx + 31 * u, cy + 2 * u)
        p.color = Color.parseColor("#352212")
        c.drawRoundRect(scale, 3 * u, 3 * u, p)
        p.color = Color.parseColor("#FFE8B0")
        for (i in 0..8) {
            val tx = cx - 26 * u + i * 6.5f * u
            c.drawRect(tx, cy - 6 * u, tx + 1.5f * u, cy - 1 * u, p)
        }
        p.color = Color.parseColor("#FF5252")
        c.drawRect(cx - 2 * u, cy - 9 * u, cx + 1 * u, cy + 2 * u, p)
        // Speaker grille slats
        p.color = accentColor
        for (i in 0..3) {
            val sy = cy + (8 + i * 4f) * u
            c.drawRoundRect(cx - 31 * u, sy, cx + 12 * u, sy + 2.2f * u, u, u, p)
        }
        // Tuning dials
        p.color = accentBrightColor
        c.drawCircle(cx + 25 * u, cy + 14 * u, 8f * u, p)
        p.color = Color.parseColor("#2A1A0E")
        c.drawCircle(cx + 25 * u, cy + 14 * u, 4.5f * u, p)
    }

    private fun drawTileYoutube(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        val rect = RectF(cx - 40 * u, cy - 28 * u, cx + 40 * u, cy + 28 * u)
        p.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, Color.parseColor("#FF2A2A"), Color.parseColor("#C80000"), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, 18 * u, 18 * u, p)
        p.shader = null
        // Play triangle
        val tri = Path().apply {
            moveTo(cx - 12 * u, cy - 14 * u)
            lineTo(cx + 18 * u, cy)
            lineTo(cx - 12 * u, cy + 14 * u)
            close()
        }
        p.color = Color.WHITE
        c.drawPath(tri, p)
    }

    private fun drawTileYm(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        p.shader = RadialGradient(cx - 8 * u, cy - 10 * u, 42 * u, intArrayOf(Color.parseColor("#FF2D2D"), Color.parseColor("#B90000")), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, 38 * u, p)
        p.shader = null
        // Inner white concentric ring
        s.color = Color.WHITE
        s.strokeWidth = 3.6f * u
        c.drawCircle(cx, cy, 22 * u, s)
        // White play triangle
        val tri = Path().apply {
            moveTo(cx - 7 * u, cy - 10 * u)
            lineTo(cx + 12 * u, cy)
            lineTo(cx - 7 * u, cy + 10 * u)
            close()
        }
        p.color = Color.WHITE
        c.drawPath(tri, p)
    }

    private fun drawTileIptv(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        // Stand base
        s.color = Color.parseColor("#CBD5E1")
        s.strokeWidth = 5f * u
        c.drawLine(cx - 6 * u, cy + 10 * u, cx - 18 * u, cy + 36 * u, s)
        c.drawLine(cx - 32 * u, cy + 36 * u, cx + 8 * u, cy + 36 * u, s)
        // Metallic parabolic dish tilted upper-right
        c.save()
        c.translate(cx - 4 * u, cy + 4 * u)
        c.rotate(-35f)
        p.shader = LinearGradient(-32 * u, -20 * u, 32 * u, 20 * u, Color.parseColor("#FFFFFF"), Color.parseColor("#64748B"), Shader.TileMode.CLAMP)
        c.drawArc(RectF(-32 * u, -26 * u, 32 * u, 26 * u), 0f, 180f, true, p)
        p.shader = null
        p.color = Color.parseColor("#94A3B8")
        c.drawOval(RectF(-32 * u, -10 * u, 32 * u, 10 * u), p)
        // Feed horn arm
        s.color = Color.parseColor("#E2E8F0")
        s.strokeWidth = 3f * u
        c.drawLine(0f, 0f, 0f, -26 * u, s)
        p.color = Color.WHITE
        c.drawCircle(0f, -26 * u, 4f * u, p)
        // Signal arcs
        s.color = secondaryColor
        s.strokeWidth = 2.6f * u
        for (i in 1..2) {
            val r = (10 + i * 8) * u
            c.drawArc(RectF(-r, -26 * u - r, r, -26 * u + r), -135f, 90f, false, s)
        }
        c.restore()
    }

    private fun drawTileMedia(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        // Film reel (right side)
        val rcx = cx + 18 * u; val rcy = cy + 6 * u; val rr = 22 * u
        p.shader = RadialGradient(rcx, rcy, rr, intArrayOf(accentBrightColor, Color.parseColor("#8A4E22")), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(rcx, rcy, rr, p)
        p.shader = null
        p.color = Color.parseColor("#1B120C")
        for (i in 0..4) {
            val a = Math.toRadians(i * 72.0 - 18.0)
            c.drawCircle(rcx + (12 * u * cos(a)).toFloat(), rcy + (12 * u * sin(a)).toFloat(), 4.5f * u, p)
        }
        c.drawCircle(rcx, rcy, 3.5f * u, p)

        // Clapperboard (left foreground)
        val board = RectF(cx - 38 * u, cy - 10 * u, cx + 14 * u, cy + 28 * u)
        p.color = Color.parseColor("#1F2937")
        c.drawRoundRect(board, 5 * u, 5 * u, p)
        s.color = Color.parseColor("#E5E7EB")
        s.strokeWidth = 2f * u
        c.drawRoundRect(board, 5 * u, 5 * u, s)
        // Clapper top hinged bar
        c.save()
        c.translate(cx - 38 * u, cy - 10 * u)
        c.rotate(-18f)
        p.color = Color.parseColor("#111827")
        c.drawRoundRect(RectF(0f, -12 * u, 52 * u, 0f), 3 * u, 3 * u, p)
        p.color = Color.WHITE
        for (i in 0..3) {
            val sx = (6 + i * 12) * u
            val stripe = Path().apply {
                moveTo(sx, -12 * u); lineTo(sx + 6 * u, -12 * u)
                lineTo(sx + 2 * u, 0f); lineTo(sx - 4 * u, 0f); close()
            }
            c.drawPath(stripe, p)
        }
        c.restore()
        // Horizontal info lines on board
        s.color = Color.parseColor("#9CA3AF")
        s.strokeWidth = 2f * u
        c.drawLine(cx - 31 * u, cy + 3 * u, cx + 6 * u, cy + 3 * u, s)
        c.drawLine(cx - 31 * u, cy + 12 * u, cx + 6 * u, cy + 12 * u, s)
        c.drawLine(cx - 31 * u, cy + 20 * u, cx - 4 * u, cy + 20 * u, s)
    }

    private fun drawTileWeather(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        val cond = weatherCondition.lowercase()
        val isNight = false
        val showRain = cond.contains("yağmur") || cond.contains("sağanak") || cond.contains("çiseleme")
        val showSnow = cond.contains("kar")
        val showStorm = cond.contains("fırtına")
        val showSun = !cond.contains("kapalı") && !isNight

        // Glowing sun peeking top-right
        if (showSun) {
            val sx = cx + 16 * u; val sy = cy - 16 * u
            p.shader = RadialGradient(sx, sy, 28 * u, intArrayOf(Color.parseColor("#FFE866"), Color.parseColor("#FF9900"), Color.TRANSPARENT), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(sx, sy, 28 * u, p)
            p.shader = null
            s.color = Color.parseColor("#FFD166")
            s.strokeWidth = 2.6f * u
            for (i in 0..7) {
                val a = Math.toRadians(i * 45.0)
                c.drawLine(
                    sx + (18 * u * cos(a)).toFloat(), sy + (18 * u * sin(a)).toFloat(),
                    sx + (24 * u * cos(a)).toFloat(), sy + (24 * u * sin(a)).toFloat(), s
                )
            }
            p.color = Color.parseColor("#FFD54F")
            c.drawCircle(sx, sy, 14 * u, p)
        }

        // Soft 3D layered clouds
        if (!cond.contains("açık") || cond.contains("bulut")) {
            p.shader = LinearGradient(cx - 32 * u, cy - 10 * u, cx - 32 * u, cy + 20 * u, Color.parseColor("#F8FAFC"), Color.parseColor("#94A3B8"), Shader.TileMode.CLAMP)
            c.drawCircle(cx - 16 * u, cy + 4 * u, 16 * u, p)
            c.drawCircle(cx + 2 * u, cy - 2 * u, 18 * u, p)
            c.drawCircle(cx + 18 * u, cy + 6 * u, 13 * u, p)
            c.drawRoundRect(RectF(cx - 30 * u, cy + 4 * u, cx + 30 * u, cy + 20 * u), 10 * u, 10 * u, p)
            p.shader = null
        }

        if (showRain || showStorm) {
            s.color = Color.parseColor("#38BDF8")
            s.strokeWidth = 3f * u
            for (i in -1..1) {
                val rx = cx + i * 14 * u
                c.drawLine(rx, cy + 26 * u, rx - 5 * u, cy + 38 * u, s)
            }
        } else if (showSnow) {
            p.color = Color.WHITE
            for (i in -1..1) c.drawCircle(cx + i * 14 * u, cy + 32 * u, 4 * u, p)
        }
        if (showStorm) {
            val bolt = Path().apply {
                moveTo(cx + 2 * u, cy + 16 * u); lineTo(cx - 7 * u, cy + 30 * u)
                lineTo(cx + 1 * u, cy + 30 * u); lineTo(cx - 5 * u, cy + 43 * u)
                lineTo(cx + 10 * u, cy + 26 * u); lineTo(cx + 2 * u, cy + 26 * u); close()
            }
            p.color = Color.parseColor("#FACC15")
            c.drawPath(bolt, p)
        }
    }

    private fun drawTileMosque(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        p.shader = LinearGradient(cx, cy - 38 * u, cx, cy + 32 * u, accentBrightColor, accentColor, Shader.TileMode.CLAMP)
        // Center dome
        c.drawArc(RectF(cx - 24 * u, cy - 22 * u, cx + 24 * u, cy + 24 * u), 180f, 180f, true, p)
        // Base building
        c.drawRect(cx - 26 * u, cy + 1 * u, cx + 26 * u, cy + 34 * u, p)
        // Minarets left & right
        c.drawRect(cx - 38 * u, cy - 26 * u, cx - 30 * u, cy + 34 * u, p)
        c.drawRect(cx + 30 * u, cy - 26 * u, cx + 38 * u, cy + 34 * u, p)
        val coneL = Path().apply { moveTo(cx - 39 * u, cy - 26 * u); lineTo(cx - 34 * u, cy - 42 * u); lineTo(cx - 29 * u, cy - 26 * u); close() }
        val coneR = Path().apply { moveTo(cx + 29 * u, cy - 26 * u); lineTo(cx + 34 * u, cy - 42 * u); lineTo(cx + 39 * u, cy - 26 * u); close() }
        c.drawPath(coneL, p)
        c.drawPath(coneR, p)
        // Spire
        c.drawRect(cx - 1.8f * u, cy - 36 * u, cx + 1.8f * u, cy - 20 * u, p)
        p.shader = null
        // Glowing arched doorway
        p.color = Color.parseColor("#1D1108")
        c.drawArc(RectF(cx - 9 * u, cy + 8 * u, cx + 9 * u, cy + 26 * u), 180f, 180f, true, p)
        c.drawRect(cx - 9 * u, cy + 17 * u, cx + 9 * u, cy + 34 * u, p)
    }

    // ---------- LEFT SIDEBAR LUMINOUS ICONS ----------

    private fun sidebarPaint(): Paint = p.apply {
        shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), accentBrightColor, accentColor, Shader.TileMode.CLAMP)
    }

    private fun drawSideHome(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        val fp = sidebarPaint()
        c.drawRoundRect(RectF(cx - 34 * u, cy - 34 * u, cx - 5 * u, cy - 5 * u), 7 * u, 7 * u, fp)
        c.drawRoundRect(RectF(cx + 5 * u, cy - 34 * u, cx + 34 * u, cy - 5 * u), 7 * u, 7 * u, fp)
        c.drawRoundRect(RectF(cx - 34 * u, cy + 5 * u, cx - 5 * u, cy + 34 * u), 7 * u, 7 * u, fp)
        c.drawRoundRect(RectF(cx + 5 * u, cy + 5 * u, cx + 34 * u, cy + 34 * u), 7 * u, 7 * u, fp)
        fp.shader = null
    }

    private fun drawSideRadio(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        s.color = accentBrightColor
        s.strokeWidth = 5.5f * u
        // Tower A-frame
        c.drawLine(cx, cy - 8 * u, cx - 20 * u, cy + 34 * u, s)
        c.drawLine(cx, cy - 8 * u, cx + 20 * u, cy + 34 * u, s)
        c.drawLine(cx - 11 * u, cy + 16 * u, cx + 11 * u, cy + 16 * u, s)
        // Center dot
        p.color = accentBrightColor
        c.drawCircle(cx, cy - 12 * u, 8 * u, p)
        // Broadcast arcs
        for (i in 1..2) {
            val r = (12 + i * 11) * u
            c.drawArc(RectF(cx - r, cy - 12 * u - r, cx + r, cy - 12 * u + r), -45f, 90f, false, s)
            c.drawArc(RectF(cx - r, cy - 12 * u - r, cx + r, cy - 12 * u + r), 135f, 90f, false, s)
        }
    }

    private fun drawSideTv(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        s.color = accentBrightColor
        s.strokeWidth = 6f * u
        c.drawRoundRect(RectF(cx - 38 * u, cy - 26 * u, cx + 38 * u, cy + 20 * u), 8 * u, 8 * u, s)
        c.drawLine(cx - 18 * u, cy + 30 * u, cx + 18 * u, cy + 30 * u, s)
        c.drawLine(cx, cy + 20 * u, cx, cy + 30 * u, s)
    }

    private fun drawSideNav(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        val fp = sidebarPaint()
        val arrow = Path().apply {
            moveTo(cx + 34 * u, cy - 32 * u)
            lineTo(cx - 36 * u, cy - 2 * u)
            lineTo(cx - 4 * u, cy + 6 * u)
            lineTo(cx + 4 * u, cy + 36 * u)
            close()
        }
        c.drawPath(arrow, fp)
        fp.shader = null
    }

    private fun drawSideMedia(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        val fp = sidebarPaint()
        c.drawRoundRect(RectF(cx - 34 * u, cy - 8 * u, cx + 34 * u, cy + 32 * u), 7 * u, 7 * u, fp)
        c.save()
        c.translate(cx - 34 * u, cy - 10 * u)
        c.rotate(-14f)
        c.drawRoundRect(RectF(0f, -20 * u, 68 * u, -2 * u), 5 * u, 5 * u, fp)
        p.shader = null
        p.color = Color.parseColor("#180E08")
        for (i in 0..3) {
            val sx = (8 + i * 15) * u
            val st = Path().apply {
                moveTo(sx, -20 * u); lineTo(sx + 7 * u, -20 * u)
                lineTo(sx + 2 * u, -2 * u); lineTo(sx - 5 * u, -2 * u); close()
            }
            c.drawPath(st, p)
        }
        c.restore()
    }

    private fun drawSideSettings(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        val fp = sidebarPaint()
        for (i in 0..7) {
            val a = Math.toRadians(i * 45.0)
            c.save()
            c.translate(cx + (27 * u * cos(a)).toFloat(), cy + (27 * u * sin(a)).toFloat())
            c.rotate(i * 45f)
            c.drawRoundRect(RectF(-8 * u, -7 * u, 8 * u, 7 * u), 3 * u, 3 * u, fp)
            c.restore()
        }
        c.drawCircle(cx, cy, 25 * u, fp)
        fp.shader = null
        p.color = Color.parseColor("#140B06")
        c.drawCircle(cx, cy, 11 * u, p)
    }

    private fun drawSideMic(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        val fp = sidebarPaint()
        c.drawRoundRect(RectF(cx - 14 * u, cy - 34 * u, cx + 14 * u, cy + 4 * u), 14 * u, 14 * u, fp)
        fp.shader = null
        s.color = accentBrightColor
        s.strokeWidth = 5.5f * u
        c.drawArc(RectF(cx - 24 * u, cy - 16 * u, cx + 24 * u, cy + 16 * u), 0f, 180f, false, s)
        c.drawLine(cx, cy + 16 * u, cx, cy + 32 * u, s)
        c.drawLine(cx - 14 * u, cy + 32 * u, cx + 14 * u, cy + 32 * u, s)
    }

    private fun drawSidePower(c: Canvas, cx: Float, cy: Float, sz: Float) {
        val u = sz / 100f
        p.shader = RadialGradient(cx - 6 * u, cy - 10 * u, 46 * u, intArrayOf(Color.parseColor("#FF4545"), Color.parseColor("#B80000")), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, 42 * u, p)
        p.shader = null
        s.color = Color.parseColor("#FFD0D0")
        s.strokeWidth = 2.5f * u
        c.drawCircle(cx, cy, 40 * u, s)
        s.color = Color.WHITE
        s.strokeWidth = 6.5f * u
        c.drawArc(RectF(cx - 19 * u, cy - 19 * u, cx + 19 * u, cy + 19 * u), -52f, 284f, false, s)
        c.drawLine(cx, cy - 26 * u, cx, cy - 2 * u, s)
    }

    companion object {
        const val ICON_TV = "tv"
        const val ICON_RADIO = "radio"
        const val ICON_YOUTUBE = "youtube"
        const val ICON_YM = "ym"
        const val ICON_IPTV = "iptv"
        const val ICON_MEDIA = "media"
        const val ICON_WEATHER = "weather"
        const val ICON_PRAYER_MOSQUE = "mosque"

        const val SIDE_HOME = "side_home"
        const val SIDE_RADIO = "side_radio"
        const val SIDE_TV = "side_tv"
        const val SIDE_NAV = "side_nav"
        const val SIDE_MEDIA = "side_media"
        const val SIDE_SETTINGS = "side_settings"
        const val SIDE_MIC = "side_mic"
        const val SIDE_POWER = "side_power"
    }
}
