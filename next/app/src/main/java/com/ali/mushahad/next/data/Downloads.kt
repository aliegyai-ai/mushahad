package com.ali.mushahad.next.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream

/**
 * Downloads, kept inside the app (no gallery clutter, removed with the app).
 * A video is saved as two files — picture and sound — that the player joins, so any
 * quality up to 1080p works without re-encoding. «صوت بس» saves only the sound.
 */
data class Download(
    val id: String,
    val vid: Vid,
    val height: Int, // 0 = sound only
    val videoFile: String,
    val audioFile: String,
    val total: Long,
    val done: Long,
    val state: String, // queued, running, paused, done, failed
    val addedAt: Long,
    val error: String = ""
) {
    val audioOnly get() = height == 0
    val progress get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    val label get() = if (audioOnly) "صوت بس" else "${height}p"

    fun toJson(): JSONObject = JSONObject().put("id", id).put("vid", vid.toJson()).put("h", height)
        .put("vf", videoFile).put("af", audioFile).put("t", total).put("d", done).put("s", state)
        .put("at", addedAt).put("e", error)

    companion object {
        fun fromJson(o: JSONObject) = Download(
            o.getString("id"), Vid.fromJson(o.getJSONObject("vid")), o.optInt("h"),
            o.optString("vf"), o.optString("af"), o.optLong("t"), o.optLong("d"),
            o.optString("s", "queued").let { if (it == "running") "paused" else it }, // app was closed mid-way
            o.optLong("at"), o.optString("e")
        )
    }
}

/** A choice in the «تنزيل» panel. */
data class DownloadOption(val height: Int, val bytes: Long)

object Downloads {
    val list = mutableStateListOf<Download>()
    private lateinit var dir: File
    private lateinit var file: File
    private val main = Handler(Looper.getMainLooper())

    fun init(context: Context) {
        dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply { mkdirs() }
        file = File(context.filesDir, "downloads.json")
        try {
            if (file.exists()) {
                val a = JSONArray(file.readText())
                list.addAll((0 until a.length()).map { Download.fromJson(a.getJSONObject(it)) })
            }
        } catch (_: Exception) { }
    }

    private fun save() {
        try {
            val a = JSONArray().apply { list.forEach { put(it.toJson()) } }
            File(file.parentFile, "downloads.json.tmp").apply { writeText(a.toString()) }.renameTo(file)
        } catch (_: Exception) { }
    }

    /** Finished download of this video (any quality), if there is one. */
    fun doneFor(url: String) = list.firstOrNull { it.vid.url == url && it.state == "done" }
    /** Finished download with a picture (the best quality), or the sound-only one. */
    fun videoFor(url: String) = list.filter { it.vid.url == url && it.state == "done" && !it.audioOnly }.maxByOrNull { it.height }
    fun soundFor(url: String) = list.firstOrNull { it.vid.url == url && it.state == "done" && it.audioOnly }
    fun anyFor(url: String) = list.firstOrNull { it.vid.url == url }

    // ---------------------------------------------------------------- choosing streams

