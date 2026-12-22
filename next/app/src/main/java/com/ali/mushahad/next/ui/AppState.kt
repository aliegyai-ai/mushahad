package com.ali.mushahad.next.ui

import androidx.compose.runtime.mutableStateOf
import com.ali.mushahad.next.data.FeedEntry
import com.ali.mushahad.next.data.Vid

enum class Tab { HOME, SHORTS, SUBS, MUSIC, LIVE, PODCASTS, MORE, YOU }

/** The text tabs under the top bar (YouTube's order); the bottom «الرئيسية» icon stays lit on all of them. */
val TOP_TABS = listOf(
    Tab.HOME to "الصفحة الرئيسية", Tab.SUBS to "الاشتراكات", Tab.MUSIC to "موسيقى",
    Tab.LIVE to "مباشر", Tab.PODCASTS to "بودكاست", Tab.MORE to "المزيد"
)

/**
 * The home card that took a video's place after «مش مهتم» or «مش عايز اقتراحات من القناة دي»,
 * with what «تراجع» puts back (the channel's score before, and the feed before).
 */
data class HiddenNote(val vid: Vid, val channel: Boolean, val scoreBefore: Double, val feedBefore: List<FeedEntry>)

/** Either one of your playlists (id) or a YouTube playlist (url). */
data class PlaylistRef(val localId: String? = null, val remote: com.ali.mushahad.next.data.RemotePlaylist? = null)

/** UI navigation state, kept in one place so screens survive tab switches. */
object AppState {
    val tab = mutableStateOf(Tab.HOME)
    val searchOpen = mutableStateOf(false)

    /** Watch page: open (full) or collapsed into the mini player. */
    val watchOpen = mutableStateOf(false)

    /** Shorts player list and where to start. */
    val shortsList = mutableStateOf<List<Vid>>(emptyList())
    val shortsStart = mutableStateOf(0)

    /** Channel page shown on top (null = closed). */
    val channelOpen = mutableStateOf<com.ali.mushahad.next.data.Channel?>(null)

    /** Playlist page on top: a local playlist id, or a YouTube playlist (null = closed). */
    val playlistOpen = mutableStateOf<PlaylistRef?>(null)

    /** Goes up every time you come back to the app. */
    val resumeTick = mutableStateOf(0)

    /** When the home feed last finished loading (for the automatic refresh). */
    var homeLoadedAt = 0L

    /** «تنزيل» panel for this video. */
    val downloadFor = mutableStateOf<Vid?>(null)

    /** «تنزيل الكل» panel: playlist name and its videos. */
    val downloadList = mutableStateOf<Pair<String, List<Vid>>?>(null)

    /** Downloads page open. */
    val downloadsOpen = mutableStateOf(false)

    /** Settings page open (the ⚙ on «أنت», or «الإعدادات» in «المزيد»). */
    val settingsOpen = mutableStateOf(false)

    /** A list page from your library: "history", "liked" or "saved" (null = closed). */
    val libraryOpen = mutableStateOf<String?>(null)

    /** An «استكشف» list from «المزيد»: its title and YouTube kiosk id (null = closed). */
    val exploreOpen = mutableStateOf<Pair<String, String>?>(null)

    /** «قايمة جديدة» name box (from «أنت»). */
    val newPlaylist = mutableStateOf(false)

    /** «أضف لقايمة» panel for this video. */
    val addToPlaylist = mutableStateOf<Vid?>(null)

    /** ⚙ player menu (quality / speed / captions) open. */
    val playerMenu = mutableStateOf(false)

    /** ⋮ menu target. */
    val sheetFor = mutableStateOf<Vid?>(null)

    /** Home page cache. */
    val homeEntries = mutableStateOf<List<FeedEntry>>(emptyList())
    val homeShorts = mutableStateOf<List<Vid>>(emptyList())
    /** «تراجع» card on the home page (null = none). */
    val hiddenNote = mutableStateOf<HiddenNote?>(null)
    val liveList = mutableStateOf<List<Vid>?>(null)
    val musicList = mutableStateOf<List<Vid>?>(null)
    val podcastList = mutableStateOf<List<Vid>?>(null)
    val homeLoading = mutableStateOf(false)
    val homeLoaded = mutableStateOf(false)

