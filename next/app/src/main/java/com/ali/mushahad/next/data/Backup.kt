package com.ali.mushahad.next.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * One file with everything the app keeps: subscriptions, playlists, history, likes, saved videos,
 * where you stopped, what the suggestions learned and the settings (not the downloaded videos).
 * Restoring only adds: nothing already on the phone is removed.
 */
object Backup {
    private const val APP = "mushahad-next"

    fun fileName(): String = "mushahad-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".json"

    suspend fun export(context: Context, uri: Uri) {
        val o = JSONObject().put("app", APP).put("version", 1).put("at", System.currentTimeMillis())
        Store.backup(context, o)
        o.put("taste", Taste.toJson()).put("resume", Resume.toJson())
        withContext(Dispatchers.IO) {
            // "wt": when an older, longer file is replaced, nothing of it stays at the end
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(o.toString().toByteArray()) }
        }
    }

    fun isBackup(o: JSONObject) = o.optString("app") == APP

    suspend fun restore(context: Context, o: JSONObject): Repo.ImportResult = withContext(Dispatchers.Main) {
        val r = Store.restore(context, o)
        o.optJSONObject("taste")?.let(Taste::merge)
        o.optJSONArray("resume")?.let { Resume.merge(it); Resume.save() }
        r
    }
}
