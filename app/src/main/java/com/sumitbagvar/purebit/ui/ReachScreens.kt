package com.sumitbagvar.purebit.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.Quality
import com.sumitbagvar.purebit.data.khz
import com.sumitbagvar.purebit.dsp.Gear
import com.sumitbagvar.purebit.engine.Engine
import com.sumitbagvar.purebit.engine.EngineService
import com.sumitbagvar.purebit.engine.Kind
import com.sumitbagvar.purebit.engine.Listening
import com.sumitbagvar.purebit.engine.Reach
import com.sumitbagvar.purebit.player.Match
import com.sumitbagvar.purebit.player.PlayerHub
import com.sumitbagvar.purebit.player.RateMatcher

private const val GRANT = "adb shell pm grant com.sumitbagvar.purebit android.permission.DUMP"

@Composable
fun ReachScreen(back: () -> Unit) {
    val context = LocalContext.current
    val s by Engine.state.collectAsState()
    val reach by EngineService.reach.collectAsState()
    val p = s.profile
    var asked by remember(s.output.key) { mutableStateOf(false) }
    val testing = s.listening is Listening.Muffled

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar("ईयरफ़ोन और असर", back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Panel {
                Text("क्या आवाज़ सच में बदल रही है?", style = Type.Title)
                Text(
                    "Amazon Music या YouTube में गाना चलाएँ, फिर यहाँ आकर नीचे दबाएँ। 4 सेकंड तक आवाज़ ऐसी होनी चाहिए जैसे दीवार के पीछे से आ रही हो।",
                    color = Tone.Mist
                )
                Spacer(Modifier.height(14.dp))
                BigButton(if (testing) "अभी सुनिए…" else "असर जाँचें", Modifier.fillMaxWidth(), Icons.EarHearing) {
                    if (!s.master) Engine.setMaster(true)
                    asked = true
                    Engine.muffleBriefly()
                }
                if (asked && !testing) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigButton("हाँ, बदली", Modifier.weight(1f), quiet = true) {
                            Engine.edit { it.copy(verified = true) }
                            asked = false
                        }
                        BigButton("नहीं बदली", Modifier.weight(1f), quiet = true) {
                            Engine.edit {
                                val next = if (it.reach == Reach.PER_APP) Reach.WHOLE_PHONE else Reach.PER_APP
                                it.copy(verified = false, reach = next)
                            }
                            asked = false
                        }
                    }
                }
                when (p.verified) {
                    true -> Text("इस ईयरफ़ोन पर असर पक्का है।", Modifier.padding(top = 12.dp), color = Tone.Teal)
                    false -> Text(
                        "तरीका बदल दिया है। गाना बंद करके फिर चलाएँ और दोबारा जाँचें। तब भी न हो, तो नीचे कंप्यूटर वाला तरीका अपनाएँ।",
                        Modifier.padding(top = 12.dp), color = Tone.Coral
                    )
                    null -> {}
                }
            }

            if (s.output.kind != Kind.SPEAKER) Panel {
                Text("ईयरफ़ोन", style = Type.Title)
                Text(s.output.name, color = Tone.Mist)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (g in Gear.values()) Chip(g.label, p.gear == g && p.gearChosen, Modifier.fillMaxWidth()) {
                        Engine.edit { it.copy(gear = g, gearChosen = true) }
                    }
                }
            }

            Panel {
                Text("असर कहाँ लगे", style = Type.Title)
                Text(
                    when {
                        !reach.running -> "इंजन अभी बंद है।"
                        reach.failed -> "फ़ोन ने पूरे फ़ोन वाला तरीका नहीं माना।"
                        0 in reach.sessions -> "अभी पूरे फ़ोन पर लगा है।"
                        reach.sessions.isNotEmpty() -> "अभी ${reach.sessions.size} ऐप पर लगा है।"
                        else -> "गाना चलते ही लग जाएगा।"
                    }, color = Tone.Mist
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((r, t) in listOf(Reach.AUTO to "अपने आप", Reach.WHOLE_PHONE to "पूरा फ़ोन", Reach.PER_APP to "हर ऐप अलग")) {
                        Chip(t, p.reach == r, Modifier.fillMaxWidth()) { Engine.edit { it.copy(reach = r, verified = null) } }
                    }
                }
            }

            Panel {
                Text("बैकग्राउंड में चलता रहे", style = Type.Title)
                val power = context.getSystemService(PowerManager::class.java)
                val free = power.isIgnoringBatteryOptimizations(context.packageName)
                Text(
                    if (free) "बैटरी की रोक हटी हुई है। iQOO में ऑटो-स्टार्ट भी चालू रखें।"
                    else "फ़ोन बैटरी बचाने के लिए इंजन बंद कर सकता है। यह रोक हटा दें।",
                    color = Tone.Mist
                )
                Spacer(Modifier.height(12.dp))
                BigButton(if (free) "ऐप की सेटिंग खोलें" else "बैटरी की रोक हटाएँ", Modifier.fillMaxWidth(), quiet = true) {
                    val detail = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                    val i = if (free) detail else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    runCatching { context.startActivity(i) }.onFailure { runCatching { context.startActivity(detail) } }
                }
            }

            Panel {
                val granted = context.checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED
                Text("कंप्यूटर वाला तरीका", style = Type.Title)
                Text(
                    if (granted) "अनुमति मिल चुकी है। इंजन हर चलते गाने को खुद पकड़ लेगा।"
                    else "ऊपर के दोनों तरीके न चलें, तभी यह करें। फ़ोन को USB debugging के साथ कंप्यूटर से जोड़कर एक बार यह कमांड चलानी है। इससे ऐप देख पाता है कि कौन-सा ऐप आवाज़ चला रहा है।",
                    color = Tone.Mist
                )
                if (!granted) {
                    Spacer(Modifier.height(10.dp))
                    Text(GRANT, style = Type.Digits, color = Tone.Brass)
                    Spacer(Modifier.height(10.dp))
                    BigButton("कमांड कॉपी करें", Modifier.fillMaxWidth(), quiet = true) {
                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("adb", GRANT))
                    }
                }
            }
        }
    }
}

