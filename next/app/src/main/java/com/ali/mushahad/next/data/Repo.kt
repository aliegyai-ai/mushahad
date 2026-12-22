package com.ali.mushahad.next.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import java.io.File
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** Talks to YouTube through NewPipeExtractor. Everything here runs off the main thread. */
object Repo {
    private const val TAG = "Repo"
    private val yt = ServiceList.YouTube
    private class Cached(val info: StreamInfo, val at: Long)
    private val streamCache = HashMap<String, Cached>()
    /** YouTube's video links stop working after a few hours, so details older than this are fetched again. */
    private const val CACHE_MS = 2 * 60 * 60_000L

    /** A video's details and links. [fresh] skips the copy we already have (its links stopped working). */
    suspend fun streamInfo(url: String, fresh: Boolean = false): StreamInfo = withContext(Dispatchers.IO) {
        if (!fresh) synchronized(streamCache) { streamCache[url] }
            ?.takeIf { android.os.SystemClock.elapsedRealtime() - it.at < CACHE_MS }?.let { return@withContext it.info }
        val info = StreamInfo.getInfo(yt, url)
        synchronized(streamCache) {
            if (streamCache.size > 40) streamCache.clear()
            streamCache[url] = Cached(info, android.os.SystemClock.elapsedRealtime())
        }
        info
    }

    /** Next time this video is opened, get its details again. */
    fun forget(url: String) { synchronized(streamCache) { streamCache.remove(url) } }

    data class Comment(
        val author: String, val text: String, val likes: Int, val avatar: String,
        val whenText: String = "", val replyCount: Int = 0,
        val repliesPage: org.schabi.newpipe.extractor.Page? = null, val pinned: Boolean = false, val hearted: Boolean = false
    )
    data class Comments(val count: Int, val items: List<Comment>, val next: org.schabi.newpipe.extractor.Page? = null)

    private fun toComment(it: CommentsInfoItem) = Comment(
        it.uploaderName ?: "", it.commentText?.content?.let(::stripHtml) ?: "", it.likeCount, Vid.smallest(it.uploaderAvatars),
        whenText = it.textualUploadDate ?: "", replyCount = it.replyCount.coerceAtLeast(0),
        repliesPage = it.replies, pinned = it.isPinned, hearted = it.isHeartedByUploader
    )

    suspend fun comments(url: String): Comments = withContext(Dispatchers.IO) {
        val info = CommentsInfo.getInfo(yt, url)
        Comments(info.commentsCount, info.relatedItems.filterIsInstance<CommentsInfoItem>().map(::toComment), info.nextPage)
    }

    /** The next page of comments, or the replies under one comment (pass its repliesPage). */
    suspend fun moreComments(url: String, page: org.schabi.newpipe.extractor.Page): Comments = withContext(Dispatchers.IO) {
        val p = CommentsInfo.getMoreItems(yt, url, page)
        Comments(-1, p.items.filterIsInstance<CommentsInfoItem>().map(::toComment), p.nextPage)
    }

    data class SearchResult(
        val videos: List<Vid>, val channels: List<Channel>, val playlists: List<RemotePlaylist> = emptyList(),
        /** The next page of results, null = that was all. */
        val next: org.schabi.newpipe.extractor.Page? = null,
        /** «هل تقصد …»; when [corrected], YouTube already searched for it instead. */
        val suggestion: String = "", val corrected: Boolean = false
    )