    /** Search words and results, kept so «رجوع» from a video or a channel finds them again. */
    val searchQuery = mutableStateOf("")
    val searchResult = mutableStateOf<com.ali.mushahad.next.data.Repo.SearchResult?>(null)

    /** What [searchResult] is for: the words, and "" / "videos" / "channels" / "playlists". */
    val searchedFor = mutableStateOf("")
    val searchFilter = mutableStateOf("")

    /** «الاشتراكات» videos and when they were fetched. */
    val subsFeed = mutableStateOf<List<Vid>?>(null)
    var subsFeedAt = 0L
    var subsFeedCount = -1

    fun openSearch() {
        searchQuery.value = ""
        searchResult.value = null
        searchedFor.value = ""
        searchFilter.value = ""
        searchOpen.value = true
    }

    /** The downloads page, in front of whatever page asked for it. */
    fun openDownloads() {
        watchOpen.value = false
        settingsOpen.value = false
        libraryOpen.value = null
        exploreOpen.value = null
        downloadsOpen.value = true
    }

    /** Is a page (channel, search, a list…) open over the current tab? */
    fun pageOpen() = searchOpen.value || channelOpen.value != null || playlistOpen.value != null || downloadsOpen.value ||
        settingsOpen.value || libraryOpen.value != null || exploreOpen.value != null

    private fun closePages() {
        searchOpen.value = false
        channelOpen.value = null
        playlistOpen.value = null
        downloadsOpen.value = false
        settingsOpen.value = false
        libraryOpen.value = null
        exploreOpen.value = null
        watchOpen.value = false
    }

    // ---- Shorts: they play in their own tab, so opening one leaves the page you were on ----

    /** What was on screen when a Short was opened; «رجوع» brings it back. */
    private class Place(
        val tab: Tab, val search: Boolean, val channel: com.ali.mushahad.next.data.Channel?, val playlist: PlaylistRef?,
        val downloads: Boolean, val library: String?, val explore: Pair<String, String>?, val watch: Boolean,
        val shorts: List<Vid>, val shortsStart: Int, val before: Place?
    )
    private var cameFrom: Place? = null

    /** Goes up when the Shorts player has to start over with another list. */
    val shortsRequest = mutableStateOf(0)

    fun openShorts(list: List<Vid>, start: Int) {
        cameFrom = Place(
            tab.value, searchOpen.value, channelOpen.value, playlistOpen.value, downloadsOpen.value, libraryOpen.value,
            exploreOpen.value, watchOpen.value, shortsList.value, shortsStart.value, cameFrom
        )
        closePages()
        shortsList.value = list
        shortsStart.value = start
        shortsRequest.value++
        tab.value = Tab.SHORTS
    }

    /** «رجوع» from Shorts: to the page the Short was opened from, else the home page. */
    fun leaveShorts() {
        val p = cameFrom
        if (p == null) { tab.value = Tab.HOME; return }
        cameFrom = p.before
        shortsList.value = p.shorts
        shortsStart.value = p.shortsStart
        if (p.tab == Tab.SHORTS) shortsRequest.value++
        tab.value = p.tab
        searchOpen.value = p.search
        channelOpen.value = p.channel
        playlistOpen.value = p.playlist
        downloadsOpen.value = p.downloads
        libraryOpen.value = p.library
        exploreOpen.value = p.explore
        watchOpen.value = p.watch
    }

    /** A tab was picked from the bars: all pages close. */
    fun goTab(t: Tab) {
        if (t == Tab.SHORTS && shortsList.value.isNotEmpty()) { shortsList.value = emptyList(); shortsRequest.value++ }
        cameFrom = null
        closePages()
        tab.value = t
    }
}
