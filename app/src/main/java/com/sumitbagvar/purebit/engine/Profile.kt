package com.sumitbagvar.purebit.engine

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.sumitbagvar.purebit.dsp.Gear
import com.sumitbagvar.purebit.dsp.Style
import com.sumitbagvar.purebit.dsp.Taste
import org.json.JSONArray
import org.json.JSONObject

enum class Kind(val label: String) { USB("USB"), BLUETOOTH("ब्लूटूथ"), WIRED("तार वाला"), SPEAKER("स्पीकर") }

data class Output(val kind: Kind, val name: String, val id: Int) {
    val key get() = kind.name + "|" + name
}

/** How the engine reaches other apps' sound. */
enum class Reach { AUTO, WHOLE_PHONE, PER_APP }

data class Profile(
    val on: Boolean = true,
    val gear: Gear = Gear.OTHER,
    val gearChosen: Boolean = false,
    val style: Style = Style.FUN,
    val strength: Float = 1f,
    val taste: Taste = Taste(),
    val eq: List<Float> = List(10) { 0f },
    val busMode: Boolean = false,
    val quietBass: Boolean = true,
    val louder: Boolean = false,
    val balance: Float = 0f,
    val reach: Reach = Reach.AUTO,
    /** null until the listener has run the "does it work" check on this output. */
    val verified: Boolean? = null
) {
    fun toJson(): JSONObject = JSONObject()
        .put("on", on).put("gear", gear.name).put("gearChosen", gearChosen).put("style", style.name)
        .put("strength", strength.toDouble())
        .put("bass", taste.bass.toDouble()).put("warmth", taste.warmth.toDouble())
        .put("vocal", taste.vocal.toDouble()).put("sparkle", taste.sparkle.toDouble())
        .put("eq", JSONArray(eq.map { it.toDouble() }))
        .put("bus", busMode).put("quiet", quietBass).put("louder", louder)
        .put("balance", balance.toDouble()).put("reach", reach.name)
        .also { if (verified != null) it.put("verified", verified) }

    companion object {
        fun fromJson(o: JSONObject): Profile {
            val d = Profile()
            fun f(k: String, v: Float) = o.optDouble(k, v.toDouble()).toFloat()
            val e = o.optJSONArray("eq")
            return Profile(
                on = o.optBoolean("on", d.on),
                gear = Gear.values().firstOrNull { it.name == o.optString("gear") } ?: d.gear,
                gearChosen = o.optBoolean("gearChosen"),
                style = Style.values().firstOrNull { it.name == o.optString("style") } ?: d.style,
                strength = f("strength", 1f),
                taste = Taste(f("bass", 0f), f("warmth", 0f), f("vocal", 0f), f("sparkle", 0f)),
                eq = List(10) { e?.optDouble(it, 0.0)?.toFloat() ?: 0f },
                busMode = o.optBoolean("bus"),
                quietBass = o.optBoolean("quiet", true),
                louder = o.optBoolean("louder"),
                balance = f("balance", 0f),
                reach = Reach.values().firstOrNull { it.name == o.optString("reach") } ?: d.reach,
                verified = if (o.has("verified")) o.getBoolean("verified") else null
            )
        }

        /** Sensible first guess for an output that has never been seen before. */
        fun firstFor(output: Output): Profile {
            val n = output.name.lowercase()
            return when {
                output.kind == Kind.SPEAKER -> Profile(on = false, gearChosen = true)
                "ew300" in n || "simgot" in n -> Profile(gear = Gear.EW300, gearChosen = true)
                "enco" in n -> Profile(gear = Gear.ENCO, gearChosen = true)
                else -> Profile()
            }
        }
    }
}

object Outputs {

    fun current(context: Context): Output {
        val am = context.getSystemService(AudioManager::class.java)
        val found = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { d ->
            kind(d)?.let { Output(it, clean(d, it), d.id) }
        }
        return Kind.values().firstNotNullOfOrNull { k -> found.lastOrNull { it.kind == k } }
            ?: Output(Kind.SPEAKER, "फ़ोन का स्पीकर", 0)
    }

    private fun kind(d: AudioDeviceInfo): Kind? = when (d.type) {
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> Kind.USB
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> Kind.BLUETOOTH
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG -> Kind.WIRED
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> Kind.SPEAKER
        else -> null
    }

    private fun clean(d: AudioDeviceInfo, kind: Kind): String = when (kind) {
        Kind.SPEAKER -> "फ़ोन का स्पीकर"
        Kind.WIRED -> "तार वाला ईयरफ़ोन"
        else -> d.productName?.toString()?.removePrefix("USB-Audio - ")?.trim()
            .takeUnless { it.isNullOrEmpty() } ?: kind.label
    }
}
