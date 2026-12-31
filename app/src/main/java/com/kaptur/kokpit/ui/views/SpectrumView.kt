package com.kaptur.kokpit.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.audiofx.Visualizer
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * 14 REAL Audio-Reactive Winamp & MilkDrop visualizers driven by android.media.audiofx.Visualizer FFT!
 * Includes:
 * - 3D Perspektif Tünel (Photo 4)
 * - Altıgen Gece Bar (Photo 6)
 * - Classic Winamp LED Peak-Hold Bars
 * - 3D Wireframe Sphere, Kaleidoscope, Plasma, Starburst, Matrix, Galaxy, Wave, Mirror, Circular EQ, Orb
 */
class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var isAnimating: Boolean = false
        set(value) {
            field = value
            if (value) {
                startVisualizerIfNeeded()
                invalidate()
            } else {
                stopVisualizer()
            }
        }

    var useRealPcm: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            stopVisualizer()
            if (isAnimating) startVisualizerIfNeeded()
            invalidate()
        }

    var visualizerStyle: Int = STYLE_PERSPECTIVE_3D
        set(value) {
            field = ((value % STYLE_COUNT) + STYLE_COUNT) % STYLE_COUNT
            invalidate()
        }

    var primaryColor: Int = Color.parseColor("#28C8F0")
        set(value) { field = value; invalidate() }

    var secondaryColor: Int = Color.parseColor("#E2B857")
        set(value) { field = value; invalidate() }

    private var audioSessionId: Int = 0
    private var visualizer: Visualizer? = null
    private var hasLiveAudio: Boolean = false
    private val fftBands = FloatArray(32) { 0f }
    private val smoothBands = FloatArray(32) { 0.08f }
    private val waveSamples = FloatArray(64) { 0f }
    private var bassEnergy: Float = 0f
    private var midEnergy: Float = 0f

    private var phase = 0f
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 5f }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val peaks = FloatArray(32) { 0.08f }
    private val stars = List(60) { Triple(Random.nextFloat(), Random.nextFloat(), 1.2f + Random.nextFloat() * 3.0f) }
    private val drops = FloatArray(26) { Random.nextFloat() }
    private val hsv = FloatArray(3)

    fun attachAudioSession(sessionId: Int) {
        if (audioSessionId == sessionId && visualizer != null) return
        audioSessionId = sessionId
        stopVisualizer()
        if (isAnimating) startVisualizerIfNeeded()
    }

    private fun startVisualizerIfNeeded() {
        // Real PCM FFT from ExoPlayer (RealFftAudioProcessor) is primary & immune to OS restrictions.
        // Only attach legacy Visualizer for non-ExoPlayer audio (like WebView YouTube).
        if (useRealPcm && com.kaptur.kokpit.service.RealAudioAnalyzer.hasRecentPcm()) return
        if (visualizer != null) return
        try {
            val v = Visualizer(audioSessionId.coerceAtLeast(0))
            v.captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(256)
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                    if (waveform == null) return
                    val step = (waveform.size / waveSamples.size).coerceAtLeast(1)
                    var sum = 0f
                    for (i in waveSamples.indices) {
                        val idx = (i * step).coerceAtMost(waveform.lastIndex)
                        val vNorm = ((waveform[idx].toInt() and 0xFF) - 128) / 128f
                        waveSamples[i] = vNorm
                        sum += abs(vNorm)
                    }
                    hasLiveAudio = sum > 0.25f
                }

                override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft == null || fft.size < 4) return
                    val bins = fft.size / 2
                    var bass = 0f
                    var mid = 0f
                    for (i in fftBands.indices) {
                        val k = ((i + 1) * bins / (fftBands.size + 4)).coerceIn(1, bins - 1)
                        val r = fft[k * 2].toFloat()
                        val im = fft[k * 2 + 1].toFloat()
                        val mag = (hypot(r, im) / 48f).coerceIn(0f, 1.0f)
                        fftBands[i] = mag
                        if (i < 6) bass += mag
                        else if (i < 18) mid += mag
                    }
                    bassEnergy = (bass / 6f).coerceIn(0f, 1f)
                    midEnergy = (mid / 12f).coerceIn(0f, 1f)
                    if (bassEnergy > 0.03f || midEnergy > 0.03f) hasLiveAudio = true
                }
            }, Visualizer.getMaxCaptureRate() / 2, true, true)
            v.enabled = true
            visualizer = v
        } catch (_: Throwable) {
            visualizer = null
            hasLiveAudio = false
        }
    }

    private fun stopVisualizer() {
        try { visualizer?.enabled = false; visualizer?.release() } catch (_: Throwable) {}
        visualizer = null
        hasLiveAudio = false
    }

    override fun onDetachedFromWindow() {
        stopVisualizer()
        super.onDetachedFromWindow()
    }

    fun cycleStyle(): String {
        visualizerStyle = (visualizerStyle + 1) % STYLE_COUNT
        return styleName(visualizerStyle)
    }

    private fun band(i: Int): Float {
        val idx = ((i % smoothBands.size) + smoothBands.size) % smoothBands.size
        return smoothBands[idx]
    }

    private fun stepBands() {
        val pcmLive = useRealPcm && com.kaptur.kokpit.service.RealAudioAnalyzer.hasRecentPcm()
        if (pcmLive && isAnimating) {
            val bands = com.kaptur.kokpit.service.RealAudioAnalyzer.fftBands
            val wave = com.kaptur.kokpit.service.RealAudioAnalyzer.waveSamples
            bassEnergy = com.kaptur.kokpit.service.RealAudioAnalyzer.bassEnergy
            midEnergy = com.kaptur.kokpit.service.RealAudioAnalyzer.midEnergy
            hasLiveAudio = true
            for (i in waveSamples.indices) {
                if (i < wave.size) waveSamples[i] = wave[i]
            }
            for (i in smoothBands.indices) {
                val target = if (i < bands.size) bands[i] else 0f
                smoothBands[i] = if (target > smoothBands[i]) {
                    smoothBands[i] * 0.25f + target * 0.75f
                } else {
                    (smoothBands[i] * 0.78f + target * 0.22f).coerceAtLeast(0.01f)
                }
                if (smoothBands[i] > peaks[i]) peaks[i] = smoothBands[i]
                else peaks[i] = (peaks[i] - 0.018f).coerceAtLeast(smoothBands[i])
            }
            return
        }

        // Secondary fallback only if OS Visualizer captured non-zero external audio (e.g. YouTube)
        for (i in smoothBands.indices) {
            val target = if (hasLiveAudio && isAnimating) fftBands[i] else 0.02f
            smoothBands[i] = if (target > smoothBands[i]) {
                smoothBands[i] * 0.30f + target * 0.70f
            } else {
                (smoothBands[i] * 0.80f + target * 0.20f).coerceAtLeast(0.02f)
            }
            if (smoothBands[i] > peaks[i]) peaks[i] = smoothBands[i]
            else peaks[i] = (peaks[i] - 0.015f).coerceAtLeast(smoothBands[i])
        }
    }

    private fun rainbow(hueShift: Float, sat: Float = 0.92f, v: Float = 1f, alpha: Int = 255): Int {
        hsv[0] = ((hueShift % 360f) + 360f) % 360f
        hsv[1] = sat; hsv[2] = v
        return Color.HSVToColor(alpha, hsv)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        stepBands()
        when (visualizerStyle) {
            STYLE_PERSPECTIVE_3D -> drawPerspective3dTunnel(canvas)
            STYLE_HEXAGON_NIGHT -> drawHexagonNight(canvas)
            STYLE_WINAMP_BARS -> drawWinampBars(canvas)
            STYLE_SINGLE_WAVE -> drawSingleWave(canvas)
            STYLE_MEDIA_WATERMARK -> drawMediaWatermark(canvas)
            STYLE_RADIO_GOLD_BARS -> drawRadioGoldBars(canvas)
            STYLE_WAVE -> drawWave(canvas)
            STYLE_MIRROR -> drawMirrorBars(canvas)
            STYLE_CIRCULAR_EQ -> drawCircularEq(canvas)
            STYLE_TUNNEL -> drawTunnel(canvas)
            STYLE_SPHERE -> drawWireSphere(canvas)
            STYLE_KALEIDOSCOPE -> drawKaleidoscope(canvas)
            STYLE_PLASMA -> drawPlasma(canvas)
            STYLE_STARBURST -> drawStarburst(canvas)
            STYLE_MATRIX -> drawMatrixRain(canvas)
            STYLE_GALAXY -> drawGalaxySpiral(canvas)
            else -> drawOrb(canvas)
        }
        if (isAnimating) {
            phase += 0.085f + bassEnergy * 0.06f
            postInvalidateOnAnimation()
        }
    }

    // 12: 3D Perspektif Tünel (matching Photo 4!)
    private fun drawPerspective3dTunnel(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f; val cy = h * 0.56f
        val rx = w * 0.40f; val ry = h * 0.24f
        val bars = 44

        // Perspective concentric rings
        for (r in 1..4) {
            val f = r / 4f
            ringPaint.strokeWidth = 2f
            ringPaint.color = rainbow(r * 75f + phase * 30f, 0.85f, 1f, 130)
            canvas.drawOval(cx - rx * f, cy - ry * f, cx + rx * f, cy + ry * f, ringPaint)
        }

        // Floor radial spokes + rising vertical neon bars
        for (i in 0 until bars) {
            val ang = (i.toFloat() / bars) * Math.PI * 2.0 + phase * 0.12
            val innerX = cx + (rx * 0.20f * cos(ang)).toFloat()
            val innerY = cy + (ry * 0.20f * sin(ang)).toFloat()
            val bx = cx + (rx * cos(ang)).toFloat()
            val by = cy + (ry * sin(ang)).toFloat()
            val amp = band(i)
            val color = rainbow((i.toFloat() / bars) * 360f + phase * 22f, 0.95f, 1f)
            barPaint.strokeWidth = 2f
            barPaint.color = color
            barPaint.alpha = 115
            canvas.drawLine(innerX, innerY, bx, by, barPaint)

            val barH = h * (0.08f + amp * 0.38f)
            barPaint.strokeWidth = 4f
            barPaint.alpha = 240
            canvas.drawLine(bx, by, bx, by - barH, barPaint)
            dotPaint.color = Color.WHITE
            canvas.drawCircle(bx, by - barH, 3f, dotPaint)
        }
    }

    // 13: Altıgen Gece Bar (matching Photo 6!)
    private fun drawHexagonNight(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cols = 10
        val gapX = 6f
        val cw = (w - gapX * (cols + 1)) / cols
        val rows = 8
        val hexH = (h * 0.78f) / rows
        val baseY = h * 0.92f
        for (c in 0 until cols) {
            val lit = (band(c * 2) * rows).toInt().coerceIn(1, rows)
            val x = gapX + c * (cw + gapX)
            for (r in 0 until lit) {
                val y = baseY - r * hexH
                val path = Path().apply {
                    moveTo(x + cw * 0.15f, y)
                    lineTo(x + cw * 0.85f, y)
                    lineTo(x + cw, y - hexH * 0.42f)
                    lineTo(x + cw * 0.85f, y - hexH * 0.84f)
                    lineTo(x + cw * 0.15f, y - hexH * 0.84f)
                    lineTo(x, y - hexH * 0.42f)
                    close()
                }
                val colColor = rainbow(270f - (c.toFloat() / cols) * 180f + phase * 18f, 0.85f, 1f, 195)
                fillPaint.color = colColor
                canvas.drawPath(path, fillPaint)
                ringPaint.strokeWidth = 1.6f; ringPaint.color = Color.WHITE; ringPaint.alpha = 110
                canvas.drawPath(path, ringPaint)
            }
        }
    }

    private fun drawOrb(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f; val cy = h / 2f
        val maxR = min(w, h) * 0.44f
        if (maxR < 10f) return
        val pulse = 1.0f + bassEnergy * 0.18f + (if (isAnimating) sin(phase.toDouble()).toFloat() * 0.04f else 0f)
        stars.take(36).forEachIndexed { idx, (sx, sy, sr) ->
            val twinkle = if (isAnimating) (0.4f + 0.6f * ((sin(phase * 1.3 + idx) + 1.0) / 2.0)).toFloat() else 0.35f
            dotPaint.color = Color.argb((twinkle * 180).toInt(), 210, 240, 255)
            canvas.drawCircle(cx + (sx - 0.5f) * w * 0.9f, cy + (sy - 0.5f) * h * 0.9f, sr, dotPaint)
        }
        for (i in 1..4) {
            val r = maxR * (0.42f + i * 0.14f) * pulse
            ringPaint.strokeWidth = if (i == 1) 4f else 2.2f
            ringPaint.color = primaryColor
            ringPaint.alpha = (210 - i * 40).coerceIn(40, 220)
            canvas.drawCircle(cx, cy, r, ringPaint)
        }
        val bars = 40
        for (i in 0 until bars) {
            val ang = (i.toFloat() / bars) * Math.PI * 2.0
            val amp = band(i)
            val r1 = maxR * 0.42f; val r2 = r1 + maxR * 0.28f * amp
            barPaint.color = if (i % 4 == 0) secondaryColor else primaryColor
            barPaint.alpha = if (isAnimating) 225 else 80
            canvas.drawLine(cx + (r1 * cos(ang)).toFloat(), cy + (r1 * sin(ang)).toFloat(), cx + (r2 * cos(ang)).toFloat(), cy + (r2 * sin(ang)).toFloat(), barPaint)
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
        val padX = w * 0.05f; val padY = h * 0.10f
        val barCount = 24; val gap = 4.5f
        val bw = (((w - padX * 2f) - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
        val segCount = 14; val segGap = 3.5f
        val segH = (((h - padY * 2f) - segGap * (segCount - 1)) / segCount).coerceAtLeast(2.5f)
        for (i in 0 until barCount) {
            val lit = (band(i) * segCount).toInt().coerceIn(1, segCount)
            val peakSeg = (peaks[i] * segCount).toInt().coerceIn(0, segCount - 1)
            val x = padX + i * (bw + gap)
            for (s in 0 until segCount) {
                val y = h - padY - (s + 1) * segH - s * segGap
                fillPaint.color = when {
                    s < lit && s >= 11 -> Color.parseColor("#EF4444")
                    s < lit && s >= 7 -> Color.parseColor("#FACC15")
                    s < lit -> Color.parseColor("#22C55E")
                    s == peakSeg && isAnimating -> Color.WHITE
                    else -> Color.parseColor("#18FFFFFF")
                }
                canvas.drawRoundRect(x, y, x + bw, y + segH, 3f, 3f, fillPaint)
            }
        }
    }

    private fun drawWave(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cy = h / 2f
        val ampMax = h * (0.34f + bassEnergy * 0.12f)
        wavePaint.shader = LinearGradient(0f, 0f, w, 0f, primaryColor, secondaryColor, Shader.TileMode.CLAMP)
        for (layer in 0..2) {
            val path = Path(); val steps = waveSamples.size - 1
            for (i in 0..steps) {
                val norm = i.toFloat() / steps; val x = norm * w
                val sample = if (hasLiveAudio) waveSamples[i] else {
                    val env = sin(norm * Math.PI).toFloat()
                    sin(norm * Math.PI * 2 * (3.5 + layer * 1.3) + phase * (2.0 - layer * 0.35)).toFloat() * env * 0.7f
                }
                val y = cy + sample * ampMax * (1f - layer * 0.22f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            wavePaint.strokeWidth = (6f - layer * 1.5f).coerceAtLeast(2f)
            wavePaint.alpha = 235 - layer * 60
            canvas.drawPath(path, wavePaint)
        }
        wavePaint.shader = null
    }

    private fun drawSingleWave(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cy = h / 2f
        val ampMax = h * (0.38f + bassEnergy * 0.14f)
        val path = Path()
        val steps = waveSamples.size - 1
        for (i in 0..steps) {
            val norm = i.toFloat() / steps
            val x = norm * w
            val sample = if (hasLiveAudio) {
                waveSamples[i]
            } else {
                val envelope = (0.35f + 0.65f * sin(norm * Math.PI).toFloat())
                sin(norm * Math.PI * 4.2 + phase).toFloat() * envelope * 0.72f
            }
            val y = cy + sample * ampMax
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        wavePaint.shader = LinearGradient(0f, cy, w, cy, primaryColor, secondaryColor, Shader.TileMode.CLAMP)
        wavePaint.alpha = 72
        wavePaint.strokeWidth = (h * 0.19f).coerceAtLeast(8f)
        canvas.drawPath(path, wavePaint)
        wavePaint.alpha = 245
        wavePaint.strokeWidth = (h * 0.065f).coerceIn(3f, 5.5f)
        canvas.drawPath(path, wavePaint)
        wavePaint.shader = null
    }

    private fun drawMediaWatermark(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w * 0.5f
        val cy = h * 0.5f
        val rx = w * 0.43f
        val ry = h * 0.30f

        wavePaint.shader = LinearGradient(0f, 0f, w, h, primaryColor, secondaryColor, Shader.TileMode.CLAMP)
        floatArrayOf(1f, 0.68f).forEachIndexed { layer, scale ->
            val path = Path()
            val steps = 64
            for (point in 0..steps) {
                val angle = point.toDouble() / steps * Math.PI * 2.0 + phase.toDouble() * (if (layer == 0) 0.025 else -0.018)
                val x = cx + rx * scale * cos(angle).toFloat()
                val y = cy + ry * scale * sin(angle).toFloat()
                if (point == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            wavePaint.strokeWidth = (h * (if (layer == 0) 0.018f else 0.012f)).coerceIn(1f, 3f)
            wavePaint.alpha = if (isAnimating) 92 - layer * 24 else 62 - layer * 16
            canvas.drawPath(path, wavePaint)
        }
        wavePaint.shader = null

        val bars = 48
        barPaint.strokeWidth = (w / bars * 0.42f).coerceIn(1.4f, 3.4f)
        for (i in 0 until bars) {
            val angle = i.toDouble() / bars * Math.PI * 2.0 + phase.toDouble() * 0.025
            val amp = band(i)
            val inner = 0.76f
            val outer = 0.96f + amp * 0.34f
            val x1 = cx + rx * inner * cos(angle).toFloat()
            val y1 = cy + ry * inner * sin(angle).toFloat()
            val x2 = cx + rx * outer * cos(angle).toFloat()
            val y2 = cy + ry * outer * sin(angle).toFloat()
            val hue = 205f + i * (300f / bars) + phase * 5f
            barPaint.color = rainbow(hue, 0.96f, 1f, if (isAnimating) 190 else 148)
            canvas.drawLine(x1, y1, x2, y2, barPaint)
            if (i % 3 == 0) {
                dotPaint.color = rainbow(hue + 10f, 0.9f, 1f, if (isAnimating) 205 else 155)
                canvas.drawCircle(x2, y2, (barPaint.strokeWidth * 0.62f).coerceAtLeast(1.2f), dotPaint)
            }
        }
    }

    /** Compact, symmetric gold bar spectrum modeled after the radio HUD reference. */
    private fun drawRadioGoldBars(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val count = (w / 6f).toInt().coerceIn(16, 42)
        val slot = w / count
        val barW = (slot * 0.42f).coerceAtLeast(1.4f)
        val centerY = h * 0.5f
        val baseGold = Color.parseColor("#F0B85D")
        val highlightGold = Color.parseColor("#FFE0A0")

        for (i in 0 until count) {
            val x = slot * (i + 0.5f)
            val position = i.toFloat() / (count - 1) * 2f - 1f
            val envelope = (1f - abs(position) * 0.82f).coerceAtLeast(0.18f)
            val fallback = if (isAnimating && !hasLiveAudio) {
                (0.12f + 0.78f * abs(sin(phase + i * 0.43f))).toFloat()
            } else {
                band(i)
            }
            val amplitude = (fallback * envelope).coerceIn(0.04f, 1f)
            val halfHeight = (h * (0.07f + amplitude * 0.40f)).coerceAtMost(h * 0.47f)
            val rect = android.graphics.RectF(x - barW / 2f, centerY - halfHeight, x + barW / 2f, centerY + halfHeight)

            fillPaint.color = Color.argb(if (isAnimating) 48 else 28, 255, 181, 81)
            canvas.drawRoundRect(
                android.graphics.RectF(rect.left - barW * 0.45f, rect.top - h * 0.025f, rect.right + barW * 0.45f, rect.bottom + h * 0.025f),
                barW, barW, fillPaint
            )
            fillPaint.color = if (i % 4 == 0) highlightGold else baseGold
            fillPaint.alpha = if (isAnimating) 238 else 172
            canvas.drawRoundRect(rect, barW * 0.48f, barW * 0.48f, fillPaint)
        }
        fillPaint.alpha = 255
    }

    private fun drawMirrorBars(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cy = h / 2f; val padX = w * 0.05f
        val count = 28; val gap = 4.5f
        val bw = ((w - padX * 2f - gap * (count - 1)) / count).coerceAtLeast(3f)
        for (i in 0 until count) {
            val amp = band(i)
            val halfH = (h * 0.44f * amp).coerceAtLeast(4f)
            val x = padX + i * (bw + gap)
            fillPaint.shader = LinearGradient(x, cy - halfH, x, cy + halfH, rainbow(phase * 45f + i * 12f), primaryColor, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(x, cy - halfH, x + bw, cy + halfH, 6f, 6f, fillPaint)
        }
        fillPaint.shader = null
    }

    private fun drawCircularEq(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h / 2f
        val baseR = min(w, h) * (0.22f + bassEnergy * 0.04f); val maxLen = min(w, h) * 0.24f
        val bars = 48
        barPaint.strokeWidth = (min(w, h) * 0.018f).coerceAtLeast(3f)
        for (i in 0 until bars) {
            val ang = (i.toFloat() / bars) * Math.PI * 2.0 + phase * 0.16
            val r2 = baseR + maxLen * band(i)
            barPaint.color = rainbow(i * 7.5f + phase * 35f, 0.88f, 1f)
            canvas.drawLine(cx + (baseR * cos(ang)).toFloat(), cy + (baseR * sin(ang)).toFloat(), cx + (r2 * cos(ang)).toFloat(), cy + (r2 * sin(ang)).toFloat(), barPaint)
        }
        ringPaint.strokeWidth = 3f; ringPaint.color = primaryColor; ringPaint.alpha = 180
        canvas.drawCircle(cx, cy, baseR * 0.92f, ringPaint)
    }

    private fun drawTunnel(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h / 2f
        val maxR = min(w, h) * (0.58f + bassEnergy * 0.12f)
        val rings = 14
        for (i in 0 until rings) {
            val t = ((i.toFloat() / rings) + (phase * 0.14f)) % 1.0f
            val r = maxR * (t * t)
            val sides = 8; val rot = phase * 0.5 + t * 2.8
            val path = Path()
            for (s in 0..sides) {
                val a = (s.toFloat() / sides) * Math.PI * 2.0 + rot
                val px = cx + (r * cos(a)).toFloat(); val py = cy + (r * sin(a)).toFloat()
                if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            ringPaint.strokeWidth = (1.5f + t * 4.5f)
            ringPaint.color = rainbow(phase * 60f + i * 28f, 0.95f, 1f, (t * 240).toInt().coerceIn(30, 240))
            canvas.drawPath(path, ringPaint)
        }
    }

    private fun drawWireSphere(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h / 2f
        val r = min(w, h) * (0.28f + bassEnergy * 0.08f)
        stars.forEachIndexed { idx, (sx, sy, sr) ->
            val ang = idx * 0.42 + phase * (0.4 + (idx % 3) * 0.25)
            val dist = r * (1.05f + sx * 0.85f)
            dotPaint.color = rainbow(195f + idx * 4f + phase * 18f, 0.7f, 1f, 205)
            canvas.drawCircle(cx + (dist * cos(ang)).toFloat(), cy + (dist * sin(ang) * (0.55f + sy * 0.4f)).toFloat(), sr * (1.2f + midEnergy * 0.8f), dotPaint)
        }
        ringPaint.color = Color.parseColor("#B4E2FF"); ringPaint.strokeWidth = 2f; ringPaint.alpha = 215
        canvas.drawCircle(cx, cy, r, ringPaint)
        for (i in 1..4) {
            val wOval = r * (i / 4.5f); canvas.drawOval(cx - wOval, cy - r, cx + wOval, cy + r, ringPaint)
            val hOval = r * (i / 4.5f); canvas.drawOval(cx - r, cy - hOval, cx + r, cy + hOval, ringPaint)
        }
    }

    private fun drawKaleidoscope(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h / 2f
        val maxR = min(w, h) * (0.42f + bassEnergy * 0.12f)
        val petals = 12
        for (layer in 0..2) {
            val lr = maxR * (0.45f + layer * 0.26f)
            for (i in 0 until petals) {
                val a = (i.toFloat() / petals) * Math.PI * 2.0 + phase * (0.45 - layer * 0.16)
                val pulse = 0.65f + band(i + layer * 4) * 0.45f
                val path = Path().apply {
                    moveTo(cx, cy)
                    quadTo(cx + (lr * 0.55f * cos(a - 0.35)).toFloat(), cy + (lr * 0.55f * sin(a - 0.35)).toFloat(), cx + (lr * pulse * cos(a)).toFloat(), cy + (lr * pulse * sin(a)).toFloat())
                    quadTo(cx + (lr * 0.55f * cos(a + 0.35)).toFloat(), cy + (lr * 0.55f * sin(a + 0.35)).toFloat(), cx, cy)
                }
                fillPaint.color = rainbow(phase * 55f + i * 30f + layer * 65f, 0.9f, 1f, 130 - layer * 22)
                canvas.drawPath(path, fillPaint)
            }
        }
    }

    private fun drawPlasma(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val base = min(w, h) * (0.36f + bassEnergy * 0.14f)
        for (i in 0..5) {
            val ox = w * (0.5f + 0.30f * cos(phase * (0.7 + i * 0.15) + i * 1.1).toFloat())
            val oy = h * (0.5f + 0.28f * sin(phase * (0.6 + i * 0.18) + i * 1.7).toFloat())
            val r = base * (0.65f + band(i * 4) * 0.55f)
            orbPaint.shader = RadialGradient(ox, oy, r.coerceAtLeast(10f), intArrayOf(rainbow(phase * 48f + i * 62f, 0.95f, 1f, 165), Color.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(ox, oy, r, orbPaint)
        }
        orbPaint.shader = null
    }

    private fun drawStarburst(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h / 2f
        val maxR = min(w, h) * 0.49f; val rays = 56
        barPaint.strokeWidth = 3f
        for (i in 0 until rays) {
            val ang = (i.toFloat() / rays) * Math.PI * 2.0 + phase * 0.18
            val amp = 0.22f + band(i) * 0.78f
            barPaint.color = rainbow(12f + amp * 38f + (i % 5) * 14f, 0.95f, 1f, 225)
            canvas.drawLine(cx + (maxR * 0.12f * cos(ang)).toFloat(), cy + (maxR * 0.12f * sin(ang)).toFloat(), cx + (maxR * amp * cos(ang)).toFloat(), cy + (maxR * amp * sin(ang)).toFloat(), barPaint)
        }
        orbPaint.shader = RadialGradient(cx, cy, maxR * (0.28f + bassEnergy * 0.1f), intArrayOf(Color.WHITE, Color.parseColor("#FF6B00"), Color.TRANSPARENT), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, maxR * (0.28f + bassEnergy * 0.1f), orbPaint)
        orbPaint.shader = null
    }

    private fun drawMatrixRain(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cols = drops.size; val cw = w / cols
        barPaint.strokeWidth = (cw * 0.48f).coerceAtLeast(4f)
        for (i in 0 until cols) {
            if (isAnimating) drops[i] = (drops[i] + 0.018f + band(i) * 0.035f) % 1.25f
            val headY = drops[i] * h; val tailLen = h * (0.20f + band(i) * 0.20f)
            val x = i * cw + cw / 2f
            barPaint.shader = LinearGradient(x, headY - tailLen, x, headY, Color.TRANSPARENT, rainbow(115f + i * 10f + phase * 30f, 0.95f, 1f), Shader.TileMode.CLAMP)
            canvas.drawLine(x, headY - tailLen, x, headY, barPaint)
            dotPaint.color = Color.WHITE
            canvas.drawCircle(x, headY, cw * 0.22f, dotPaint)
        }
        barPaint.shader = null
    }

    private fun drawGalaxySpiral(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2f; val cy = h / 2f
        val maxR = min(w, h) * (0.44f + bassEnergy * 0.08f); val points = 110
        for (arm in 0..1) {
            for (i in 1..points) {
                val f = i.toFloat() / points
                val ang = f * Math.PI * 5.0 + arm * Math.PI + phase * 0.7
                val r = maxR * f
                dotPaint.color = rainbow(f * 320f + phase * 65f + arm * 140f, 0.9f, 1f, ((1f - f * 0.45f) * 235).toInt())
                canvas.drawCircle(cx + (r * cos(ang)).toFloat(), cy + (r * sin(ang)).toFloat(), 2f + (1f - f) * 4.5f + band(i) * 2f, dotPaint)
            }
        }
    }

    companion object {
        const val STYLE_ORB = 0
        const val STYLE_WINAMP_BARS = 1
        const val STYLE_WAVE = 2
        const val STYLE_MIRROR = 3
        const val STYLE_CIRCULAR_EQ = 4
        const val STYLE_TUNNEL = 5
        const val STYLE_SPHERE = 6
        const val STYLE_KALEIDOSCOPE = 7
        const val STYLE_PLASMA = 8
        const val STYLE_STARBURST = 9
        const val STYLE_MATRIX = 10
        const val STYLE_GALAXY = 11
        const val STYLE_PERSPECTIVE_3D = 12
        const val STYLE_HEXAGON_NIGHT = 13
        const val STYLE_SINGLE_WAVE = 14
        const val STYLE_MEDIA_WATERMARK = 15
        const val STYLE_RADIO_GOLD_BARS = 16
        const val STYLE_COUNT = 17

        val ALL_NAMES: List<String> = (0 until STYLE_COUNT).map { styleName(it) }

        fun styleName(style: Int): String = when (style) {
            STYLE_PERSPECTIVE_3D -> "3D Perspektif Tünel"
            STYLE_HEXAGON_NIGHT -> "Altıgen Gece Bar"
            STYLE_SINGLE_WAVE -> "Tek Ses Dalgası"
            STYLE_MEDIA_WATERMARK -> "Elips Filigran Spektrum"
            STYLE_RADIO_GOLD_BARS -> "Altın Radyo Çubukları"
            STYLE_WINAMP_BARS -> "Winamp Klasik Bar"
            STYLE_WAVE -> "Winamp Dalga"
            STYLE_MIRROR -> "Ayna Spektrum"
            STYLE_CIRCULAR_EQ -> "Daire Ekolayzer"
            STYLE_TUNNEL -> "MilkDrop 3D Tünel"
            STYLE_SPHERE -> "3D Küre & Yıldızlar"
            STYLE_KALEIDOSCOPE -> "Kaleydoskop Fraktal"
            STYLE_PLASMA -> "Plazma Nebula"
            STYLE_STARBURST -> "Kıvılcım Patlaması"
            STYLE_MATRIX -> "Gökkuşağı Matrix"
            STYLE_GALAXY -> "Çift Spiral Galaksi"
            else -> "Küresel Orb"
        }
    }
}
