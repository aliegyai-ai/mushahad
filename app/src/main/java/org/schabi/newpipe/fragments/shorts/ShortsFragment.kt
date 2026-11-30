package org.schabi.newpipe.fragments.shorts

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.ui.StyledPlayerView
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.Disposable
import io.reactivex.rxjava3.schedulers.Schedulers
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FragmentShortsBinding
import org.schabi.newpipe.databinding.ItemShortBinding
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.local.subscription.SubscriptionManager
import org.schabi.newpipe.player.helper.PlayerDataSource
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver
import org.schabi.newpipe.util.ExtractorHelper
import org.schabi.newpipe.util.ListHelper
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.external_communication.ShareUtils
import org.schabi.newpipe.util.image.CoilHelper

/**
 * Mushahad: a YouTube-like Shorts feed. It gathers the Shorts tab of every subscribed
 * channel (falling back to a "#shorts" search) and plays them full screen in a vertical
 * pager, one after another, looping the current one like YouTube does.
 */
class ShortsFragment : Fragment() {

    private var binding: FragmentShortsBinding? = null
    private val disposables = CompositeDisposable()
    private var listDisposable: Disposable? = null
    private var streamDisposable: Disposable? = null

    private val items = ArrayList<StreamInfoItem>()
    private val adapter = ShortsAdapter()

    private var player: ExoPlayer? = null
    private var resolver: VideoPlaybackResolver? = null
    private var attachedView: StyledPlayerView? = null
    private var currentIndex = RecyclerView.NO_POSITION
    private var loadedIndex = RecyclerView.NO_POSITION
    private var userPaused = false

