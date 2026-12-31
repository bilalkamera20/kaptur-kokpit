package com.kaptur.kokpit.ui.controllers

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.ChannelItem
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.ui.views.UiFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * TV & IPTV screen with a responsive live video stage and scrollable channel list.
 * No speed/driving video block — video stays active while driving!
 */
class TvController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val getPlaybackService: () -> PlaybackService?,
    private val onBack: () -> Unit
) {
    private val prefs = KapturApp.instance.prefs
    private val m3uRepo = KapturApp.instance.m3uRepo
    private var allChannels: List<ChannelItem> = emptyList()
    private var filtered: List<ChannelItem> = emptyList()
    private var activeGroup = "TR Ulusal"
    private var query = ""
    private var isFullscreen = false
    private var isLandscape = false
    private var fitToView = true

    private var listPane: LinearLayout? = null
    private var playerWrap: FrameLayout? = null
    private var playerView: PlayerView? = null
    private var nowPlayingLabel: TextView? = null
    private var fullscreenButton: ImageButton? = null
    private var groupBar: LinearLayout? = null
    private var adapter: ChannelAdapter? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)

    fun createView(theme: ThemePalette, startGroup: String = "TR Ulusal"): View {
        currentTheme = theme
        activeGroup = startGroup
        isFullscreen = false
        fitToView = true
        fullscreenButton = null
        isLandscape = context.resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 4f), UiFactory.dp(context, 6f), UiFactory.dp(context, 4f))
        }
        val body = LinearLayout(context).apply {
            orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(body)

        // Player and channel controls sit side-by-side in landscape, stacked in portrait.
        val pWrap = FrameLayout(context).apply {
            layoutParams = if (isLandscape) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.70f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.50f)
            }
            background = UiFactory.beveledPanelBg(context, theme, 14f, 1.5f, fillOverride = Color.BLACK)
        }
        playerWrap = pWrap
        val pv = android.view.LayoutInflater.from(context)
            .inflate(com.kaptur.kokpit.R.layout.kaptur_player_view, pWrap, false) as PlayerView
        pv.apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            useController = true
            keepScreenOn = true
        }
        playerView = pv
        pv.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        getPlaybackService()?.let { svc ->
            if (!svc.currentIsRadio) pv.player = svc.exoPlayer
        }
        var lastVideoTapAt = 0L
        pv.setOnTouchListener { _, event ->
            if (event.actionMasked == android.view.MotionEvent.ACTION_UP) {
                val now = android.os.SystemClock.uptimeMillis()
                if (isFullscreen && lastVideoTapAt > 0L && now - lastVideoTapAt <= 360L) {
                    lastVideoTapAt = 0L
                    toggleFullscreen()
                    true
                } else {
                    lastVideoTapAt = now
                    false
                }
            } else false
        }
        pWrap.addView(pv)

        val overlayTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 5f), UiFactory.dp(context, 8f), UiFactory.dp(context, 5f))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
            setBackgroundColor(Color.parseColor("#8A000000"))
        }
        nowPlayingLabel = TextView(context).apply {
            text = "Kanal seçin (Yolculukta kapanmaz)"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val fitBtn = UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_fit_screen_24,
            theme,
            "Görüntüyü sığdır"
        ) {}
        fitBtn.setOnClickListener {
            fitToView = !fitToView
            pv.resizeMode = if (fitToView) {
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            } else {
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
            fitBtn.contentDescription = if (fitToView) "Görüntüyü sığdır" else "Görüntüyü doldur"
        }
        val fsBtn = UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_fullscreen_24,
            theme,
            "Tam ekran aç"
        ) {
            toggleFullscreen()
        }
        fullscreenButton = fsBtn
        overlayTop.addView(nowPlayingLabel)
        pWrap.addView(overlayTop)
        val bottomActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(UiFactory.dp(context, 3f), UiFactory.dp(context, 2f), UiFactory.dp(context, 3f), UiFactory.dp(context, 2f))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                bottomMargin = UiFactory.dp(context, 8f)
                marginEnd = UiFactory.dp(context, 8f)
            }
        }
        bottomActions.addView(fitBtn, LinearLayout.LayoutParams(UiFactory.dp(context, 40f), UiFactory.dp(context, 40f)).apply {
            marginStart = UiFactory.dp(context, 2f)
            marginEnd = UiFactory.dp(context, 2f)
        })
        bottomActions.addView(fsBtn, LinearLayout.LayoutParams(UiFactory.dp(context, 40f), UiFactory.dp(context, 40f)).apply {
            marginStart = UiFactory.dp(context, 2f)
            marginEnd = UiFactory.dp(context, 2f)
        })
        pWrap.addView(bottomActions)

        val controlsPane = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = if (isLandscape) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.30f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.50f)
            }
        }
        listPane = controlsPane
        if (isLandscape) body.addView(controlsPane)

        // MIDDLE: Search + Refresh + Category chips
        val toolbar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiFactory.dp(context, 6f), 0, UiFactory.dp(context, 4f))
        }
        toolbar.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_arrow_back_24, theme, "Geri", 38f) { onBack() })
        toolbar.addView(space(5f))
        val search = EditText(context).apply {
            hint = "Kanal ara... (örn: TRT 1, ATV, Spor)"
            setHintTextColor(theme.textSecondary)
            setTextColor(theme.textPrimary)
            highlightColor = theme.accentSoft
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            textSize = 12.5f
            isSingleLine = true
            setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 6f), UiFactory.dp(context, 12f), UiFactory.dp(context, 6f))
            background = UiFactory.beveledPanelBg(context, theme, 18f, 1.1f, fillOverride = theme.cardBgAlt)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s?.toString().orEmpty()
                    applyFilter()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        toolbar.addView(search)
        toolbar.addView(space(5f))
        toolbar.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_refresh_24, theme, "Kanalları yenile", 38f) { loadChannels(force = true) })
        controlsPane.addView(toolbar)

        val gScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, UiFactory.dp(context, 4f))
        }
        groupBar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        gScroll.addView(groupBar)
        controlsPane.addView(gScroll)

        // Scrollable Channel List fills the remaining controls-pane space.
        val lWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            background = UiFactory.beveledPanelBg(context, theme, 14f, 1.4f)
            setPadding(UiFactory.dp(context, 4f), UiFactory.dp(context, 4f), UiFactory.dp(context, 4f), UiFactory.dp(context, 4f))
        }
        val rv = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        }
        adapter = ChannelAdapter()
        rv.adapter = adapter
        lWrap.addView(rv)
        controlsPane.addView(lWrap)

        if (isLandscape) {
            body.addView(pWrap)
        } else {
            body.addView(pWrap, 0)
            body.addView(controlsPane)
        }

        loadChannels(force = false)
        return root
    }

    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        fullscreenButton?.apply {
            setImageResource(
                if (isFullscreen) com.kaptur.kokpit.R.drawable.ic_fullscreen_exit_24
                else com.kaptur.kokpit.R.drawable.ic_fullscreen_24
            )
            contentDescription = if (isFullscreen) "Tam ekrandan çık" else "Tam ekran aç"
        }
        val vis = if (isFullscreen) View.GONE else View.VISIBLE
        listPane?.visibility = vis
        (playerWrap?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.width = if (isLandscape) 0 else LinearLayout.LayoutParams.MATCH_PARENT
            lp.height = if (isLandscape) LinearLayout.LayoutParams.MATCH_PARENT else 0
            lp.weight = if (isFullscreen) 1f else if (isLandscape) 0.70f else 0.50f
        }
        playerWrap?.requestLayout()
    }

    fun enterFullscreen() {
        if (!isFullscreen) toggleFullscreen()
    }

    fun reattachPlayer() {
        getPlaybackService()?.let { svc ->
            if (!svc.currentIsRadio && svc.currentIsVideo) {
                val pv = playerView ?: return
                if (pv.player === svc.exoPlayer) {
                    pv.player = null
                }
                pv.post { pv.player = svc.exoPlayer }
                nowPlayingLabel?.text = svc.currentTitle
            }
        }
    }

    private fun loadChannels(force: Boolean) {
        scope.launch(Dispatchers.Main) {
            nowPlayingLabel?.text = "mola.m3u kanalları yükleniyor..."
            allChannels = m3uRepo.loadChannels(forceRefresh = force).filter { !it.isRadio }
            buildGroups()
            applyFilter()
            val svc = getPlaybackService()
            if (svc != null && svc.currentIsVideo && svc.currentUrl.isNotBlank()) {
                playerView?.player = svc.exoPlayer
                nowPlayingLabel?.text = svc.currentTitle
            } else {
                nowPlayingLabel?.text = "${allChannels.size} kanal hazır • Aşağıdan kanal seçin"
            }
        }
    }

    private fun buildGroups() {
        val bar = groupBar ?: return
        bar.removeAllViews()
        val groups = listOf("Favoriler", "Tümü") + m3uRepo.orderedGroups(onlyTv = true).take(22)
        if (activeGroup !in groups && groups.size > 2) activeGroup = groups[2]
        groups.forEach { g ->
            val pill = UiFactory.pillButton(context, g, currentTheme, highlighted = (g == activeGroup)) {
                activeGroup = g
                buildGroups()
                applyFilter()
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = UiFactory.dp(context, 6f)
            bar.addView(pill, lp)
        }
    }

    private fun applyFilter() {
        val favs = prefs.favoriteChannels
        val q = query.trim().lowercase()
        filtered = allChannels.filter { ch ->
            val groupMatch = when {
                q.isNotEmpty() -> true
                activeGroup == "Favoriler" -> ch.url in favs
                activeGroup == "Tümü" -> true
                else -> ch.group.equals(activeGroup, ignoreCase = true)
            }
            val qMatch = q.isEmpty() || ch.name.lowercase().contains(q) || ch.group.lowercase().contains(q)
            groupMatch && qMatch
        }.take(400)
        adapter?.notifyDataSetChanged()
    }

    fun playChannel(ch: ChannelItem) {
        val svc = getPlaybackService() ?: return
        playerView?.player = svc.exoPlayer
        nowPlayingLabel?.text = "${ch.name} (${ch.group})"
        svc.playStream(ch.name, ch.url, isRadio = false, isVideo = true, list = filtered.ifEmpty { allChannels })
        adapter?.notifyDataSetChanged()
    }

    fun playByQuery(searchQuery: String) {
        scope.launch(Dispatchers.Main) {
            if (allChannels.isEmpty()) {
                allChannels = m3uRepo.loadChannels(false).filter { !it.isRadio }
            }
            val match = m3uRepo.findBestMatch(searchQuery, onlyRadio = false)
            if (match != null) {
                playChannel(match)
            } else {
                Toast.makeText(context, "'$searchQuery' kanalı bulunamadı", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun space(dpVal: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, dpVal), 1)
    }

    private inner class ChannelAdapter : RecyclerView.Adapter<ChannelAdapter.VH>() {
        inner class VH(val row: LinearLayout, val icon: ImageView, val name: TextView, val grp: TextView, val fav: ImageButton) :
            RecyclerView.ViewHolder(row)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(UiFactory.dp(context, 12f), UiFactory.dp(context, 9f), UiFactory.dp(context, 10f), UiFactory.dp(context, 9f))
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, 22f), UiFactory.dp(context, 22f)).apply {
                    marginEnd = UiFactory.dp(context, 9f)
                }
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setImageResource(com.kaptur.kokpit.R.drawable.ic_live_tv_24)
            }
            val name = TextView(context).apply {
                textSize = 13.5f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
            }
            val grp = TextView(context).apply {
                textSize = 10.5f
                maxLines = 1
            }
            texts.addView(name)
            texts.addView(grp)
            val fav = UiFactory.mediaIconButton(
                context,
                com.kaptur.kokpit.R.drawable.ic_favorite_border_24,
                currentTheme,
                "Favoriye ekle",
                34f
            ) {}
            row.addView(icon)
            row.addView(texts)
            row.addView(fav)
            return VH(row, icon, name, grp, fav)
        }

        override fun getItemCount(): Int = filtered.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ch = filtered[position]
            val active = getPlaybackService()?.currentUrl == ch.url
            val isFav = ch.url in prefs.favoriteChannels
            holder.name.text = "${position + 1}. ${ch.name}"
            holder.name.setTextColor(if (active) currentTheme.accent else currentTheme.textPrimary)
            holder.icon.imageTintList = ColorStateList.valueOf(if (active) currentTheme.accentBright else currentTheme.accent)
            holder.grp.text = ch.group
            holder.grp.setTextColor(currentTheme.textSecondary)
            holder.fav.setImageResource(if (isFav) com.kaptur.kokpit.R.drawable.ic_favorite_24 else com.kaptur.kokpit.R.drawable.ic_favorite_border_24)
            holder.fav.imageTintList = ColorStateList.valueOf(if (isFav) currentTheme.accent else currentTheme.textSecondary)
            holder.fav.contentDescription = if (isFav) "Favorilerden çıkar" else "Favoriye ekle"
            holder.row.background = if (active) {
                UiFactory.glassCardBg(context, currentTheme.accentSoft, currentTheme.accent, 10f, 1f)
            } else null

            holder.row.setOnClickListener { playChannel(ch) }
            holder.fav.setOnClickListener {
                val cur = prefs.favoriteChannels.toMutableSet()
                if (!cur.add(ch.url)) cur.remove(ch.url)
                prefs.favoriteChannels = cur
                notifyItemChanged(position)
            }
        }
    }
}
