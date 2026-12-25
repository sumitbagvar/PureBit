package com.sumitbagvar.purebit.engine

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.dsp.Gear
import com.sumitbagvar.purebit.dsp.Room
import com.sumitbagvar.purebit.dsp.Style
import com.sumitbagvar.purebit.dsp.Taste
import com.sumitbagvar.purebit.dsp.Tune
import org.json.JSONArray
import org.json.JSONObject

enum class Kind(private val hi: String, private val en: String) {
    USB("USB", "USB"), BLUETOOTH("ब्लूटूथ", "Bluetooth"), WIRED("तार वाला", "Wired"), SPEAKER("स्पीकर", "Speaker");

    val label get() = tr(hi, en)
}

/** [name] is also the key settings are saved under, so it never changes with the language. */
data class Output(val kind: Kind, val name: String, val id: Int) {
    val label
        get() = when (kind) {
            Kind.SPEAKER -> tr("फ़ोन का स्पीकर", "Phone speaker")
            Kind.WIRED -> tr("तार वाला ईयरफ़ोन", "Wired earphones")
            else -> name
        }
    val key get() = kind.name + "|" + name
}

/** How the engine reaches other apps' sound. */
enum class Reach { AUTO, WHOLE_PHONE, PER_APP }

data class Profile(
    val on: Boolean = true,
    val gear: Gear = Gear.OTHER,
    val gearChosen: Boolean = false,
    val style: Style = Style.FUN,
    val tunes: Map<Style, Tune> = emptyMap(),
    val busMode: Boolean = false,
    val quietBass: Boolean = true,
    val louder: Boolean = false,
    val balance: Float = 0f,
    val space: Boolean = false,
    val spaceAmount: Float = 0.7f,
    val room: Room = Room.THEATRE,
    /** Ear size against the measured listener. */
    val ear: Float = 1f,
    /** The "Mine" that the latest ear test replaced. */
    val pastMine: Tune? = null,
    val reach: Reach = Reach.AUTO,
    /** null until the listener has run the "does it work" check on this output. */
    val verified: Boolean? = null
) {
    /** Settings of the tuning in use; every tuning keeps its own. */
    val tune get() = tunes[style] ?: Tune()

    fun tuned(change: (Tune) -> Tune) = copy(tunes = tunes + (style to change(tune)))

    fun toJson(): JSONObject = JSONObject()
        .put("on", on).put("gear", gear.name).put("gearChosen", gearChosen).put("style", style.name)
        .put("tunes", JSONObject().also { all -> tunes.forEach { (s, t) -> all.put(s.name, write(t)) } })
        .put("bus", busMode).put("quiet", quietBass).put("louder", louder)
        .put("space", space).put("spaceAmount", spaceAmount.toDouble()).put("room", room.name).put("ear", ear.toDouble())
        .put("balance", balance.toDouble()).put("reach", reach.name)
        .also { if (verified != null) it.put("verified", verified) }
        .also { if (pastMine != null) it.put("pastMine", write(pastMine)) }

    companion object {
        private fun write(t: Tune) = JSONObject()
            .put("strength", t.strength.toDouble())
            .put("bass", t.taste.bass.toDouble()).put("warmth", t.taste.warmth.toDouble())
            .put("vocal", t.taste.vocal.toDouble()).put("sparkle", t.taste.sparkle.toDouble())
            .put("eq", JSONArray(t.eq.map { it.toDouble() }))
            .also { if (t.base != null) it.put("base", t.base.name) }

        private fun read(o: JSONObject): Tune {
            fun f(k: String, v: Float) = o.optDouble(k, v.toDouble()).toFloat()
            val e = o.optJSONArray("eq")
            return Tune(
                f("strength", 1f),
                Taste(f("bass", 0f), f("warmth", 0f), f("vocal", 0f), f("sparkle", 0f)),
                List(10) { e?.optDouble(it, 0.0)?.toFloat() ?: 0f },
                Style.values().firstOrNull { it.name == o.optString("base") }
            )
        }

        fun fromJson(o: JSONObject): Profile {
            val d = Profile()
            val all = o.optJSONObject("tunes")
            // Version 1.0 had one shared set of sliders. They become "Mine", as they were heard
            // over the untuned sound, and the ready-made tunings start fresh.
            val tunes = if (all == null) mapOf(Style.MINE to read(o).copy(strength = 1f))
            else Style.values().filter { all.has(it.name) }.associateWith { read(all.getJSONObject(it.name)) }
            return Profile(
                on = o.optBoolean("on", d.on),
                gear = Gear.values().firstOrNull { it.name == o.optString("gear") } ?: d.gear,
                gearChosen = o.optBoolean("gearChosen"),
                style = if (o.optString("style") == "FLAT") Style.MINE
                else Style.values().firstOrNull { it.name == o.optString("style") } ?: d.style,
                tunes = tunes,
                busMode = o.optBoolean("bus"),
                quietBass = o.optBoolean("quiet", true),
                louder = o.optBoolean("louder"),
                balance = o.optDouble("balance", 0.0).toFloat(),
                space = o.optBoolean("space"),
                spaceAmount = o.optDouble("spaceAmount", 0.7).toFloat(),
                room = Room.values().firstOrNull { it.name == o.optString("room") } ?: d.room,
                ear = o.optDouble("ear", 1.0).toFloat(),
                pastMine = o.optJSONObject("pastMine")?.let(::read),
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
            .takeUnless { it.isNullOrEmpty() } ?: kind.name
    }
}
