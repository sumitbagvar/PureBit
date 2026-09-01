package com.sumitbagvar.purebit

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer

object PlayerHolder {
    private var player: ExoPlayer? = null

    fun get(context: Context): ExoPlayer {
        if (player == null) {
            player = ExoPlayer.Builder(context.applicationContext).build()
        }
        return player!!
    }

    fun play(context: Context, track: Track) {
        val p = get(context)
        p.setMediaItem(MediaItem.fromUri(track.uri))
        p.prepare()
        p.play()
    }

    fun toggle(context: Context) {
        val p = get(context)
        if (p.isPlaying) p.pause() else p.play()
    }
}
