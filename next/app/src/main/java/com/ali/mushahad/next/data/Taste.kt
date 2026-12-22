package com.ali.mushahad.next.data

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the app has learned about what you like, all kept on the phone:
 *  - a score per channel (watching most of a video, likes, saves raise it; skipping and
 *    «مش مهتم» lower it; old signals fade a little every day)
 *  - "seed" videos you clearly enjoyed — their YouTube «related» lists feed the home page
 *  - videos you said you're not interested in (never shown again)
 */
object Taste {
    private val channel = HashMap<String, Double>()
    private val seeds = ArrayList<Pair<Vid, Double>>() // video, strength
    private val hidden = HashSet<String>()
    private var lastDecay = 0L
    /** When the home page was last opened — «new since last time» starts here. */
    var lastHomeSeen = 0L
        private set
    private lateinit var file: File

    fun init(context: Context) {
        file = File(context.filesDir, "taste.json")
        try {
            SafeFile.read(file) { JSONObject(it) }?.let { o ->
                o.optJSONObject("ch")?.let { c -> c.keys().forEach { k -> channel[k] = c.optDouble(k) } }
                o.optJSONArray("seeds")?.let { a ->
                    for (i in 0 until a.length()) {
                        val s = a.getJSONObject(i)
                        seeds.add(Vid.fromJson(s.getJSONObject("v")) to s.optDouble("w", 1.0))
                    }
                }
                o.optJSONArray("hidden")?.let { a -> for (i in 0 until a.length()) hidden.add(a.getString(i)) }
                lastDecay = o.optLong("decay")
                lastHomeSeen = o.optLong("seen")
            }
        } catch (_: Exception) { }
        decay()
    }

    @Synchronized
    private fun save() {
        try {
            SafeFile.write(file, toJson().toString())
        } catch (_: Exception) { }
    }

    @Synchronized
    fun toJson(): JSONObject = JSONObject()
        .put("ch", JSONObject().apply { channel.forEach { (k, v) -> put(k, v) } })
        .put("seeds", JSONArray().apply { seeds.forEach { (v, w) -> put(JSONObject().put("v", v.toJson()).put("w", w)) } })
        .put("hidden", JSONArray(hidden.toList().takeLast(2000)))
        .put("decay", lastDecay).put("seen", lastHomeSeen)

    /** Adds what a backup had learned; what this phone knows already stays as it is. */
    @Synchronized
    fun merge(o: JSONObject) {
        o.optJSONObject("ch")?.let { c -> c.keys().forEach { k -> if (k !in channel) channel[k] = c.optDouble(k, 0.0) } }
        o.optJSONArray("seeds")?.let { a ->
            for (i in 0 until a.length()) {
                val s = a.optJSONObject(i) ?: continue
                val v = Vid.fromJson(s.optJSONObject("v") ?: continue)
                if (v.url.isNotBlank() && seeds.none { it.first.url == v.url }) seeds.add(v to s.optDouble("w", 1.0))
            }
            seeds.sortByDescending { it.second }
            while (seeds.size > 60) seeds.removeAt(seeds.size - 1)
        }
        o.optJSONArray("hidden")?.let { a -> for (i in 0 until a.length()) hidden.add(a.optString(i)) }
        save()
    }

    /** Older signals count a little less every day (2% per day), so your taste can change. */
    private fun decay() {
        val now = System.currentTimeMillis()
        if (lastDecay == 0L) { lastDecay = now; return }
        val days = ((now - lastDecay) / 86_400_000L).toInt()
        if (days < 1) return
        val f = Math.pow(0.98, days.toDouble())
        channel.replaceAll { _, v -> v * f }
        for (i in seeds.indices) seeds[i] = seeds[i].first to seeds[i].second * f
        lastDecay = now
        save()
    }

    private fun key(url: String) = Store.channelKey(url)

    @Synchronized
    private fun addChannel(url: String, delta: Double) {
        if (url.isBlank()) return
        val k = key(url)
        channel[k] = ((channel[k] ?: 0.0) + delta).coerceIn(-20.0, 60.0)
    }

    @Synchronized
    private fun addSeed(v: Vid, w: Double) {
        if (v.isShort || v.url.isBlank()) return
        val i = seeds.indexOfFirst { it.first.url == v.url }
        if (i >= 0) seeds[i] = v to (seeds[i].second + w) else seeds.add(0, v to w)
        seeds.sortByDescending { it.second }
        while (seeds.size > 60) seeds.removeAt(seeds.size - 1)
    }

    @Synchronized fun channelScore(url: String): Double = channel[key(url)] ?: 0.0

    /** Called when you leave a video: how much of it you watched. */
    @Synchronized fun watched(v: Vid, seconds: Long, fraction: Double) {
        when {
            fraction >= 0.7 || seconds >= 20 * 60 -> { addChannel(v.channelUrl, 3.0); addSeed(v, 3.0) }
            fraction >= 0.3 || seconds >= 5 * 60 -> { addChannel(v.channelUrl, 1.5); addSeed(v, 1.5) }
            seconds in 1..14 -> addChannel(v.channelUrl, -0.5)
            else -> addChannel(v.channelUrl, 0.3)
        }
        save()
    }

    fun liked(v: Vid) { addChannel(v.channelUrl, 2.0); addSeed(v, 2.0); save() }
    fun savedOrListed(v: Vid) { addChannel(v.channelUrl, 2.0); addSeed(v, 1.5); save() }
    fun subscribed(url: String) { addChannel(url, 5.0); save() }

    fun notInterested(v: Vid) {
        hidden.add(v.url)
        addChannel(v.channelUrl, -4.0)
        synchronized(this) { seeds.removeAll { it.first.url == v.url } }
        save()
    }

    /** 👎 on a video: its channel counts less, and it stops feeding the home page (softer than «مش مهتم»). */
    fun dislikedVideo(v: Vid) {
        addChannel(v.channelUrl, -2.0)
        synchronized(this) { seeds.removeAll { it.first.url == v.url } }
        save()
    }

    /** «عدم اقتراح هذه القناة». */
    fun blockChannel(url: String) { addChannel(url, -20.0); save() }

    /** «تراجع» after «مش مهتم» / blocking a channel: the video can come back, the channel gets its old score. */
    fun undo(v: Vid, channelScoreBefore: Double) {
        synchronized(this) {
            hidden.remove(v.url)
            if (v.channelUrl.isNotBlank()) channel[key(v.channelUrl)] = channelScoreBefore
        }
        save()
    }

    @Synchronized fun isHidden(url: String) = url in hidden
    /** Channels you clearly don't want: hidden from suggestions (not from your subscriptions). */
    fun disliked(url: String) = channelScore(url) <= -6.0

    /** Videos whose «related» lists should feed the home page: strongest first, with a little variety. */
    @Synchronized
    fun pickSeeds(n: Int): List<Vid> {
        val pool = seeds.take(25)
        if (pool.isEmpty()) return emptyList()
        val strong = pool.take(n / 2)
        val rest = pool.drop(n / 2).shuffled().take(n - strong.size)
        return (strong + rest).map { it.first }
    }

    fun markHomeSeen() { lastHomeSeen = System.currentTimeMillis(); save() }

    fun reset() {
        synchronized(this) { channel.clear(); seeds.clear(); hidden.clear() }
        save()
    }

    fun learnedCount() = channel.count { it.value > 1.0 }
}
