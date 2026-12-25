package com.sumitbagvar.purebit.data

import android.net.Uri

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long = 0,
    val durationMs: Long = 0,
    val uri: Uri,
    val mime: String = "",
    val folder: String = "",
    val trackNo: Int = 0,
    val added: Long = 0,
    val radio: Radio.Station? = null
) {
    val art: Uri?
        get() = if (albumId > 0) Uri.parse("content://media/external/audio/albumart/$albumId") else null

    val format: String
        get() = when {
            mime.contains("flac", true) -> "FLAC"
            mime.contains("wav", true) -> "WAV"
            mime.contains("alac", true) -> "ALAC"
            mime.contains("mpeg", true) -> "MP3"
            mime.contains("aac", true) || mime.contains("mp4", true) || mime.contains("m4a", true) -> "AAC"
            mime.contains("opus", true) -> "OPUS"
            mime.contains("ogg", true) || mime.contains("vorbis", true) -> "OGG"
            else -> mime.substringAfterLast('/').uppercase()
        }
}

data class Quality(val kbps: Int, val hz: Int, val bits: Int, val lossless: Boolean) {
    fun label(format: String): String {
        val p = mutableListOf(format)
        if (lossless && bits > 0) p.add("$bits-bit")
        if (hz > 0) p.add(khz(hz) + " kHz")
        if (!lossless && kbps > 0) p.add("$kbps kbps")
        return p.joinToString(" · ")
    }
}

/** 44100 becomes "44.1", 48000 becomes "48". */
fun khz(hz: Int): String =
    if (hz % 1000 == 0) (hz / 1000).toString() else java.util.Locale.US.let { String.format(it, "%.1f", hz / 1000.0) }

fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60)
}
