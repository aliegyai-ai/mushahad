package com.ali.mushahad.next.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import java.io.File
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** Where you stopped in each video, so it carries on from there next time («كمّل المشاهدة»). */
object Resume {
    data class Point(val vid: Vid, val pos: Long, val dur: Long, val at: Long) {
        fun toJson(): JSONObject = JSONObject().put("vid", vid.toJson()).put("pos", pos).put("dur", dur).put("at", at)

        companion object {
            fun fromJson(o: JSONObject) = Point(Vid.fromJson(o.getJSONObject("vid")), o.optLong("pos"), o.optLong("dur"), o.optLong("at"))
        }
    }

    private val points = mutableStateMapOf<String, Point>()
    /** The setting «يكمّل من مكان ما وقفت». */
    val on = mutableStateOf(true)
    /** The TV app keeps its own list (TvPrefs), so there this one stays out of the way. */
    var tv = false

    private lateinit var file: File
    private val disk = Executors.newSingleThreadExecutor()

    fun init(context: Context) {
        file = File(context.filesDir, "resume.json")
        SafeFile.read(file) { JSONArray(it) }?.let(::merge)
        on.value = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("resume", true)
    }

    fun setOn(context: Context, value: Boolean) {
        on.value = value
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("resume", value).apply()
    }

    /** Position to start [url] from, 0 = the beginning. */
    fun at(url: String): Long = if (on.value && !tv) points[url]?.pos ?: 0L else 0L

    /** How much of it you watched (0..1), for the red line on its picture. */
    fun fraction(url: String): Float = points[url]?.let { if (it.dur > 0) (it.pos.toFloat() / it.dur).coerceIn(0f, 1f) else 0f } ?: 0f

    fun has(url: String) = points.containsKey(url)

    /** Newest first. */
    fun list(): List<Vid> = points.values.sortedByDescending { it.at }.map { it.vid }

    /** You're at [pos] of [v] now. The first seconds don't count, and a finished video is forgotten. */
    fun note(v: Vid, pos: Long, dur: Long) {
        // songs and short clips always start from the beginning
        if (tv || !on.value || v.url.isBlank() || v.isLive || v.isShort || dur < 120_000 || Filters.isMusic(v.title, v.channel)) return
        val left = (dur / 20).coerceIn(10_000, 60_000)
        if (pos > dur - left) points.remove(v.url)
        else if (pos >= 15_000) {
            points[v.url] = Point(v, pos, dur, System.currentTimeMillis())
            trim()
        }
    }

    fun forget(url: String) { if (points.remove(url) != null) save() }

    private fun trim() {
        while (points.size > 200) points.remove(points.values.minByOrNull { it.at }?.vid?.url ?: return)
    }

    fun toJson(): JSONArray = JSONArray().apply { points.values.sortedByDescending { it.at }.forEach { put(it.toJson()) } }

    /** Adds saved points; where both have the video, the later one stays. */
    fun merge(a: JSONArray) {
        for (i in 0 until a.length()) {
            val p = try { Point.fromJson(a.getJSONObject(i)) } catch (_: Exception) { continue }
            if (p.vid.url.isNotBlank() && p.at > (points[p.vid.url]?.at ?: 0L)) points[p.vid.url] = p
        }
        trim()
    }

    fun save() {
        val snapshot = points.values.toList()
        disk.execute {
            try {
                SafeFile.write(file, JSONArray().apply { snapshot.forEach { put(it.toJson()) } }.toString())
            } catch (_: Exception) { }
        }
    }
}
