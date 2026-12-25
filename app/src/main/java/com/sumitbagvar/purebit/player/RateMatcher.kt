package com.sumitbagvar.purebit.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What travels from the file to the ear, as far as Android lets an app see it. */
data class SignalPath(
    val sourceHz: Int = 0,
    val sourceBits: Int = 0,
    val channels: Int = 0,
    val match: Match = Match.UNKNOWN,
    val outputHz: Int = 0
)

enum class Match { UNKNOWN, NO_USB, OLD_ANDROID, UNSUPPORTED, REFUSED, MATCHED }

/** Asks a USB DAC's mixer to run at the file's own sample rate, so nothing is resampled. */
class RateMatcher(private val context: Context) {

    private val am = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private var set: AudioDeviceInfo? = null

    @Synchronized
    fun match(hz: Int, bits: Int, channels: Int) {
        val result = when {
            Build.VERSION.SDK_INT < 34 -> Match.OLD_ANDROID
            else -> try {
                request(hz)
            } catch (e: RuntimeException) {
                Log.w("PureBit", "rate match: ${e.message}")
                Match.REFUSED
            }
        }
        val out = if (result == Match.MATCHED) hz
        else am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0
        _path.value = SignalPath(hz, bits, channels, result, out)
    }

    @RequiresApi(34)
    private fun request(hz: Int): Match {
        val usb = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        } ?: return Match.NO_USB
        val best = am.getSupportedMixerAttributes(usb)
            // Bit-perfect mode would refuse the tuned float stream, so only the normal mixer is asked.
            .filter { it.format.sampleRate == hz && it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT }
            .maxByOrNull { depth(it.format.encoding) }
        if (best == null) {
            clear()
            return Match.UNSUPPORTED
        }
        if (am.getPreferredMixerAttributes(attributes, usb) != best &&
            !am.setPreferredMixerAttributes(attributes, usb, best)
        ) return Match.REFUSED
        set = usb
        return Match.MATCHED
    }

    private fun depth(encoding: Int) = when (encoding) {
        android.media.AudioFormat.ENCODING_PCM_32BIT -> 4
        android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        android.media.AudioFormat.ENCODING_PCM_FLOAT -> 2
        android.media.AudioFormat.ENCODING_PCM_16BIT -> 1
        else -> 0
    }

    /** Gives the mixer back so other apps get their usual rate. */
    @Synchronized
    fun clear() {
        val d = set ?: return
        set = null
        if (Build.VERSION.SDK_INT >= 34) runCatching { am.clearPreferredMixerAttributes(attributes, d) }
    }

    companion object {
        private val _path = MutableStateFlow(SignalPath())
        val path: StateFlow<SignalPath> = _path
    }
}
