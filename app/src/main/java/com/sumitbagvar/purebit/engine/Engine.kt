package com.sumitbagvar.purebit.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.sumitbagvar.purebit.dsp.Curve
import com.sumitbagvar.purebit.dsp.RenderSpec
import com.sumitbagvar.purebit.dsp.Stage
import com.sumitbagvar.purebit.dsp.Style
import com.sumitbagvar.purebit.dsp.Tune
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class EngineState(
    val master: Boolean = true,
    val output: Output = Output(Kind.SPEAKER, "फ़ोन का स्पीकर", 0),
    val profile: Profile = Profile(on = false),
    val volume: Float = 0.5f,
    val listening: Listening = Listening.Tuned
) {
    val active get() = master && profile.on
}

/** What the ear is being offered right now. */
sealed interface Listening {
    data object Tuned : Listening
    data object Original : Listening
    data object Muffled : Listening
    data class Compare(val a: Tune, val b: Tune, val playA: Boolean) : Listening
}

/** Single source of truth for sound settings; both renderers follow [spec]. Main thread only. */
object Engine {

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { app.getSharedPreferences("engine", Context.MODE_PRIVATE) }
    private val audio by lazy { app.getSystemService(AudioManager::class.java) }

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state

    private val _spec = MutableStateFlow(RenderSpec(FloatArray(Curve.BANDS), 0f, false, 0f, false))
    val spec: StateFlow<RenderSpec> = _spec

    /** PureBit's own player runs the better in-app chain, so the system effect steps aside then. */
    val ownPlaying = MutableStateFlow(false)

    private var muffle: Job? = null
    private var saving: Job? = null

    fun init(context: Context) {
        app = context.applicationContext
        _state.value = EngineState(master = prefs.getBoolean("master", true), volume = readVolume())
        refreshOutput()
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = refreshOutput()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = refreshOutput()
        }, Handler(Looper.getMainLooper()))
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                val v = readVolume()
                if (v != _state.value.volume) set { it.copy(volume = v) }
            }
        }, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_EXPORTED)
    }

    private fun readVolume(): Float {
        val top = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / top
    }

    fun refreshOutput() {
        val now = Outputs.current(app)
        if (now == _state.value.output && prefs.contains("p:" + now.key)) {
            render()
            return
        }
        flushSave()
        val saved = prefs.getString("p:" + now.key, null)
        val profile = saved?.let { runCatching { Profile.fromJson(JSONObject(it)) }.getOrNull() }
            ?: Profile.firstFor(now)
        set { it.copy(output = now, profile = profile, volume = readVolume(), listening = Listening.Tuned) }
        flushSave()
    }

    private fun set(change: (EngineState) -> EngineState) {
        _state.value = change(_state.value)
        render()
    }

    fun setMaster(on: Boolean) {
        prefs.edit().putBoolean("master", on).apply()
        set {
            // Turning the big switch on should always be audible on the output in use.
            val p = if (on && !it.profile.on) it.profile.copy(on = true) else it.profile
            it.copy(master = on, profile = p, listening = Listening.Tuned)
        }
        saveSoon()
        EngineService.sync(app)
    }

    fun edit(change: (Profile) -> Profile) {
        set { it.copy(profile = change(it.profile)) }
        saveSoon()
    }

    fun listen(to: Listening) {
        muffle?.cancel()
        set { it.copy(listening = to) }
    }

    /** Makes everything sound like it is behind a wall for a moment, so reach is unmistakable. */
    fun muffleBriefly() {
        listen(Listening.Muffled)
        muffle = scope.launch {
            delay(4000)
            set { it.copy(listening = Listening.Tuned) }
        }
    }

    private fun saveSoon() {
        saving?.cancel()
        saving = scope.launch {
            delay(400)
            flushSave()
        }
    }

    private fun flushSave() {
        saving?.cancel()
        val s = _state.value
        prefs.edit().putString("p:" + s.output.key, s.profile.toJson().toString()).apply()
    }

    fun curve(p: Profile, style: Style = p.style, tune: Tune = p.tune, volume: Float = _state.value.volume): FloatArray =
        Curve.build(p.gear, style, tune, p.quietBass, volume)

    private fun preamp(p: Profile, gains: FloatArray) = Curve.preampDb(gains, p.louder)

    private fun stage(p: Profile) = if (p.space) Stage(p.room, p.spaceAmount, p.ear) else null

    private fun render() {
        val s = _state.value
        val p = s.profile
        if (!s.active && s.listening !is Listening.Muffled) {
            _spec.value = RenderSpec(FloatArray(Curve.BANDS), 0f, false, 0f, false)
            return
        }
        _spec.value = when (val l = s.listening) {
            Listening.Tuned -> {
                val g = curve(p)
                RenderSpec(g, preamp(p, g), p.busMode, p.balance, true, stage(p))
            }
            // Same loudness as the tuned sound, otherwise the louder one always seems better.
            Listening.Original -> {
                val g = curve(p)
                RenderSpec(FloatArray(Curve.BANDS), minOf(0f, preamp(p, g) + Curve.loudnessDb(g)), false, p.balance, true)
            }
            Listening.Muffled -> RenderSpec(
                FloatArray(Curve.BANDS) { if (Curve.GRID[it] < 500f) 0f else -36f }, 0f, false, 0f, true
            )
            is Listening.Compare -> {
                val ga = curve(p, Style.MINE, l.a)
                val gb = curve(p, Style.MINE, l.b)
                val pa = preamp(p, ga)
                val pb = preamp(p, gb)
                val la = pa + Curve.loudnessDb(ga)
                val lb = pb + Curve.loudnessDb(gb)
                val level = minOf(la, lb)
                if (l.playA) RenderSpec(ga, pa + level - la, p.busMode, p.balance, true, stage(p))
                else RenderSpec(gb, pb + level - lb, p.busMode, p.balance, true, stage(p))
            }
        }
    }
}
