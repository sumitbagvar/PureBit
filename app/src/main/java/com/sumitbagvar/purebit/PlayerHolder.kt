package com.sumitbagvar.purebit

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors

object PlayerHolder {

    private var controller: MediaController? = null
    private var pending: (() -> Unit)? = null

    fun connect(context: Context) {
        if (controller != null) return
        val token = SessionToken(
            context.applicationContext,
            ComponentName(context.applicationContext, PlaybackService::class.java)
        )
        val future = MediaController.Builder(context.applicationContext, token).buildAsync()
        future.addListener({
            controller = future.get()
            pending?.invoke()
            pending = null
        }, MoreExecutors.directExecutor())
    }

    fun play(context: Context, track: Track) {
        val action = {
            controller?.apply {
                setMediaItem(MediaItem.fromUri(track.uri))
                prepare()
                play()
            }
            Unit
        }
        if (controller == null) {
            pending = action
            connect(context)
        } else {
            action()
        }
    }

    fun toggle(context: Context) {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun release() {
        controller?.release()
        controller = null
    }
}
