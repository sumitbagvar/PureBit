package com.sumitbagvar.purebit

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build

object BitPerfect {

    fun supportReport(context: Context): String {
        if (Build.VERSION.SDK_INT < 34) {
            return "Bit-perfect: Android 14+ chahiye"
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val usb = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        } ?: return "Bit-perfect: USB device nahi mila"

        return try {
            val list = am.getSupportedMixerAttributes(usb)
            if (list.isEmpty()) {
                "Bit-perfect: phone support nahi karta (list khali)"
            } else {
                val sb = StringBuilder("Bit-perfect MODES:\n")
                for (attr in list) {
                    val behavior = when (attr.mixerBehavior) {
                        AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT -> "BIT_PERFECT"
                        AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT -> "DEFAULT"
                        else -> "other"
                    }
                    val f = attr.format
                    sb.append("  ").append(behavior)
                        .append("  ").append(f.sampleRate).append(" Hz")
                        .append("  enc ").append(f.encoding).append("\n")
                }
                sb.toString()
            }
        } catch (e: Exception) {
            "Bit-perfect check failed: " + e.message
        }
    }
}
