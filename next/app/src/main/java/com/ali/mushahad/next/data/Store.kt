package com.ali.mushahad.next.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import java.io.File
import org.json.JSONArray

/**
 * Everything the app keeps on the phone: subscriptions, watch history, saved videos and likes.
 * Small JSON files in the app's private folder; no account needed.
 */
object Store {
    private lateinit var dir: File

    val subscriptions = mutableStateListOf<Channel>()
    val history = mutableStateListOf<Vid>()
    val saved = mutableStateListOf<Vid>()
    val liked = mutableStateListOf<String>()
    /** Title, picture… of liked videos, for the «فيديوهات أعجبتك» list (older likes only kept the link). */
    private val likedInfo = HashMap<String, Vid>()
    /** 👎 videos: kept on the phone only (nothing is sent anywhere). */
    val disliked = mutableStateListOf<String>()
    val playlists = mutableStateListOf<Playlist>()
    /** Shorts already played (oldest first): new ones come before them. */
    private val seenShorts = LinkedHashSet<String>()
    /** What you searched for, newest first. */
    val searches = mutableStateListOf<String>()
    val autoplay = mutableStateOf(true)
    val backgroundPlay = mutableStateOf(true)
    val pip = mutableStateOf(true)
    val autoDub = mutableStateOf(true)
    val autoArSubs = mutableStateOf(true)
    val noMusic = mutableStateOf(true)
    val previewOnWifiOnly = mutableStateOf(false)

    fun init(context: Context) {
        dir = context.filesDir
        val subs = readArray("subscriptions.json").map { Channel.fromJson(it) }
        val clean = dedupeChannels(subs)
        subscriptions.addAll(clean)
        if (clean.size != subs.size) save("subscriptions.json", clean.map { it.toJson() })
        history.addAll(readArray("history.json").map { Vid.fromJson(it) })
        saved.addAll(readArray("saved.json").map { Vid.fromJson(it) })
        readArray("liked.json").forEach { o ->
            val u = o.optString("url")
            liked.add(u)
            if (o.has("title")) likedInfo[u] = Vid.fromJson(o)
        }
        disliked.addAll(readArray("disliked.json").map { it.optString("url") })
        playlists.addAll(readArray("playlists.json").map { Playlist.fromJson(it) })
        seenShorts.addAll(readArray("seen_shorts.json").map { it.optString("url") })
        searches.addAll(readArray("searches.json").map { it.optString("q") })
        loadSettings(context)
    }

    private fun loadSettings(context: Context) {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        noMusic.value = prefs.getBoolean("noMusic", true)
        previewOnWifiOnly.value = prefs.getBoolean("previewWifi", false)
        autoplay.value = prefs.getBoolean("autoplay", true)
        backgroundPlay.value = prefs.getBoolean("background", true)
        pip.value = prefs.getBoolean("pip", true)
        autoDub.value = prefs.getBoolean("autoDub", true)
        autoArSubs.value = prefs.getBoolean("autoArSubs", true)
    }

    fun isSubscribed(url: String) = url.isNotBlank() && subscriptions.any { sameChannel(it.url, url) }

    /** Replaces a subscription's details (picture/name/real link) keeping its place. */
    fun updateChannel(oldUrl: String, updated: Channel) {
        val i = subscriptions.indexOfFirst { sameChannel(it.url, oldUrl) }
        if (i < 0) return
        val dup = subscriptions.indexOfFirst { sameChannel(it.url, updated.url) }
        if (dup >= 0 && dup != i) { subscriptions.removeAt(i); return } // the same channel was already there
        subscriptions[i] = updated
        save("subscriptions.json", subscriptions.map { it.toJson() })
    }

    fun toggleSubscription(channel: Channel) {
        val existing = subscriptions.indexOfFirst { sameChannel(it.url, channel.url) }
        if (existing >= 0) subscriptions.removeAt(existing) else { subscriptions.add(0, channel); Taste.subscribed(channel.url) }
        save("subscriptions.json", subscriptions.map { it.toJson() })
    }

    fun addSubscriptions(channels: List<Channel>): Int {
        var added = 0
        channels.forEach { c ->
            if (c.url.isNotBlank() && !isSubscribed(c.url) &&
                subscriptions.none { it.name.isNotBlank() && it.name.trim().equals(c.name.trim(), ignoreCase = true) }
            ) {
                subscriptions.add(c)
                added++
            }
        }
        save("subscriptions.json", subscriptions.map { it.toJson() })
        return added
    }

    fun addHistory(vid: Vid) {
        history.removeAll { it.url == vid.url }
        history.add(0, vid)
        while (history.size > MAX_HISTORY) history.removeAt(history.size - 1)
        save("history.json", history.map { it.toJson() })
    }

