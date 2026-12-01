package com.ali.mushahad.next.data

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

/** Network access shared by the extractor, the image loader and the player. */
object Net {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val downloader: Downloader = object : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody()
            val builder = okhttp3.Request.Builder()
                .method(request.httpMethod(), body)
                .url(request.url())
                .addHeader("User-Agent", USER_AGENT)
                // ask YouTube for Arabic/Egypt everywhere: without this some lists (subscription
                // feeds, related videos) came back with titles auto-translated to English
                .addHeader("Accept-Language", "ar-EG,ar;q=0.9")
            var cookie: String? = null
            request.headers().forEach { (name, values) ->
                if (name.equals("Cookie", ignoreCase = true)) { cookie = values.joinToString("; "); return@forEach }
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            if (request.url().contains("youtube.com")) {
                val pref = "PREF=hl=ar&gl=EG"
                builder.header("Cookie", cookie?.let { if (it.contains("PREF=")) it else "$it; $pref" } ?: pref)
            } else cookie?.let { builder.header("Cookie", it) }
            client.newCall(builder.build()).execute().use { response ->
                if (response.code == 429) {
                    throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                }
                val text = response.body.string()
                return Response(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    text,
                    response.request.url.toString()
                )
            }
        }
    }
}
