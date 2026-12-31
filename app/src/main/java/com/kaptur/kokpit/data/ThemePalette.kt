package com.kaptur.kokpit.data

import android.graphics.Color

data class ThemePalette(
    val id: String,
    val name: String,
    val patternType: String, // "gold", "speedlines", "tire", "quilted", "carbon", "polka"
    val bgTop: Int,
    val bgBottom: Int,
    val cardBg: Int,
    val cardBgAlt: Int,
    val cardStroke: Int,
    val accent: Int,
    val accentSecondary: Int,
    val accentSoft: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val patternColor: Int,
    val isLightMapDefault: Boolean = false
)

object Themes {
    val ALL: List<ThemePalette> = listOf(
        ThemePalette(
            id = "gold",
            name = "Altın (Varsayılan)",
            patternType = "gold",
            bgTop = Color.parseColor("#0B0E14"),
            bgBottom = Color.parseColor("#06070A"),
            cardBg = Color.parseColor("#D6111621"),
            cardBgAlt = Color.parseColor("#E0181F2E"),
            cardStroke = Color.parseColor("#66E2B857"),
            accent = Color.parseColor("#E2B857"),
            accentSecondary = Color.parseColor("#28C8F0"),
            accentSoft = Color.parseColor("#2A E2B857".replace(" ", "")),
            textPrimary = Color.parseColor("#F5F7FC"),
            textSecondary = Color.parseColor("#9DA8BD"),
            patternColor = Color.parseColor("#18E2B857")
        ),
        ThemePalette(
            id = "ice_blue",
            name = "Buz Mavisi · Hız çizgisi",
            patternType = "speedlines",
            bgTop = Color.parseColor("#06121F"),
            bgBottom = Color.parseColor("#030810"),
            cardBg = Color.parseColor("#D60B1D30"),
            cardBgAlt = Color.parseColor("#E0102A44"),
            cardStroke = Color.parseColor("#6628C8F0"),
            accent = Color.parseColor("#28C8F0"),
            accentSecondary = Color.parseColor("#60A5FA"),
            accentSoft = Color.parseColor("#2E28C8F0"),
            textPrimary = Color.parseColor("#F0F9FF"),
            textSecondary = Color.parseColor("#93C5FD"),
            patternColor = Color.parseColor("#1F28C8F0")
        ),
        ThemePalette(
            id = "red_tire",
            name = "Kırmızı · Lastik izi",
            patternType = "tire",
            bgTop = Color.parseColor("#180A0C"),
            bgBottom = Color.parseColor("#0A0405"),
            cardBg = Color.parseColor("#D61E0F12"),
            cardBgAlt = Color.parseColor("#E02B1419"),
            cardStroke = Color.parseColor("#66EF4444"),
            accent = Color.parseColor("#EF4444"),
            accentSecondary = Color.parseColor("#FB7185"),
            accentSoft = Color.parseColor("#2EEF4444"),
            textPrimary = Color.parseColor("#FFF1F2"),
            textSecondary = Color.parseColor("#FDA4AF"),
            patternColor = Color.parseColor("#1FEF4444")
        ),
        ThemePalette(
            id = "silver_quilted",
            name = "Gümüş · Kapitone",
            patternType = "quilted",
            bgTop = Color.parseColor("#12151B"),
            bgBottom = Color.parseColor("#090B0F"),
            cardBg = Color.parseColor("#D61C212B"),
            cardBgAlt = Color.parseColor("#E0252C38"),
            cardStroke = Color.parseColor("#66CBD5E1"),
            accent = Color.parseColor("#E2E8F0"),
            accentSecondary = Color.parseColor("#38BDF8"),
            accentSoft = Color.parseColor("#24CBD5E1"),
            textPrimary = Color.parseColor("#F8FAFC"),
            textSecondary = Color.parseColor("#94A3B8"),
            patternColor = Color.parseColor("#1BCBD5E1")
        ),
        ThemePalette(
            id = "orange_carbon",
            name = "Turuncu · Karbon örgü",
            patternType = "carbon",
            bgTop = Color.parseColor("#16100A"),
            bgBottom = Color.parseColor("#090704"),
            cardBg = Color.parseColor("#D61D150D"),
            cardBgAlt = Color.parseColor("#E02A1D12"),
            cardStroke = Color.parseColor("#66F97316"),
            accent = Color.parseColor("#F97316"),
            accentSecondary = Color.parseColor("#FBBF24"),
            accentSoft = Color.parseColor("#2EF97316"),
            textPrimary = Color.parseColor("#FFF7ED"),
            textSecondary = Color.parseColor("#FDBA74"),
            patternColor = Color.parseColor("#1FF97316")
        ),
        ThemePalette(
            id = "coral_polka",
            name = "Mercan · Puantiye",
            patternType = "polka",
            bgTop = Color.parseColor("#170D14"),
            bgBottom = Color.parseColor("#0A0508"),
            cardBg = Color.parseColor("#D61E111B"),
            cardBgAlt = Color.parseColor("#E02B1726"),
            cardStroke = Color.parseColor("#66FB7185"),
            accent = Color.parseColor("#FB7185"),
            accentSecondary = Color.parseColor("#A78BFA"),
            accentSoft = Color.parseColor("#2EFB7185"),
            textPrimary = Color.parseColor("#FFF1F2"),
            textSecondary = Color.parseColor("#E9D5FF"),
            patternColor = Color.parseColor("#1CFB7185")
        )
        ,
        ThemePalette(
            id = "electric_blue",
            name = "Neon · Elektrik Mavisi",
            patternType = "speedlines",
            bgTop = Color.parseColor("#050916"),
            bgBottom = Color.parseColor("#02040B"),
            cardBg = Color.parseColor("#E40A1428"),
            cardBgAlt = Color.parseColor("#EE101F3B"),
            cardStroke = Color.parseColor("#AA168BFF"),
            accent = Color.parseColor("#168BFF"),
            accentSecondary = Color.parseColor("#B14CFF"),
            accentSoft = Color.parseColor("#33168BFF"),
            textPrimary = Color.parseColor("#F4F8FF"),
            textSecondary = Color.parseColor("#A9B9D4"),
            patternColor = Color.parseColor("#26168BFF")
        )
    )

    fun byId(id: String): ThemePalette = ALL.firstOrNull { it.id == id } ?: ALL.first()
}
