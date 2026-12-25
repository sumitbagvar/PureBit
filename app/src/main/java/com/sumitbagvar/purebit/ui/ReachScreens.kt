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
import com.sumitbagvar.purebit.data.tr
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
        TopBar(tr("ईयरफ़ोन और असर", "Earphones and reach"), back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Panel {
                Text(tr("क्या आवाज़ सच में बदल रही है?", "Is the sound really changing?"), style = Type.Title)
                Text(
                    tr("Amazon Music या YouTube में गाना चलाएँ, फिर यहाँ आकर नीचे दबाएँ। 4 सेकंड तक आवाज़ ऐसी होनी चाहिए जैसे दीवार के पीछे से आ रही हो।", "Play a song in Amazon Music or YouTube, come back here and press the button. For 4 seconds it should sound as if it is behind a wall."),
                    color = Tone.Mist
                )
                Spacer(Modifier.height(14.dp))
                BigButton(if (testing) tr("अभी सुनिए…", "Listen now…") else tr("असर जाँचें", "Check the effect"), Modifier.fillMaxWidth(), Icons.EarHearing) {
                    if (!s.master) Engine.setMaster(true)
                    asked = true
                    Engine.muffleBriefly()
                }
                if (asked && !testing) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigButton(tr("हाँ, बदली", "Yes, it changed"), Modifier.weight(1f), quiet = true) {
                            Engine.edit { it.copy(verified = true) }
                            asked = false
                        }
                        BigButton(tr("नहीं बदली", "No change"), Modifier.weight(1f), quiet = true) {
                            Engine.edit {
                                val next = if (it.reach == Reach.PER_APP) Reach.WHOLE_PHONE else Reach.PER_APP
                                it.copy(verified = false, reach = next)
                            }
                            asked = false
                        }
                    }
                }
                when (p.verified) {
                    true -> Text(tr("इस ईयरफ़ोन पर असर पक्का है।", "Confirmed working on these earphones."), Modifier.padding(top = 12.dp), color = Tone.Teal)
                    false -> Text(
                        tr("तरीका बदल दिया है। गाना बंद करके फिर चलाएँ और दोबारा जाँचें। तब भी न हो, तो नीचे कंप्यूटर वाला तरीका अपनाएँ।", "Switched to another way. Stop the song, play it again and check once more. If it still fails, use the computer way below."),
                        Modifier.padding(top = 12.dp), color = Tone.Coral
                    )
                    null -> {}
                }
            }

            if (s.output.kind != Kind.SPEAKER) Panel {
                Text(tr("ईयरफ़ोन", "Earphones"), style = Type.Title)
                Text(s.output.label, color = Tone.Mist)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (g in Gear.values()) Chip(g.label, p.gear == g && p.gearChosen, Modifier.fillMaxWidth()) {
                        Engine.edit { it.copy(gear = g, gearChosen = true) }
                    }
                }
            }

            Panel {
                Text(tr("असर कहाँ लगे", "Where it applies"), style = Type.Title)
                Text(
                    when {
                        !reach.running -> tr("इंजन अभी बंद है।", "The engine is off.")
                        reach.failed -> tr("फ़ोन ने पूरे फ़ोन वाला तरीका नहीं माना।", "The phone refused the whole-phone way.")
                        0 in reach.sessions -> tr("अभी पूरे फ़ोन पर लगा है।", "Active on the whole phone now.")
                        reach.sessions.isNotEmpty() -> tr("अभी ${reach.sessions.size} ऐप पर लगा है।", "Active on ${reach.sessions.size} app(s) now.")
                        else -> tr("गाना चलते ही लग जाएगा।", "It will apply as soon as a song plays.")
                    }, color = Tone.Mist
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((r, t) in listOf(Reach.AUTO to tr("अपने आप", "Automatic"), Reach.WHOLE_PHONE to tr("पूरा फ़ोन", "Whole phone"), Reach.PER_APP to tr("हर ऐप अलग", "Each app separately"))) {
                        Chip(t, p.reach == r, Modifier.fillMaxWidth()) { Engine.edit { it.copy(reach = r, verified = null) } }
                    }
                }
            }

            Panel {
                Text(tr("बैकग्राउंड में चलता रहे", "Keep running in the background"), style = Type.Title)
                val power = context.getSystemService(PowerManager::class.java)
                val free = power.isIgnoringBatteryOptimizations(context.packageName)
                Text(
                    if (free) tr("बैटरी की रोक हटी हुई है। iQOO में ऑटो-स्टार्ट भी चालू रखें।", "The battery limit is off. On iQOO, keep auto-start on too.")
                    else tr("फ़ोन बैटरी बचाने के लिए इंजन बंद कर सकता है। यह रोक हटा दें।", "The phone may stop the engine to save battery. Remove that limit."),
                    color = Tone.Mist
                )
                Spacer(Modifier.height(12.dp))
                BigButton(if (free) tr("ऐप की सेटिंग खोलें", "Open app settings") else tr("बैटरी की रोक हटाएँ", "Remove battery limit"), Modifier.fillMaxWidth(), quiet = true) {
                    val detail = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                    val i = if (free) detail else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    runCatching { context.startActivity(i) }.onFailure { runCatching { context.startActivity(detail) } }
                }
            }

            Panel {
                val granted = context.checkSelfPermission(Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED
                Text(tr("कंप्यूटर वाला तरीका", "Using a computer"), style = Type.Title)
                Text(
                    if (granted) tr("अनुमति मिल चुकी है। इंजन हर चलते गाने को खुद पकड़ लेगा।", "Permission granted. The engine will catch every playing song by itself.")
                    else tr("ऊपर के दोनों तरीके न चलें, तभी यह करें। फ़ोन को USB debugging के साथ कंप्यूटर से जोड़कर एक बार यह कमांड चलानी है। इससे ऐप देख पाता है कि कौन-सा ऐप आवाज़ चला रहा है।", "Only if both ways above fail. Connect the phone to a computer with USB debugging and run this command once. It lets PureBit see which app is playing sound."),
                    color = Tone.Mist
                )
                if (!granted) {
                    Spacer(Modifier.height(10.dp))
                    Text(GRANT, style = Type.Digits, color = Tone.Brass)
                    Spacer(Modifier.height(10.dp))
                    BigButton(tr("कमांड कॉपी करें", "Copy command"), Modifier.fillMaxWidth(), quiet = true) {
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
        TopBar(tr("आवाज़ का रास्ता", "Signal path"), back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            if (track == null || path.sourceHz == 0) {
                Text(tr("PureBit में कोई गाना चलाएँ, तब पूरा रास्ता दिखेगा। दूसरे ऐप की फ़ाइल की जानकारी Android नहीं देता।", "Play a song in PureBit to see the whole path. Android does not share file details of other apps."), color = Tone.Mist)
                Spacer(Modifier.height(20.dp))
            } else {
                val bits = q?.bits?.takeIf { it > 0 }?.let { "$it-bit · " }.orEmpty()
                Stop(track.format + tr(" फ़ाइल", " file"), bits + khz(path.sourceHz) + " kHz", track.title, true)
                Stop(
                    "PureBit", if (spec.active) tr("64-bit में ट्यूनिंग, 32-bit में आगे", "Tuned in 64-bit, passed on in 32-bit") else tr("कोई बदलाव नहीं, 32-bit में आगे", "No change, passed on in 32-bit"),
                    if (spec.active) tr("ट्यूनिंग चालू: ${s.profile.style.label}", "Tuning on: ${s.profile.style.label}") + (if (spec.stage != null) " · 3D" else "") else tr("साउंड इंजन बंद है", "Sound engine is off"), true
                )
                Stop(
                    "Android",
                    when (path.match) {
                        Match.MATCHED -> khz(path.outputHz) + tr(" kHz, फ़ाइल जितना ही", " kHz, same as the file")
                        else -> if (path.outputHz > 0) tr("आम तौर पर ", "Usually ") + khz(path.outputHz) + " kHz" else tr("rate पता नहीं", "rate unknown")
                    },
                    when (path.match) {
                        Match.MATCHED -> tr("फ़ोन ने फ़ाइल वाला rate मान लिया है।", "The phone accepted the file's own rate.")
                        Match.NO_USB -> tr("फ़ाइल वाला rate सिर्फ़ USB ईयरफ़ोन पर सेट होता है।", "Matching the file's rate only works with USB earphones.")
                        Match.OLD_ANDROID -> tr("इसके लिए Android 14 या नया चाहिए।", "This needs Android 14 or newer.")
                        Match.UNSUPPORTED -> tr("यह ईयरफ़ोन इस rate का विकल्प नहीं देता, इसलिए Android rate बदलता है।", "These earphones do not offer this rate, so Android converts it.")
                        Match.REFUSED -> tr("फ़ोन ने फ़ाइल वाला rate नहीं माना, इसलिए Android rate बदलता है।", "The phone refused the file's rate, so Android converts it.")
                        Match.UNKNOWN -> ""
                    }, path.match == Match.MATCHED
                )
            }
            Stop(s.output.label, s.output.kind.label, tr("वॉल्यूम ${(s.volume * 100).toInt()}%", "Volume ${(s.volume * 100).toInt()}%"), true, last = true)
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
