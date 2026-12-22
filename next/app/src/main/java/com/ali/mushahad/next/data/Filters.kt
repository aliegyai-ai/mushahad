package com.ali.mushahad.next.data

/**
 * Which videos stay out of the lists. Plain text rules on the title and the channel name,
 * always on whole words: «قمار» must not hide «أقمار صناعية», nor «عاري» hide «شعاري».
 */
object Filters {
    // ---- content we never want ----

    private val blockedLatin = listOf(
        "sexy", "porn\\w*", "onlyfans", "nsfw", "bikinis?", "lingerie", "twerk(?:ing)?", "nudes?", "naked",
        "hot girls?", "casinos?", "betting", "1xbet"
    )

    /** Written without hamza / ة (see [normalize]). «مثير» isn't here: it's mostly football and news titles. */
    private val blockedArabic = listOf(
        "سكس", "سكسي", "سكسيه", "اغراء", "بكيني", "رقص شرقي", "عاري", "عاريه", "عاريات", "مراهنات", "قمار"
    )

    private val blocked = Regex(
        words(blockedLatin) + "|" + words(blockedArabic, arabic = true) + "|(?<!\\d)18\\s?\\+|\\+\\s?18(?!\\d)"
    )

    fun isClean(title: String, channel: String): Boolean = !blocked.containsMatchIn(normalize("$title | $channel"))

    // ---- music («إخفاء فيديوهات المزيكا») ----

    private val musicTitle = Regex(
        words(
            listOf(
                "official (?:music |lyrics? |hd |4k )*(?:video|audio|visuali[sz]er)", "music video", "lyrics?", "lyric video",
                "remix", "karaoke", "full album"
            )
        ) + "|" + words(
            listOf("(?:فيديو )?كليب", "اغنيه", "اغاني", "موال", "كاريوكي", "ريمكس", "مهرجانات", "البوم كامل", "الاغنيه الرسميه"),
            arabic = true
        )
    )
    /** «… - Topic» and VEVO are YouTube's own music channels. */
    private val musicChannel = Regex("(?: - topic|vevo)$|" + words(listOf("music", "اغاني", "موسيقي", "مزيكا"), arabic = true))

    fun isMusic(title: String, channel: String): Boolean =
        musicTitle.containsMatchIn(normalize(title)) || musicChannel.containsMatchIn(normalize(channel))

    // ---- helpers ----

    /** Any of [list] as a whole word; in Arabic it may carry و / ف / ب / ل / ك and «ال». */
    private fun words(list: List<String>, arabic: Boolean = false): String {
        val prefix = if (arabic) "(?:لل|[وفبلك]?(?:ال)?)" else ""
        return "(?<![\\p{L}\\p{N}])" + prefix + "(?:" + list.joinToString("|") + ")(?![\\p{L}\\p{N}])"
    }

    private val marks = Regex("[\\u064B-\\u0652\\u0670\\u0640]") // tashkeel and tatweel
    private val spaces = Regex("[\\s_]+")

    /** Lower case, one way of writing alef / ya / ta marbuta, no tashkeel, single spaces. */
    fun normalize(s: String): String = s.lowercase().replace(marks, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي').replace('ة', 'ه')
        .replace(spaces, " ").trim()
}
