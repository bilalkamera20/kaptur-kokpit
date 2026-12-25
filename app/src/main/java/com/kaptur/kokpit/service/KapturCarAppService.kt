package com.kaptur.kokpit.service

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.data.ChannelItem
import com.kaptur.kokpit.data.PrayerTimesData
import com.kaptur.kokpit.util.AppExitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 100% Native Android Auto Car App Screens — NEVER launches phone Activity on row click!
 * Every screen and click handler is guarded so Android Auto never throws "beklenmedik bir hatayla karşılaştı".
 */
class KapturCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = KapturMainCarScreen(carContext)
    }
}

private fun ensurePlaybackService(carContext: CarContext, onReady: (PlaybackService) -> Unit) {
    val existing = PlaybackService.activeInstance
    if (existing != null) {
        onReady(existing)
        return
    }
    try {
        carContext.startService(Intent(carContext, PlaybackService::class.java))
    } catch (_: Exception) {}
    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
        val svc = PlaybackService.activeInstance
        if (svc != null) {
            onReady(svc)
        } else {
            try {
                CarToast.makeText(carContext, "Oynatıcı hazırlanıyor, tekrar dokunun.", CarToast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
    }, 350L)
}

private fun safeToast(carContext: CarContext, msg: String) {
    try {
        CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
    } catch (_: Exception) {}
}

class KapturMainCarScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = KapturApp.instance.prefs
        val list = ItemList.Builder()
        val svc = PlaybackService.activeInstance

        try {
            if (svc != null && svc.currentUrl.isNotBlank()) {
                val playing = try { svc.exoPlayer.isPlaying } catch (_: Exception) { false }
                list.addItem(
                    Row.Builder()
                        .setTitle(if (playing) "⏸ Duraklat: ${svc.currentTitle}" else "▶ Devam Et: ${svc.currentTitle}")
                        .addText("Sonraki/Önceki için Medya sekmesini de kullanabilirsiniz")
                        .setOnClickListener {
                            try {
                                svc.togglePlayPause()
                                invalidate()
                            } catch (_: Exception) {}
                        }
                        .build()
                )
            }

            list.addItem(
                Row.Builder()
                    .setTitle("📻 Canlı Radyo")
                    .addText("KRAL FM, TRT FM, Power POP ve fazlası")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturRadioCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("📺 Canlı TV & IPTV")
                    .addText("mola.m3u Türkçe kanallar (canlı ses)")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturTvGroupsCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("🕌 Namaz Vakitleri")
                    .addText("${prefs.prayerCity} • Ezan: ${if (prefs.ezanEnabled) "Açık" else "Kapalı"}")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturPrayerCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("🗺️ Kayıtlı Konumlar")
                    .addText("Ev, İş, Araba park yerine rota başlat")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturPlacesCarScreen(carContext)) } catch (_: Exception) {}
                    }
                    .build()
            )
            list.addItem(
                Row.Builder()
                    .setTitle("⏻ Tamamen Çıkış")
                    .addText("Yayını ve arka plan servislerini durdur")
                    .setOnClickListener {
                        try {
                            AppExitHelper.exitCompletely(carContext, null)
                            safeToast(carContext, "Kaptur Kokpit durduruldu")
                            carContext.finishCarApp()
                        } catch (_: Exception) {}
                    }
                    .build()
            )
        } catch (_: Throwable) {
            list.addItem(
                Row.Builder()
                    .setTitle("Kaptur Kokpit Hazır")
                    .addText("Radyo ve TV için Medya sekmesini de kullanabilirsiniz")
                    .build()
            )
        }

        return ListTemplate.Builder()
            .setTitle("${prefs.brandName} Kokpit")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(list.build())
            .build()
    }
}

