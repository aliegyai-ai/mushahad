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
    val noMusic = mutableStateOf(true)
    val previewOnWifiOnly = mutableStateOf(false)

    fun init(context: Context) {
        dir = context.filesDir
        subscriptions.addAll(readArray("subscriptions.json").map { Channel.fromJson(it) })
        history.addAll(readArray("history.json").map { Vid.fromJson(it) })
        saved.addAll(readArray("saved.json").map { Vid.fromJson(it) })
        liked.addAll(readArray("liked.json").map { it.optString("url") })
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        noMusic.value = prefs.getBoolean("noMusic", true)
        previewOnWifiOnly.value = prefs.getBoolean("previewWifi", false)
    }

    fun isSubscribed(url: String) = subscriptions.any { sameChannel(it.url, url) }

    fun toggleSubscription(channel: Channel) {
        val existing = subscriptions.indexOfFirst { sameChannel(it.url, channel.url) }
        if (existing >= 0) subscriptions.removeAt(existing) else subscriptions.add(0, channel)
        save("subscriptions.json", subscriptions.map { it.toJson() })
    }

    fun addSubscriptions(channels: List<Channel>): Int {
        var added = 0
        channels.forEach { c ->
            if (c.url.isNotBlank() && !isSubscribed(c.url)) {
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
        if (!saved.removeAll { it.url == vid.url }) saved.add(0, vid)
        save("saved.json", saved.map { it.toJson() })
    }

    fun isSaved(url: String) = saved.any { it.url == url }

    fun toggleLike(url: String) {
        if (!liked.remove(url)) liked.add(url)
        save("liked.json", liked.map { org.json.JSONObject().put("url", it) })
    }

    fun setNoMusic(context: Context, on: Boolean) {
        noMusic.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("noMusic", on).apply()
    }

    fun setPreviewOnWifiOnly(context: Context, on: Boolean) {
        previewOnWifiOnly.value = on
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("previewWifi", on).apply()
    }

    private fun sameChannel(a: String, b: String) = a.trimEnd('/') == b.trimEnd('/')

    private fun readArray(name: String): List<org.json.JSONObject> = try {
        val f = File(dir, name)
        if (!f.exists()) emptyList() else {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { arr.getJSONObject(it) }
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun save(name: String, items: List<org.json.JSONObject>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        val tmp = File(dir, "$name.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(File(dir, name))
    }

    private const val MAX_HISTORY = 500
}
