package com.sumitbagvar.purebit.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("StaticFieldLeak")
object Library {

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _tracks = MutableStateFlow<List<Track>?>(null)

    /** null until the first scan has finished. */
    val tracks: StateFlow<List<Track>?> = _tracks
    private var watching = false
    private var job: Job? = null
    private val quality = LruCache<String, Quality>(2000)

    val permission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed() = app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun init(context: Context) {
        app = context.applicationContext
        refresh()
    }

    fun refresh(wait: Long = 0) {
        if (!allowed()) return
        if (!watching) {
            watching = true
            app.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) = refresh(1500)
                }
            )
        }
        job?.cancel()
        job = scope.launch {
            delay(wait)
            _tracks.value = withContext(Dispatchers.IO) { runCatching { scan() }.getOrDefault(emptyList()) }
        }
    }

    fun byId(id: String): Track? =
        Radio.stations.firstOrNull { it.id == id } ?: _tracks.value?.firstOrNull { it.id == id }

    @Suppress("DEPRECATION")
    private fun scan(): List<Track> {
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val c = MediaStore.Audio.Media._ID
        val columns = arrayOf(
            c, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DATE_ADDED
        )
        val out = ArrayList<Track>()
        app.contentResolver.query(
            base, columns, MediaStore.Audio.Media.IS_MUSIC + " != 0", null,
            MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC"
        )?.use { q ->
            while (q.moveToNext()) {
                val id = q.getLong(0)
                val path = q.getString(7).orEmpty()
                out.add(
                    Track(
                        id = id.toString(),
                        title = q.getString(1) ?: path.substringAfterLast('/'),
                        artist = known(q.getString(2)) ?: tr("अनजान कलाकार", "Unknown artist"),
                        album = known(q.getString(3)) ?: tr("अनजान एल्बम", "Unknown album"),
                        albumId = q.getLong(4),
                        durationMs = q.getLong(5),
                        uri = ContentUris.withAppendedId(base, id),
                        mime = q.getString(6).orEmpty(),
                        folder = path.substringBeforeLast('/', ""),
                        trackNo = q.getInt(8),
                        added = q.getLong(9)
                    )
                )
            }
        }
        return out
    }

    private fun known(s: String?) = s?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING }

    fun cachedQuality(t: Track): Quality? = quality.get(t.id)

    suspend fun quality(t: Track): Quality? {
        if (t.radio != null) return null
        quality.get(t.id)?.let { return it }
        return withContext(Dispatchers.IO) { probe(t) }.also { quality.put(t.id, it) }
    }

    private fun probe(t: Track): Quality {
        var bitrate = 0
        var hz = 0
        var bits = 0
        var mime = t.mime
        runCatching {
            val m = MediaMetadataRetriever()
            try {
                m.setDataSource(app, t.uri)
                bitrate = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
                if (Build.VERSION.SDK_INT >= 31) {
                    hz = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0
                    bits = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull() ?: 0
                }
            } finally {
                m.release()
            }
        }
        runCatching {
            val x = MediaExtractor()
            try {
                x.setDataSource(app, t.uri, null)
                for (i in 0 until x.trackCount) {
                    val f = x.getTrackFormat(i)
                    val m = f.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (!m.startsWith("audio/")) continue
                    mime = m
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (bits == 0 && f.containsKey("bits-per-sample")) bits = f.getInteger("bits-per-sample")
                    break
                }
            } finally {
                x.release()
            }
        }
        val lossless = listOf("flac", "wav", "raw", "alac").any { mime.contains(it, true) || t.mime.contains(it, true) }
        return Quality(bitrate / 1000, hz, if (lossless) bits else 0, lossless)
    }
}
