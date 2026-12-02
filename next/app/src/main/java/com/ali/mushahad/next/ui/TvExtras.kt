package com.ali.mushahad.next.ui

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.ali.mushahad.next.data.Vid
import org.json.JSONArray
import org.json.JSONObject

/** TV-only settings and memory: default quality, data saver, resume points, recent searches, data used. */
object TvPrefs {
    private const val FILE = "tv"
    /** 0 = automatic, else the highest height to play (360, 480, 720, 1080). */
    val quality = mutableStateOf(720)
    val dataSaver = mutableStateOf(false)
    val searches = mutableStateListOf<String>()
    /** url → (position ms, duration ms, the video) for videos left in the middle. */
    val resume = androidx.compose.runtime.mutableStateMapOf<String, Triple<Long, Long, Vid>>()
    val usedBytes = mutableStateOf(0L)

    // ---- shared UI state for the TV screens
    val menuFor = mutableStateOf<Vid?>(null)
    val toast = mutableStateOf<String?>(null)
    val channel = mutableStateOf<String?>(null)

    private var ctx: Context? = null

    fun load(context: Context) {
        if (ctx != null) return
        ctx = context.applicationContext
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        quality.value = p.getInt("quality", 720)
        dataSaver.value = p.getBoolean("saver", false)
        searches.clear()
        try { JSONArray(p.getString("searches", "[]")).let { a -> for (i in 0 until a.length()) searches += a.getString(i) } } catch (_: Exception) { }
        resume.clear()
        try {
            val o = JSONObject(p.getString("resume", "{}") ?: "{}")
            o.keys().forEach { k ->
                val e = o.getJSONObject(k)
                resume[k] = Triple(e.getLong("pos"), e.getLong("dur"), Vid.fromJson(e.getJSONObject("vid")))
            }
        } catch (_: Exception) { }
        applyQuality()
        tickUsage()
    }

    private fun prefs() = ctx?.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The height the player should aim for right now. */
    fun height(): Int {
        val q = if (quality.value == 0) 1080 else quality.value
        return if (dataSaver.value) minOf(q, 480) else q
    }

    fun applyQuality() { com.ali.mushahad.next.player.Players.mainMaxHeight = height() }

    fun setQuality(q: Int) { quality.value = q; prefs()?.edit()?.putInt("quality", q)?.apply(); applyQuality() }
    fun setSaver(on: Boolean) { dataSaver.value = on; prefs()?.edit()?.putBoolean("saver", on)?.apply(); applyQuality() }

    fun addSearch(q: String) {
        val t = q.trim(); if (t.isEmpty()) return
        searches.remove(t); searches.add(0, t)
        while (searches.size > 12) searches.removeAt(searches.size - 1)
        prefs()?.edit()?.putString("searches", JSONArray(searches.toList()).toString())?.apply()
    }

    fun saveResume(v: Vid, pos: Long, dur: Long) {
        if (dur <= 0) return
        if (pos < 15_000 || pos > dur * 0.95) resume.remove(v.url) else resume[v.url] = Triple(pos, dur, v)
        // keep the newest 30
        if (resume.size > 30) resume.keys.take(resume.size - 30).forEach { resume.remove(it) }
        val o = JSONObject()
        resume.forEach { (k, t) -> o.put(k, JSONObject().put("pos", t.first).put("dur", t.second).put("vid", t.third.toJson())) }
        prefs()?.edit()?.putString("resume", o.toString())?.apply()
    }

    /** Thumbnails: a smaller picture when saving data. */
    fun thumb(url: String): String =
        if (!dataSaver.value) url
        else url.replace("maxresdefault", "mqdefault").replace("sddefault", "mqdefault").replace("hq720", "mqdefault").replace("hqdefault", "mqdefault")

    /** Adds what the app downloaded since last time to this month's total. */
    fun tickUsage() {
        val p = prefs() ?: return
        val month = java.time.YearMonth.now().toString()
        val rx = try { android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()).coerceAtLeast(0) } catch (_: Exception) { 0L }
        var total = if (p.getString("usageMonth", "") == month) p.getLong("usageTotal", 0L) else 0L
        val last = p.getLong("usageLast", -1L)
        if (last >= 0) total += if (rx >= last) rx - last else rx   // the counter restarts after a reboot
        p.edit().putString("usageMonth", month).putLong("usageTotal", total).putLong("usageLast", rx).apply()
        usedBytes.value = total
    }

    fun usageText(): String {
        val b = usedBytes.value
        return if (b >= 1L shl 30) String.format(java.util.Locale.US, "%.1f جيجا", b / (1024.0 * 1024 * 1024))
        else "${b / (1024 * 1024)} ميجا"
    }

    fun say(text: String) { toast.value = text }
}