    /** [filter]: "" (everything), "videos", "channels" or "playlists". [page] = the one after what you have. */
    suspend fun search(query: String, filter: String = "", page: org.schabi.newpipe.extractor.Page? = null): SearchResult = withContext(Dispatchers.IO) {
        val handler = yt.searchQHFactory.fromQuery(query, if (filter.isEmpty()) emptyList() else listOf(filter), "")
        val items: List<org.schabi.newpipe.extractor.InfoItem>
        val next: org.schabi.newpipe.extractor.Page?
        var suggestion = ""
        var corrected = false
        if (page == null) {
            val info = SearchInfo.getInfo(yt, handler)
            items = info.relatedItems
            next = info.nextPage
            suggestion = info.searchSuggestion ?: ""
            corrected = info.isCorrectedSearch
        } else {
            val more = SearchInfo.getMoreItems(yt, handler, page)
            items = more.items
            next = more.nextPage
        }
        SearchResult(
            items.filterIsInstance<StreamInfoItem>().map { Vid.from(it) }.filter(::isClean),
            items.filterIsInstance<ChannelInfoItem>().map { Channel.from(it) },
            items.filterIsInstance<org.schabi.newpipe.extractor.playlist.PlaylistInfoItem>()
                .map { RemotePlaylist(it.url, it.name ?: "", Vid.best(it.thumbnails), it.streamCount, it.uploaderName ?: "") }
                .filter { Filters.isClean(it.name, it.uploader) },
            next?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }, suggestion, corrected
        )
    }

    /** What YouTube would complete [query] with, while you type. */
    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        yt.suggestionExtractor.suggestionList(query).filter { Filters.isClean(it, "") }.distinct().take(12)
    }

    /** Live streams right now (searches a few live-related words and keeps the live ones). */
    suspend fun live(): List<Vid> {
        val out = ArrayList<Vid>()
        for (q in listOf("بث مباشر", "مباشر الآن", "live now", "live stream")) {
            try { out += search(q).videos.filter { it.isLive } } catch (_: Exception) { }
        }
        return out.distinctBy { it.url }
    }

    /**
     * «موسيقى» and «بودكاست» tabs: YouTube's own trending lists for Egypt
     * (kiosks `trending_music`, `trending_podcasts_episodes`), Shorts left out.
     */
    /** The id of the YouTube kiosk whose name contains [part] (e.g. "gaming"), if this library version has one. */
    fun kioskId(part: String): String? = try {
        yt.kioskList.availableKiosks.firstOrNull { it.contains(part, ignoreCase = true) }
    } catch (_: Exception) { null }

    suspend fun kiosk(id: String): List<Vid> = withContext(Dispatchers.IO) {
        val ex = yt.kioskList.getExtractorById(id, null)
        ex.fetchPage()
        val first = ex.initialPage
        val items = first.items.filterIsInstance<StreamInfoItem>().toMutableList()
        // one more page when the first is short, so the tab has enough to scroll
        val next = first.nextPage
        if (next != null && items.size < 40) {
            try { items += ex.getPage(next).items.filterIsInstance<StreamInfoItem>() } catch (_: Exception) { }
        }
        clean(items.map { Vid.from(it) }.filter { !it.isShort }).distinctBy { it.url }
    }

    suspend fun channelVideos(channel: Channel): List<Vid> = withContext(Dispatchers.IO) {
        val id = yt.channelLHFactory.getId(channel.url)
        val handler = yt.channelTabLHFactory.fromQuery(id, listOf(ChannelTabs.VIDEOS), "")
        ChannelTabInfo.getInfo(yt, handler).relatedItems.filterIsInstance<StreamInfoItem>()
            .map { Vid.from(it, channel.name, channel.url) }
    }

    // ------------------------------------------------------------------------------------
    // Channel page
    // ------------------------------------------------------------------------------------

    data class ChannelPage(
        val url: String, val name: String, val avatar: String, val banner: String,
        val subscribers: Long, val description: String, val verified: Boolean,
        val videosTab: org.schabi.newpipe.extractor.linkhandler.ListLinkHandler?,
        val shortsTab: org.schabi.newpipe.extractor.linkhandler.ListLinkHandler?,
        val playlistsTab: org.schabi.newpipe.extractor.linkhandler.ListLinkHandler? = null
    )

    /** One page of a channel tab plus the key for the next page (null = no more). */
    data class TabPage(val items: List<Vid>, val next: org.schabi.newpipe.extractor.Page?)

    suspend fun channel(url: String): ChannelPage = withContext(Dispatchers.IO) {
        val info = org.schabi.newpipe.extractor.channel.ChannelInfo.getInfo(yt, url)
        fun tab(name: String) = info.tabs.firstOrNull { it.contentFilters.contains(name) }
        ChannelPage(
            url = info.url, name = info.name ?: "",
            avatar = Vid.best(info.avatars), banner = Vid.best(info.banners),
            subscribers = info.subscriberCount, description = info.description ?: "",
            verified = info.isVerified,
            videosTab = tab(ChannelTabs.VIDEOS), shortsTab = tab(ChannelTabs.SHORTS),
            playlistsTab = tab(ChannelTabs.PLAYLISTS)
        )
    }

    suspend fun channelTab(
        ch: ChannelPage, handler: org.schabi.newpipe.extractor.linkhandler.ListLinkHandler,
        page: org.schabi.newpipe.extractor.Page?, shorts: Boolean
    ): TabPage = withContext(Dispatchers.IO) {
        val (items, next) = if (page == null) {
            val info = ChannelTabInfo.getInfo(yt, handler)
            info.relatedItems to info.nextPage
        } else {
            val more = ChannelTabInfo.getMoreItems(yt, handler, page)
            more.items to more.nextPage
        }
        TabPage(
            items.filterIsInstance<StreamInfoItem>()
                .map { Vid.from(it, ch.name, ch.url).copy(avatar = ch.avatar, isShort = shorts || it.isShortFormContent) },
            next?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }
        )
    }

    data class PlaylistsPage(val items: List<RemotePlaylist>, val next: org.schabi.newpipe.extractor.Page?)

    suspend fun channelPlaylists(
        handler: org.schabi.newpipe.extractor.linkhandler.ListLinkHandler, page: org.schabi.newpipe.extractor.Page?
    ): PlaylistsPage = withContext(Dispatchers.IO) {
        val (items, next) = if (page == null) {
            val info = ChannelTabInfo.getInfo(yt, handler)
            info.relatedItems to info.nextPage
        } else {
            val more = ChannelTabInfo.getMoreItems(yt, handler, page)
            more.items to more.nextPage
        }
        PlaylistsPage(
            items.filterIsInstance<org.schabi.newpipe.extractor.playlist.PlaylistInfoItem>().map {
                RemotePlaylist(it.url, it.name ?: "", Vid.best(it.thumbnails), it.streamCount, it.uploaderName ?: "")
            },
            next?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }
        )
    }

    data class PlaylistPage(val name: String, val uploader: String, val count: Long, val items: List<Vid>, val next: org.schabi.newpipe.extractor.Page?)

    /** A YouTube playlist, page by page (first call with page = null). */
    suspend fun playlist(url: String, page: org.schabi.newpipe.extractor.Page?): PlaylistPage = withContext(Dispatchers.IO) {
        if (page == null) {
            val info = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getInfo(yt, url)
            PlaylistPage(
                info.name ?: "", info.uploaderName ?: "", info.streamCount,
                info.relatedItems.filterIsInstance<StreamInfoItem>().map { Vid.from(it) },
                info.nextPage?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }
            )
        } else {
            val more = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getMoreItems(yt, url, page)
            PlaylistPage(
                "", "", -1,
                more.items.filterIsInstance<StreamInfoItem>().map { Vid.from(it) },
                more.nextPage?.takeIf { org.schabi.newpipe.extractor.Page.isValid(it) }
            )
        }
    }

    // ------------------------------------------------------------------------------------
    // Home feed
    // ------------------------------------------------------------------------------------

    data class Home(val entries: List<FeedEntry>, val shorts: List<Vid>)

    /**
     * Builds the home feed. Everything is fetched in parallel; [onPartial] gets a first
     * feed as soon as the quick sources (trending + "because you watched") are in, so the
     * page fills in a few seconds instead of waiting for the slowest channel.
     */
    /**
     * Builds the home feed the way YouTube does, from what the app learned about you:
     *  - new uploads from your channels since you last opened the app come first
     *  - your channels' latest videos, more from the channels you watch most
     *  - «related» videos of the videos you clearly enjoyed (YouTube's own suggestions)
     *  - a little of what's trending in Egypt for variety
     * Each video gets a score (freshness + how much you like the channel + where it came from
     * + a small random nudge so the page changes every refresh); then the page is spread out
     * so one channel doesn't take over. Shorts come only from channels you chose or watch.
     */
    suspend fun home(onPartial: (Home) -> Unit = {}): Home = withContext(Dispatchers.IO) {
        coroutineScope {
            val gate = Semaphore(6)
            val allSubs = Store.subscriptions.toList()
            // favourite channels every time + a rotating handful of the others
            val ranked = allSubs.sortedByDescending { Taste.channelScore(it.url) }
            val favs = ranked.take(28)
            val subs = (favs + (ranked.drop(28).shuffled().take(14))).distinctBy { it.url }
            val history = Store.history.toList()
            val watched = history.map { it.url }.toHashSet()
            val since = Taste.lastHomeSeen

            val trending = async { safe(emptyList()) { trending() } }
            val seeds = Taste.pickSeeds(8).ifEmpty { history.filter { !it.isShort }.take(6) }
            val related = seeds.map { v ->
                async {
                    gate.withPermit {
                        safe(emptyList()) {
                            streamInfo(v.url).relatedItems.filterIsInstance<StreamInfoItem>()
                                .map { Vid.from(it) }.filter { !it.isShort && !it.isLive }.take(10)
                        }
                    }
                }
            }
            val subsVideos = subs.map { ch ->
                async { gate.withPermit { safe(emptyList()) { latestFromChannel(ch) } } }
            }

            val historyChannels = history.filter { it.channelUrl.isNotBlank() }
                .map { Channel(it.channelUrl, it.channel, it.avatar) }
            val firstChannels = (favs.take(12) + historyChannels).distinctBy { it.url }
                .filter { !Taste.disliked(it.url) }.take(16)
            val shortsFromChannels = firstChannels.map { ch ->
                async { gate.withPermit { safe(emptyList()) { shortsFromChannel(ch) } } }
            }

            fun ok(v: Vid) = v.url !in watched && !Taste.isHidden(v.url) && !Taste.disliked(v.channelUrl) && isClean(v) && !musicHidden(v)

            // ---- quick first feed ----
            launch {
                withTimeoutOrNull(7_000) {
                    trending.await(); related.forEach { it.await() }
                }
                val t = if (trending.isCompleted) trending.await() else emptyList()
                val r = related.filter { it.isCompleted }.flatMap { it.await() }
                val sv = subsVideos.filter { it.isCompleted }.flatMap { it.await() }.filter { !it.isShort }
                val sh = interleave(shortsFromChannels.filter { it.isCompleted }.map { it.await() })
                val partial = rank(sv, r, t, sh.filter(::ok), since, ::ok)
                if (partial.entries.size >= 4) onPartial(partial)
            }

            // Arabic titles for videos that came in English (at most a few seconds, else next time)
            val subsAll = subsVideos.awaitAll().flatten().let { l -> withTimeoutOrNull(5_000) { TitleFix.fix(l) } ?: TitleFix.apply(l) }
            val subsList = subsAll.filter { !it.isShort }
            val subsShorts = subsAll.filter { it.isShort }
            val relatedList = related.awaitAll().flatten()
            val trendingList = trending.await()
            var shortsRaw = interleave(shortsFromChannels.awaitAll())
            if (shortsRaw.size < 8) {
                val fromTrending = trendingList.filter { it.channelUrl.isNotBlank() }
                    .map { Channel(it.channelUrl, it.channel, it.avatar) }
                    .distinctBy { it.url }.filter { c -> firstChannels.none { it.url == c.url } }.take(8)
                shortsRaw = shortsRaw + interleave(fromTrending.map { ch ->
                    async { gate.withPermit { safe(emptyList()) { shortsFromChannel(ch) } } }
                }.awaitAll())
            }
            val shortsList = (subsShorts.filter(::ok).sortedByDescending { it.published } + shortsRaw.filter(::ok).shuffled()).distinctBy { it.url }.let(Store::unseenFirst)
            rank(subsList, relatedList, trendingList, shortsList, since, ::ok)
        }
    }

    private fun rank(subs: List<Vid>, related: List<Vid>, trending: List<Vid>, shorts: List<Vid>, since: Long, ok: (Vid) -> Boolean): Home {
        val now = System.currentTimeMillis()
        val rnd = java.util.Random()
        data class S(val v: Vid, val score: Double, val fresh: Boolean)
        val subsKeys = Store.subscriptions.map { Store.channelKey(it.url) }.toHashSet()
        val relCount = HashMap<String, Int>()
        related.forEach { relCount[it.url] = (relCount[it.url] ?: 0) + 1 }

        fun ageHours(v: Vid) = if (v.published > 0) (now - v.published) / 3_600_000.0 else 72.0
        fun score(v: Vid, source: Double): Double {
            val freshness = 3.0 * Math.exp(-ageHours(v) / 60.0)          // newer = higher, halves in ~2 days
            val ch = Taste.channelScore(v.channelUrl).coerceIn(-10.0, 30.0) / 6.0
            val subBonus = if (Store.channelKey(v.channelUrl) in subsKeys) 0.8 else 0.0
            val agreed = ((relCount[v.url] ?: 1) - 1) * 0.6               // suggested by several things you liked
            return source + freshness + ch + subBonus + agreed + rnd.nextDouble() * 1.2
        }

        val pool = LinkedHashMap<String, S>()
        fun add(v: Vid, source: Double) {
            if (v.url.isBlank() || v.isShort || !ok(v)) return
            val fresh = since > 0 && v.published > since && Store.channelKey(v.channelUrl) in subsKeys
            val sc = score(v, source) + if (fresh) 2.5 else 0.0
            val old = pool[v.url]
            if (old == null || old.score < sc) pool[v.url] = S(v, sc, fresh)
        }
        subs.forEach { add(it, 1.0) }
        related.forEach { add(it, 1.2) }
        trending.forEach { add(it, -0.3) }

        // «new since last time» first (newest first), then the rest by score, spread out by channel
        val newOnes = pool.values.filter { it.fresh }.sortedByDescending { it.v.published }.take(6).map { it.v }
        val rest = pool.values.filter { !it.fresh }.sortedByDescending { it.score }.map { it.v }
        val ordered = ArrayList<Vid>(newOnes)
        val waiting = ArrayList(rest)
        while (waiting.isNotEmpty() && ordered.size < 90) {
            val recent = ordered.takeLast(3).map { Store.channelKey(it.channelUrl) }
            val i = waiting.indexOfFirst { Store.channelKey(it.channelUrl) !in recent }.let { if (it < 0) 0 else it }
            ordered.add(waiting.removeAt(i))
        }

        // sideways rows: newest from your channels, then more like what you watch
        val top = ordered.take(4).map { it.url }.toHashSet()
        val subsShelf = pool.values.map { it.v }.filter { it.url !in top && Store.channelKey(it.channelUrl) in subsKeys }
            .sortedByDescending { it.published }.take(8)
        val usedA = subsShelf.map { it.url }.toHashSet()
        val relShelf = related.filter { it.url !in top && it.url !in usedA && pool.containsKey(it.url) }
            .distinctBy { it.url }.shuffled(rnd).take(8)
        val shelves = ArrayDeque<FeedEntry.Shelf>()
        if (subsShelf.size >= 3) shelves.add(FeedEntry.Shelf("جديد من قنواتك", subsShelf))
        if (relShelf.size >= 3) shelves.add(FeedEntry.Shelf("محتوى جديد لك", relShelf))
        val inShelves = shelves.flatMap { s -> s.vids.map { it.url } }.toHashSet()
        val main = ordered.filter { it.url !in inShelves }

        val entries = ArrayList<FeedEntry>()
        var shortIndex = 0
        main.forEachIndexed { i, v ->
            entries.add(FeedEntry.Video(v))
            if ((i == 4 || i == 12) && shelves.isNotEmpty()) entries.add(shelves.removeFirst())
            if ((i == 1 || (i > 1 && (i - 1) % 5 == 0)) && shortIndex + 4 <= shorts.size) {
                entries.add(FeedEntry.Shorts(shorts.subList(shortIndex, shortIndex + 4)))
                shortIndex += 4
            }
        }
        return Home(entries, shorts)
    }

    /** Fills in pictures/names of channels added from a file (they arrive with a link only). */
    suspend fun fillMissingChannelInfo(max: Int = 30) = withContext(Dispatchers.IO) {
        coroutineScope {
            val gate = Semaphore(3)
            Store.subscriptions.toList().filter { it.avatar.isBlank() }.take(max).map { ch ->
                async {
                    gate.withPermit {
                        safe(Unit) {
                            val info = org.schabi.newpipe.extractor.channel.ChannelInfo.getInfo(yt, ch.url)
                            val updated = Channel(info.url ?: ch.url, info.name?.ifBlank { null } ?: ch.name, Vid.best(info.avatars))
                            kotlinx.coroutines.withContext(Dispatchers.Main) { Store.updateChannel(ch.url, updated) }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun subscriptionsFeed(): List<Vid> = withContext(Dispatchers.IO) {
        coroutineScope {
            val gate = Semaphore(6)
            // channels you watch most first, so their new videos are always in
            Store.subscriptions.toList().sortedByDescending { Taste.channelScore(it.url) }.take(200).map { ch ->
                async { gate.withPermit { safe(emptyList()) { latestFromChannel(ch) } } }
            }.awaitAll().flatten().filter { !it.isShort }.let { l -> withTimeoutOrNull(6_000) { TitleFix.fix(l) } ?: TitleFix.apply(l) }
        }
    }

    private fun latestFromChannel(ch: Channel): List<Vid> {
        val extractor = yt.getFeedExtractor(ch.url) ?: return emptyList()
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
            .take(4).map { Vid.from(it, ch.name, ch.url).copy(avatar = ch.avatar) }
    }

    /** Shorts from your subscriptions, newest channels you like first. */
    suspend fun subsShorts(): List<Vid> = withContext(Dispatchers.IO) {
        coroutineScope {
            val gate = Semaphore(6)
            val chans = Store.subscriptions.toList().sortedByDescending { Taste.channelScore(it.url) }.take(24)
            interleave(chans.map { ch -> async { gate.withPermit { safe(emptyList()) { shortsFromChannel(ch) } } } }.awaitAll())
                .filter { isClean(it) && !Taste.isHidden(it.url) }.distinctBy { it.url }.let(Store::unseenFirst)
        }
    }

    private fun shortsFromChannel(ch: Channel): List<Vid> {
        val id = yt.channelLHFactory.getId(ch.url)
        val handler = yt.channelTabLHFactory.fromQuery(id, listOf(ChannelTabs.SHORTS), "")
        return ChannelTabInfo.getInfo(yt, handler).relatedItems.filterIsInstance<StreamInfoItem>()
            .take(8).map { Vid.from(it, ch.name, ch.url).copy(isShort = true, avatar = ch.avatar) }
    }

    fun isClean(v: Vid): Boolean = Filters.isClean(v.title, v.channel)

    /**
     * «إخفاء فيديوهات المزيكا»: keeps music out of what the app *suggests*. Channels you subscribed to,
     * the «موسيقى» tab and search are your own choice, so they are left alone.
     */
    fun musicHidden(v: Vid): Boolean =
        Store.noMusic.value && Filters.isMusic(v.title, v.channel) && !Store.isSubscribed(v.channelUrl)

    /** The home page without music (when the setting is on); empty rows go too. */
    fun withoutMusic(entries: List<FeedEntry>): List<FeedEntry> = if (!Store.noMusic.value) entries else entries.mapNotNull { e ->
        when (e) {
            is FeedEntry.Video -> e.takeIf { !musicHidden(it.vid) }
            is FeedEntry.Shelf -> e.copy(vids = e.vids.filterNot(::musicHidden)).takeIf { it.vids.isNotEmpty() }
            is FeedEntry.Shorts -> e.copy(shorts = e.shorts.filterNot(::musicHidden)).takeIf { it.shorts.isNotEmpty() }
        }
    }

    private fun clean(list: List<Vid>) = list.filter(::isClean)

    private fun trending(): List<Vid> = interleave(
        listOf("trending_music", "trending_podcasts_episodes", "trending_gaming").map { id ->
            safeBlocking(emptyList()) {
                val ex = yt.kioskList.getExtractorById(id, null)
                ex.fetchPage()
                ex.initialPage.items.filterIsInstance<StreamInfoItem>()
                    .map { Vid.from(it) }.filter { !it.isShort }.take(6)
            }
        }
    )

    private fun <T> interleave(lists: List<List<T>>): List<T> {
        val out = ArrayList<T>()
        var i = 0
        while (true) {
            var any = false
            lists.forEach { if (i < it.size) { out.add(it[i]); any = true } }
            if (!any) break
            i++
        }
        return out
    }

    private suspend fun <T> safe(fallback: T, block: suspend () -> T): T = try {
        withTimeoutOrNull(15_000) { block() } ?: fallback
    } catch (e: Exception) {
        Log.w(TAG, "request failed: ${e.message}")
        fallback
    }

    private fun <T> safeBlocking(fallback: T, block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        Log.w(TAG, "request failed: ${e.message}")
        fallback
    }

    // ------------------------------------------------------------------------------------
    // Import from the old app (NewPipe backup .zip or subscriptions .json)
    // ------------------------------------------------------------------------------------

    data class ImportResult(val subscriptions: Int, val history: Int, val playlists: Int = 0)

    suspend fun importFile(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        if (bytes.size > 1 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            importBackupZip(context, bytes)
        } else {
            val json = JSONObject(String(bytes))
            if (Backup.isBackup(json)) return@withContext Backup.restore(context, json)
            val arr = json.getJSONArray("subscriptions")
            val channels = (0 until arr.length()).map { arr.getJSONObject(it) }
                .filter { it.optInt("service_id", 0) == 0 }
                .map { Channel(it.optString("url"), it.optString("name"), "") }
            ImportResult(Store.addSubscriptions(channels), 0)
        }
    }

    private fun importBackupZip(context: Context, bytes: ByteArray): ImportResult {
        val dbFile = File(context.cacheDir, "import.db")
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name.endsWith("newpipe.db")) {
                    dbFile.outputStream().use { zip.copyTo(it) }
                }
                entry = zip.nextEntry
            }
        }
        if (!dbFile.exists()) return ImportResult(0, 0)
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        val channels = ArrayList<Channel>()
        val vids = ArrayList<Vid>()
        try {
            db.rawQuery("SELECT url, name, avatar_url FROM subscriptions WHERE service_id = 0", null).use { c ->
                while (c.moveToNext()) channels.add(Channel(c.getString(0) ?: "", c.getString(1) ?: "", c.getString(2) ?: ""))
            }
            db.rawQuery(
                "SELECT s.url, s.title, s.uploader, s.uploader_url, s.thumbnail_url, s.duration, " +
                    "MAX(h.access_date) AS last FROM stream_history h JOIN streams s ON s.uid = h.stream_id " +
                    "WHERE s.service_id = 0 GROUP BY s.uid ORDER BY last DESC LIMIT 300",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    vids.add(
                        Vid(
                            c.getString(0) ?: "", c.getString(1) ?: "", c.getString(2) ?: "",
                            c.getString(3) ?: "", c.getString(4) ?: "", "", c.getLong(5), -1, "",
                            isShort = false, isLive = false
                        )
                    )
                }
            }
        } finally {
            db.close()
            dbFile.delete()
        }
        return ImportResult(Store.addSubscriptions(channels), Store.importHistory(vids))
    }

    private fun stripHtml(s: String) = s.replace(Regex("<br\\s*/?>"), "\n").replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
}
