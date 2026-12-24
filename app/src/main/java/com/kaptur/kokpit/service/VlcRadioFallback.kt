package com.kaptur.kokpit.service

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer

/**
 * Audio-only fallback for radio URLs that the primary Media3/ExoPlayer decoder
 * cannot open. Video playback remains on ExoPlayer so the existing PlayerView
 * and Android Auto media session keep a single video owner.
 */
class VlcRadioFallback(
    context: Context,
    private val onPlayingChanged: (Boolean) -> Unit,
    private val onError: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val libVlc = LibVLC(
        context.applicationContext,
        arrayListOf("--no-video", "--aout=opensles", "--network-caching=900")
    )
    private val player = MediaPlayer(libVlc)
    private var released = false

    val isPlaying: Boolean
        get() = !released && player.isPlaying

    init {
        player.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> mainHandler.post { onPlayingChanged(true) }
                MediaPlayer.Event.Paused,
                MediaPlayer.Event.Stopped,
                MediaPlayer.Event.EndReached -> mainHandler.post { onPlayingChanged(false) }
                MediaPlayer.Event.EncounteredError -> mainHandler.post { onError() }
            }
        }
    }

    fun play(url: String) {
        if (released || url.isBlank()) return
        try {
            val media = Media(libVlc, Uri.parse(url))
            media.setHWDecoderEnabled(false, false)
            media.addOption(":no-video")
            player.setMedia(media)
            media.release()
            player.play()
        } catch (_: Exception) {
            mainHandler.post { onError() }
        }
    }

    fun pause() {
        if (!released && player.isPlaying) player.pause()
    }

    fun resume() {
        if (!released) player.play()
    }

    fun toggle() {
        if (released) return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun stop() {
        if (!released) player.stop()
    }

    fun release() {
        if (released) return
        released = true
        try { player.stop() } catch (_: Exception) {}
        try { player.setEventListener(null) } catch (_: Exception) {}
        try { player.release() } catch (_: Exception) {}
        try { libVlc.release() } catch (_: Exception) {}
        mainHandler.removeCallbacksAndMessages(null)
    }
}
