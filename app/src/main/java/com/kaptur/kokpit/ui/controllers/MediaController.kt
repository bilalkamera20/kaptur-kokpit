package com.kaptur.kokpit.ui.controllers

import android.content.ContentUris
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kaptur.kokpit.data.ChannelItem
import com.kaptur.kokpit.data.MediaItemModel
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.ui.views.UiFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MediaController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val getPlaybackService: () -> PlaybackService?,
    private val onPickFile: () -> Unit,
    private val onBack: () -> Unit
) {
    private var items: List<MediaItemModel> = emptyList()
    private var showVideoOnly = false
    private var adapter: MediaAdapter? = null
    private var playerView: PlayerView? = null
    private var playerWrap: FrameLayout? = null
    private var listPane: View? = null
    private var isPortrait = false
    private var isFullscreen = false
    private var fitToView = true
    private var fullscreenButton: ImageButton? = null
    private var statusLabel: TextView? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.ALL.first()

    fun createView(theme: ThemePalette): View {
        currentTheme = theme
        isPortrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        isFullscreen = false
        fitToView = true
        fullscreenButton = null
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 6f), UiFactory.dp(context, 8f), UiFactory.dp(context, 6f))
        }

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiFactory.dp(context, 6f))
        }
        top.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_arrow_back_24, theme, "Geri", 38f) { onBack() })
        top.addView(space(6f))
        top.addView(UiFactory.mediaPillButton(context, com.kaptur.kokpit.R.drawable.ic_music_note_24, "Ses / Tümü", theme, !showVideoOnly) {
            showVideoOnly = false
            scanMedia()
        })
        top.addView(space(6f))
        top.addView(UiFactory.mediaPillButton(context, com.kaptur.kokpit.R.drawable.ic_movie_24, "Videolar", theme, showVideoOnly) {
            showVideoOnly = true
            scanMedia()
        })
        statusLabel = TextView(context).apply {
            text = "Cihaz taranıyor..."
            textSize = 11.5f
            setTextColor(theme.textSecondary)
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        if (!isPortrait) {
            top.addView(space(6f))
            top.addView(UiFactory.mediaPillButton(context, com.kaptur.kokpit.R.drawable.ic_folder_open_24, "Dosya Seç", theme, true) { onPickFile() })
            top.addView(statusLabel)
        }
        root.addView(top)
        if (isPortrait) {
            val actionRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, UiFactory.dp(context, 6f))
            }
            actionRow.addView(UiFactory.mediaPillButton(context, com.kaptur.kokpit.R.drawable.ic_folder_open_24, "Dosya Seç", theme, true) { onPickFile() })
            statusLabel?.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            actionRow.addView(statusLabel)
            root.addView(actionRow)
        }

        val split = LinearLayout(context).apply {
            orientation = if (isPortrait) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val rv = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = if (isPortrait) {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.58f)
            } else {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.42f)
            }
            background = UiFactory.beveledPanelBg(context, theme, 14f, 1.4f)
            setPadding(UiFactory.dp(context, 4f), UiFactory.dp(context, 4f), UiFactory.dp(context, 4f), UiFactory.dp(context, 4f))
        }
        adapter = MediaAdapter()
        rv.adapter = adapter
        listPane = rv
        if (!isPortrait) split.addView(rv)

        val pWrap = FrameLayout(context).apply {
            layoutParams = if (isPortrait) {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.42f).apply {
                    bottomMargin = UiFactory.dp(context, 6f)
                }
            } else {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.58f).apply {
                    marginStart = UiFactory.dp(context, 8f)
                }
            }
            background = UiFactory.beveledPanelBg(context, theme, 14f, 1.5f, fillOverride = Color.BLACK)
        }
        playerWrap = pWrap
        val pv = android.view.LayoutInflater.from(context)
            .inflate(com.kaptur.kokpit.R.layout.kaptur_player_view, pWrap, false) as PlayerView
        pv.apply {
            useController = true
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        playerView = pv
        pWrap.addView(pv)
        getPlaybackService()?.let { svc ->
            if (svc.currentIsVideo) pv.player = svc.exoPlayer
        }
        val fitButton = UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_fit_screen_24,
            theme,
            "Görüntüyü sığdır"
        ) {}
        fitButton.setOnClickListener {
            fitToView = !fitToView
            pv.resizeMode = if (fitToView) {
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            } else {
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
            fitButton.contentDescription = if (fitToView) "Görüntüyü sığdır" else "Görüntüyü doldur"
        }
        val fsButton = UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_fullscreen_24,
            theme,
            "Tam ekran aç"
        ) { toggleFullscreen() }
        fullscreenButton = fsButton
        val videoActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                bottomMargin = UiFactory.dp(context, 8f)
                marginEnd = UiFactory.dp(context, 8f)
            }
        }
        videoActions.addView(fitButton, LinearLayout.LayoutParams(UiFactory.dp(context, 40f), UiFactory.dp(context, 40f)).apply {
            marginStart = UiFactory.dp(context, 2f)
            marginEnd = UiFactory.dp(context, 2f)
        })
        videoActions.addView(fsButton, LinearLayout.LayoutParams(UiFactory.dp(context, 40f), UiFactory.dp(context, 40f)).apply {
            marginStart = UiFactory.dp(context, 2f)
            marginEnd = UiFactory.dp(context, 2f)
        })
        pWrap.addView(videoActions)
        if (isPortrait) {
            // Keep the video at a usable landscape-like size above the scrollable list.
            split.addView(pWrap)
            split.addView(rv)
        } else {
            split.addView(pWrap)
        }

        root.addView(split)
        scanMedia()
        return root
    }

    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        listPane?.visibility = if (isFullscreen) View.GONE else View.VISIBLE
        (playerWrap?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.width = if (isPortrait) LinearLayout.LayoutParams.MATCH_PARENT else 0
            lp.height = if (isPortrait) 0 else LinearLayout.LayoutParams.MATCH_PARENT
            lp.weight = if (isFullscreen) 1f else if (isPortrait) 0.42f else 0.58f
        }
        fullscreenButton?.apply {
            setImageResource(
                if (isFullscreen) com.kaptur.kokpit.R.drawable.ic_fullscreen_exit_24
                else com.kaptur.kokpit.R.drawable.ic_fullscreen_24
            )
            contentDescription = if (isFullscreen) "Tam ekrandan çık" else "Tam ekran aç"
        }
        playerWrap?.requestLayout()
    }

    fun enterFullscreen() {
        if (!isFullscreen) toggleFullscreen()
    }

    private fun scanMedia() {
        scope.launch(Dispatchers.Main) {
            val found = withContext(Dispatchers.IO) { queryLocalMedia(showVideoOnly) }
            items = found
            statusLabel?.text = "${found.size} dosya bulundu"
            adapter?.notifyDataSetChanged()
        }
    }

    fun playUri(title: String, uri: String, isVideo: Boolean) {
        val svc = getPlaybackService() ?: return
        playerView?.player = svc.exoPlayer
        val queueItem = ChannelItem("picked-$uri", title, uri, "Yerel medya", isRadio = !isVideo)
        val queue = items.map { ChannelItem(it.id, it.title, it.uri, it.artist, isRadio = !it.isVideo) }.toMutableList()
        if (queue.none { it.url == uri }) queue.add(0, queueItem)
        svc.playStream(title, uri, isRadio = !isVideo, isVideo = isVideo, list = queue)
        statusLabel?.text = "Oynatılıyor: $title"
    }

    private fun queryLocalMedia(videoOnly: Boolean): List<MediaItemModel> {
        val result = mutableListOf<MediaItemModel>()
        val cr = context.contentResolver
        try {
            if (!videoOnly) {
                cr.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION),
                    null, null, "${MediaStore.Audio.Media.DATE_ADDED} DESC"
                )?.use { c ->
                    while (c.moveToNext() && result.size < 120) {
                        val id = c.getLong(0)
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                        result.add(MediaItemModel(id.toString(), c.getString(1) ?: "Parça", c.getString(2) ?: "Yerel Müzik", uri, false, c.getLong(3)))
                    }
                }
            }
            cr.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION),
                null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext() && result.size < 180) {
                    val id = c.getLong(0)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString()
                    result.add(MediaItemModel(id.toString(), c.getString(1) ?: "Video", "Yerel Video", uri, true, c.getLong(2)))
                }
            }
        } catch (_: Exception) {}
        return result
    }

    private fun space(dpVal: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, dpVal), 1)
    }

    private inner class MediaAdapter : RecyclerView.Adapter<MediaAdapter.VH>() {
        inner class VH(val row: LinearLayout, val icon: ImageView, val title: TextView, val sub: TextView) : RecyclerView.ViewHolder(row)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 8f), UiFactory.dp(context, 10f), UiFactory.dp(context, 8f))
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, 25f), UiFactory.dp(context, 25f)).apply {
                    marginEnd = UiFactory.dp(context, 10f)
                }
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }
            val textColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(context).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1 }
            val sub = TextView(context).apply { textSize = 10.5f; maxLines = 1 }
            textColumn.addView(title); textColumn.addView(sub)
            row.addView(icon); row.addView(textColumn)
            return VH(row, icon, title, sub)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val m = items[position]
            holder.icon.setImageResource(if (m.isVideo) com.kaptur.kokpit.R.drawable.ic_movie_24 else com.kaptur.kokpit.R.drawable.ic_music_note_24)
            holder.icon.imageTintList = ColorStateList.valueOf(currentTheme.accentBright)
            holder.title.text = m.title
            holder.title.setTextColor(currentTheme.textPrimary)
            holder.sub.text = m.artist
            holder.sub.setTextColor(currentTheme.textSecondary)
            holder.row.setOnClickListener {
                val list = items.map { ChannelItem(it.id, it.title, it.uri, it.artist, isRadio = !it.isVideo) }
                val svc = getPlaybackService() ?: return@setOnClickListener
                playerView?.player = svc.exoPlayer
                svc.playStream(m.title, m.uri, isRadio = !m.isVideo, isVideo = m.isVideo, list = list)
            }
        }
    }
}
