package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.data.Themes
import com.kaptur.kokpit.service.RealAudioAnalyzer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure dynamic vector "MEDYA GÖSTERİM ALANI" hero stage matching BOTH attached Bakır mockups 1:1
 * and automatically transforming colors, sky, car paint, glow & gauges for ALL 7 themes!
 *
 * Includes:
 * - Sunset skyline & wet reflective asphalt
 * - Sporty front-view modern SUV/crossover car with glowing LED DRL headlights & fog flares
 * - Radio antenna icon + "Radyo" + live frequency/station readout (default: "89.5 MHz")
 * - Audio-reactive equalizer bars & flowing Lissajous wave ribbons (real PCM FFT when playing!)
 * - Embedded brushed-metal circular Speedometer dial (0..240 km/s)
 * - Interactive Prev / Pause-Play / Next transport controls
 */
class DynamicVectorMediaStageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var theme: ThemePalette = Themes.ALL.first()
        set(value) { field = value; invalidate() }

    var speedKmh: Float = 0f
        set(value) { field = value.coerceIn(0f, 240f); invalidate() }

    var radioLabel: String = "Radyo"
        set(value) { field = value; invalidate() }

    var radioFreq: String = "89.5 MHz"
        set(value) { field = value; invalidate() }

    var homeImageUri: String = ""
        set(value) {
            field = value
            homeBitmap = decodeHomeBitmap(value)
            invalidate()
        }

    var greetingName: String = ""
        set(value) { field = value; invalidate() }

    var greetingText: String = "Yolun Açık olsun"
        set(value) { field = value; invalidate() }

    var greetingColor: Int = Color.TRANSPARENT
        set(value) { field = value; invalidate() }

    var greetingSizeScale: Float = 1f
        set(value) { field = value.coerceIn(0.7f, 1.6f); invalidate() }

    var isPlaying: Boolean = false
        set(value) { field = value; invalidate() }

    var onPrevClick: (() -> Unit)? = null
    var onPlayPauseClick: (() -> Unit)? = null
    var onNextClick: (() -> Unit)? = null
    var onStageClick: (() -> Unit)? = null

    private var animPhase = 0f
    private var hudVisible = true
    private var revealOnlyGesture = false
    private var homeBitmap: Bitmap? = null
    private val smoothBars = FloatArray(38) { 0.14f }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)

    private val prevRect = RectF()
    private val playRect = RectF()
    private val nextRect = RectF()

    private val ticker = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            animPhase += if (isPlaying) 0.095f else 0.032f
            stepEqualizer()
            invalidate()
            postDelayed(this, 33L)
        }
    }

    private val hideHud = Runnable {
        if (hudVisible) {
            hudVisible = false
            invalidate()
        }
    }

    private fun revealHud() {
        removeCallbacks(hideHud)
        if (!hudVisible) {
            hudVisible = true
            invalidate()
        }
        postDelayed(hideHud, 4_000L)
    }

    private fun decodeHomeBitmap(uri: String): Bitmap? {
        if (uri.isBlank()) return null
        return try {
            val parsed = Uri.parse(uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 1400 || bounds.outHeight / sample > 1400) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
            context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, options) }
        } catch (_: Exception) {
            null
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        removeCallbacks(ticker)
        revealHud()
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        removeCallbacks(hideHud)
        super.onDetachedFromWindow()
    }

    private fun stepEqualizer() {
        val pcmLive = RealAudioAnalyzer.hasRecentPcm() && isPlaying
        val bands = RealAudioAnalyzer.fftBands
        for (i in smoothBars.indices) {
            val target = if (pcmLive) {
                val bi = ((i * bands.size) / smoothBars.size).coerceIn(0, bands.lastIndex)
                (bands[bi] * 1.15f).coerceIn(0.08f, 1f)
            } else {
                val norm = i.toFloat() / (smoothBars.size - 1)
                val centerWeight = sin(norm * PI).toFloat()
                val wave = 0.25f + 0.55f * abs(sin(animPhase * (1.2 + (i % 5) * 0.18) + i * 0.42)).toFloat()
                (0.08f + centerWeight * wave * (if (isPlaying) 0.85f else 0.55f)).coerceIn(0.08f, 0.96f)
            }
            smoothBars[i] = smoothBars[i] * 0.65f + target * 0.35f
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            revealOnlyGesture = !hudVisible
            revealHud()
            return true
        }
        if (event.action == MotionEvent.ACTION_UP) {
            if (revealOnlyGesture) {
                revealOnlyGesture = false
                return true
            }
            revealHud()
            val x = event.x; val y = event.y
            when {
                prevRect.contains(x, y) -> { onPrevClick?.invoke(); return true }
                playRect.contains(x, y) -> { onPlayPauseClick?.invoke(); return true }
                nextRect.contains(x, y) -> { onNextClick?.invoke(); return true }
                else -> { onStageClick?.invoke(); return true }
            }
        }
        if (event.action == MotionEvent.ACTION_CANCEL) revealOnlyGesture = false
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 60f || h < 60f) return
        val t = theme
        val isPortraitCard = w < h * 1.18f

        // Clip nicely inside rounded frame
        val corner = UiFactory.dp(context, 14f).toFloat()
        val clipPath = Path().apply {
            addRoundRect(RectF(2f, 2f, w - 2f, h - 2f), corner, corner, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Dramatic Sunset/Theme Sky Gradient
        val horizonY = h * (if (isPortraitCard) 0.62f else 0.64f)
        p.shader = LinearGradient(
            0f, 0f, 0f, horizonY,
            intArrayOf(t.skyTop, t.skyMid, t.skyHorizon),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, horizonY, p)
        p.shader = null

        // Glowing sun disc behind car
        val sunCx = w * (if (isPortraitCard) 0.36f else 0.32f)
        val sunCy = horizonY * 0.72f
        p.shader = RadialGradient(
            sunCx, sunCy, min(w, h) * 0.48f,
            intArrayOf(Color.parseColor("#CCFFF4D6"), UiFactory.withAlpha(t.skyHorizon, 160), Color.TRANSPARENT),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(sunCx, sunCy, min(w, h) * 0.48f, p)
        p.shader = null

        // Soft glowing sunset clouds
        p.color = UiFactory.withAlpha(t.skyHorizon, 62)
        drawCloudRibbon(canvas, w * 0.14f, h * 0.24f, w * 0.26f, h * 0.08f)
        drawCloudRibbon(canvas, w * 0.54f, h * 0.19f, w * 0.28f, h * 0.07f)

        // 2. City Skyline Silhouette
        drawSkyline(canvas, w, horizonY, t)

        // 3. Wet Reflective Asphalt Road Surface
        p.shader = LinearGradient(
            0f, horizonY, 0f, h,
            intArrayOf(UiFactory.blend(t.skyHorizon, Color.parseColor("#180C07"), 0.55f), Color.parseColor("#0A0604")),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, horizonY, w, h, p)
        p.shader = null

        // Golden/theme sunset road reflections
        p.shader = LinearGradient(
            sunCx - w * 0.25f, horizonY, sunCx + w * 0.25f, h,
            intArrayOf(UiFactory.withAlpha(t.skyHorizon, 90), Color.TRANSPARENT),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, horizonY, w * 0.68f, h, p)
        p.shader = null

        // Subtle dark right-side vignette for razor-sharp gauge & radio readability
        p.shader = LinearGradient(
            w * 0.46f, 0f, w, 0f,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#B8080402"), Color.parseColor("#D8060302")),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null

        // 4. Flowing decorative harmonic wave lines behind speedometer
        drawFlowingWaves(canvas, w, h, t, isPortraitCard)

        // 5. A selected photo becomes the full-stage media background; playback HUD is drawn above it.
        val photo = homeBitmap
        if (photo != null) {
            drawHomePhoto(canvas, photo, w, h, t)
        } else {
            if (isPortraitCard) {
                drawHeroCar(canvas, w * 0.36f, h * 0.56f, min(w * 0.56f, h * 0.72f), t)
            } else {
                drawHeroCar(canvas, w * 0.30f, h * 0.58f, min(w * 0.48f, h * 0.80f), t)
            }
        }

        drawGreeting(canvas, w, h, t)

        if (isPortraitCard) {
            drawPortraitHud(canvas, w, h, t)
        } else {
            drawLandscapeHud(canvas, w, h, t)
        }

        canvas.restore()
    }

    private fun drawHomePhoto(c: Canvas, bitmap: Bitmap, w: Float, h: Float, t: ThemePalette) {
        val dst = homePhotoDst(w, h)
        val src = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        val srcRatio = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        val dstRatio = dst.width() / dst.height().coerceAtLeast(1f)
        if (srcRatio > dstRatio) {
            val cropWidth = bitmap.height * dstRatio
            val left = (bitmap.width - cropWidth) / 2f
            src.set(left, 0f, left + cropWidth, bitmap.height.toFloat())
        } else {
            val cropHeight = bitmap.width / dstRatio
            val top = (bitmap.height - cropHeight) / 2f
            src.set(0f, top, bitmap.width.toFloat(), top + cropHeight)
        }
        val radius = UiFactory.dp(context, 13f).toFloat()
        val clip = Path().apply { addRoundRect(dst, radius, radius, Path.Direction.CW) }
        // Keep background waves, skyline, and other artwork from showing through the rounded corners.
        p.shader = null
        p.color = Color.parseColor("#0A0604")
        c.drawRect(dst, p)
        c.save()
        c.clipPath(clip)
        p.isFilterBitmap = true
        val sourceRect = Rect(src.left.toInt(), src.top.toInt(), src.right.toInt(), src.bottom.toInt())
        c.drawBitmap(bitmap, sourceRect, dst, p)
        p.shader = LinearGradient(dst.left, dst.top, dst.left, dst.bottom,
            intArrayOf(Color.parseColor("#14030A12"), Color.parseColor("#4A030A12")),
            floatArrayOf(0.08f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(dst, p)
        p.shader = null
        p.shader = LinearGradient(dst.left, dst.top, dst.right, dst.top,
            intArrayOf(Color.TRANSPARENT, Color.parseColor("#56030A12")),
            floatArrayOf(0.42f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(dst, p)
        p.shader = null
        s.strokeWidth = UiFactory.dp(context, 1.5f).toFloat()
        s.color = UiFactory.withAlpha(t.accentBright, 210)
        c.drawRoundRect(dst, radius, radius, s)
        c.restore()
    }

    private fun homePhotoDst(w: Float, h: Float) = RectF(0f, 0f, w, h)

    private fun drawGreeting(c: Canvas, w: Float, h: Float, t: ThemePalette) {
        val left = w * 0.045f
        val top = h * (if (homeBitmap != null) 0.245f else 0.045f)
        val minTextPx = UiFactory.dp(context, 13f).toFloat()
        val maxTextPx = UiFactory.dp(context, 26f).toFloat()
        val greetingSize = (h * 0.04f).coerceIn(minTextPx, maxTextPx) * greetingSizeScale
        val nameSize = (h * 0.038f).coerceIn(minTextPx, maxTextPx) * greetingSizeScale
        txt.typeface = Typeface.DEFAULT_BOLD
        txt.textSize = greetingSize
        val greetingMetrics = txt.fontMetrics
        val nameMetrics = if (greetingName.isNotBlank()) {
            txt.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            txt.textSize = nameSize
            txt.fontMetrics
        } else null
        val pad = UiFactory.dp(context, 6f).toFloat()
        val firstBaseline = top + pad - greetingMetrics.ascent
        val secondBaseline = if (nameMetrics != null) {
            firstBaseline + greetingMetrics.descent + UiFactory.dp(context, 2f) - nameMetrics.ascent
        } else firstBaseline
        val boxBottom = if (nameMetrics != null) secondBaseline + nameMetrics.descent + pad
            else firstBaseline + greetingMetrics.descent + pad
        val box = RectF(left, top, w * 0.58f, boxBottom)
        val radius = UiFactory.dp(context, 8f).toFloat()
        p.color = Color.parseColor("#22030A12")
        c.drawRoundRect(box, radius, radius, p)
        val textLeft = box.left + pad
        val textRight = box.right - pad
        val availableWidth = (textRight - textLeft).coerceAtLeast(0f)
        c.save()
        c.clipRect(textLeft, box.top, textRight, box.bottom)
        txt.textAlign = Paint.Align.LEFT
        txt.typeface = Typeface.DEFAULT_BOLD
        txt.color = if (greetingColor != Color.TRANSPARENT) greetingColor else t.accentBright
        txt.textSize = greetingSize
        txt.setShadowLayer(2f, 0f, 1f, Color.BLACK)
        c.drawText(ellipsizeSingleLine(greetingText, txt, availableWidth), textLeft, firstBaseline, txt)
        if (greetingName.isNotBlank()) {
            txt.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            txt.color = Color.WHITE
            txt.textSize = nameSize
            c.drawText(ellipsizeSingleLine(greetingName, txt, availableWidth), textLeft, secondBaseline, txt)
        }
        txt.clearShadowLayer()
        c.restore()
    }

    private fun ellipsizeSingleLine(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        if (paint.measureText(ellipsis) > maxWidth) return ""
        var end = text.length
        while (end > 0) {
            end -= 1
            if (end > 0 && end < text.length && Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) {
                end -= 1
            }
            val candidate = text.substring(0, end).trimEnd() + ellipsis
            if (paint.measureText(candidate) <= maxWidth) return candidate
        }
        return ellipsis
    }

    private fun drawLandscapeHud(c: Canvas, w: Float, h: Float, t: ThemePalette) {
        // Persistent, low-opacity spectrum at the upper right of the same photo surface.
        val eqLeft = w * 0.58f
        val eqRight = w * 0.97f
        val eqCy = h * 0.18f
        val eqMaxH = h * 0.075f
        drawEqualizerBars(c, eqLeft, eqRight, eqCy, eqMaxH, mirror = false, t = t)

        if (hudVisible) {
            txt.textAlign = Paint.Align.RIGHT
            txt.typeface = Typeface.DEFAULT_BOLD
            txt.color = Color.WHITE
            txt.textSize = (h * 0.075f).coerceIn(17f, 28f)
            txt.setShadowLayer(3f, 0f, 1f, Color.BLACK)
            c.drawText(radioLabel.take(28), eqRight, h * 0.34f, txt)
            txt.clearShadowLayer()

            // Larger Prev | Pause/Play | Next controls, centered along the bottom edge.
            val btnY = h * 0.905f
            val btnGap = w * 0.09f
            val btnR = (h * 0.075f).coerceIn(18f, 28f)
            drawTransportControls(c, w * 0.5f, btnY, btnGap, btnR, t)
        }
    }

    private fun drawPortraitHud(c: Canvas, w: Float, h: Float, t: ThemePalette) {
        // Larger, translucent top-right spectrum with no panel or border over the photo.
        val eqLeft = w * 0.54f
        val eqRight = w * 0.98f
        val eqCy = h * 0.17f
        val eqMaxH = h * 0.085f
        drawEqualizerBars(c, eqLeft, eqRight, eqCy, eqMaxH, mirror = false, t = t)

        if (hudVisible) {
            txt.textAlign = Paint.Align.RIGHT
            txt.typeface = Typeface.DEFAULT_BOLD
            txt.color = Color.WHITE
            txt.textSize = (h * 0.068f).coerceIn(16f, 25f)
            txt.setShadowLayer(3f, 0f, 1f, Color.BLACK)
            c.drawText(radioLabel.take(24), eqRight, h * 0.32f, txt)
            txt.clearShadowLayer()

            // Larger transport controls centered at the bottom.
            val btnR = (h * 0.07f).coerceIn(18f, 27f)
            drawTransportControls(c, w * 0.5f, h * 0.92f, w * 0.12f, btnR, t)
        }
    }

    private fun drawEqualizerBars(c: Canvas, left: Float, right: Float, baseY: Float, maxH: Float, mirror: Boolean, t: ThemePalette) {
        val count = 24
        val step = (right - left) / count
        val bw = (step * 0.48f).coerceAtLeast(2f)
        for (i in 0 until count) {
            val sampleIndex = (i * (smoothBars.size - 1) / (count - 1)).coerceIn(0, smoothBars.lastIndex)
            val amp = smoothBars[sampleIndex]
            val bx = left + i * step + (step - bw) * 0.5f
            val bh = (maxH * amp).coerceAtLeast(3f)
            if (mirror) {
                p.shader = LinearGradient(
                    bx, baseY - bh, bx, baseY + bh,
                    UiFactory.withAlpha(t.accentBright, 138), UiFactory.withAlpha(t.accent, 92), Shader.TileMode.CLAMP
                )
                c.drawRoundRect(bx, baseY - bh, bx + bw, baseY + bh, 2f, 2f, p)
            } else {
                p.shader = LinearGradient(
                    bx, baseY - bh, bx, baseY,
                    UiFactory.withAlpha(t.accentBright, 145), UiFactory.withAlpha(t.accent, 94), Shader.TileMode.CLAMP
                )
                c.drawRoundRect(bx, baseY - bh, bx + bw, baseY, 2f, 2f, p)
            }
        }
        p.shader = null
    }

    private fun drawFlowingWaves(c: Canvas, w: Float, h: Float, t: ThemePalette, isPortrait: Boolean) {
        val cy = h * (if (isPortrait) 0.52f else 0.62f)
        s.strokeWidth = 1.6f
        for (line in 0..5) {
            val path = Path()
            val startX = w * 0.45f
            val steps = 30
            for (i in 0..steps) {
                val frac = i.toFloat() / steps
                val x = startX + frac * (w - startX)
                val y = cy + sin(frac * PI * 2.5 + animPhase * 0.7 + line * 0.55).toFloat() * h * (0.08f + line * 0.018f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            s.color = UiFactory.withAlpha(t.accentBright, 32 - line * 4)
            c.drawPath(path, s)
        }
    }

    private fun drawMiniSpeedDial(c: Canvas, cx: Float, cy: Float, r: Float, t: ThemePalette) {
        // Metallic dish fill
        p.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(UiFactory.blend(Color.parseColor("#180E08"), t.accent, 0.25f), Color.parseColor("#E6060302")),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r, p)
        p.shader = null

        // Double glow bezel
        s.strokeWidth = (r * 0.045f).coerceAtLeast(2f)
        s.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, t.accentBright, t.accent, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 0.96f, s)
        s.shader = null
        s.strokeWidth = 1.5f
        s.color = UiFactory.withAlpha(t.accent, 110)
        c.drawCircle(cx, cy, r * 0.87f, s)

        // Speed arc + ticks 0..240
        val arcR = r * 0.78f
        val oval = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        s.strokeWidth = (r * 0.06f).coerceAtLeast(2.5f)
        s.color = UiFactory.withAlpha(t.gaugeTrack, 210)
        c.drawArc(oval, 135f, 270f, false, s)

        val frac = (speedKmh / 240f).coerceIn(0f, 1f)
        s.shader = LinearGradient(oval.left, oval.bottom, oval.right, oval.top, t.accent, t.accentBright, Shader.TileMode.CLAMP)
        c.drawArc(oval, 135f, (frac * 270f).coerceAtLeast(4f), false, s)
        s.shader = null

        txt.textAlign = Paint.Align.CENTER
        txt.typeface = Typeface.DEFAULT_BOLD
        txt.textSize = (r * 0.145f).coerceIn(7f, 13f)
        for (v in 0..240 step 10) {
            val deg = 135.0 + (v / 240.0) * 270.0
            val rad = Math.toRadians(deg)
            val isMajor = v % 40 == 0
            val isRed = v >= 200
            val r1 = r * 0.84f
            val r2 = r1 - (if (isMajor) r * 0.10f else r * 0.05f)
            s.strokeWidth = if (isMajor) 2f else 1.1f
            s.color = if (isRed) Color.parseColor("#EF4444") else if (isMajor) Color.WHITE else Color.parseColor("#88FFFFFF")
            c.drawLine(
                cx + (r1 * cos(rad)).toFloat(), cy + (r1 * sin(rad)).toFloat(),
                cx + (r2 * cos(rad)).toFloat(), cy + (r2 * sin(rad)).toFloat(), s
            )
            if (isMajor) {
                val rl = r * 0.62f
                txt.color = if (isRed) Color.parseColor("#FF7A7A") else Color.parseColor("#F5E6D6")
                c.drawText(
                    v.toString(),
                    cx + (rl * cos(rad)).toFloat(),
                    cy + (rl * sin(rad)).toFloat() + txt.textSize * 0.35f, txt
                )
            }
        }

        // Pointer tick
        val nRad = Math.toRadians(135.0 + frac * 270.0)
        s.color = t.accentBright
        s.strokeWidth = 2.5f
        c.drawLine(
            cx + (r * 0.56f * cos(nRad)).toFloat(), cy + (r * 0.56f * sin(nRad)).toFloat(),
            cx + (r * 0.84f * cos(nRad)).toFloat(), cy + (r * 0.84f * sin(nRad)).toFloat(), s
        )

        // Center speed text
        txt.color = t.accentBright
        txt.textSize = (r * 0.44f).coerceIn(13f, 34f)
        c.drawText(speedKmh.toInt().toString(), cx, cy + r * 0.08f, txt)
        txt.color = Color.parseColor("#EDE0D2")
        txt.textSize = (r * 0.15f).coerceIn(7f, 12f)
        c.drawText("km/h", cx, cy + r * 0.28f, txt)
    }

    private fun drawTransportControls(c: Canvas, cx: Float, cy: Float, gap: Float, r: Float, t: ThemePalette) {
        val hit = r * 1.45f
        prevRect.set(cx - gap - hit, cy - hit, cx - gap + hit, cy + hit)
        playRect.set(cx - hit, cy - hit, cx + hit, cy + hit)
        nextRect.set(cx + gap - hit, cy - hit, cx + gap + hit, cy + hit)

        p.color = t.accentBright
        // Prev |<
        val px = cx - gap
        c.drawRect(px - r * 0.46f, cy - r * 0.42f, px - r * 0.30f, cy + r * 0.42f, p)
        val pTri = Path().apply {
            moveTo(px + r * 0.42f, cy - r * 0.42f)
            lineTo(px - r * 0.24f, cy)
            lineTo(px + r * 0.42f, cy + r * 0.42f)
            close()
        }
        c.drawPath(pTri, p)

        // Pause || or Play >
        if (isPlaying) {
            c.drawRoundRect(cx - r * 0.34f, cy - r * 0.44f, cx - r * 0.08f, cy + r * 0.44f, 2f, 2f, p)
            c.drawRoundRect(cx + r * 0.08f, cy - r * 0.44f, cx + r * 0.34f, cy + r * 0.44f, 2f, 2f, p)
        } else {
            val playTri = Path().apply {
                moveTo(cx - r * 0.28f, cy - r * 0.46f)
                lineTo(cx + r * 0.46f, cy)
                lineTo(cx - r * 0.28f, cy + r * 0.46f)
                close()
            }
            c.drawPath(playTri, p)
        }

        // Next >|
        val nx = cx + gap
        val nTri = Path().apply {
            moveTo(nx - r * 0.42f, cy - r * 0.42f)
            lineTo(nx + r * 0.24f, cy)
            lineTo(nx - r * 0.42f, cy + r * 0.42f)
            close()
        }
        c.drawPath(nTri, p)
        c.drawRect(nx + r * 0.30f, cy - r * 0.42f, nx + r * 0.46f, cy + r * 0.42f, p)
    }

    private fun drawRadioAntennaMini(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        s.color = color
        s.strokeWidth = 2f
        c.drawLine(cx, cy, cx - r * 0.45f, cy + r * 0.9f, s)
        c.drawLine(cx, cy, cx + r * 0.45f, cy + r * 0.9f, s)
        c.drawLine(cx - r * 0.28f, cy + r * 0.55f, cx + r * 0.28f, cy + r * 0.55f, s)
        p.color = color
        c.drawCircle(cx, cy - r * 0.08f, r * 0.16f, p)
        c.drawArc(RectF(cx - r * 0.55f, cy - r * 0.62f, cx + r * 0.55f, cy + r * 0.48f), -50f, 100f, false, s)
        c.drawArc(RectF(cx - r * 0.55f, cy - r * 0.62f, cx + r * 0.55f, cy + r * 0.48f), 130f, 100f, false, s)
    }

    private fun drawCloudRibbon(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        c.drawOval(RectF(x, y, x + w, y + h), p)
        c.drawOval(RectF(x + w * 0.18f, y - h * 0.45f, x + w * 0.72f, y + h * 0.55f), p)
    }

    private fun drawSkyline(c: Canvas, w: Float, hy: Float, t: ThemePalette) {
        p.color = UiFactory.withAlpha(UiFactory.blend(t.skyMid, Color.BLACK, 0.72f), 205)
        val heights = floatArrayOf(0.18f, 0.34f, 0.26f, 0.48f, 0.30f, 0.22f, 0.38f, 0.15f, 0.42f, 0.28f, 0.19f, 0.32f, 0.20f)
        val bw = w / heights.size
        heights.forEachIndexed { idx, hf ->
            val left = idx * bw
            val top = hy - hy * hf * 0.58f
            c.drawRect(left, top, left + bw - 3f, hy, p)
        }
        // Subtle warm skyline windows
        p.color = UiFactory.withAlpha(t.accentBright, 85)
        heights.forEachIndexed { idx, hf ->
            if (idx % 2 == 0) {
                val left = idx * bw + bw * 0.22f
                val top = hy - hy * hf * 0.45f
                c.drawRect(left, top, left + 4f, top + 6f, p)
                c.drawRect(left + 10f, top + 12f, left + 14f, top + 18f, p)
            }
        }
    }

    /**
     * Crisp front-view sporty SUV/crossover vector (inspired directly by the mockup!)
     * Dynamically colored using theme.carColor & theme.carHighlight.
     */
    private fun drawHeroCar(c: Canvas, cx: Float, cy: Float, scale: Float, t: ThemePalette) {
        val u = scale / 200f
        c.save()
        c.translate(cx, cy)

        // Contact shadow beneath tires/bumper
        p.shader = RadialGradient(0f, 66 * u, 95 * u, intArrayOf(Color.parseColor("#DD000000"), Color.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawOval(RectF(-92 * u, 50 * u, 92 * u, 82 * u), p)
        p.shader = null

        // Tires
        p.color = Color.parseColor("#0C0D10")
        c.drawRoundRect(RectF(-82 * u, 30 * u, -54 * u, 68 * u), 7 * u, 7 * u, p)
        c.drawRoundRect(RectF(54 * u, 30 * u, 82 * u, 68 * u), 7 * u, 7 * u, p)

        // Side mirrors
        p.color = t.carColor
        c.drawRoundRect(RectF(-88 * u, -34 * u, -62 * u, -20 * u), 6 * u, 6 * u, p)
        c.drawRoundRect(RectF(62 * u, -34 * u, 88 * u, -20 * u), 6 * u, 6 * u, p)

        // Upper cabin / roof shell
        val roof = Path().apply {
            moveTo(-66 * u, -22 * u)
            lineTo(-48 * u, -60 * u)
            quadTo(0f, -66 * u, 48 * u, -60 * u)
            lineTo(66 * u, -22 * u)
            close()
        }
        p.shader = LinearGradient(0f, -66 * u, 0f, -20 * u, t.carHighlight, t.carColor, Shader.TileMode.CLAMP)
        c.drawPath(roof, p)
        p.shader = null

        // Windshield with sunset sky reflection
        val glass = Path().apply {
            moveTo(-58 * u, -24 * u)
            lineTo(-44 * u, -55 * u)
            quadTo(0f, -59 * u, 44 * u, -55 * u)
            lineTo(58 * u, -24 * u)
            close()
        }
        p.shader = LinearGradient(-40 * u, -56 * u, 30 * u, -22 * u, Color.parseColor("#2A2F3A"), Color.parseColor("#0A0D14"), Shader.TileMode.CLAMP)
        c.drawPath(glass, p)
        p.shader = null
        // Diagonal warm sky reflection across windshield
        val wRef = Path().apply {
            moveTo(-42 * u, -52 * u); lineTo(12 * u, -52 * u)
            lineTo(-10 * u, -25 * u); lineTo(-52 * u, -25 * u); close()
        }
        p.color = UiFactory.withAlpha(t.skyHorizon, 68)
        c.drawPath(wRef, p)

        // Lower body / hood / fenders
        val body = Path().apply {
            moveTo(-70 * u, -24 * u)
            lineTo(70 * u, -24 * u)
            quadTo(88 * u, -10 * u, 88 * u, 16 * u)
            lineTo(84 * u, 46 * u)
            quadTo(78 * u, 54 * u, 56 * u, 54 * u)
            lineTo(-56 * u, 54 * u)
            quadTo(-78 * u, 54 * u, -84 * u, 46 * u)
            lineTo(-88 * u, 16 * u)
            quadTo(-88 * u, -10 * u, -70 * u, -24 * u)
            close()
        }
        p.shader = LinearGradient(0f, -24 * u, 0f, 54 * u, t.carHighlight, UiFactory.blend(t.carColor, Color.BLACK, 0.35f), Shader.TileMode.CLAMP)
        c.drawPath(body, p)
        p.shader = null

        // Hood center sculpt crease lines
        s.color = UiFactory.withAlpha(Color.WHITE, 90)
        s.strokeWidth = 2f * u
        c.drawLine(-42 * u, -22 * u, -34 * u, -4 * u, s)
        c.drawLine(42 * u, -22 * u, 34 * u, -4 * u, s)
        s.color = UiFactory.withAlpha(Color.BLACK, 80)
        c.drawLine(-52 * u, -16 * u, -44 * u, 4 * u, s)
        c.drawLine(52 * u, -16 * u, 44 * u, 4 * u, s)

        // Aggressive black grille with horizontal louver slats
        val grille = Path().apply {
            moveTo(-48 * u, 2 * u); lineTo(48 * u, 2 * u)
            lineTo(42 * u, 20 * u); lineTo(-42 * u, 20 * u); close()
        }
        p.color = Color.parseColor("#0D0D10")
        c.drawPath(grille, p)
        p.color = t.carColor
        for (i in 0..2) {
            val gy = (6 + i * 5) * u
            c.drawRect(-43 * u, gy, 43 * u, gy + 1.6f * u, p)
        }

        // Lower intake & chrome/silver skid plate
        val lower = RectF(-42 * u, 28 * u, 42 * u, 44 * u)
        p.color = Color.parseColor("#0C0D10")
        c.drawRoundRect(lower, 4 * u, 4 * u, p)
        p.color = Color.parseColor("#333844")
        c.drawRoundRect(RectF(-34 * u, 45 * u, 34 * u, 51 * u), 3 * u, 3 * u, p)

        // Angled sharp LED headlights + glowing beams
        val hlL = Path().apply { moveTo(-76 * u, -4 * u); lineTo(-46 * u, 0f); lineTo(-50 * u, 9 * u); lineTo(-74 * u, 6 * u); close() }
        val hlR = Path().apply { moveTo(76 * u, -4 * u); lineTo(46 * u, 0f); lineTo(50 * u, 9 * u); lineTo(74 * u, 6 * u); close() }
        p.color = Color.parseColor("#E0F2FE")
        c.drawPath(hlL, p)
        c.drawPath(hlR, p)

        // Vertical glowing DRL fangs matching the mockup!
        val drlL = Path().apply { moveTo(-72 * u, 16 * u); lineTo(-65 * u, 18 * u); lineTo(-58 * u, 40 * u); lineTo(-64 * u, 40 * u); close() }
        val drlR = Path().apply { moveTo(72 * u, 16 * u); lineTo(65 * u, 18 * u); lineTo(58 * u, 40 * u); lineTo(64 * u, 40 * u); close() }
        p.color = Color.WHITE
        c.drawPath(drlL, p)
        c.drawPath(drlR, p)

        // Soft headlight & DRL lens flare halos
        val pulse = 0.85f + 0.15f * sin(animPhase * 2f).toFloat()
        listOf(-62 * u to 2 * u, 62 * u to 2 * u).forEach { (hx, hy) ->
            p.shader = RadialGradient(hx, hy, 22 * u * pulse, intArrayOf(Color.parseColor("#AAFFFFFF"), Color.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(hx, hy, 22 * u * pulse, p)
        }
        p.shader = null

        c.restore()
    }
}
