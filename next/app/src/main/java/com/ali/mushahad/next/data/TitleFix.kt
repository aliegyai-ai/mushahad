package com.ali.mushahad.next.data

import kotlinx.coroutines.async

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Channel feeds (RSS) don't know your language, so a channel that wrote its title in Arabic plus an
 * English translation sometimes arrives in English. We ask YouTube for the channel's video list in
 * Arabic and keep the Arabic title the channel itself wrote — the same one the YouTube app shows.
 */
object TitleFix {
    private val arabic = Regex("[\\u0600-\\u06FF]")
    private val idRe = Regex("(?:v=|/shorts/|youtu\\.be/)([A-Za-z0-9_-]{11})")
    private val fixed = ConcurrentHashMap<String, String>()      // video id → Arabic title
    private val checked = ConcurrentHashMap.newKeySet<String>()   // channels already asked this session
    private var ctx: Context? = null

    fun init(context: Context) {
        ctx = context.applicationContext
        try {
            val o = JSONObject(context.getSharedPreferences("titles", Context.MODE_PRIVATE).getString("map", "{}") ?: "{}")
            o.keys().forEach { fixed[it] = o.getString(it) }
        } catch (_: Exception) { }
    }

    fun hasArabic(s: String) = arabic.containsMatchIn(s)
    private fun id(url: String) = idRe.find(url)?.groupValues?.get(1)

    /** The Arabic title we already know for this video, if any. */
    fun known(url: String): String? = id(url)?.let { fixed[it] }

    fun apply(list: List<Vid>): List<Vid> = list.map { v -> known(v.url)?.let { if (it != v.title) v.copy(title = it) else v } ?: v }

    /** Looks up Arabic titles for the videos that came without one; returns the list with them filled in. */
    suspend fun fix(list: List<Vid>): List<Vid> {
        val need = list.filter { !hasArabic(it.title) && known(it.url) == null && it.channelUrl.isNotBlank() }
            .map { it.channelUrl }.distinct().filter { checked.add(Store.channelKey(it)) }
        if (need.isNotEmpty()) {
            kotlinx.coroutines.coroutineScope {
                val scope = this
                val gate = kotlinx.coroutines.sync.Semaphore(4)
                need.map { ch ->
                    scope.async {
                        gate.acquire()
                        try {
                            Repo.channelVideos(Channel(ch, "", "")).forEach { v ->
                                val i = id(v.url)
                                if (i != null && hasArabic(v.title)) fixed[i] = v.title
                            }
                        } catch (_: Exception) { } finally { gate.release() }
                    }
                }.forEach { it.await() }
            }
            save()
        }
        return apply(list)
    }

    private fun save() {
        val c = ctx ?: return
        try {
            val keep = fixed.entries.toList().takeLast(3000)
            val o = JSONObject(); keep.forEach { o.put(it.key, it.value) }
            c.getSharedPreferences("titles", Context.MODE_PRIVATE).edit().putString("map", o.toString()).apply()
        } catch (_: Exception) { }
    }
}
