package com.sumitbagvar.purebit.player

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.Radio
import com.sumitbagvar.purebit.data.Track
import com.sumitbagvar.purebit.data.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray

data class PlayerState(
    val track: Track? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val error: String? = null
)

@SuppressLint("StaticFieldLeak")
object PlayerHub {

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs by lazy { app.getSharedPreferences("player", Context.MODE_PRIVATE) }
    private var future: ListenableFuture<MediaController>? = null
    private var c: MediaController? = null
    private var queue: List<Track> = emptyList()

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private val _onAir = MutableStateFlow<Radio.OnAir?>(null)
    val onAir: StateFlow<Radio.OnAir?> = _onAir
    private var radioJob: Job? = null

    private val _sleepAt = MutableStateFlow(0L)
    val sleepAt: StateFlow<Long> = _sleepAt
    private var sleepJob: Job? = null

    val position get() = c?.currentPosition ?: 0L
    val duration: Long
        get() = c?.duration?.takeIf { it > 0 } ?: _state.value.track?.durationMs ?: 0L

    fun init(context: Context) {
        app = context.applicationContext
        scope.launch {
            while (true) {
                delay(10000)
                if (_state.value.playing) remember()
            }
        }
    }

    fun connect() {
        if (c?.isConnected == true || future?.isDone == false) return
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).setListener(object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
                c = null
                future = null
            }
        }).buildAsync()
        future = f
        f.addListener({
            val got = runCatching { f.get() }.getOrNull() ?: return@addListener
            c = got
            got.addListener(listener)
            if (got.mediaItemCount == 0) restore() else {
                queue = List(got.mediaItemCount) { i -> Library.byId(got.getMediaItemAt(i).mediaId) ?: stub(got.getMediaItemAt(i)) }
                publish()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun stub(m: MediaItem) = Track(
        m.mediaId, m.mediaMetadata.title?.toString().orEmpty(), m.mediaMetadata.artist?.toString().orEmpty(),
        m.mediaMetadata.albumTitle?.toString().orEmpty(), uri = m.localConfiguration?.uri ?: android.net.Uri.EMPTY
    )

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_TIMELINE_CHANGED, Player.EVENT_PLAYER_ERROR
                )
            ) publish()
            if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) remember()
        }
    }

    private fun publish() {
        val p = c ?: return
        val track = queue.getOrNull(p.currentMediaItemIndex)
        _state.value = PlayerState(
            track = track,
            playing = p.isPlaying,
            buffering = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady,
            shuffle = p.shuffleModeEnabled,
            repeat = p.repeatMode,
            queue = queue,
            index = p.currentMediaItemIndex,
            error = p.playerError?.let { explain(it) }
        )
        watchRadio(track?.radio?.takeIf { p.playWhenReady && p.playerError == null })
    }

    private fun explain(e: PlaybackException) = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> tr("इंटरनेट नहीं मिल रहा। जुड़ने पर फिर से चलाएँ।", "No internet. Play again once you are connected.")
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> tr("यह फ़ाइल फ़ोन में नहीं मिली।", "This file is no longer on the phone.")
        else -> tr("यह नहीं चल पाया। दूसरा गाना चलाकर देखें।", "This could not be played. Try another song.")
    }

    private var watched: Radio.Station? = null
    private fun watchRadio(s: Radio.Station?) {
        if (s == watched) return
        watched = s
        radioJob?.cancel()
        _onAir.value = null
        if (s == null) return
        radioJob = scope.launch {
            while (true) {
                val now = Radio.onAir(s.channel)
                if (now != null) _onAir.value = now
                delay(((now?.secondsLeft ?: 30).coerceIn(10, 120)) * 1000L)
            }
        }
    }

    private fun item(t: Track) = MediaItem.Builder()
        .setMediaId(t.id)
        .setUri(t.uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album)
                .setArtworkUri(t.art).build()
        )
        .build()

    fun play(tracks: List<Track>, start: Int, shuffle: Boolean = false) {
        val p = c ?: run {
            connect()
            return
        }
        if (tracks.isEmpty()) return
        queue = tracks
        p.shuffleModeEnabled = shuffle
        p.setMediaItems(tracks.map(::item), start.coerceIn(tracks.indices), 0)
        p.prepare()
        p.play()
    }

    fun playNext(t: Track) {
        val p = c ?: return
        if (queue.isEmpty()) return play(listOf(t), 0)
        val at = (p.currentMediaItemIndex + 1).coerceAtMost(queue.size)
        queue = queue.toMutableList().apply { add(at, t) }
        p.addMediaItem(at, item(t))
    }

    fun removeAt(i: Int) {
        val p = c ?: return
        if (i !in queue.indices) return
        queue = queue.toMutableList().apply { removeAt(i) }
        p.removeMediaItem(i)
    }

    fun jump(i: Int) {
        val p = c ?: return
        p.seekToDefaultPosition(i)
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.play()
    }

    fun toggle() {
        val p = c ?: return connect()
        if (p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED) {
            p.pause()
            return
        }
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
        p.play()
    }

    fun next() = c?.seekToNext()
    fun previous() = c?.seekToPrevious()
    fun seek(ms: Long) = c?.seekTo(ms)

    fun toggleShuffle() {
        c?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        c?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun sleepIn(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _sleepAt.value = 0
            return
        }
        _sleepAt.value = System.currentTimeMillis() + minutes * 60000L
        sleepJob = scope.launch {
            delay(minutes * 60000L)
            c?.pause()
            _sleepAt.value = 0
        }
    }

    private fun remember() {
        val p = c ?: return
        if (queue.isEmpty()) return
        prefs.edit()
            .putString("queue", JSONArray(queue.take(3000).map { it.id }).toString())
            .putInt("index", p.currentMediaItemIndex)
            .putLong("at", if (_state.value.track?.radio != null) 0 else p.currentPosition)
            .putBoolean("shuffle", p.shuffleModeEnabled)
            .putInt("repeat", p.repeatMode)
            .apply()
    }

    private fun restore() {
        val ids = runCatching {
            JSONArray(prefs.getString("queue", "[]")).let { a -> List(a.length()) { a.getString(it) } }
        }.getOrDefault(emptyList())
        if (ids.isEmpty()) return
        val index = prefs.getInt("index", 0)
        val at = prefs.getLong("at", 0)
        scope.launch {
            if (ids.any { !it.startsWith("radio") }) Library.tracks.first { it != null }
            val p = c ?: return@launch
            if (p.mediaItemCount > 0) return@launch
            val map = (Library.tracks.value.orEmpty() + Radio.stations).associateBy { it.id }
            val found = ids.mapNotNull { map[it] }
            if (found.isEmpty()) return@launch
            val same = found.indexOfFirst { it.id == ids.getOrNull(index) }
            queue = found
            p.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
            p.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
            // Not prepared yet: nothing loads or buffers until play is pressed.
            p.setMediaItems(found.map(::item), same.coerceAtLeast(0), if (same >= 0) at else 0)
            publish()
        }
    }
}