@Composable
fun PathScreen(back: () -> Unit) {
    val s by Engine.state.collectAsState()
    val spec by Engine.spec.collectAsState()
    val player by PlayerHub.state.collectAsState()
    val path by RateMatcher.path.collectAsState()
    val track = player.track
    val q by produceState<Quality?>(null, track?.id) { value = track?.let { Library.quality(it) } }
    LaunchedEffect(Unit) { Engine.refreshOutput() }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar("आवाज़ का रास्ता", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            if (track == null || path.sourceHz == 0) {
                Text("PureBit में कोई गाना चलाएँ, तब पूरा रास्ता दिखेगा। दूसरे ऐप की फ़ाइल की जानकारी Android नहीं देता।", color = Tone.Mist)
                Spacer(Modifier.height(20.dp))
            } else {
                val bits = q?.bits?.takeIf { it > 0 }?.let { "$it-bit · " }.orEmpty()
                Stop(track.format + " फ़ाइल", bits + khz(path.sourceHz) + " kHz", track.title, true)
                Stop(
                    "PureBit", if (spec.active) "64-bit में ट्यूनिंग, 32-bit में आगे" else "कोई बदलाव नहीं, 32-bit में आगे",
                    if (spec.active) "ट्यूनिंग चालू: ${s.profile.style.label}" else "साउंड इंजन बंद है", true
                )
                Stop(
                    "Android",
                    when (path.match) {
                        Match.MATCHED -> khz(path.outputHz) + " kHz, फ़ाइल जितना ही"
                        else -> if (path.outputHz > 0) "आम तौर पर " + khz(path.outputHz) + " kHz" else "rate पता नहीं"
                    },
                    when (path.match) {
                        Match.MATCHED -> "फ़ोन ने फ़ाइल वाला rate मान लिया है।"
                        Match.NO_USB -> "फ़ाइल वाला rate सिर्फ़ USB ईयरफ़ोन पर सेट होता है।"
                        Match.OLD_ANDROID -> "इसके लिए Android 14 या नया चाहिए।"
                        Match.UNSUPPORTED -> "यह ईयरफ़ोन इस rate का विकल्प नहीं देता, इसलिए Android rate बदलता है।"
                        Match.REFUSED -> "फ़ोन ने फ़ाइल वाला rate नहीं माना, इसलिए Android rate बदलता है।"
                        Match.UNKNOWN -> ""
                    }, path.match == Match.MATCHED
                )
            }
            Stop(s.output.name, s.output.kind.label, "वॉल्यूम ${(s.volume * 100).toInt()}%", true, last = true)
        }
    }
}

@Composable
private fun Stop(title: String, value: String, note: String, good: Boolean, last: Boolean = false) = Row {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(top = 7.dp).size(14.dp).clip(CircleShape).background(if (good) Tone.Teal else Tone.Coral))
        if (!last) Box(Modifier.width(2.dp).height(84.dp).background(Tone.Line))
    }
    Column(Modifier.padding(start = 16.dp, bottom = 12.dp)) {
        Text(title, style = Type.Title)
        Text(value, color = Tone.Brass)
        if (note.isNotEmpty()) Text(note, style = Type.Small, color = Tone.Mist)
    }
}
