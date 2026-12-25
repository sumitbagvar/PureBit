package com.sumitbagvar.purebit.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sumitbagvar.purebit.MainActivity
import com.sumitbagvar.purebit.R
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.dsp.DspChain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * How the other app's own sound is kept from being heard twice. Android copies an app's sound for
 * capture before effects and volume are applied, so silencing the original leaves the copy intact.
 */
enum class Hush {
    /** Silence the phone's music lane and play the 3D version through its quick-response lane. */
    LANES,

    /** Turn media volume to zero and play the 3D version on the call volume. */
    VOLUME,

    /** Silence exactly the playing apps; needs the one-time permission from Shizuku. */
    APPS
}

data class EverywhereState(
    val running: Boolean = false,
    val hush: Hush = Hush.LANES,
    /** Another app's sound is arriving. */
    val hearing: Boolean = false,
    val problem: Problem? = null,
    /** Stand-in media volume, used only by [Hush.VOLUME]. */
    val volume: Int = 0,
    val volumeTop: Int = 15
)

enum class Problem { REFUSED, NO_OUTPUT }

/** Plays other apps through PureBit's full sound chain, 3D included. */
class EverywhereService : Service() {

    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val helper = HandlerThread("purebit-hush").apply { start() }
    private val worker by lazy { Handler(helper.looper) }
    private var projection: MediaProjection? = null
    private var player: Thread? = null

    @Volatile
    private var alive = false

    @Volatile
    private var gain = 1f

