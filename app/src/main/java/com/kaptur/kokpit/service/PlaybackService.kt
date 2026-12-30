package com.kaptur.kokpit.service

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.R
import com.kaptur.kokpit.data.ChannelItem
import com.kaptur.kokpit.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class PlaybackService : MediaBrowserServiceCompat() {

    inner class LocalBinder : Binder() {
        fun getService(): PlaybackService = this@PlaybackService
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    lateinit var exoPlayer: ExoPlayer
        private set
    private lateinit var mediaSession: MediaSessionCompat

    var currentTitle: String = "Kaptur Kokpit"
        private set
    var currentSubtitle: String = "Çalmak için dokunun"
        private set
    var currentUrl: String = ""
        private set
    var currentIsRadio: Boolean = true
        private set
    var currentIsVideo: Boolean = false
        private set
    var playlist: List<ChannelItem> = emptyList()
        private set
    var currentIndex: Int = -1
        private set

    var onStateChanged: ((title: String, subtitle: String, isPlaying: Boolean, isVideo: Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    private var lastBtnTapMs = 0L
    private var btnTapCount = 0

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        val dsFactory = OkHttpDataSource.Factory(okHttp)
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) KapturKokpit/1.0")

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val renderersFactory = object : androidx.media3.exoplayer.DefaultRenderersFactory(this) {
            init {
                setEnableDecoderFallback(true)
                setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
            }

            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink {
                return androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(RealFftAudioProcessor()))
                    .setAudioTrackBufferSizeProvider(
                        androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                            .setMaxPcmBufferDurationUs(5_000_000)
                            .setPcmBufferMultiplicationFactor(8)
                            .build()
                    )
                    .build()
            }
        }

        // Preserve OkHttp for network streams while routing content://, file:// and
        // other device-local URIs through Media3's matching platform data source.
        val appDataSourceFactory = DefaultDataSource.Factory(this, dsFactory)
        exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(appDataSourceFactory))
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateMediaSessionState()
                updateNotification()
                onStateChanged?.invoke(currentTitle, currentSubtitle, isPlaying, currentIsVideo)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val sub = when (playbackState) {
                    Player.STATE_BUFFERING -> "Bağlanıyor..."
                    Player.STATE_READY -> if (exoPlayer.isPlaying) {
                        if (currentIsRadio) "Canlı Radyo" else "Canlı Yayın"
                    } else "Duraklatıldı"
                    Player.STATE_ENDED -> "Tamamlandı"
                    else -> currentSubtitle
                }
                currentSubtitle = sub
                updateMediaSessionState()
                onStateChanged?.invoke(currentTitle, currentSubtitle, exoPlayer.isPlaying, currentIsVideo)
            }

            override fun onPlayerError(error: PlaybackException) {
                currentSubtitle = "Yayın hatası"
                updateMediaSessionState()
                onError?.invoke("$currentTitle açılamadı: ${error.errorCodeName}")
                onStateChanged?.invoke(currentTitle, currentSubtitle, false, currentIsVideo)
            }
        })

        mediaSession = MediaSessionCompat(this, "KapturKokpitSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onMediaButtonEvent(mediaButtonEvent: Intent?): Boolean {
                    val ke = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        mediaButtonEvent?.getParcelableExtra(Intent.EXTRA_KEY_EVENT, android.view.KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        mediaButtonEvent?.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                    }
                    if (ke != null && ke.action == android.view.KeyEvent.ACTION_DOWN && ke.repeatCount == 0) {
                        val prefs = KapturApp.instance.prefs
                        if (prefs.mediaButtonTriggerClicks > 0 && ke.keyCode == prefs.mediaButtonTriggerKeyCode) {
                            val now = System.currentTimeMillis()
                            if (now - lastBtnTapMs > 900L) btnTapCount = 0
                            lastBtnTapMs = now
                            btnTapCount++
                            if (btnTapCount >= prefs.mediaButtonTriggerClicks) {
                                btnTapCount = 0
                                sendBroadcast(Intent(WakeWordService.BROADCAST_WAKE_DETECTED).setPackage(packageName).putExtra(WakeWordService.EXTRA_COMMAND, ""))
                                return true
                            }
                        }
                    }
                    return super.onMediaButtonEvent(mediaButtonEvent)
                }

                override fun onPlay() {
                    if (exoPlayer.playbackState == Player.STATE_IDLE && currentUrl.isNotBlank()) {
                        playStream(currentTitle, currentUrl, currentIsRadio, !currentIsRadio)
                    } else {
                        exoPlayer.play()
                    }
                }

                override fun onPause() { exoPlayer.pause() }
                override fun onStop() { exoPlayer.stop() }
                override fun onSkipToNext() { skipNext() }
                override fun onSkipToPrevious() { skipPrev() }

                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    if (mediaId.isNullOrBlank()) return
                    scope.launch {
                        val m3u = KapturApp.instance.m3uRepo.loadChannels()
                        val radios = KapturApp.instance.radioRepo.getAllStations(m3u)
                        val found = radios.firstOrNull { it.id == mediaId }
                            ?: m3u.firstOrNull { it.id == mediaId }
                        if (found != null) {
                            playlist = if (found.isRadio) radios else m3u.filter { !it.isRadio }
                            currentIndex = playlist.indexOfFirst { it.id == found.id }
                            playStream(found.name, found.url, found.isRadio, !found.isRadio)
                        }
                    }
                }

                override fun onPlayFromSearch(query: String?, extras: Bundle?) {
                    if (query.isNullOrBlank()) {
                        onPlay()
                        return
                    }
                    scope.launch {
                        val m3u = KapturApp.instance.m3uRepo.loadChannels()
                        val radioMatch = KapturApp.instance.radioRepo.findBestMatch(query, m3u)
                        if (radioMatch != null) {
                            playStream(radioMatch.name, radioMatch.url, true, false)
                            return@launch
                        }
                        val tvMatch = KapturApp.instance.m3uRepo.findBestMatch(query, false)
                        if (tvMatch != null) {
                            playStream(tvMatch.name, tvMatch.url, tvMatch.isRadio, !tvMatch.isRadio)
                        }
                    }
                }
            })
            isActive = true
        }
        sessionToken = mediaSession.sessionToken
        updateMediaSessionState()

        val prefs = KapturApp.instance.prefs
        if (prefs.resumeLastMedia && prefs.lastMediaUrl.isNotBlank()) {
            val savedTitle = prefs.lastMediaTitle.ifBlank { "Son medya" }
            val savedUrl = prefs.lastMediaUrl
            val savedIsRadio = prefs.lastMediaIsRadio
            val savedIsVideo = prefs.lastMediaIsVideo
            val savedQueue = prefs.lastMediaPlaylist
            val localQueue = savedQueue.takeIf { queue -> queue.any { it.url == savedUrl } }
            playStream(savedTitle, savedUrl, savedIsRadio, savedIsVideo, localQueue)
            if (savedUrl.startsWith("http", ignoreCase = true) && localQueue == null) {
                scope.launch {
                    val restoredList = try {
                        val m3u = KapturApp.instance.m3uRepo.loadChannels()
                        if (savedIsRadio) KapturApp.instance.radioRepo.getAllStations(m3u)
                        else m3u.filter { !it.isRadio }
                    } catch (_: Exception) { emptyList() }
                    val restoredIndex = restoredList.indexOfFirst { it.url == savedUrl }
                    if (currentUrl == savedUrl && restoredIndex >= 0) {
                        playlist = restoredList
                        currentIndex = restoredIndex
                    }
                }
            }
        }
    }

    fun playStream(title: String, url: String, isRadio: Boolean, isVideo: Boolean, list: List<ChannelItem>? = null) {
        currentTitle = title
        currentUrl = url
        currentIsRadio = isRadio
        currentIsVideo = isVideo
        currentSubtitle = "Bağlanıyor..."
        if (list != null) {
            playlist = list
            currentIndex = list.indexOfFirst { it.url == url }
        }
        val prefs = KapturApp.instance.prefs
        prefs.lastMediaTitle = title
        prefs.lastMediaUrl = url
        prefs.lastMediaIsRadio = isRadio
        prefs.lastMediaIsVideo = isVideo
        if (list != null) {
            prefs.lastMediaPlaylist = list.takeIf { queue ->
                queue.any { it.url.startsWith("content:", true) || it.url.startsWith("file:", true) }
            } ?: emptyList()
        } else if (!url.startsWith("content:", true) && !url.startsWith("file:", true)) {
            prefs.lastMediaPlaylist = emptyList()
        }

        val item = MediaItem.Builder()
            .setUri(Uri.parse(url))
            .setMediaId(url)
            .build()
        exoPlayer.setMediaItem(item)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        updateMetadata()
        updateNotification()
        onStateChanged?.invoke(currentTitle, currentSubtitle, true, isVideo)
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else if (currentUrl.isNotBlank()) {
            if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.playbackState == Player.STATE_ENDED) {
                playStream(currentTitle, currentUrl, currentIsRadio, currentIsVideo)
            } else {
                exoPlayer.play()
            }
        } else {
            val firstRadio = KapturApp.instance.radioRepo.builtInStations.first()
            playStream(firstRadio.name, firstRadio.url, true, false, KapturApp.instance.radioRepo.builtInStations)
        }
    }

    fun skipNext() {
        if (playlist.isEmpty()) {
            val radios = KapturApp.instance.radioRepo.builtInStations
            playlist = radios
            currentIndex = 0
        } else {
            currentIndex = (currentIndex + 1) % playlist.size
        }
        val ch = playlist[currentIndex]
        playStream(ch.name, ch.url, ch.isRadio, !ch.isRadio)
    }

    fun skipPrev() {
        if (playlist.isEmpty()) return
        currentIndex = if (currentIndex <= 0) playlist.size - 1 else currentIndex - 1
        val ch = playlist[currentIndex]
        playStream(ch.name, ch.url, ch.isRadio, !ch.isRadio)
    }

    private fun updateMetadata() {
        val meta = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, currentTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, if (currentIsRadio) "Kaptur Radyo" else "Kaptur TV & Medya")
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Kaptur Kokpit")
            .build()
        mediaSession.setMetadata(meta)
    }

    private fun updateMediaSessionState() {
        val state = when {
            exoPlayer.isPlaying -> PlaybackStateCompat.STATE_PLAYING
            exoPlayer.playbackState == Player.STATE_BUFFERING -> PlaybackStateCompat.STATE_BUFFERING
            exoPlayer.playbackState == Player.STATE_READY -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_STOPPED
        }
        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH or
            PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID
        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, exoPlayer.currentPosition, 1.0f)
                .build()
        )
    }

    private fun updateNotification() {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, KapturApp.CH_PLAYBACK)
            .setSmallIcon(R.drawable.ic_car_notification)
            .setContentTitle(currentTitle)
            .setContentText(currentSubtitle)
            .setContentIntent(pi)
            .setOngoing(exoPlayer.isPlaying)
            .setSilent(true)
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle().setMediaSession(mediaSession.sessionToken))
            .build()
        if (exoPlayer.isPlaying) {
            try { startForeground(NOTIF_ID, notif) } catch (_: Exception) {}
        } else {
            try { stopForeground(STOP_FOREGROUND_DETACH) } catch (_: Exception) {}
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return if (intent?.action == SERVICE_INTERFACE) {
            super.onBind(intent)
        } else {
            binder
        }
    }

    // Android Auto Media Browser Tree
    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        return BrowserRoot(ROOT_ID, null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) {
        when (parentId) {
            ROOT_ID -> {
                val items = mutableListOf(
                    browsableItem(CAT_RADIO, "Canlı Radyolar", "Türkiye'nin en popüler FM radyoları"),
                    browsableItem(CAT_TV_TR, "Canlı TV (TR)", "Ulusal, Haber, Spor & Belgesel"),
                    browsableItem(CAT_FAV, "Favoriler", "Kaydettiğiniz kanallar")
                )
                result.sendResult(items)
            }
            CAT_RADIO -> {
                result.detach()
                scope.launch {
                    val m3u = KapturApp.instance.m3uRepo.loadChannels()
                    val radios = KapturApp.instance.radioRepo.getAllStations(m3u).take(60)
                    result.sendResult(radios.map { playableItem(it) }.toMutableList())
                }
            }
            CAT_TV_TR -> {
                result.detach()
                scope.launch {
                    val m3u = KapturApp.instance.m3uRepo.loadChannels()
                    val tr = m3u.filter { !it.isRadio && it.group.startsWith("TR", ignoreCase = true) }.take(80)
                    result.sendResult(tr.map { playableItem(it) }.toMutableList())
                }
            }
            CAT_FAV -> {
                result.detach()
                scope.launch {
                    val favs = KapturApp.instance.prefs.favoriteChannels
                    val m3u = KapturApp.instance.m3uRepo.loadChannels()
                    val radios = KapturApp.instance.radioRepo.builtInStations
                    val matched = (radios + m3u).filter { it.url in favs }.distinctBy { it.url }
                    result.sendResult(matched.map { playableItem(it) }.toMutableList())
                }
            }
            else -> result.sendResult(mutableListOf())
        }
    }

    private fun browsableItem(id: String, title: String, subtitle: String) =
        MediaBrowserCompat.MediaItem(
            MediaDescriptionCompat.Builder()
                .setMediaId(id)
                .setTitle(title)
                .setSubtitle(subtitle)
                .build(),
            MediaBrowserCompat.MediaItem.FLAG_BROWSABLE
        )

    private fun playableItem(ch: ChannelItem) =
        MediaBrowserCompat.MediaItem(
            MediaDescriptionCompat.Builder()
                .setMediaId(ch.id)
                .setTitle(ch.name)
                .setSubtitle(ch.group)
                .build(),
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        )

    fun stopAndReleaseForExit() {
        try {
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
        } catch (_: Exception) {}
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        stopSelf()
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        scope.cancel()
        exoPlayer.release()
        mediaSession.release()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var activeInstance: PlaybackService? = null
        const val NOTIF_ID = 1001
        const val ROOT_ID = "kaptur_root"
        const val CAT_RADIO = "cat_radio"
        const val CAT_TV_TR = "cat_tv_tr"
        const val CAT_FAV = "cat_fav"
    }
}
