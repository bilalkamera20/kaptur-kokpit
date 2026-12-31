package com.kaptur.kokpit.ui.controllers

import android.content.Context
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.ChannelItem
import com.kaptur.kokpit.data.ThemePalette
import com.kaptur.kokpit.service.PlaybackService
import com.kaptur.kokpit.ui.views.SpectrumView
import com.kaptur.kokpit.ui.views.UiFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Radyom screen with tap-to-switch Winamp spectrum visualizers (5 modes)!
 */
class RadioController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val getPlaybackService: () -> PlaybackService?,
    private val onBack: () -> Unit,
    private val onMicClick: () -> Unit
) {
    private val prefs = KapturApp.instance.prefs
    private val radioRepo = KapturApp.instance.radioRepo
    private val m3uRepo = KapturApp.instance.m3uRepo

    private var allStations: List<ChannelItem> = radioRepo.builtInStations
    private var filtered: List<ChannelItem> = allStations
    private var searchQuery = ""
    private var onlyFav = false
    private var adapter: StationAdapter? = null
    private var spectrumView: SpectrumView? = null
    private var spectrumTitle: TextView? = null
    private var stationLabel: TextView? = null
    private var playPauseButton: ImageButton? = null
    private var favoritesButton: ImageButton? = null
    private var currentTheme: ThemePalette = com.kaptur.kokpit.data.Themes.byId(prefs.themeId)

    fun createView(theme: ThemePalette): View {
        currentTheme = theme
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
        top.addView(TextView(context).apply {
            text = "RADYOM"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.accentSecondary)
            setPadding(0, 0, UiFactory.dp(context, 8f), 0)
        })
        top.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_arrow_back_24, theme, "Geri", 38f) { onBack() })
        top.addView(space(5f))
        top.addView(UiFactory.mediaIconButton(context, com.kaptur.kokpit.R.drawable.ic_mic_24, theme, "Asistan", 38f) { onMicClick() })
        top.addView(space(5f))
        favoritesButton = UiFactory.mediaIconButton(
            context,
            if (onlyFav) com.kaptur.kokpit.R.drawable.ic_favorite_24 else com.kaptur.kokpit.R.drawable.ic_favorite_border_24,
            theme,
            if (onlyFav) "Tüm kanalları göster" else "Favorileri göster",
            38f
        ) {
            onlyFav = !onlyFav
            favoritesButton?.setImageResource(if (onlyFav) com.kaptur.kokpit.R.drawable.ic_favorite_24 else com.kaptur.kokpit.R.drawable.ic_favorite_border_24)
            favoritesButton?.contentDescription = if (onlyFav) "Tüm kanalları göster" else "Favorileri göster"
            applyFilter()
        }
        top.addView(favoritesButton)
        stationLabel = TextView(context).apply {
            text = "${allStations.size} kanal"
            textSize = 11.5f
            setTextColor(theme.textSecondary)
            gravity = Gravity.END
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        top.addView(stationLabel)
        root.addView(top)

        val body = LinearLayout(context).apply {
            orientation = if (context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
                LinearLayout.VERTICAL
            } else {
                LinearLayout.HORIZONTAL
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val isPortrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

        // Left: Search + Station List
        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.45f)
            background = UiFactory.beveledPanelBg(context, theme, 14f, 1.4f)
            setPadding(UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), UiFactory.dp(context, 6f), UiFactory.dp(context, 6f))
        }
        val search = EditText(context).apply {
            hint = "Radyo ara... (Örn: Kral, TRT)"
            setHintTextColor(theme.textSecondary)
            setTextColor(theme.textPrimary)
            highlightColor = theme.accentSoft
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            textSize = 12f
            isSingleLine = true
            setPadding(UiFactory.dp(context, 10f), UiFactory.dp(context, 5f), UiFactory.dp(context, 10f), UiFactory.dp(context, 5f))
            background = UiFactory.beveledPanelBg(context, theme, 16f, 1.1f, fillOverride = theme.cardBgAlt)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString().orEmpty()
                    applyFilter()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        left.addView(search)
        val rv = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = UiFactory.dp(context, 4f)
            }
        }
        adapter = StationAdapter()
        rv.adapter = adapter
        left.addView(rv)
        body.addView(left)

        // Center: Tap-to-switch Winamp Spectrum Visualizer!
        val center = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.55f).apply {
                marginStart = UiFactory.dp(context, 8f)
                marginEnd = UiFactory.dp(context, 8f)
            }
            background = UiFactory.beveledPanelBg(context, theme, 16f, 1.5f, fillOverride = UiFactory.withAlpha(UiFactory.blend(theme.bgBottom, Color.BLACK, 0.35f), 232))
            setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 8f), UiFactory.dp(context, 8f), UiFactory.dp(context, 8f))
        }
        val specTitle = TextView(context).apply {
            text = "Spektrum • ${SpectrumView.styleName(prefs.spectrumStyle)} • Dokun"
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(theme.accentBright)
            gravity = Gravity.CENTER
        }
        spectrumTitle = specTitle
        center.addView(specTitle)

        val spec = SpectrumView(context).apply {
            primaryColor = theme.accentBright
            secondaryColor = theme.accent
            visualizerStyle = prefs.spectrumStyle
            getPlaybackService()?.let { attachAudioSession(it.exoPlayer.audioSessionId) }
            isAnimating = getPlaybackService()?.exoPlayer?.isPlaying == true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setOnClickListener {
                val nextName = cycleStyle()
                prefs.spectrumStyle = visualizerStyle
                spectrumTitle?.text = "Spektrum • $nextName • Dokun"
            }
        }
        spectrumView = spec
        center.addView(spec)

        // Quick style & play bar below spectrum
        val specBtns = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        specBtns.addView(UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_media_previous_24,
            theme,
            "Önceki kanal",
            42f
        ) { getPlaybackService()?.skipPrev() })
        specBtns.addView(space(3f))
        playPauseButton = UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_media_play_24,
            theme,
            "Oynat / duraklat",
            48f
        ) {
            val wasPlaying = getPlaybackService()?.exoPlayer?.isPlaying == true
            getPlaybackService()?.togglePlayPause()
            playPauseButton?.setImageResource(if (wasPlaying) com.kaptur.kokpit.R.drawable.ic_media_play_24 else com.kaptur.kokpit.R.drawable.ic_media_pause_24)
        }
        specBtns.addView(playPauseButton)
        specBtns.addView(space(3f))
        specBtns.addView(UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_media_next_24,
            theme,
            "Sonraki kanal",
            42f
        ) { getPlaybackService()?.skipNext() })
        specBtns.addView(space(5f))
        val styleButton = UiFactory.mediaIconButton(
            context,
            com.kaptur.kokpit.R.drawable.ic_equalizer_24,
            theme,
            "Spektrum stilini seç",
            42f
        ) {
            val names = SpectrumView.ALL_NAMES.toTypedArray()
            val dlg = android.app.AlertDialog.Builder(context)
                .setTitle("Winamp / MilkDrop Görsel Stili")
                .setSingleChoiceItems(names, spec.visualizerStyle) { d, which ->
                    spec.visualizerStyle = which
                    prefs.spectrumStyle = which
                    spectrumTitle?.text = "Spektrum • ${SpectrumView.styleName(which)} • Dokun"
                    d.dismiss()
                }
                .show()
            dlg.window?.setBackgroundDrawable(
                UiFactory.beveledPanelBg(context, theme, 18f, 1.5f, fillOverride = UiFactory.withAlpha(UiFactory.blend(theme.bgTop, Color.BLACK, 0.35f), 246))
            )
            dlg.findViewById<TextView>(android.R.id.title)?.setTextColor(theme.accentBright)
        }
        specBtns.addView(styleButton)
        center.addView(specBtns)
        body.addView(center)

        if (isPortrait) {
            // Phone layout: spectrum first, followed by the full-width station list.
            body.removeAllViews()
            center.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.29f
            ).apply { bottomMargin = UiFactory.dp(context, 5f) }
            left.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.71f
            ).apply { bottomMargin = UiFactory.dp(context, 5f) }
            body.addView(center)
            body.addView(left)
        }

        root.addView(body)

        scope.launch(Dispatchers.Main) {
            val m3u = m3uRepo.loadChannels(false)
            allStations = radioRepo.getAllStations(m3u)
            applyFilter()
        }

        return root
    }

    private fun applyFilter() {
        val favs = prefs.favoriteChannels
        val q = searchQuery.trim().lowercase()
        filtered = allStations.filter { st ->
            (!onlyFav || st.url in favs) && (q.isEmpty() || st.name.lowercase().contains(q))
        }
        stationLabel?.text = "${filtered.size} kanal aktif"
        adapter?.notifyDataSetChanged()
    }

    fun playStation(st: ChannelItem) {
        val svc = getPlaybackService() ?: return
        svc.playStream(st.name, st.url, isRadio = true, isVideo = false, list = filtered.ifEmpty { allStations })
        spectrumView?.isAnimating = true
        stationLabel?.text = st.name
        playPauseButton?.setImageResource(com.kaptur.kokpit.R.drawable.ic_media_pause_24)
        playPauseButton?.contentDescription = "Duraklat"
        adapter?.notifyDataSetChanged()
    }

    fun playByQuery(query: String) {
        scope.launch(Dispatchers.Main) {
            val m3u = m3uRepo.loadChannels(false)
            val match = radioRepo.findBestMatch(query, m3u)
            if (match != null) {
                playStation(match)
            } else {
                Toast.makeText(context, "'$query' radyosu bulunamadı", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun updatePlaybackState(title: String, isPlaying: Boolean) {
        spectrumView?.isAnimating = isPlaying
        if (title.isNotBlank()) stationLabel?.text = if (isPlaying) "$title • CANLI" else "$title • Duraklatıldı"
        playPauseButton?.setImageResource(if (isPlaying) com.kaptur.kokpit.R.drawable.ic_media_pause_24 else com.kaptur.kokpit.R.drawable.ic_media_play_24)
        playPauseButton?.contentDescription = if (isPlaying) "Duraklat" else "Oynat"
        adapter?.notifyDataSetChanged()
    }

    fun updateSpeed(speedKmh: Float, compass: String) {
        // Kept as a no-op until existing callers are removed.
    }

    private fun space(dpVal: Float) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, dpVal), 1)
    }

    private inner class StationAdapter : RecyclerView.Adapter<StationAdapter.VH>() {
        inner class VH(val row: LinearLayout, val idx: TextView, val icon: ImageView, val name: TextView, val fav: ImageButton) :
            RecyclerView.ViewHolder(row)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(UiFactory.dp(context, 8f), UiFactory.dp(context, 8f), UiFactory.dp(context, 6f), UiFactory.dp(context, 8f))
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val idx = TextView(context).apply { textSize = 11f; setPadding(0, 0, UiFactory.dp(context, 6f), 0) }
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(UiFactory.dp(context, 20f), UiFactory.dp(context, 20f)).apply {
                    marginEnd = UiFactory.dp(context, 7f)
                }
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setImageResource(com.kaptur.kokpit.R.drawable.ic_radio_24)
            }
            val name = TextView(context).apply {
                textSize = 12.5f; typeface = Typeface.DEFAULT_BOLD; maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val fav = UiFactory.mediaIconButton(
                context,
                com.kaptur.kokpit.R.drawable.ic_favorite_border_24,
                currentTheme,
                "Favoriye ekle",
                34f
            ) {}
            row.addView(idx); row.addView(icon); row.addView(name); row.addView(fav)
            return VH(row, idx, icon, name, fav)
        }

        override fun getItemCount(): Int = filtered.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val st = filtered[position]
            val active = getPlaybackService()?.currentUrl == st.url
            val isFav = st.url in prefs.favoriteChannels
            holder.idx.text = String.format("%02d", position + 1)
            holder.idx.setTextColor(if (active) currentTheme.accentSecondary else currentTheme.textSecondary)
            holder.name.text = st.name
            holder.name.setTextColor(if (active) currentTheme.accentSecondary else currentTheme.textPrimary)
            holder.icon.imageTintList = ColorStateList.valueOf(if (active) currentTheme.accentBright else currentTheme.accent)
            holder.fav.setImageResource(if (isFav) com.kaptur.kokpit.R.drawable.ic_favorite_24 else com.kaptur.kokpit.R.drawable.ic_favorite_border_24)
            holder.fav.imageTintList = ColorStateList.valueOf(if (isFav) currentTheme.accent else currentTheme.textSecondary)
            holder.fav.contentDescription = if (isFav) "Favorilerden çıkar" else "Favoriye ekle"
            holder.row.background = if (active) {
                UiFactory.glassCardBg(context, currentTheme.accentSoft, currentTheme.accentSecondary, 14f, 1.2f)
            } else null

            holder.row.setOnClickListener { playStation(st) }
            holder.fav.setOnClickListener {
                val cur = prefs.favoriteChannels.toMutableSet()
                if (!cur.add(st.url)) cur.remove(st.url)
                prefs.favoriteChannels = cur
                notifyItemChanged(position)
            }
        }
    }
}
