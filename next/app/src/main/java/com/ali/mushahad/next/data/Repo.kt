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
    private val streamCache = HashMap<String, StreamInfo>()

    suspend fun streamInfo(url: String): StreamInfo = withContext(Dispatchers.IO) {
        synchronized(streamCache) { streamCache[url] }?.let { return@withContext it }
        val info = StreamInfo.getInfo(yt, url)
        synchronized(streamCache) {
            if (streamCache.size > 40) streamCache.clear()
            streamCache[url] = info
        }
        info
    }

    data class Comment(val author: String, val text: String, val likes: Int, val avatar: String)
    data class Comments(val count: Int, val items: List<Comment>)

    suspend fun comments(url: String): Comments = withContext(Dispatchers.IO) {
        val info = CommentsInfo.getInfo(yt, url)
        Comments(
            info.commentsCount,
            info.relatedItems.filterIsInstance<CommentsInfoItem>().take(20).map {
                Comment(it.uploaderName ?: "", it.commentText?.content?.let(::stripHtml) ?: "", it.likeCount, Vid.smallest(it.uploaderAvatars))
            }
        )
    }

    data class SearchResult(val videos: List<Vid>, val channels: List<Channel>)

    suspend fun search(query: String): SearchResult = withContext(Dispatchers.IO) {
        val handler = yt.searchQHFactory.fromQuery(query, emptyList(), "")
        val items = SearchInfo.getInfo(yt, handler).relatedItems
        SearchResult(
            items.filterIsInstance<StreamInfoItem>().map { Vid.from(it) }.filter(::isClean),
            items.filterIsInstance<ChannelInfoItem>().map { Channel.from(it) }
        )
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
    suspend fun home(onPartial: (Home) -> Unit = {}): Home = withContext(Dispatchers.IO) {
        coroutineScope {
            val gate = Semaphore(6)
            val subs = Store.subscriptions.toList().shuffled().take(30)
            val history = Store.history.toList()
            val watched = history.map { it.url }.toHashSet()

            val trending = async { safe(emptyList()) { trending() } }
            val related = history.filter { !it.isShort }.take(6).map { v ->
                async {
                    gate.withPermit {
                        safe(emptyList()) {
                            streamInfo(v.url).relatedItems.filterIsInstance<StreamInfoItem>()
                                .map { Vid.from(it) }.filter { !it.isShort && !it.isLive }.take(8)
                        }
                    }
                }
            }
            val subsVideos = subs.map { ch ->
                async { gate.withPermit { safe(emptyList()) { latestFromChannel(ch) } } }
            }

            // Shorts only come from channels you chose or watch — never from a random
            // "#shorts" search, which brought in unsuitable content.
            val historyChannels = history.filter { it.channelUrl.isNotBlank() }
                .map { Channel(it.channelUrl, it.channel, it.avatar) }
            val firstChannels = (subs.take(12) + historyChannels).distinctBy { it.url }.take(16)
            val shortsFromChannels = firstChannels.map { ch ->
                async { gate.withPermit { safe(emptyList()) { shortsFromChannel(ch) } } }
            }

            // ---- quick first feed ----
            launch {
                val quick = withTimeoutOrNull(7_000) {
                    val t = clean(trending.await())
                    val r = clean(interleave(related.map { it.await() }))
                    t to r
                }
                val t = quick?.first ?: (if (trending.isCompleted) clean(trending.await()) else emptyList())
                val r = quick?.second ?: clean(interleave(related.filter { it.isCompleted }.map { it.await() }))
                val subsDone = clean(subsVideos.filter { it.isCompleted }.flatMap { it.await() }.filter { !it.isShort })
                val shortsDone = clean(interleave(shortsFromChannels.filter { it.isCompleted }.map { it.await() }))
                    .distinctBy { it.url }.filter { it.url !in watched }
                val partial = mix(r, subsDone, t, shortsDone, watched)
                if (partial.entries.size >= 4) onPartial(partial)
            }

            val subsList = clean(subsVideos.awaitAll().flatten().filter { !it.isShort })
            val relatedList = clean(interleave(related.awaitAll()))
            val trendingList = clean(trending.await())
            var shortsRaw = interleave(shortsFromChannels.awaitAll())
            if (shortsRaw.size < 8) {
                // new user with no subscriptions/history: Shorts from the channels of
                // Egypt's trending videos
                val fromTrending = trendingList.filter { it.channelUrl.isNotBlank() }
                    .map { Channel(it.channelUrl, it.channel, it.avatar) }
                    .distinctBy { it.url }.filter { c -> firstChannels.none { it.url == c.url } }.take(8)
                shortsRaw = shortsRaw + interleave(fromTrending.map { ch ->
                    async { gate.withPermit { safe(emptyList()) { shortsFromChannel(ch) } } }
                }.awaitAll())
            }
            val shortsList = clean(shortsRaw).distinctBy { it.url }.filter { it.url !in watched }
            mix(relatedList, subsList, trendingList, shortsList, watched)
        }
    }

    /** Mixes videos (related, subscription, related, subscription, trending …) with a grid of 4 Shorts after the 1st video and every 4 after. */
    private fun mix(related: List<Vid>, subs: List<Vid>, trending: List<Vid>, shorts: List<Vid>, watched: Set<String>): Home {
        val seen = HashSet<String>(watched)
        val iters = mapOf('r' to related.iterator(), 's' to subs.iterator(), 't' to trending.iterator())
        val videos = ArrayList<Vid>()
        var progress = true
        while (progress && videos.size < 80) {
            progress = false
            for (k in "rsrst") {
                val it = iters.getValue(k)
                while (it.hasNext()) {
                    val v = it.next()
                    if (seen.add(v.url)) { videos.add(v); progress = true; break }
                }
            }
        }
        val entries = ArrayList<FeedEntry>()
        var shortIndex = 0
        videos.forEachIndexed { i, v ->
            entries.add(FeedEntry.Video(v))
            if ((i == 0 || i % 4 == 0) && shortIndex + 4 <= shorts.size) {
                entries.add(FeedEntry.Shorts(shorts.subList(shortIndex, shortIndex + 4)))
                shortIndex += 4
            }
        }
        return Home(entries, shorts)
    }

    suspend fun subscriptionsFeed(): List<Vid> = withContext(Dispatchers.IO) {
        coroutineScope {
            val gate = Semaphore(5)
            Store.subscriptions.toList().take(60).map { ch ->
                async { gate.withPermit { safe(emptyList()) { latestFromChannel(ch) } } }
            }.awaitAll().flatten().filter { !it.isShort }
        }
    }

    private fun latestFromChannel(ch: Channel): List<Vid> {
        val extractor = yt.getFeedExtractor(ch.url) ?: return emptyList()
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
            .take(4).map { Vid.from(it, ch.name, ch.url).copy(avatar = ch.avatar) }
    }

    private fun shortsFromChannel(ch: Channel): List<Vid> {
        val id = yt.channelLHFactory.getId(ch.url)
        val handler = yt.channelTabLHFactory.fromQuery(id, listOf(ChannelTabs.SHORTS), "")
        return ChannelTabInfo.getInfo(yt, handler).relatedItems.filterIsInstance<StreamInfoItem>()
            .take(4).map { Vid.from(it, ch.name, ch.url).copy(isShort = true, avatar = ch.avatar) }
    }

    /** Words that mark content we never want in the feeds. */
    private val blocked = listOf(
        "sexy", "porn", "onlyfans", "nsfw", "18+", "bikini", "lingerie", "twerk", "nude", "naked",
        "hot girl", "casino", "betting", "1xbet",
        "سكس", "اغراء", "إغراء", "مثير", "بكيني", "رقص شرقي", "عاري", "مراهنات", "قمار"
    )

    fun isClean(v: Vid): Boolean {
        val t = (v.title + " " + v.channel).lowercase()
        return blocked.none { t.contains(it) }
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

    data class ImportResult(val subscriptions: Int, val history: Int)

    suspend fun importFile(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        if (bytes.size > 1 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            importBackupZip(context, bytes)
        } else {
            val json = JSONObject(String(bytes))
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
