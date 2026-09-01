package com.sumitbagvar.purebit

import android.net.Uri

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val uri: Uri,
    val mimeType: String,
    val bitrate: Int,
    val sampleRate: Int
) {
    val format: String
        get() = when {
            mimeType.contains("flac", true) -> "FLAC"
            mimeType.contains("wav", true) -> "WAV"
            mimeType.contains("mpeg", true) -> "MP3"
            mimeType.contains("aac", true) || mimeType.contains("mp4", true) -> "AAC"
            mimeType.contains("ogg", true) || mimeType.contains("opus", true) -> "OPUS"
            else -> mimeType.substringAfterLast('/').uppercase()
        }

    val isLossless: Boolean
        get() = format == "FLAC" || format == "WAV"

    val qualityLabel: String
        get() = when {
            isLossless && sampleRate > 0 -> "$format ${sampleRate / 1000}kHz"
            bitrate > 0 -> "$format ${bitrate / 1000}k"
            else -> format
        }
}