    fun importHistory(vids: List<Vid>): Int {
        var added = 0
        vids.forEach { v ->
            if (history.none { it.url == v.url }) {
                history.add(v)
                added++
            }
        }
        while (history.size > MAX_HISTORY) history.removeAt(history.size - 1)
        save("history.json", history.map { it.toJson() })
        return added
    }

    fun toggleSaved(vid: Vid) {
        if (!saved.removeAll { it.url == vid.url }) { saved.add(0, vid); Taste.savedOrListed(vid) }
        save("saved.json", saved.map { it.toJson() })
    }

    fun isSaved(url: String) = saved.any { it.url == url }

    fun toggleLike(url: String, vid: Vid? = null) {
        if (!liked.remove(url)) {
            liked.add(url)
            if (vid != null) likedInfo[url] = vid
            if (disliked.remove(url)) saveDisliked() // a like replaces a 👎
        }
        saveLiked()
    }

    private fun saveLiked() = save("liked.json", liked.map { u -> likedInfo[u]?.toJson() ?: org.json.JSONObject().put("url", u) })

    /** Liked videos, newest first. Old likes with no details are looked up in the history and saved lists. */
    fun likedVideos(): List<Vid> {
        val known = HashMap<String, Vid>()
        (history + saved + playlists.flatMap { it.items }).forEach { if (it.url !in known) known[it.url] = it }
        return liked.asReversed().mapNotNull { likedInfo[it] ?: known[it] }
    }

    /** 👎: replaces a like, and the suggestions learn from it (see [Taste.dislikedVideo]). */
    fun toggleDislike(vid: Vid) {
        if (disliked.remove(vid.url)) { saveDisliked(); return }
        disliked.add(vid.url)
        while (disliked.size > 2000) disliked.removeAt(0)
        saveDisliked()
        if (liked.remove(vid.url)) saveLiked()
        Taste.dislikedVideo(vid)
    }

    private fun saveDisliked() = save("disliked.json", disliked.map { org.json.JSONObject().put("url", it) })

    fun shortSeen(url: String) {
        synchronized(seenShorts) {
            seenShorts.remove(url)
            seenShorts.add(url)
            while (seenShorts.size > 1500) seenShorts.remove(seenShorts.first())
            save("seen_shorts.json", seenShorts.map { org.json.JSONObject().put("url", it) })
        }
    }

    fun unseenFirst(list: List<Vid>): List<Vid> {
        val seen = synchronized(seenShorts) { seenShorts.toHashSet() }
        val (old, new) = list.partition { it.url in seen }
        return new + old
    }

    // ---- searches ----

    fun addSearch(q: String) {
        val t = q.trim()
        if (t.isEmpty()) return
        searches.removeAll { it.equals(t, ignoreCase = true) }
        searches.add(0, t)
        while (searches.size > 30) searches.removeAt(searches.size - 1)
        saveSearches()
    }

    fun removeSearch(q: String) { searches.remove(q); saveSearches() }
    fun clearSearches() { searches.clear(); saveSearches() }
    private fun saveSearches() = save("searches.json", searches.map { org.json.JSONObject().put("q", it) })

    // ---- backup (see [Backup]) ----

    private val settingKeys = listOf("noMusic", "previewWifi", "autoplay", "background", "pip", "autoDub", "autoArSubs", "resume")

    /** Puts everything kept here into [o]. */
    fun backup(context: Context, o: org.json.JSONObject) {
        fun add(name: String, items: List<org.json.JSONObject>) { o.put(name, JSONArray().apply { items.forEach { put(it) } }) }
        add("subscriptions", subscriptions.map { it.toJson() })
        add("history", history.map { it.toJson() })
        add("saved", saved.map { it.toJson() })
        add("liked", liked.map { u -> likedInfo[u]?.toJson() ?: org.json.JSONObject().put("url", u) })
        add("playlists", playlists.map { it.toJson() })
        o.put("disliked", JSONArray(disliked.toList()))
        o.put("seenShorts", JSONArray(synchronized(seenShorts) { seenShorts.toList() }))
        o.put("searches", JSONArray(searches.toList()))
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        o.put("settings", org.json.JSONObject().apply { settingKeys.forEach { k -> if (prefs.contains(k)) put(k, prefs.getBoolean(k, true)) } })
    }

