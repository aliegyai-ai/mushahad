package com.ali.mushahad.next

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ali.mushahad.next.data.Store
import com.ali.mushahad.next.player.PlaybackService
import com.ali.mushahad.next.player.Players
import com.ali.mushahad.next.ui.MushahadApp
import com.ali.mushahad.next.ui.MushahadTheme
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null

    private fun updateAwake() {
        val playing = listOf(Players.main(this), Players.shorts(this), Players.shorts2(this)).any { it.isPlaying }
        if (playing) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // keep the screen (and the TV) awake while any video is playing, so the screensaver doesn't come on
        val awake = object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { updateAwake() }
        }
        listOf(Players.main(this), Players.shorts(this), Players.shorts2(this)).forEach { it.addListener(awake) }
        com.ali.mushahad.next.data.Resume.tv = com.ali.mushahad.next.ui.isTv(this)
        enableEdgeToEdge()
        setContent {
            MushahadTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    if (com.ali.mushahad.next.ui.isTv(this@MainActivity)) com.ali.mushahad.next.ui.TvApp() else MushahadApp(landscape)
                }
            }
        }
        landscape.value = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        Players.main(this) // the session wraps this player
        handle(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** The download notification opens the downloads page. */
    private fun handle(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra("openDownloads", false) == true) {
            com.ali.mushahad.next.ui.AppState.openDownloads()
        }
    }

    override fun onStart() {
        super.onStart()
        com.ali.mushahad.next.ui.AppState.resumeTick.value++
        // connecting starts the playback service, which keeps the sound alive in the background
        if (controller == null) {
            controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        }
    }

    override fun onStop() {
        super.onStop()
        if (isInPictureInPictureMode) return
        // the home-page preview and Shorts never play in the background
        Players.pauseSecondary()
        if (!Store.backgroundPlay.value && !isChangingConfigurations) Players.main(this).pause()
    }

    override fun onDestroy() {
        // leaving the app for good (back out of it / closed) stops playback;
        // only the home button or locking the screen keep it going
        if (isFinishing && !isChangingConfigurations) {
            Players.stopMain()
            Players.pauseSecondary()
        }
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }

    /** Home button / switching app while a video plays → small floating window (PiP). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val main = Players.main(this)
        if (Store.pip.value && Players.nowPlaying.value != null && main.isPlaying && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            } catch (_: Exception) { }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
        // the floating window was closed with ✕ (not expanded back): stop the sound too
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            Players.main(this).pause()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        landscape.value = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    companion object {
        val landscape = mutableStateOf(false)
        val inPip = mutableStateOf(false)
    }
}
