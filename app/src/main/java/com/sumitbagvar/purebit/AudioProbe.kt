package com.sumitbagvar.purebit

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri

object AudioProbe {

    data class Info(val bitrate: Int, val sampleRate: Int, val bitDepth: Int)

    fun probe(context: Context, uri: Uri): Info {
        var bitrate = 0
        var sampleRate = 0
        var bitDepth = 0

        try {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(context, uri)
            bitrate = mmr.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_BITRATE
            )?.toIntOrNull() ?: 0
            mmr.release()
        } catch (_: Exception) {
        }

        try {
            val extractor = MediaExtractor()
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (fmt.containsKey("pcm-encoding")) {
                        bitDepth = when (fmt.getInteger("pcm-encoding")) {
                            4 -> 32
                            0x200000 -> 24
                            else -> 16
                        }
                    }
                    break
                }
            }
            extractor.release()
        } catch (_: Exception) {
        }

        return Info(bitrate, sampleRate, bitDepth)
    }
}
