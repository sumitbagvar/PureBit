package com.sumitbagvar.purebit

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

object AudioCaps {

    fun report(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val sb = StringBuilder()

        sb.append("Android SDK: ").append(Build.VERSION.SDK_INT).append("\n")
        sb.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n\n")

        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        for (d in devices) {
            val type = when (d.type) {
                AudioDeviceInfo.TYPE_USB_DEVICE -> "USB_DEVICE"
                AudioDeviceInfo.TYPE_USB_HEADSET -> "USB_HEADSET"
                AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB_ACCESSORY"
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "WIRED"
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "WIRED_HEADSET"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "SPEAKER"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BT_A2DP"
                else -> "type_" + d.type
            }
            if (type.startsWith("USB") || type.startsWith("WIRED") || type == "SPEAKER") {
                sb.append(type).append("  ").append(d.productName).append("\n")
                sb.append("  rates: ").append(d.sampleRates.joinToString()).append("\n")
                sb.append("  encodings: ").append(d.encodings.joinToString()).append("\n")
                sb.append("  channels: ").append(d.channelCounts.joinToString()).append("\n\n")
            }
        }
        return sb.toString()
    }
}
