package com.ali.mushahad.next

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.ali.mushahad.next.data.Net
import com.ali.mushahad.next.data.Store
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class App : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        // keep the last crash so it can be sent from «أنت» instead of vanishing
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                java.io.File(filesDir, "last_crash.txt").writeText(
                    "مُشاهَد تجريبي ${packageManager.getPackageInfo(packageName, 0).versionName}\n" +
                        java.util.Date().toString() + "\n\n" + android.util.Log.getStackTraceString(e)
                )
            } catch (_: Throwable) { }
            previous?.uncaughtException(t, e)
        }
        NewPipe.init(Net.downloader, Localization("ar", "EG"), ContentCountry("EG"))
        Store.init(this)
        com.ali.mushahad.next.data.Downloads.init(this)
        com.ali.mushahad.next.data.Taste.init(this)
        com.ali.mushahad.next.data.TitleFix.init(this)
        com.ali.mushahad.next.data.Resume.init(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Net.client })) }
            .crossfade(true) // pictures fade in instead of popping
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .build()

    companion object {
        lateinit var instance: App
            private set
    }
}