    private val handler = Handler(Looper.getMainLooper())
    private val progressUpdater = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, PROGRESS_INTERVAL_MS)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val b = FragmentShortsBinding.inflate(inflater, container, false)
        binding = b
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = binding ?: return
        b.shortsPager.adapter = adapter
        b.shortsPager.offscreenPageLimit = 1
        b.shortsPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                selectPage(position)
            }
        })
        b.shortsRefresh.setColorSchemeColors(NEON)
        b.shortsRefresh.setOnRefreshListener { loadShorts() }
        // only pull-to-refresh on the first short; otherwise swiping down goes back one
        b.shortsRefresh.setOnChildScrollUpCallback { _, _ -> b.shortsPager.currentItem > 0 }
        loadShorts()
    }

    override fun onResume() {
        super.onResume()
        if (!userPaused) {
            player?.play()
        }
        handler.post(progressUpdater)
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
        handler.removeCallbacks(progressUpdater)
    }

    override fun onDestroyView() {
        handler.removeCallbacks(progressUpdater)
        listDisposable?.dispose()
        streamDisposable?.dispose()
        disposables.clear()
        attachedView?.player = null
        attachedView = null
        player?.release()
        player = null
        resolver = null
        binding = null
        super.onDestroyView()
    }

    // ---------------------------------------------------------------------------------------
    // Loading the list of Shorts
    // ---------------------------------------------------------------------------------------

    private fun loadShorts() {
        val b = binding ?: return
        val context = requireContext().applicationContext
        listDisposable?.dispose()
        if (items.isEmpty()) {
            showStatus(true, getString(R.string.mushahad_shorts_loading))
        }
        listDisposable = Single.fromCallable(Callable { fetchShorts(context) })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ result ->
                b.shortsRefresh.isRefreshing = false
                items.clear()
                items.addAll(result)
                adapter.notifyDataSetChanged()
                currentIndex = RecyclerView.NO_POSITION
                loadedIndex = RecyclerView.NO_POSITION
                if (items.isEmpty()) {
                    showStatus(false, getString(R.string.mushahad_shorts_empty))
                } else {
                    showStatus(false, null)
                    b.shortsPager.setCurrentItem(0, false)
                    b.shortsPager.post { selectPage(b.shortsPager.currentItem) }
                }
            }, { error ->
                Log.e(TAG, "Could not load shorts", error)
                b.shortsRefresh.isRefreshing = false
                if (items.isEmpty()) {
                    showStatus(false, getString(R.string.mushahad_shorts_error))
                }
            })
    }

    private fun showStatus(loading: Boolean, message: String?) {
        val b = binding ?: return
        b.shortsStatus.visibility = if (loading || message != null) View.VISIBLE else View.GONE
        b.shortsProgress.visibility = if (loading) View.VISIBLE else View.GONE
        b.shortsMessage.text = message ?: ""
        b.shortsMessage.visibility = if (message != null) View.VISIBLE else View.GONE
    }

    private fun fetchShorts(context: android.content.Context): List<StreamInfoItem> {
        val service = ServiceList.YouTube
        val serviceId = service.serviceId
        val subscriptions = try {
            SubscriptionManager(context).subscriptions()
                .blockingFirst()
                .filter { it.serviceId == serviceId }
                .shuffled()
                .take(MAX_CHANNELS)
        } catch (e: Exception) {
            Log.e(TAG, "Could not read subscriptions", e)
            emptyList()
        }

        val perChannel = ArrayList<List<StreamInfoItem>>()
        if (subscriptions.isNotEmpty()) {
            val pool = Executors.newFixedThreadPool(PARALLEL_REQUESTS)
            try {
                val futures = subscriptions.map { sub ->
                    pool.submit(
                        Callable {
                            try {
                                val subUrl = sub.url ?: return@Callable emptyList<StreamInfoItem>()
                                val channelId = service.channelLHFactory.getId(subUrl)
                                val handler = service.channelTabLHFactory
                                    .fromQuery(channelId, listOf(ChannelTabs.SHORTS), "")
                                ChannelTabInfo.getInfo(service, handler).relatedItems
                                    .filterIsInstance<StreamInfoItem>()
                                    .take(PER_CHANNEL)
                                    .onEach { item ->
                                        if (item.uploaderName.isNullOrEmpty()) {
                                            item.uploaderName = sub.name
                                        }
                                        if (item.uploaderUrl.isNullOrEmpty()) {
                                            item.uploaderUrl = subUrl
                                        }
                                    }
                            } catch (e: Exception) {
                                Log.w(TAG, "No shorts for ${sub.name}: ${e.message}")
                                emptyList<StreamInfoItem>()
                            }
                        }
                    )
                }
                for (future in futures) {
                    try {
                        val list = future.get(CHANNEL_TIMEOUT_S, TimeUnit.SECONDS)
                        if (list.isNotEmpty()) {
                            perChannel.add(list)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Channel shorts timed out: ${e.message}")
                    }
                }
            } finally {
                pool.shutdownNow()
            }
        }

        // interleave the channels so the feed feels mixed, like YouTube's
        val result = ArrayList<StreamInfoItem>()
        val seen = HashSet<String>()
        var round = 0
        while (true) {
            var added = false
            for (list in perChannel) {
                if (round < list.size) {
                    val item = list[round]
                    if (seen.add(item.url)) {
                        result.add(item)
                    }
                    added = true
                }
            }
            if (!added) break
            round++
        }

        if (result.size < MIN_RESULTS) {
            try {
                val query = service.searchQHFactory.fromQuery("#shorts", listOf("videos"), "")
                SearchInfo.getInfo(service, query).relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .filter { it.isShortFormContent || it.duration in 1..SHORT_MAX_SECONDS }
                    .forEach { if (seen.add(it.url)) result.add(it) }
            } catch (e: Exception) {
                Log.w(TAG, "Shorts search fallback failed: ${e.message}")
            }
        }
        return result
    }

    // ---------------------------------------------------------------------------------------
    // Playback
    // ---------------------------------------------------------------------------------------

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val context = requireContext()
        val newPlayer = ExoPlayer.Builder(context).build()
        newPlayer.repeatMode = Player.REPEAT_MODE_ONE
        newPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val holder = holderAt(currentIndex) ?: return
                holder.binding.shortLoading.visibility =
                    if (playbackState == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
            }

            override fun onRenderedFirstFrame() {
                holderAt(currentIndex)?.binding?.shortThumbnail?.visibility = View.INVISIBLE
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "Playback error", error)
                context.applicationContext.let {
                    Toast.makeText(it, R.string.player_stream_failure, Toast.LENGTH_SHORT).show()
                }
            }
        })
        player = newPlayer
        resolver = VideoPlaybackResolver(
            context,
            PlayerDataSource(context, DefaultBandwidthMeter.Builder(context).build()),
            object : VideoPlaybackResolver.QualityResolver {
                override fun getDefaultResolutionIndex(sortedVideos: List<VideoStream>): Int =
                    ListHelper.getDefaultResolutionIndex(context, sortedVideos)

                override fun getOverrideResolutionIndex(
                    sortedVideos: List<VideoStream>,
                    playbackQuality: String?
                ): Int = ListHelper.getDefaultResolutionIndex(context, sortedVideos)
            }
        )
        return newPlayer
    }

    private fun selectPage(position: Int) {
        if (position < 0 || position >= items.size || position == currentIndex) return
        currentIndex = position
        userPaused = false
        val exo = ensurePlayer()
        exo.stop()
        exo.clearMediaItems()
        attachTo(position)

        val item = items[position]
        streamDisposable?.dispose()
        holderAt(position)?.binding?.shortLoading?.visibility = View.VISIBLE
        streamDisposable = ExtractorHelper.getStreamInfo(item.serviceId, item.url, false)
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ info -> startPlayback(position, info) }, { error ->
                Log.e(TAG, "Could not load short ${item.url}", error)
                holderAt(position)?.binding?.shortLoading?.visibility = View.GONE
                // skip to the next one automatically
                val b = binding
                if (b != null && position == currentIndex && position + 1 < items.size) {
                    b.shortsPager.setCurrentItem(position + 1, true)
                }
            })
    }

    private fun startPlayback(position: Int, info: StreamInfo) {
        if (position != currentIndex) return
        val exo = player ?: return
        val source = resolver?.resolve(info)
        if (source == null) {
            Toast.makeText(requireContext(), R.string.player_stream_failure, Toast.LENGTH_SHORT)
                .show()
            return
        }
        loadedIndex = position
        exo.setMediaSource(source)
        exo.prepare()
        exo.playWhenReady = isResumed && !userPaused
        attachTo(position)
        holderAt(position)?.let { holder ->
            if (info.likeCount >= 0) {
                holder.binding.shortLike.text =
                    Localization.shortCount(requireContext(), info.likeCount)
            }
        }
    }

    private fun attachTo(position: Int) {
        val holder = holderAt(position) ?: return
        val target = holder.binding.shortPlayerView
        if (attachedView === target) {
            target.player = player
            return
        }
        StyledPlayerView.switchTargetView(player ?: return, attachedView, target)
        attachedView = target
    }

    private fun togglePlayPause(holder: ShortHolder) {
        val exo = player ?: return
        if (exo.isPlaying) {
            exo.pause()
            userPaused = true
            holder.binding.shortPausedIcon.visibility = View.VISIBLE
        } else {
            exo.play()
            userPaused = false
            holder.binding.shortPausedIcon.visibility = View.GONE
        }
    }

    private fun updateProgress() {
        val exo = player ?: return
        val holder = holderAt(currentIndex) ?: return
        val duration = exo.duration
        if (duration > 0) {
            holder.binding.shortProgress.progress =
                (exo.currentPosition * PROGRESS_MAX / duration).toInt()
        }
    }

    private fun holderAt(position: Int): ShortHolder? {
        if (position < 0) return null
        val recycler = binding?.shortsPager?.getChildAt(0) as? RecyclerView ?: return null
        return recycler.findViewHolderForAdapterPosition(position) as? ShortHolder
    }

    // ---------------------------------------------------------------------------------------
    // Adapter
    // ---------------------------------------------------------------------------------------

    inner class ShortHolder(val binding: ItemShortBinding) : RecyclerView.ViewHolder(binding.root)

    inner class ShortsAdapter : RecyclerView.Adapter<ShortHolder>() {
        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShortHolder =
            ShortHolder(ItemShortBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: ShortHolder, position: Int) {
            val item = items[position]
            val b = holder.binding
            b.shortTitle.text = item.name
            b.shortChannel.text = item.uploaderName?.let { "@$it" } ?: ""
            b.shortLike.setText(R.string.mushahad_like)
            b.shortProgress.progress = 0
            b.shortPausedIcon.visibility = View.GONE
            b.shortLoading.visibility = View.GONE
            b.shortThumbnail.visibility = View.VISIBLE
            CoilHelper.loadThumbnail(b.shortThumbnail, item.thumbnails)

            b.shortTapArea.setOnClickListener { togglePlayPause(holder) }
            b.shortShare.setOnClickListener {
                ShareUtils.shareText(requireContext(), item.name, item.url, item.thumbnails)
            }
            val openFull = View.OnClickListener {
                player?.pause()
                userPaused = true
                NavigationHelper.openVideoDetail(
                    requireContext(), item.serviceId, item.url, item.name, null, false
                )
            }
            b.shortComments.setOnClickListener(openFull)
            b.shortOpen.setOnClickListener(openFull)
            b.shortLike.setOnClickListener(openFull)

            if (position == currentIndex) {
                // the page for the current short was (re)bound: move the video onto it
                attachTo(position)
                if (loadedIndex == position) {
                    b.shortThumbnail.visibility = View.INVISIBLE
                }
            }
        }

        override fun onViewRecycled(holder: ShortHolder) {
            if (attachedView === holder.binding.shortPlayerView) {
                holder.binding.shortPlayerView.player = null
                attachedView = null
            }
        }
    }

    companion object {
        private const val TAG = "ShortsFragment"
        private const val NEON = 0xFF3DFFA0.toInt()
        private const val MAX_CHANNELS = 40
        private const val PER_CHANNEL = 6
        private const val PARALLEL_REQUESTS = 4
        private const val CHANNEL_TIMEOUT_S = 25L
        private const val MIN_RESULTS = 10
        private const val SHORT_MAX_SECONDS = 60L
        private const val PROGRESS_INTERVAL_MS = 200L
        private const val PROGRESS_MAX = 1000L

        @JvmStatic
        fun newInstance(): ShortsFragment = ShortsFragment()
    }
}
