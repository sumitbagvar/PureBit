package com.sumitbagvar.purebit.engine

import android.Manifest
import android.app.Notification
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
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sumitbagvar.purebit.MainActivity
import com.sumitbagvar.purebit.R
import com.sumitbagvar.purebit.data.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class ReachState(
    val running: Boolean = false,
    /** Sessions the effect is on; 0 means the whole phone. */
    val sessions: Set<Int> = emptySet(),
    val failed: Boolean = false
)

/** Keeps the system-wide effect alive while other apps are on screen. */
class EngineService : Service() {

    private val thread = HandlerThread("purebit-fx").apply { start() }
    private val worker by lazy { Handler(thread.looper) }
    private val scope by lazy { CoroutineScope(SupervisorJob() + worker.asCoroutineDispatcher()) }
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Everything below lives on the worker thread.
    private val effects = HashMap<Int, SystemEffect>()
    private val announced = LinkedHashSet<Int>()
    private var playing = emptySet<Int>()
    private val rejected = HashSet<Int>()

    private val sessions = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val id = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            if (id <= 0 || i.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) == packageName) return
            val open = i.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
            scope.launch {
                if (open) announced.add(id) else announced.remove(id)
                rejected.remove(id)
                reconcile()
            }
        }
    }

    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            scope.launch {
                scan()
                reconcile()
            }
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("साउंड इंजन", "Sound engine"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        )
        promote()
        ContextCompat.registerReceiver(
            this, sessions,
            IntentFilter(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            },
            ContextCompat.RECEIVER_EXPORTED
        )
        getSystemService(AudioManager::class.java).registerAudioPlaybackCallback(playback, worker)
        scope.launch {
            combine(Engine.spec, Engine.ownPlaying, Engine.state, EverywhereService.active) { _, _, _, _ -> }.collectLatest {
                reconcile()
                delay(25) // sliders send many updates; the last one always gets through
            }
        }
        main.launch {
            Engine.state.collectLatest {
                delay(150)
                getSystemService(NotificationManager::class.java).notify(NOTE, note())
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promote()
        if (intent?.action == ACTION_TOGGLE) Engine.setMaster(!Engine.state.value.active)
        if (!Engine.state.value.master) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun promote() {
        val type = if (android.os.Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, NOTE, note(), type)
        } catch (e: RuntimeException) {
            Log.w("PureBit", "foreground refused: ${e.message}")
        }
    }

    private fun note(): Notification {
        val s = Engine.state.value
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, EngineService::class.java).setAction(ACTION_TOGGLE), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(if (s.active) tr("साउंड इंजन चालू", "Sound engine on") else tr("इस पर बंद है", "Off for this output"))
            .setContentText(s.output.label + (if (s.active) " · " + s.profile.style.label else ""))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .addAction(0, if (s.active) tr("बंद करें", "Turn off") else tr("चालू करें", "Turn on"), toggle)
            .build()
    }

    private fun canDump() =
        checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED

    /** With the ADB-granted DUMP permission, reads which sessions are playing right now. */
    private fun scan() {
        if (!canDump()) {
            playing = emptySet()
            return
        }
        playing = PlayingSessions.now(this)
    }

    private fun wanted(): Set<Int> {
        val known = playing + announced
        return when (Engine.state.value.profile.reach) {
            Reach.WHOLE_PHONE -> setOf(0)
            Reach.PER_APP -> known
            Reach.AUTO -> when {
                playing.isNotEmpty() -> known
                // Many phones do not route the whole-phone effect to Bluetooth.
                Engine.state.value.output.kind == Kind.BLUETOOTH && announced.isNotEmpty() -> known
                else -> setOf(0)
            }
        }
    }

    private fun reconcile() {
        val spec = Engine.spec.value
        val allow = !Engine.ownPlaying.value
        val target = if (spec.active && !EverywhereService.active.value) wanted() else emptySet()
        (effects.keys - target).forEach { effects.remove(it)?.release() }
        var failed = false
        for (id in target) {
            if (id in rejected) {
                failed = failed || id == 0
                continue
            }
            val fx = effects[id] ?: SystemEffect.attach(id, spec)?.also { effects[id] = it }
            if (fx == null) {
                rejected.add(id)
                failed = failed || id == 0
                worker.postDelayed({ rejected.remove(id) }, 15000)
            } else if (!fx.apply(spec, allow)) {
                effects.remove(id)?.release()
                failed = failed || id == 0
            }
        }
        _reach.value = ReachState(true, effects.keys.toSet(), failed)
    }

    override fun onDestroy() {
        unregisterReceiver(sessions)
        getSystemService(AudioManager::class.java).unregisterAudioPlaybackCallback(playback)
        main.cancel()
        scope.cancel()
        worker.post {
            effects.values.forEach { it.release() }
            effects.clear()
            thread.quitSafely()
        }
        _reach.value = ReachState()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "engine"
        private const val NOTE = 41
        private const val ACTION_TOGGLE = "com.sumitbagvar.purebit.TOGGLE"

        private val _reach = MutableStateFlow(ReachState())
        val reach: StateFlow<ReachState> = _reach

        fun sync(context: Context) {
            val i = Intent(context, EngineService::class.java)
            try {
                if (Engine.state.value.master) ContextCompat.startForegroundService(context, i)
                else context.stopService(i)
            } catch (e: RuntimeException) {
                Log.w("PureBit", "service: ${e.message}")
            }
        }
    }
}

object PlayingSessions {
    private val LINE = Regex("""u/pid:(\d+)/\d+ .*?state:started .*?attr:(.*?)sessionId:(\d+)""")

    /** Sessions of other apps that are playing; empty without the DUMP permission. */
    fun now(c: Context): Set<Int> {
        if (!EverywhereService.hasShizukuGrant(c)) return emptySet()
        return try {
            val text = Runtime.getRuntime().exec(arrayOf("dumpsys", "audio"))
                .inputStream.bufferedReader().use { it.readText() }
            parse(text, Process.myUid())
        } catch (e: Exception) {
            Log.w("PureBit", "session scan: ${e.message}")
            emptySet()
        }
    }

    fun parse(dump: String, ownUid: Int): Set<Int> = dump.lineSequence()
        .mapNotNull { LINE.find(it) }
        .filter { it.groupValues[1].toInt() != ownUid }
        .filter { m -> SKIP.none { it in m.groupValues[2] } }
        .map { it.groupValues[3].toInt() }
        .filter { it > 0 }
        .toSet()

    private val SKIP = listOf("USAGE_NOTIFICATION", "USAGE_ALARM", "USAGE_VOICE", "USAGE_ASSISTANCE", "USAGE_ASSISTANT")
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            EngineService.sync(context)
        }
    }
}
