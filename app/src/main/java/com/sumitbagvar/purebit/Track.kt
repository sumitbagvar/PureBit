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
    val bitrate: Int = 0,
    val sampleRate: Int = 0,
    val bitDepth: Int = 0
) {
    val format: String
        get() = when {
            mimeType.contains("flac", true) -> "FLAC"
            mimeType.contains("wav", true) -> "WAV"
            mimeType.contains("mpeg", true) -> "MP3"
            mimeType.contains("aac", true) || mimeType.contains("mp4", true) -> "AAC"
            mimeType.contains("opus", true) -> "OPUS"
            mimeType.contains("ogg", true) -> "VORBIS"
            else -> mimeType.substringAfterLast('/').uppercase()
        }

    val isLossless: Boolean
        get() = format == "FLAC" || format == "WAV"

    val qualityLabel: String
        get() {
            val parts = mutableListOf(format)
            if (isLossless) {
                if (bitDepth > 0 && sampleRate > 0) {
                    parts.add("$bitDepth/${sampleRate / 1000}")
                } else if (sampleRate > 0) {
                    parts.add("${sampleRate / 1000} kHz")
                }
            } else {
                if (bitrate > 0) parts.add("${bitrate / 1000} kbps")
                if (sampleRate > 0) parts.add("${sampleRate / 1000} kHz")
            }
            return parts.joinToString("  ·  ")
        }
}
