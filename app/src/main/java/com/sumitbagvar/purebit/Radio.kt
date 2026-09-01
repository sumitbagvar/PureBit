package com.sumitbagvar.purebit

import android.net.Uri

object Radio {

    val stations = listOf(
        Track(
            id = -1L,
            title = "Radio Paradise — Main Mix",
            artist = "eclectic rock, world, electronica",
            album = "Radio Paradise",
            durationMs = 0L,
            uri = Uri.parse("https://stream.radioparadise.com/flac"),
            mimeType = "audio/flac",
            sampleRate = 44100,
            bitDepth = 16
        ),
        Track(
            id = -2L,
            title = "Radio Paradise — Mellow Mix",
            artist = "shaant, dheeme gaane",
            album = "Radio Paradise",
            durationMs = 0L,
            uri = Uri.parse("https://stream.radioparadise.com/mellow-flac"),
            mimeType = "audio/flac",
            sampleRate = 44100,
            bitDepth = 16
        ),
        Track(
            id = -3L,
            title = "Radio Paradise — Rock Mix",
            artist = "tez aur bhaari",
            album = "Radio Paradise",
            durationMs = 0L,
            uri = Uri.parse("https://stream.radioparadise.com/rock-flac"),
            mimeType = "audio/flac",
            sampleRate = 44100,
            bitDepth = 16
        ),
        Track(
            id = -4L,
            title = "Radio Paradise — Global Mix",
            artist = "duniya bhar ka sangeet",
            album = "Radio Paradise",
            durationMs = 0L,
            uri = Uri.parse("https://stream.radioparadise.com/global-flac"),
            mimeType = "audio/flac",
            sampleRate = 44100,
            bitDepth = 16
        )
    )
}
