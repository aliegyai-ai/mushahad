package com.ali.mushahad.next.data

import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** A video (or Short) as the UI needs it. */
data class Vid(
    val url: String,
    val title: String,
    val channel: String,
    val channelUrl: String,
    val thumb: String,
    val avatar: String,
    val duration: Long,
    val views: Long,
    val whenText: String,
    val isShort: Boolean,
    val isLive: Boolean,
    /** Upload time in epoch millis, 0 when unknown. */
    val published: Long = 0
) {
    fun toJson(): JSONObject = JSONObject()
        .put("url", url).put("title", title).put("channel", channel).put("channelUrl", channelUrl)
        .put("thumb", thumb).put("avatar", avatar).put("duration", duration).put("views", views)
        .put("when", whenText).put("short", isShort).put("live", isLive).put("pub", published)

    companion object {
        fun fromJson(o: JSONObject) = Vid(
            o.optString("url"), TitleFix.known(o.optString("url")) ?: o.optString("title"), o.optString("channel"),
            o.optString("channelUrl"), o.optString("thumb"), o.optString("avatar"),
            o.optLong("duration"), o.optLong("views", -1), o.optString("when"),
            o.optBoolean("short") || looksShort(o.optString("url"), o.optString("title"), "", o.optLong("duration")),
            o.optBoolean("live"), o.optLong("pub")
        )

        fun from(item: StreamInfoItem, fallbackChannel: String = "", fallbackChannelUrl: String = "") = Vid(
            url = item.url,
            title = TitleFix.known(item.url) ?: item.name ?: "",
            channel = item.uploaderName?.takeIf { it.isNotBlank() } ?: fallbackChannel,
            channelUrl = item.uploaderUrl?.takeIf { it.isNotBlank() } ?: fallbackChannelUrl,
            thumb = best(item.thumbnails),
            avatar = smallest(item.uploaderAvatars),
            duration = item.duration,
            views = item.viewCount,
            whenText = item.textualUploadDate ?: "",
            isShort = item.isShortFormContent || looksShort(item.url, item.name, item.shortDescription, item.duration),
            isLive = item.streamType == StreamType.LIVE_STREAM || item.streamType == StreamType.AUDIO_LIVE_STREAM,
            published = epoch(item.uploadDate)
        )

        fun from(info: StreamInfo) = Vid(
            url = info.url,
            title = info.name ?: "",
            channel = info.uploaderName ?: "",
            channelUrl = info.uploaderUrl ?: "",
            thumb = best(info.thumbnails),
            avatar = smallest(info.uploaderAvatars),
            duration = info.duration,
            views = info.viewCount,
            whenText = info.textualUploadDate ?: "",
            isShort = looksShort(info.url, info.name, info.description?.content, info.duration),
            isLive = info.streamType == StreamType.LIVE_STREAM,
            published = epoch(info.uploadDate)
        )

        private val shortsTag = Regex("#shorts?\\b", RegexOption.IGNORE_CASE)

        /** YouTube often leaves the «short» flag empty, so also go by the link, a #Shorts tag, or a one‑minute length. */
        fun looksShort(url: String?, title: String?, desc: String?, duration: Long): Boolean =
            (url ?: "").contains("/shorts/") ||
                shortsTag.containsMatchIn(title ?: "") || shortsTag.containsMatchIn(desc ?: "") ||
                duration in 1..60

        private fun epoch(d: DateWrapper?): Long = try {
            d?.offsetDateTime()?.toInstant()?.toEpochMilli() ?: 0L
        } catch (_: Exception) { 0L }

        /** Highest resolution picture: fixes blurry, pixelated thumbnails. */
        fun best(images: List<Image>?): String =
            images?.maxByOrNull { it.height.coerceAtLeast(0) * 10_000 + it.width.coerceAtLeast(0) }?.url ?: ""

        fun smallest(images: List<Image>?): String =
            images?.filter { it.height in 1..200 }?.maxByOrNull { it.height }?.url
                ?: images?.firstOrNull()?.url ?: ""
    }
}

data class Channel(val url: String, val name: String, val avatar: String) {
    fun toJson(): JSONObject = JSONObject().put("url", url).put("name", name).put("avatar", avatar)

    companion object {
        fun fromJson(o: JSONObject) = Channel(o.optString("url"), o.optString("name"), o.optString("avatar"))
        fun from(item: ChannelInfoItem) = Channel(item.url, item.name ?: "", Vid.best(item.thumbnails))
    }
}

/** A playlist kept on the phone (yours, or a copy of a channel's playlist). */
data class Playlist(val id: String, val name: String, val items: List<Vid>, val createdAt: Long, val sourceUrl: String = "") {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("at", createdAt).put("src", sourceUrl)
        .put("items", org.json.JSONArray().apply { items.forEach { put(it.toJson()) } })

    companion object {
        fun fromJson(o: JSONObject) = Playlist(
            o.optString("id"), o.optString("name"),
            o.optJSONArray("items")?.let { a -> (0 until a.length()).map { Vid.fromJson(a.getJSONObject(it)) } } ?: emptyList(),
            o.optLong("at"), o.optString("src")
        )
    }
}

/** A playlist as YouTube lists it (on a channel page). */
data class RemotePlaylist(val url: String, val name: String, val thumb: String, val count: Long, val uploader: String)

/** One block of the home page: a video card or a grid of four Shorts. */
sealed class FeedEntry {
    data class Video(val vid: Vid) : FeedEntry()
    data class Shorts(val shorts: List<Vid>) : FeedEntry()
    /** A row you swipe sideways, with its own title. */
    data class Shelf(val title: String, val vids: List<Vid>) : FeedEntry()
}