class KapturRadioCarScreen(carContext: CarContext) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var stations: List<ChannelItem> = KapturApp.instance.radioRepo.builtInStations
    private var loadedExtra = false

    override fun onGetTemplate(): Template {
        if (!loadedExtra) {
            loadedExtra = true
            scope.launch {
                try {
                    val m3u = KapturApp.instance.m3uRepo.loadChannels(false)
                    stations = KapturApp.instance.radioRepo.getAllStations(m3u).take(35)
                    invalidate()
                } catch (_: Exception) {}
            }
        }
        val list = ItemList.Builder()
        stations.take(25).forEach { st ->
            val isCurrent = PlaybackService.activeInstance?.currentUrl == st.url
            list.addItem(
                Row.Builder()
                    .setTitle(if (isCurrent) "♪ ${st.name}" else st.name)
                    .addText(if (isCurrent) "Oynatılıyor" else st.group)
                    .setOnClickListener {
                        ensurePlaybackService(carContext) { svc ->
                            svc.playStream(st.name, st.url, isRadio = true, isVideo = false, list = stations)
                            safeToast(carContext, "♪ ${st.name} açılıyor")
                            invalidate()
                        }
                    }
                    .build()
            )
        }
        return ListTemplate.Builder()
            .setTitle("Canlı Radyo")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturTvGroupsCarScreen(carContext: CarContext) : Screen(carContext) {
    private val groups = listOf(
        "TR Ulusal",
        "TR Haber",
        "TR Spor",
        "TR Film",
        "TR Belgesel",
        "TR Müzik",
        "TR Çocuk",
        "TR Dini",
        "Favoriler"
    )

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        groups.forEach { g ->
            list.addItem(
                Row.Builder()
                    .setTitle(g)
                    .addText("Canlı yayın sesini aç")
                    .setBrowsable(true)
                    .setOnClickListener {
                        try { screenManager.push(KapturTvChannelsCarScreen(carContext, g)) } catch (_: Exception) {}
                    }
                    .build()
            )
        }
        return ListTemplate.Builder()
            .setTitle("TV & IPTV Kategorileri")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturTvChannelsCarScreen(carContext: CarContext, private val group: String) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var channels: List<ChannelItem> = emptyList()
    private var loading = true

    override fun onGetTemplate(): Template {
        if (loading) {
            scope.launch {
                try {
                    val all = KapturApp.instance.m3uRepo.loadChannels(false)
                    channels = if (group == "Favoriler") {
                        val favs = KapturApp.instance.prefs.favoriteChannels
                        all.filter { it.url in favs }.take(30)
                    } else {
                        all.filter { !it.isRadio && it.group.equals(group, ignoreCase = true) }.take(30)
                    }
                } catch (_: Exception) {
                    channels = emptyList()
                }
                loading = false
                invalidate()
            }
            return ListTemplate.Builder()
                .setTitle(group)
                .setHeaderAction(Action.BACK)
                .setLoading(true)
                .build()
        }

        val list = ItemList.Builder()
        if (channels.isEmpty()) {
            list.addItem(
                Row.Builder()
                    .setTitle("Kanal bulunamadı")
                    .addText("Telefondan listeyi yenileyin")
                    .build()
            )
        } else {
            channels.take(25).forEach { ch ->
                val isCurrent = PlaybackService.activeInstance?.currentUrl == ch.url
                list.addItem(
                    Row.Builder()
                        .setTitle(if (isCurrent) "♪ ${ch.name}" else ch.name)
                        .addText(ch.group)
                        .setOnClickListener {
                            ensurePlaybackService(carContext) { svc ->
                                svc.playStream(ch.name, ch.url, isRadio = false, isVideo = false, list = channels)
                                safeToast(carContext, "📺 ${ch.name} açılıyor")
                                invalidate()
                            }
                        }
                        .build()
                )
            }
        }
        return ListTemplate.Builder()
            .setTitle(group)
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturPrayerCarScreen(carContext: CarContext) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var data: PrayerTimesData? = null
    private var fetched = false

    override fun onGetTemplate(): Template {
        val app = KapturApp.instance
        if (!fetched) {
            fetched = true
            scope.launch {
                try {
                    data = app.prayerRepo.getToday(app.prefs.cachedLat, app.prefs.cachedLon)
                    invalidate()
                } catch (_: Exception) {}
            }
        }
        val list = ItemList.Builder()
        val p = data
        if (p != null) {
            val (nextName, diff, _) = app.prayerRepo.getNextPrayerCountdown(p)
            list.addItem(
                Row.Builder()
                    .setTitle("Sıradaki: $nextName ($diff kaldı)")
                    .addText("${p.city} • ${EzanMakams.labelFor(nextName)}")
                    .build()
            )
            p.list().forEach { (name, time) ->
                list.addItem(
                    Row.Builder()
                        .setTitle("$name — $time")
                        .addText(EzanMakams.labelFor(name))
                        .setOnClickListener {
                            try {
                                val svc = Intent(carContext, EzanService::class.java).putExtra(EzanService.EXTRA_PRAYER, name)
                                carContext.startService(svc)
                                safeToast(carContext, "$name ezanı (${EzanMakams.labelFor(name)})")
                            } catch (_: Exception) {}
                        }
                        .build()
                )
            }
        } else {
            list.addItem(Row.Builder().setTitle("Vakitler yükleniyor...").build())
        }
        list.addItem(
            Row.Builder()
                .setTitle("⏹ Ezanı Sustur")
                .addText("Çalan ezanı durdur")
                .setOnClickListener {
                    try {
                        carContext.startService(Intent(carContext, EzanService::class.java).setAction(EzanService.ACTION_STOP))
                    } catch (_: Exception) {}
                }
                .build()
        )
        return ListTemplate.Builder()
            .setTitle("Namaz Vakitleri")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class KapturPlacesCarScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = KapturApp.instance.prefs
        val list = ItemList.Builder()
        val saved = listOfNotNull(
            prefs.getPlace("home"),
            prefs.getPlace("work"),
            prefs.getPlace("car")
        ) + prefs.savedPlaces.filter { it.type !in setOf("home", "work", "car") }

        if (saved.isEmpty()) {
            list.addItem(
                Row.Builder()
                    .setTitle("Kayıtlı konum yok")
                    .addText("Telefondan Ayarlar > Harita bölümünden Ev/İş/Araba kaydedin")
                    .build()
            )
        } else {
            saved.take(15).forEach { pl ->
                val emoji = when (pl.type) { "home" -> "🏠"; "work" -> "🏢"; "car" -> "🚗"; else -> "📍" }
                list.addItem(
                    Row.Builder()
                        .setTitle("$emoji ${pl.label}")
                        .addText(pl.address.ifBlank { "${pl.lat}, ${pl.lon}" })
                        .setOnClickListener {
                            try {
                                val navIntent = Intent(
                                    CarContext.ACTION_NAVIGATE,
                                    Uri.parse("geo:${pl.lat},${pl.lon}?q=${Uri.encode(pl.label)}")
                                )
                                carContext.startCarApp(navIntent)
                            } catch (_: Exception) {
                                safeToast(carContext, "Navigasyon başlatılamadı")
                            }
                        }
                        .build()
                )
            }
        }
        return ListTemplate.Builder()
            .setTitle("Kayıtlı Konumlar")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}
