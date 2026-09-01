package com.sumitbagvar.purebit

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

object RateMatcher {

    var lastStatus: String = "not applied"
        private set

    fun apply(context: Context, track: Track): Boolean {
        if (Build.VERSION.SDK_INT < 34) {
            lastStatus = "Android 14+ chahiye"
            return false
        }

        val wanted = track.sampleRate
        if (wanted <= 0) {
            lastStatus = "file ka rate pata nahi"
            return false
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val usb = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }

        if (usb == null) {
            lastStatus = "USB nahi juda"
            return false
        }

        return try {
            val modes = am.getSupportedMixerAttributes(usb)
            val best = modes.filter { it.format.sampleRate == wanted }
                .maxByOrNull { it.format.encoding }

            if (best == null) {
                lastStatus = wanted.toString() + " Hz support nahi"
                false
            } else {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()

                am.setPreferredMixerAttributes(attrs, usb, best)
                lastStatus = (wanted / 1000).toString() + " kHz matched"
                true
            }
        } catch (e: Exception) {
            lastStatus = "fail: " + e.message
            false
        }
    }
}
