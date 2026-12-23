package com.kaptur.kokpit.data

import java.util.Locale

class RadioRepository {

    val builtInStations: List<ChannelItem> = listOf(
        ChannelItem("r_kralfm", "KRAL FM", "https://dygedge2.radyotvonline.net/kralfm/playlist.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_kralpop", "KRAL POP", "https://ssldyg.radyotvonline.com/smil/smil:kralpop.smil/playlist.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_trtfm", "TRT FM", "https://trt.radyotvonline.net/trtfm", "TR Radyo", isRadio = true),
        ChannelItem("r_trtturku", "TRT Türkü", "https://rd-trtturku.medya.trt.com.tr/master_128.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_trthaber", "TRT Haber Radyo", "https://trt.radyotvonline.net/trthaber", "TR Radyo", isRadio = true),
        ChannelItem("r_trtnagme", "TRT Nağme", "https://rd-trtnagme.medya.trt.com.tr/master.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_ahaber", "A Haber Radyo", "https://trkvz-radyolar.ercdn.net/ahaberradyo/playlist.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_aspor", "A Spor Radyo", "https://trkvz-radyolar.ercdn.net/asporradyo/chunklist.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_baba", "Baba Radyo", "http://officialbabaradyo.radyotvonline.net/babaofficial", "TR Radyo", isRadio = true),
        ChannelItem("r_radyo7", "RADYO 7", "http://46.20.3.250/;stream", "TR Radyo", isRadio = true),
        ChannelItem("r_alem", "Alem FM", "https://turkmedya.radyotvonline.net/alemfmaac", "TR Radyo", isRadio = true),
        ChannelItem("r_show", "Show Radyo", "https://moondigitaledge.radyotvonline.net/show/playlist.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_show90", "Show 90'lar", "https://listen.radyotvonline.net/hls/play/show_90lar.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_showakustik", "Show Akustik", "https://listen.radyotvonline.net/hls/play/show_akustik.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_powerpop", "Power POP", "https://listen.powerapp.com.tr/powerpop/128/chunks.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_superfm", "Süper FM", "http://25603.live.streamtheworld.com/SUPER_FMAAC_SC", "TR Radyo", isRadio = true),
        ChannelItem("r_metrofm", "Metro FM", "https://playerservices.streamtheworld.com/api/livestream-redirect/METRO_FM_SC", "TR Radyo", isRadio = true),
        ChannelItem("r_virgin", "Virgin Radio TR", "http://29103.live.streamtheworld.com/VIRGIN_RADIO_SC", "TR Radyo", isRadio = true),
        ChannelItem("r_damar", "Damar Türk FM", "https://live.radyositesihazir.com:10997/stream?type=http&nocache=99881", "TR Radyo", isRadio = true),
        ChannelItem("r_haberturk", "Habertürk Radyo", "https://haberturkradyo.radyotvonline.net/haberturkradyo", "TR Radyo", isRadio = true),
        ChannelItem("r_bestslow", "Best Slow", "https://hepsibest.radyotvonline.net/bestslow", "TR Radyo", isRadio = true),
        ChannelItem("r_radyospor", "Radyo Spor", "https://moondigitaledge.radyotvonline.net/radyospor/playlist.m3u8", "TR Radyo", isRadio = true),
        ChannelItem("r_90lar", "90'lar Türkçe", "http://37.247.98.8/stream/166/", "TR Radyo", isRadio = true),
        ChannelItem("r_altin", "Altın Şarkılar", "http://37.247.98.8/stream/25/", "TR Radyo", isRadio = true)
    )

    fun getAllStations(m3uChannels: List<ChannelItem>): List<ChannelItem> {
        val fromM3u = m3uChannels.filter { it.isRadio }
        val names = builtInStations.map { it.name.lowercase(Locale("tr")) }.toMutableSet()
        val extra = fromM3u.filter { names.add(it.name.lowercase(Locale("tr"))) }
        return builtInStations + extra
    }

    fun findBestMatch(query: String, m3uChannels: List<ChannelItem>): ChannelItem? {
        val q = norm(query)
        if (q.isBlank()) return null
        val all = getAllStations(m3uChannels)
        return all.map { st ->
            val n = norm(st.name)
            val score = when {
                n == q -> 100
                n.startsWith(q) -> 80
                n.contains(q) -> 60
                q.contains(n) && n.length >= 3 -> 50
                q.split(" ").any { it.length >= 3 && n.contains(it) } -> 35
                else -> 0
            }
            st to score
        }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    private fun norm(s: String): String = s.lowercase(Locale("tr"))
        .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i')
        .replace('ö', 'o').replace('ş', 's').replace('ü', 'u')
        .replace("radyo", "").replace("fm", "")
        .replace(Regex("""[^a-z0-9 ]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
}