    // Used on the worker thread only.
    private var lane: DynamicsProcessing? = null
    private val apps = HashMap<Int, DynamicsProcessing>()
    private val announced = LinkedHashSet<Int>()
    private var volumeBefore = -1

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || Build.VERSION.SDK_INT < 29) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (alive) return START_NOT_STICKY
        val ask = intent?.let { readAsk(it) }
        promote()
        val mp = try {
            getSystemService(MediaProjectionManager::class.java).getMediaProjection(android.app.Activity.RESULT_OK, ask!!)
        } catch (e: RuntimeException) {
            Log.w(TAG, "everywhere: ${e.message}")
            null
        }
        if (mp == null) {
            fail(Problem.REFUSED)
            return START_NOT_STICKY
        }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = stopSelf()
        }, Handler(Looper.getMainLooper()))
        begin(mp)
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun readAsk(i: Intent): Intent? = i.getParcelableExtra(ASK)

    private fun fail(p: Problem) {
        _state.value = EverywhereState(problem = p, hush = _state.value.hush)
        stopSelf()
    }

    private fun promote() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("सभी ऐप में 3D", "3D in all apps"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        )
        val stop = PendingIntent.getService(
            this, 3, Intent(this, EverywhereService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(this, 4, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(tr("सभी ऐप PureBit से होकर बज रहे हैं", "All apps are playing through PureBit"))
            .setContentText(tr("वीडियो देखते समय इसे बंद कर दें", "Turn this off while watching videos"))
            .setContentIntent(open).setOngoing(true).setSilent(true).setShowWhen(false)
            .addAction(0, tr("बंद करें", "Turn off"), stop)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        ServiceCompat.startForeground(this, NOTE, note, type)
    }

    // ---- the sound itself ----

    @RequiresApi(29)
    @SuppressLint("MissingPermission")
    private fun begin(mp: MediaProjection) {
        alive = true
        wish.value = -1
        var hush = choose(this)
        val capture = AudioPlaybackCaptureConfiguration.Builder(mp)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .excludeUid(Process.myUid())
            .build()
        val input: AudioRecord
        val output: AudioTrack
        try {
            input = AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(capture)
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
                )
                .setBufferSizeInBytes(PIECE * 8 * 8)
                .build()
            var out = speaker(hush)
            // Without a quick-response lane of its own, the 3D version would be silenced along
            // with the original, so this phone goes straight to the volume way.
            if (hush == Hush.LANES && out.performanceMode != AudioTrack.PERFORMANCE_MODE_LOW_LATENCY) {
                out.release()
                hush = Hush.VOLUME
                out = speaker(hush)
            }
            output = out
            check(input.state == AudioRecord.STATE_INITIALIZED && output.state == AudioTrack.STATE_INITIALIZED)
        } catch (e: RuntimeException) {
            Log.w(TAG, "everywhere setup: ${e.message}")
            fail(Problem.NO_OUTPUT)
            return
        }
        Log.i(TAG, "everywhere start hush=$hush out session=${output.audioSessionId} mode=${output.performanceMode}")
        _state.value = EverywhereState(true, hush)
        active.value = true
        listen()
        player = Thread({ run(input, output) }, "purebit-everywhere").apply { start() }
        val way = hush
        worker.post { quieten(way) }
        main.launch {
            wish.collect { v ->
                if (v >= 0) worker.post {
                    if (volumeBefore >= 0) {
                        volumeBefore = v
                        memory.edit().putInt("volume", v).apply()
                        aim(v)
                    }
                }
            }
        }
        main.launch { Engine.ownPlaying.collect { worker.post { quieten(way) } } }
    }

    @RequiresApi(29)
    private fun speaker(hush: Hush) = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(if (hush == Hush.VOLUME) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE)
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        )
        .setPerformanceMode(
            if (hush == Hush.LANES) AudioTrack.PERFORMANCE_MODE_LOW_LATENCY else AudioTrack.PERFORMANCE_MODE_NONE
        )
        .setBufferSizeInBytes(PIECE * 8 * 6)
        .build()

    private fun run(input: AudioRecord, output: AudioTrack) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val chain = DspChain(RATE, 2)
        val piece = FloatArray(PIECE * 2)
        val x = DoubleArray(PIECE * 2)
        var silent = 0
        var inPower = 0.0
        var outPower = 0.0
        var blocks = 0
        var heard = false
        try {
            input.startRecording()
            output.play()
            while (alive) {
                val n = input.read(piece, 0, piece.size, AudioRecord.READ_BLOCKING)
                if (n < 0) break
                if (n == 0) continue
                var p = 0.0
                for (i in 0 until n) {
                    x[i] = piece[i].toDouble()
                    p += x[i] * x[i]
                }
                silent = if (p < 1e-9) silent + 1 else 0
                // Long silence is passed through as silence instead of being processed for hours.
                if (silent < 300) {
                    chain.update(Engine.spec.value)
                    chain.process(x, n / 2)
                }
                val g = gain
                var q = 0.0
                for (i in 0 until n) {
                    piece[i] = (x[i] * g).toFloat()
                    q += piece[i] * piece[i]
                }
                if (output.write(piece, 0, n, AudioTrack.WRITE_BLOCKING) < 0) break
                inPower += p / n
                outPower += q / n
                if (++blocks == REPORT) {
                    fun db(v: Double) = if (v <= 0) -120 else (10 * log10(v / REPORT)).toInt().coerceAtLeast(-120)
                    Log.i(TAG, "everywhere in=${db(inPower)}dB out=${db(outPower)}dB late=${output.underrunCount}")
                    val now = db(inPower) > -90
                    if (now != heard) {
                        heard = now
                        _state.value = _state.value.copy(hearing = now)
                    }
                    inPower = 0.0
                    outPower = 0.0
                    blocks = 0
                }
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "everywhere: ${e.message}")
        } finally {
            runCatching { input.stop() }
            input.release()
            runCatching { output.stop() }
            output.release()
            if (alive) stopSelf()
        }
    }

    // ---- keeping the original quiet ----

    private val sessions = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                VOLUME -> worker.post { followVolumeKeys() }
                else -> {
                    val id = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
                    if (id <= 0 || i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) == packageName) return
                    worker.post {
                        if (i.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION) announced.add(id) else announced.remove(id)
                        quieten(_state.value.hush)
                    }
                }
            }
        }
    }

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) =
            quieten(_state.value.hush)
    }

    private var listening = false

    private fun listen() {
        listening = true
        ContextCompat.registerReceiver(this, sessions, IntentFilter(VOLUME).apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }, ContextCompat.RECEIVER_EXPORTED)
        getSystemService(AudioManager::class.java).registerAudioPlaybackCallback(playback, worker)
    }

    private fun mute(session: Int): DynamicsProcessing? = try {
        DynamicsProcessing(Int.MAX_VALUE, session, null).apply {
            setInputGainAllChannelsTo(-200f)
            enabled = true
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "mute $session: ${e.message}")
        null
    }

    private fun quieten(hush: Hush) {
        if (!alive) return
        // PureBit's own songs are never captured, so they must not be silenced either.
        val own = Engine.ownPlaying.value
        when (hush) {
            Hush.LANES -> {
                if (own) {
                    drop(lane)
                    lane = null
                } else if (lane == null) lane = mute(0)
            }
            Hush.APPS -> {
                val want = if (own) emptySet() else PlayingSessions.now(this) + announced
                (apps.keys - want).forEach { drop(apps.remove(it)) }
                for (id in want) if (id !in apps) mute(id)?.let { apps[id] = it }
            }
            Hush.VOLUME -> if (own) giveVolumeBack() else takeVolume()
        }
    }

    private fun drop(fx: DynamicsProcessing?) {
        runCatching { fx?.enabled = false }
        runCatching { fx?.release() }
    }

    private val am by lazy { getSystemService(AudioManager::class.java) }
    private val memory by lazy { getSharedPreferences("everywhere", Context.MODE_PRIVATE) }

    private fun takeVolume() {
        if (volumeBefore >= 0) return
        volumeBefore = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        memory.edit().putInt("volume", volumeBefore).commit()
        aim(volumeBefore)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
    }

    /** Plays exactly as loud as media volume [step] would have been, never louder. */
    private fun aim(step: Int) {
        val device = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).let { all ->
            all.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
                ?: all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
        }?.type ?: AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        // The call volume itself is left as the listener set it: raising it would make the next
        // phone call painfully loud.
        val want = am.getStreamVolumeDb(AudioManager.STREAM_MUSIC, step.coerceAtLeast(1), device)
        val have = am.getStreamVolumeDb(AudioManager.STREAM_VOICE_CALL, am.getStreamVolume(AudioManager.STREAM_VOICE_CALL), device)
        _state.value = _state.value.copy(volume = step, volumeTop = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        gain = if (step <= 0 || want.isNaN() || want < -100) 0f else 10f.pow((want - have).coerceAtMost(0f) / 20)
    }

    private fun followVolumeKeys() {
        if (_state.value.hush != Hush.VOLUME || volumeBefore < 0) return
        val now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (now == 0) return
        volumeBefore = (volumeBefore + 1).coerceAtMost(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        memory.edit().putInt("volume", volumeBefore).apply()
        aim(volumeBefore)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
    }

    private fun giveVolumeBack() {
        if (volumeBefore < 0) return
        am.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0)
        volumeBefore = -1
        memory.edit().remove("volume").apply()
    }

    override fun onDestroy() {
        alive = false
        main.cancel()
        if (listening) {
            unregisterReceiver(sessions)
            am.unregisterAudioPlaybackCallback(playback)
        }
        runCatching { player?.join(600) }
        worker.post {
            drop(lane)
            lane = null
            apps.values.forEach { drop(it) }
            apps.clear()
            giveVolumeBack()
            helper.quitSafely()
        }
        runCatching { projection?.stop() }
        active.value = false
        _state.value = _state.value.copy(running = false, hearing = false)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PureBit"
        private const val CHANNEL = "everywhere"
        private const val NOTE = 42
        private const val RATE = 48000
        private const val PIECE = 512
        private const val REPORT = 190
        private const val STOP = "com.sumitbagvar.purebit.STOP_EVERYWHERE"
        private const val ASK = "ask"
        private const val VOLUME = "android.media.VOLUME_CHANGED_ACTION"

        private val _state = MutableStateFlow(EverywhereState())
        val state: StateFlow<EverywhereState> = _state

        private val wish = MutableStateFlow(-1)

        /** Loudness while media volume is held at zero, in media volume steps. */
        fun loudness(step: Int) {
            wish.value = step
        }

        /** While true, the plain system effect stays off: this service does all the tuning. */
        val active = MutableStateFlow(false)

        fun start(context: Context, ask: Intent) = ContextCompat.startForegroundService(
            context, Intent(context, EverywhereService::class.java).putExtra(ASK, ask)
        )

        fun stop(context: Context) {
            context.stopService(Intent(context, EverywhereService::class.java))
        }

        fun hasShizukuGrant(context: Context) =
            context.checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED

        private fun prefs(c: Context) = c.getSharedPreferences("everywhere", Context.MODE_PRIVATE)

        fun choose(c: Context): Hush = Hush.values().firstOrNull { it.name == prefs(c).getString("hush", null) }
            ?: if (hasShizukuGrant(c)) Hush.APPS else Hush.LANES

        fun remember(c: Context, h: Hush) {
            prefs(c).edit().putString("hush", h.name).apply()
            _state.value = _state.value.copy(hush = h)
        }

        /** If the phone killed the app while media volume was held at zero, puts it back. */
        fun recover(c: Context) {
            val v = prefs(c).getInt("volume", -1)
            if (v < 0) return
            runCatching { c.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
            prefs(c).edit().remove("volume").apply()
        }
    }
}