    fun videoStream(info: StreamInfo, height: Int): VideoStream? = info.videoOnlyStreams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.height in 1..height }
        .sortedWith(compareByDescending<VideoStream> { it.height }.thenBy { if (it.format == MediaFormat.MPEG_4) 0 else 1 })
        .firstOrNull()

    /** Same language you'd hear in the player: the Arabic dub when it's on and exists. */
    fun audioStream(info: StreamInfo): AudioStream? {
        val playing = com.ali.mushahad.next.player.Players
        val track = if (playing.lastUrl() == info.url) playing.chosenAudio.value else com.ali.mushahad.next.player.AudioPick.defaultTrack(info)
        return com.ali.mushahad.next.player.AudioPick.pick(info, track)
    }

    private fun size(s: VideoStream?): Long = s?.itagItem?.contentLength?.takeIf { it > 0 } ?: -1L
    private fun size(s: AudioStream?): Long = s?.itagItem?.contentLength?.takeIf { it > 0 } ?: -1L

    /** Qualities offered for a video, with their (approximate) sizes. */
    fun options(info: StreamInfo): List<DownloadOption> {
        val audio = audioStream(info)
        val aSize = size(audio)
        val heights = info.videoOnlyStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.height in 144..1080 }
            .map { it.height }.distinct().sortedDescending()
            .filter { it in listOf(1080, 720, 480, 360, 240, 144) }
        val opts = heights.map { h ->
            val v = videoStream(info, h)
            val vs = size(v)
            DownloadOption(h, if (vs > 0 && aSize > 0) vs + aSize else -1)
        }
        return opts + DownloadOption(0, aSize)
    }

    // ---------------------------------------------------------------- queueing

    fun enqueue(context: Context, vid: Vid, height: Int) {
        val id = vid.url + "#" + height
        val existing = list.indexOfFirst { it.id == id }
        if (existing >= 0) {
            val d = list[existing]
            if (d.state == "done") return
            list[existing] = d.copy(state = "queued", error = "")
        } else {
            val base = vid.url.substringAfterLast('=').substringAfterLast('/').filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(20)
            list.add(0, Download(
                id, vid, height,
                if (height == 0) "" else File(dir, "$base-$height.video").path,
                File(dir, "$base-$height.audio").path,
                0, 0, "queued", System.currentTimeMillis()
            ))
        }
        save()
        DownloadService.start(context)
    }

    fun pause(id: String) {
        update(id) { if (it.state == "queued" || it.state == "running") it.copy(state = "paused") else it }
        DownloadService.cancelCurrent(id)
    }

    fun resume(context: Context, id: String) {
        update(id) { if (it.state == "paused" || it.state == "failed") it.copy(state = "queued", error = "") else it }
        DownloadService.start(context)
    }

    fun delete(id: String) {
        DownloadService.cancelCurrent(id)
        list.firstOrNull { it.id == id }?.let { d ->
            File(d.videoFile).takeIf { d.videoFile.isNotBlank() }?.delete()
            File(d.audioFile).delete()
        }
        list.removeAll { it.id == id }
        save()
    }

    fun usedBytes(): Long = list.filter { it.state == "done" }.sumOf { it.total.coerceAtLeast(0) }

    internal fun update(id: String, saveNow: Boolean = true, f: (Download) -> Download) {
        val run = Runnable {
            val i = list.indexOfFirst { it.id == id }
            if (i >= 0) {
                list[i] = f(list[i])
                if (saveNow) save()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else main.post(run)
    }

    internal fun nextQueued(): Download? = list.lastOrNull { it.state == "queued" } // oldest first
}

/** Runs downloads one at a time with a progress notification, so they continue outside the app. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        startInForeground(notification("بنجهّز التنزيل…", 0, true))
        if (job?.isActive != true) job = scope.launch { loop() }
        return START_NOT_STICKY
    }

    private fun startInForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else startForeground(NOTIF_ID, n)
    }

    @Volatile private var currentId: String? = null
    @Volatile private var cancelled = false

    private suspend fun loop() {
        while (scope.isActive) {
            val d = Downloads.nextQueued() ?: break
            currentId = d.id
            cancelled = false
            Downloads.update(d.id) { it.copy(state = "running") }
            try {
                run(d)
                if (!cancelled) Downloads.update(d.id) { it.copy(state = "done", done = it.total) }
            } catch (e: Exception) {
                if (!cancelled) Downloads.update(d.id) { it.copy(state = "failed", error = e.message ?: "") }
            }
            currentId = null
            // give the state update a moment to land on the main thread
            Thread.sleep(150)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun run(d: Download) {
        // always new links: the ones from when it was queued or paused may have stopped working
        val info = Repo.streamInfo(d.vid.url, fresh = true)
        val audio = Downloads.audioStream(info) ?: error("مفيش صوت للفيديو ده")
        val video = if (d.audioOnly) null else (Downloads.videoStream(info, d.height) ?: error("الجودة دي مش متاحة"))
        val aLen = length(audio.content)
        val vLen = video?.let { length(it.content) } ?: 0L
        val total = aLen + vLen
        // a different version than the half we have (another sound language, a re-encode…): start over, don't mix them
        if (d.total > 0 && total != d.total) {
            if (d.videoFile.isNotBlank()) File(d.videoFile).delete()
            File(d.audioFile).delete()
        }
        Downloads.update(d.id) { it.copy(total = total) }
        var doneBefore = 0L
        if (video != null) {
            fetch(d, video.content, File(d.videoFile), vLen, 0L, total)
            doneBefore = vLen
        }
        fetch(d, audio.content, File(d.audioFile), aLen, doneBefore, total)
    }

    private fun length(url: String): Long {
        val req = okhttp3.Request.Builder().url(url).header("User-Agent", Net.USER_AGENT).header("Range", "bytes=0-0").build()
        Net.client.newCall(req).execute().use { r ->
            val cr = r.header("Content-Range") // bytes 0-0/12345
            return cr?.substringAfter('/')?.toLongOrNull() ?: r.body.contentLength()
        }
    }

    /** Downloads in 4 MB pieces (YouTube slows down long single requests) and resumes from what's on disk. */
    private fun fetch(d: Download, url: String, target: File, length: Long, offset: Long, total: Long) {
        var have = if (target.exists()) target.length() else 0L
        if (length in 1..have) return
        RandomAccessFile(target, "rw").use { raf ->
            raf.seek(have)
            val buf = ByteArray(64 * 1024)
            var lastUi = 0L
            while (length <= 0 || have < length) {
                if (cancelled) return
                val end = if (length > 0) minOf(have + CHUNK - 1, length - 1) else have + CHUNK - 1
                val req = okhttp3.Request.Builder().url(url).header("User-Agent", Net.USER_AGENT)
                    .header("Range", "bytes=$have-$end").build()
                Net.client.newCall(req).execute().use { r ->
                    if (r.code == 416) return
                    if (!r.isSuccessful) error("السيرفر رفض (${r.code})")
                    val input = r.body.byteStream()
                    var read = 0
                    while (input.read(buf).also { read = it } != -1) {
                        if (cancelled) return
                        raf.write(buf, 0, read)
                        have += read
                        val now = System.currentTimeMillis()
                        if (now - lastUi > 500) {
                            lastUi = now
                            val doneAll = offset + have
                            Downloads.update(d.id, saveNow = false) { it.copy(done = doneAll) }
                            notifyProgress(d.vid.title, if (total > 0) (doneAll * 100 / total).toInt() else 0)
                        }
                    }
                    if (r.code == 200) return // server ignored the range and sent everything
                }
                if (length <= 0) break
            }
        }
    }

    private fun notifyProgress(title: String, percent: Int) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(title, percent, false))
    }

    private fun notification(title: String, percent: Int, indeterminate: Boolean): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "التنزيلات", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, com.ali.mushahad.next.MainActivity::class.java).putExtra("openDownloads", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val left = Downloads.list.count { it.state == "queued" }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (left > 0) "$percent% · باقي $left في الطابور" else "$percent%")
            .setProgress(100, percent, indeterminate)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(open)
            .build()
    }

    override fun onDestroy() {
        instance = null
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIF_ID = 4201
        private const val CHUNK = 4L * 1024 * 1024
        @Volatile private var instance: DownloadService? = null

        fun start(context: Context) {
            val i = Intent(context, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
        }

        fun cancelCurrent(id: String) {
            instance?.let { if (it.currentId == id) it.cancelled = true }
        }
    }
}