    /** Adds what [o] has to what's here; nothing is removed. */
    fun restore(context: Context, o: org.json.JSONObject): Repo.ImportResult {
        fun objects(name: String): List<org.json.JSONObject> =
            o.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } } ?: emptyList()
        fun texts(name: String): List<String> =
            o.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } } ?: emptyList()

        val subs = addSubscriptions(objects("subscriptions").map { Channel.fromJson(it) })
        val hist = importHistory(objects("history").map { Vid.fromJson(it) }.filter { it.url.isNotBlank() })

        val haveSaved = saved.map { it.url }.toHashSet()
        saved.addAll(objects("saved").map { Vid.fromJson(it) }.filter { it.url.isNotBlank() && haveSaved.add(it.url) })
        save("saved.json", saved.map { it.toJson() })

        // likes are kept oldest first, so the ones from the file go before today's
        val haveLiked = (liked + disliked).toHashSet()
        val likes = objects("liked").filter { it.optString("url").isNotBlank() && haveLiked.add(it.optString("url")) }
        likes.forEach { if (it.has("title")) likedInfo[it.optString("url")] = Vid.fromJson(it) }
        liked.addAll(0, likes.map { it.optString("url") })
        saveLiked()
        disliked.addAll(0, texts("disliked").filter { haveLiked.add(it) })
        saveDisliked()

        var lists = 0
        objects("playlists").map { Playlist.fromJson(it) }.forEach { p ->
            val i = playlists.indexOfFirst { it.id == p.id || (p.sourceUrl.isNotBlank() && it.sourceUrl == p.sourceUrl) }
            if (i < 0) { playlists.add(p); lists++ }
            else playlists[i] = playlists[i].copy(items = (playlists[i].items + p.items).distinctBy { it.url })
        }
        savePlaylists()

        synchronized(seenShorts) {
            val now = seenShorts.toList()
            seenShorts.clear()
            seenShorts.addAll((texts("seenShorts").filter { it !in now } + now).takeLast(1500))
            save("seen_shorts.json", seenShorts.map { org.json.JSONObject().put("url", it) })
        }
        searches.addAll(texts("searches").filter { q -> searches.none { it.equals(q, ignoreCase = true) } })
        while (searches.size > 30) searches.removeAt(searches.size - 1)
        saveSearches()

        o.optJSONObject("settings")?.let { s ->
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().apply {
                settingKeys.forEach { k -> if (s.has(k)) putBoolean(k, s.optBoolean(k, true)) }
            }.apply()
            loadSettings(context)
            if (s.has("resume")) Resume.on.value = s.optBoolean("resume", true)
        }
        return Repo.ImportResult(subs, hist, lists)
    }

    // ---- playlists ----

    private fun savePlaylists() = save("playlists.json", playlists.map { it.toJson() })

    fun playlist(id: String) = playlists.firstOrNull { it.id == id }

    fun createPlaylist(name: String, first: Vid? = null, sourceUrl: String = "", items: List<Vid> = emptyList()): Playlist {
        val p = Playlist(
            java.util.UUID.randomUUID().toString(), name.trim().ifBlank { "قايمة جديدة" },
            (listOfNotNull(first) + items).filter { it.url.isNotBlank() }.distinctBy { it.url },
            System.currentTimeMillis(), sourceUrl
        )
        playlists.add(0, p)
        savePlaylists()
        return p
    }

    fun inPlaylist(id: String, url: String) = playlist(id)?.items?.any { it.url == url } == true

    fun toggleInPlaylist(id: String, vid: Vid) {
        val i = playlists.indexOfFirst { it.id == id }
        if (i < 0) return
        val p = playlists[i]
        playlists[i] = if (p.items.any { it.url == vid.url }) p.copy(items = p.items.filterNot { it.url == vid.url })
        else { Taste.savedOrListed(vid); p.copy(items = p.items + vid) }
        savePlaylists()
    }

    fun removeFromPlaylist(id: String, url: String) {
        val i = playlists.indexOfFirst { it.id == id }
        if (i < 0) return
        playlists[i] = playlists[i].copy(items = playlists[i].items.filterNot { it.url == url })
        savePlaylists()
    }

    fun renamePlaylist(id: String, name: String) {
        val i = playlists.indexOfFirst { it.id == id }
        if (i < 0 || name.isBlank()) return
        playlists[i] = playlists[i].copy(name = name.trim())
        savePlaylists()
    }

    fun deletePlaylist(id: String) {
        playlists.removeAll { it.id == id }
        savePlaylists()
    }

    fun isPlaylistSaved(sourceUrl: String) = sourceUrl.isNotBlank() && playlists.any { it.sourceUrl == sourceUrl }

    fun setBackgroundPlay(context: Context, on: Boolean) {
        backgroundPlay.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("background", on).apply()
    }

    fun setPip(context: Context, on: Boolean) {
        pip.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("pip", on).apply()
    }

    fun setAutoDub(context: Context, on: Boolean) {
        autoDub.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("autoDub", on).apply()
    }

    fun setAutoArSubs(context: Context, on: Boolean) {
        autoArSubs.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("autoArSubs", on).apply()
    }

    fun setAutoplay(context: Context, on: Boolean) {
        autoplay.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("autoplay", on).apply()
    }

    fun setNoMusic(context: Context, on: Boolean) {
        noMusic.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("noMusic", on).apply()
    }

    fun setPreviewOnWifiOnly(context: Context, on: Boolean) {
        previewOnWifiOnly.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("previewWifi", on).apply()
    }

    private fun sameChannel(a: String, b: String) = channelKey(a) == channelKey(b)

    /**
     * One key for every way YouTube writes the same channel link:
     * http/https, www./m./music., trailing «/videos», «/featured», «/» …
     */
    fun channelKey(url: String): String = url.trim().lowercase()
        .removePrefix("https://").removePrefix("http://")
        .removePrefix("www.").removePrefix("m.").removePrefix("music.")
        .substringBefore('?').trimEnd('/')
        .removeSuffix("/videos").removeSuffix("/featured").removeSuffix("/shorts").removeSuffix("/streams")
        .trimEnd('/')

    /** Same link in another form, or the same channel name (an @handle link vs a /channel/ID link). */
    fun dedupeChannels(list: List<Channel>): List<Channel> {
        val keys = HashSet<String>()
        val names = HashSet<String>()
        val out = ArrayList<Channel>()
        list.filter { it.url.isNotBlank() }.forEach { c ->
            val k = channelKey(c.url)
            val n = c.name.trim().lowercase()
            if (k in keys || (n.isNotEmpty() && n in names)) return@forEach
            keys.add(k); if (n.isNotEmpty()) names.add(n)
            out.add(c)
        }
        return out
    }

    private fun readArray(name: String): List<org.json.JSONObject> = try {
        SafeFile.read(File(dir, name)) { text ->
            val arr = JSONArray(text)
            (0 until arr.length()).map { arr.getJSONObject(it) }
        } ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private fun save(name: String, items: List<org.json.JSONObject>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        SafeFile.write(File(dir, name), arr.toString())
    }

    // ---- last home feed, shown instantly on the next launch ----

    data class CachedHome(val entries: List<FeedEntry>, val shorts: List<Vid>, val savedAt: Long)

    fun loadHome(): CachedHome? = try {
        val f = File(dir, "home.json")
        if (!f.exists()) null else {
            val o = org.json.JSONObject(f.readText())
            val entries = o.getJSONArray("entries").let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val e = arr.getJSONObject(i)
                    when (e.optString("t")) {
                        "v" -> FeedEntry.Video(Vid.fromJson(e.getJSONObject("vid")))
                        "s" -> e.getJSONArray("list").let { l -> FeedEntry.Shorts((0 until l.length()).map { Vid.fromJson(l.getJSONObject(it)) }) }
                        "r" -> e.getJSONArray("list").let { l -> FeedEntry.Shelf(e.optString("title"), (0 until l.length()).map { Vid.fromJson(l.getJSONObject(it)) }) }
                        else -> null
                    }
                }
            }
            val shorts = o.getJSONArray("shorts").let { l -> (0 until l.length()).map { Vid.fromJson(l.getJSONObject(it)) } }
            CachedHome(entries, shorts, o.optLong("at"))
        }
    } catch (e: Exception) {
        null
    }

    fun saveHome(entries: List<FeedEntry>, shorts: List<Vid>) {
        try {
            val arr = JSONArray()
            entries.forEach { e ->
                when (e) {
                    is FeedEntry.Video -> arr.put(org.json.JSONObject().put("t", "v").put("vid", e.vid.toJson()))
                    is FeedEntry.Shorts -> arr.put(org.json.JSONObject().put("t", "s").put("list", JSONArray().apply { e.shorts.forEach { put(it.toJson()) } }))
                    is FeedEntry.Shelf -> arr.put(org.json.JSONObject().put("t", "r").put("title", e.title).put("list", JSONArray().apply { e.vids.forEach { put(it.toJson()) } }))
                }
            }
            val o = org.json.JSONObject().put("entries", arr).put("at", System.currentTimeMillis())
                .put("shorts", JSONArray().apply { shorts.forEach { put(it.toJson()) } })
            val tmp = File(dir, "home.json.tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(File(dir, "home.json"))
        } catch (_: Exception) { }
    }

    private const val MAX_HISTORY = 500
}
