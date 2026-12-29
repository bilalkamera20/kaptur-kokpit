package com.kaptur.kokpit.service

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Thread-safe real-time audio spectrum state filled directly from ExoPlayer decoded PCM frames.
 * 100% immune to Android Visualizer restrictions, Bluetooth, Samsung OneUI, and Android Auto!
 */
object RealAudioAnalyzer {
    const val BAND_COUNT = 32
    const val WAVE_COUNT = 64

    @Volatile var fftBands: FloatArray = FloatArray(BAND_COUNT)
    @Volatile var waveSamples: FloatArray = FloatArray(WAVE_COUNT)
    @Volatile var bassEnergy: Float = 0f
    @Volatile var midEnergy: Float = 0f
    @Volatile var trebleEnergy: Float = 0f
    @Volatile var rmsEnergy: Float = 0f
    @Volatile var lastFrameMs: Long = 0L

    fun hasRecentPcm(): Boolean = (System.currentTimeMillis() - lastFrameMs) < 600L

    fun reset() {
        fftBands = FloatArray(BAND_COUNT)
        waveSamples = FloatArray(WAVE_COUNT)
        bassEnergy = 0f
        midEnergy = 0f
        trebleEnergy = 0f
        rmsEnergy = 0f
    }
}

/**
 * Fast 256-point Radix-2 FFT AudioProcessor tapped directly into ExoPlayer's AudioSink.
 * Every audio sample from Radio, TV, IPTV, and Local Media drives the Winamp visualizers in REAL time!
 */
@UnstableApi
class RealFftAudioProcessor : BaseAudioProcessor() {

    private val fftSize = 256
    private val sampleRing = FloatArray(fftSize)
    private var ringIdx = 0
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val window = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private var sampleCounter = 0
    private var lastComputeMs = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        ) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val pos = inputBuffer.position()
        val limit = inputBuffer.limit()
        val size = limit - pos
        if (size <= 0) return

        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val frameSize = channels * bytesPerSample

        // Tap PCM samples cleanly without altering audio output
        val copy = inputBuffer.duplicate().order(inputBuffer.order())
        while (copy.remaining() >= frameSize) {
            val s = if (isFloat) {
                var sum = 0f
                for (ch in 0 until channels) sum += copy.float
                (sum / channels).coerceIn(-1f, 1f)
            } else {
                var sum = 0f
                for (ch in 0 until channels) sum += copy.short / 32768f
                (sum / channels).coerceIn(-1f, 1f)
            }
            sampleRing[ringIdx] = s
            ringIdx = (ringIdx + 1) % fftSize
            sampleCounter++
        }

        // Run FFT at ~30-40 Hz (smooth & lightweight)
        val now = System.currentTimeMillis()
        if (sampleCounter >= fftSize && (now - lastComputeMs) >= 24L) {
            sampleCounter = 0
            lastComputeMs = now
            computeFft(now)
        }

        // Pass original PCM straight through untouched to speakers
        val out = replaceOutputBuffer(size)
        out.put(inputBuffer)
        out.flip()
    }

    private fun computeFft(nowMs: Long) {
        val wave = FloatArray(RealAudioAnalyzer.WAVE_COUNT)
        var sumSq = 0f
        for (i in 0 until fftSize) {
            val v = sampleRing[(ringIdx + i) % fftSize]
            sumSq += v * v
            real[i] = v * window[i]
            imag[i] = 0f
            if (i % (fftSize / RealAudioAnalyzer.WAVE_COUNT) == 0) {
                val wIdx = i / (fftSize / RealAudioAnalyzer.WAVE_COUNT)
                if (wIdx < wave.size) wave[wIdx] = v
            }
        }
        val rms = sqrt(sumSq / fftSize)

        // In-place iterative Cooley-Tukey Radix-2 FFT
        var j = 0
        for (i in 1 until fftSize) {
            var bit = fftSize shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= fftSize) {
            val ang = -2.0 * PI / len
            val wLenR = cos(ang).toFloat()
            val wLenI = sin(ang).toFloat()
            var i = 0
            while (i < fftSize) {
                var wR = 1f
                var wI = 0f
                val half = len shr 1
                for (k in 0 until half) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + half] * wR - imag[i + k + half] * wI
                    val vI = real[i + k + half] * wI + imag[i + k + half] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + half] = uR - vR
                    imag[i + k + half] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }

        // Map FFT magnitude bins logarithmically into 32 Winamp EQ bands
        val bands = FloatArray(RealAudioAnalyzer.BAND_COUNT)
        val half = fftSize / 2
        var bass = 0f; var mid = 0f; var treb = 0f
        for (b in 0 until RealAudioAnalyzer.BAND_COUNT) {
            val start = 1 + (b * b * (half - 2)) / (RealAudioAnalyzer.BAND_COUNT * RealAudioAnalyzer.BAND_COUNT)
            val end = (1 + ((b + 1) * (b + 1) * (half - 2)) / (RealAudioAnalyzer.BAND_COUNT * RealAudioAnalyzer.BAND_COUNT))
                .coerceAtLeast(start + 1).coerceAtMost(half)
            var peak = 0f
            for (k in start until end) {
                val mag = hypot(real[k], imag[k])
                if (mag > peak) peak = mag
            }
            // Boost highs gently so Winamp bars look balanced across full spectrum
            val boost = 0.085f + (b.toFloat() / RealAudioAnalyzer.BAND_COUNT) * 0.24f
            val level = (peak * boost).coerceIn(0f, 1.0f)
            bands[b] = level
            when {
                b < 6 -> bass += level
                b < 18 -> mid += level
                else -> treb += level
            }
        }

        RealAudioAnalyzer.fftBands = bands
        RealAudioAnalyzer.waveSamples = wave
        RealAudioAnalyzer.bassEnergy = (bass / 6f).coerceIn(0f, 1f)
        RealAudioAnalyzer.midEnergy = (mid / 12f).coerceIn(0f, 1f)
        RealAudioAnalyzer.trebleEnergy = (treb / 14f).coerceIn(0f, 1f)
        RealAudioAnalyzer.rmsEnergy = (rms * 4.5f).coerceIn(0f, 1f)
        RealAudioAnalyzer.lastFrameMs = nowMs
    }
}
