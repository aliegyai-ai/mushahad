package org.schabi.newpipe.fragments.foryou

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.error.UserAction
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.ListInfo
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.fragments.list.BaseListInfoFragment
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.history.HistoryRecordManager
import org.schabi.newpipe.util.ExtractorHelper

/**
 * Mushahad: a YouTube-like "For you" home page without a Google account.
 *
 * It mixes three sources:
 *  - videos related to what was watched most recently (closest thing to recommendations),
 *  - the newest videos from subscribed channels (from the local feed database),
 *  - a little trending music / podcasts / gaming so the page is never empty.
 */
class ForYouFragment :
    BaseListInfoFragment<StreamInfoItem, ForYouFragment.ForYouInfo>(UserAction.REQUESTED_KIOSK) {

    init {
        setInitialData(ServiceList.YouTube.serviceId, URL, "")
    }

    class ForYouInfo(serviceId: Int, name: String) : ListInfo<StreamInfoItem>(
        serviceId, ID, URL, URL, name, emptyList(), ""
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_kiosk, container, false)

    override fun onResume() {
        super.onResume()
        if (useAsFrontPage) {
            try {
                setTitle(getString(R.string.app_name))
            } catch (e: Exception) {
                Log.w(FY_TAG, "Could not set title", e)
            }
        }
    }

    override fun loadResult(forceLoad: Boolean): Single<ForYouInfo> {
        val context = requireContext().applicationContext
        val title = getString(R.string.mushahad_tab_home)
        return Single.fromCallable(Callable { buildFeed(context, title) })
            .subscribeOn(Schedulers.io())
    }

    override fun loadMoreItemsLogic(): Single<InfoItemsPage<StreamInfoItem>> =
        Single.just(InfoItemsPage.emptyPage())

    private fun buildFeed(context: Context, title: String): ForYouInfo {
        val serviceId = ServiceList.YouTube.serviceId
        val seen = HashSet<String>()

        // 1. what was watched recently: used both to find related videos and to skip them
        val history = try {
            HistoryRecordManager(context).getStreamHistorySortedById()
                .blockingFirst()
                .sortedByDescending { it.accessDate }
                .map { it.streamEntity }
                .filter { it.serviceId == serviceId }
        } catch (e: Exception) {
            Log.w(FY_TAG, "No history", e)
            emptyList()
        }
        history.forEach { seen.add(it.url) }
        val recentUrls = history.map { it.url }.distinct().take(RECENT_FOR_RELATED)

        val pool = Executors.newFixedThreadPool(PARALLEL_REQUESTS)
        val related = ArrayList<List<StreamInfoItem>>()
        try {
            val futures = recentUrls.map { url ->
                pool.submit(
                    Callable {
                        try {
                            ExtractorHelper.getStreamInfo(serviceId, url, false).blockingGet()
                                .relatedItems
                                .filterIsInstance<StreamInfoItem>()
                                .filter { !it.isShortFormContent }
                                .take(RELATED_PER_VIDEO)
                        } catch (e: Exception) {
                            Log.w(FY_TAG, "Related failed for $url: ${e.message}")
                            emptyList<StreamInfoItem>()
                        }
                    }
                )
            }
            val trendingFuture = pool.submit(Callable { loadTrending() })
            futures.forEach { f ->
                try {
                    related.add(f.get(TIMEOUT_S, TimeUnit.SECONDS))
                } catch (e: Exception) {
                    Log.w(FY_TAG, "Related timed out: ${e.message}")
                }
            }

            // 2. newest videos from subscriptions (filled when the Subscriptions tab refreshes)
            val subscriptions = try {
                FeedDatabaseManager(context)
                    .getStreams(FeedGroupEntity.GROUP_ALL_ID, false, true, false)
                    .blockingGet(emptyList())
                    .map { it.stream.toStreamInfoItem() }
                    .filter { !it.isShortFormContent }
                    .take(MAX_SUBSCRIPTION_ITEMS)
            } catch (e: Exception) {
                Log.w(FY_TAG, "No feed", e)
                emptyList()
            }

            val trending = try {
                trendingFuture.get(TIMEOUT_S, TimeUnit.SECONDS)
            } catch (e: Exception) {
                Log.w(FY_TAG, "Trending timed out: ${e.message}")
                emptyList()
            }

            // 3. mix in a repeating pattern: related, subscription, related, subscription, trending
            val relatedMixed = interleave(related)
            val iterators = mapOf(
                'r' to relatedMixed.iterator(),
                's' to subscriptions.iterator(),
                't' to trending.iterator()
            )
            val pattern = "rsrst"
            val result = ArrayList<StreamInfoItem>()
            var progress = true
            while (progress && result.size < MAX_ITEMS) {
                progress = false
                for (key in pattern) {
                    val it = iterators.getValue(key)
                    while (it.hasNext()) {
                        val item = it.next()
                        if (seen.add(item.url)) {
                            result.add(item)
                            progress = true
                            break
                        }
                    }
                }
            }

            val info = ForYouInfo(serviceId, title)
            info.relatedItems = result
            info.nextPage = null
            return info
        } finally {
            pool.shutdownNow()
        }
    }

    private fun loadTrending(): List<StreamInfoItem> {
        val service = ServiceList.YouTube
        val kiosks = listOf("trending_music", "trending_podcasts_episodes", "trending_gaming")
        val lists = kiosks.map { id ->
            try {
                val extractor = service.kioskList.getExtractorById(id, null)
                extractor.fetchPage()
                extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .filter { !it.isShortFormContent }
                    .take(TRENDING_PER_KIOSK)
            } catch (e: Exception) {
                Log.w(FY_TAG, "Kiosk $id failed: ${e.message}")
                emptyList()
            }
        }
        return interleave(lists)
    }

    private fun interleave(lists: List<List<StreamInfoItem>>): List<StreamInfoItem> {
        val out = ArrayList<StreamInfoItem>()
        var i = 0
        while (true) {
            var any = false
            for (list in lists) {
                if (i < list.size) {
                    out.add(list[i])
                    any = true
                }
            }
            if (!any) break
            i++
        }
        return out
    }

    companion object {
        private const val FY_TAG = "ForYouFragment"
        private const val ID = "mushahad_for_you"
        private const val URL = "mushahad://for-you"
        private const val RECENT_FOR_RELATED = 6
        private const val RELATED_PER_VIDEO = 8
        private const val MAX_SUBSCRIPTION_ITEMS = 30
        private const val TRENDING_PER_KIOSK = 6
        private const val MAX_ITEMS = 80
        private const val PARALLEL_REQUESTS = 4
        private const val TIMEOUT_S = 25L

        @JvmStatic
        fun newInstance(): ForYouFragment = ForYouFragment()
    }
}
