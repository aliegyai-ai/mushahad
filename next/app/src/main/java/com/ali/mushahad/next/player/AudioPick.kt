package com.ali.mushahad.next.player

import com.ali.mushahad.next.data.Store
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * Audio languages of a video. YouTube puts its dubs (auto-dubbed or made by the channel)
 * in the same video as extra audio tracks; this picks the right one.
 */
object AudioPick {

    data class Track(val id: String, val label: String, val lang: String, val type: AudioTrackType?) {
        val original get() = type == null || type == AudioTrackType.ORIGINAL
        val arabic get() = lang == "ar"
    }

    private fun usable(info: StreamInfo) = info.audioStreams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }

    private fun lang(s: AudioStream) = s.audioLocale?.language?.lowercase().orEmpty()

    /** Every audio language of the video (one entry per track), original first. */
    fun tracks(info: StreamInfo): List<Track> = usable(info)
        .filter { !it.audioTrackId.isNullOrBlank() }
        .groupBy { it.audioTrackId!! }
        .map { (id, list) ->
            val s = list.first()
            val l = lang(s)
            val name = s.audioTrackName?.takeIf { it.isNotBlank() }
                ?: s.audioLocale?.getDisplayLanguage(java.util.Locale("ar"))?.takeIf { it.isNotBlank() }
                ?: id
            Track(id, if (l == "ar") "عربي" else name, l, s.audioTrackType)
        }
        .filter { it.type != AudioTrackType.DESCRIPTIVE }
        .sortedWith(compareBy({ if (it.original) 0 else 1 }, { if (it.arabic) 0 else 1 }))

    /** Is the video itself spoken in Arabic? (original track's language, else the title's letters) */
    fun isArabicVideo(info: StreamInfo): Boolean {
        val orig = tracks(info).firstOrNull { it.original }
        if (orig != null && orig.lang.isNotBlank()) return orig.arabic
        val letters = info.name.orEmpty().filter { it.isLetter() }
        if (letters.isEmpty()) return true
        return letters.count { it in '؀'..'ۿ' } * 2 >= letters.length
    }

    /** Arabic dub of a non-Arabic video, if YouTube has one. */
    fun arabicDub(info: StreamInfo): Track? =
        if (isArabicVideo(info)) null else tracks(info).firstOrNull { it.arabic && !it.original }

    /** Track to start with: the Arabic dub when the setting is on, otherwise the original. */
    fun defaultTrack(info: StreamInfo): String? =
        (if (Store.autoDub.value) arabicDub(info) else null)?.id

    /** Best stream for [trackId] (null = original). */
    fun pick(info: StreamInfo, trackId: String?): AudioStream? {
        val all = usable(info)
        val chosen = if (trackId != null) all.filter { it.audioTrackId == trackId } else emptyList()
        val pool = chosen.ifEmpty { all.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }.ifEmpty { all } }
        return pool.sortedWith(
            compareBy<AudioStream> { if (it.format == MediaFormat.M4A) 0 else 1 }.thenByDescending { it.averageBitrate }
        ).firstOrNull()
    }
}
