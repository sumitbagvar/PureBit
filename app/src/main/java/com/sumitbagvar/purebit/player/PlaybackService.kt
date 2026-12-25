package com.sumitbagvar.purebit.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.sumitbagvar.purebit.MainActivity
import com.sumitbagvar.purebit.dsp.TuningSink
import com.sumitbagvar.purebit.engine.Engine

@UnstableApi
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private lateinit var matcher: RateMatcher
    private val handler = Handler(Looper.getMainLooper())
    private val giveBack = Runnable { matcher.clear() }

    override fun onCreate() {
        super.onCreate()
        matcher = RateMatcher(this)
        val factory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = TuningSink(DefaultAudioSink.Builder(context).setEnableFloatOutput(true).build()) { f ->
                matcher.match(f.sampleRate, TuningSink.sampleBytes(f.pcmEncoding) * 8, f.channelCount)
            }
        }
        val player = ExoPlayer.Builder(this, factory)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                Engine.ownPlaying.value = isPlaying
                handler.removeCallbacks(giveBack)
                if (!isPlaying) handler.postDelayed(giveBack, 5000)
                else RateMatcher.path.value.let { p ->
                    if (p.sourceHz > 0) matcher.match(p.sourceHz, p.sourceBits, p.channels)
                }
            }
        })
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(devices, handler)
        session = MediaSession.Builder(this, player)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.OPEN_PLAYER, true),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = again()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = again()
        private fun again() {
            val p = RateMatcher.path.value
            if (p.sourceHz > 0 && session?.player?.isPlaying == true) matcher.match(p.sourceHz, p.sourceBits, p.channels)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(devices)
        matcher.clear()
        Engine.ownPlaying.value = false
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
