package com.sumitbagvar.purebit.ui

import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sumitbagvar.purebit.dsp.Gear
import com.sumitbagvar.purebit.dsp.Style
import com.sumitbagvar.purebit.dsp.Taste
import com.sumitbagvar.purebit.engine.EarTuner
import com.sumitbagvar.purebit.engine.Engine
import com.sumitbagvar.purebit.engine.EngineService
import com.sumitbagvar.purebit.engine.Kind
import com.sumitbagvar.purebit.engine.Listening
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun SoundScreen(go: (Page) -> Unit) {
    val context = LocalContext.current
    val s by Engine.state.collectAsState()
    val reach by EngineService.reach.collectAsState()
    val p = s.profile
    val gains = remember(p, s.volume) { Engine.curve(p) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(if (s.active) "आवाज़ सँवर रही है" else "साउंड इंजन बंद है", style = Type.Hero)
                Text(s.output.name + " · " + s.output.kind.label, color = Tone.Mist)
            }
            Toggle(s.active, { Engine.setMaster(it) })
        }

        if (!p.gearChosen && s.output.kind != Kind.SPEAKER) GearPicker()

        Panel {
            CurveView(gains, Modifier.fillMaxWidth().height(170.dp), active = s.active)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (style in Style.values()) Chip(style.label, p.style == style, Modifier.weight(1f)) {
                    Engine.edit { it.copy(style = style) }
                }
            }
            Text(
                p.style.hint, Modifier.padding(top = 8.dp).fillMaxWidth(), style = Type.Small,
                color = Tone.Mist, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            HoldToCompare(s.active)
        }

        if (s.active && p.verified == null) Notice("पहली बार? देख लें कि आवाज़ सच में बदल रही है।", "जाँचें", calm = true) { go(Page.Reach) }
        if (s.active && (p.verified == false || reach.failed)) Notice("इस ईयरफ़ोन पर असर नहीं पहुँच रहा।", "ठीक करें") { go(Page.Reach) }
        if (remember { waveletInstalled(context) }) Notice("Wavelet भी फ़ोन में है। उसे बंद रखें, वरना असर दोहरा होगा।")

        Panel {
            Text("अपनी पसंद", style = Type.Title)
            Spacer(Modifier.height(10.dp))
            fun taste(f: (Taste) -> Taste) = Engine.edit { it.copy(taste = f(it.taste)) }
            LevelSlider("बेस", p.taste.bass, -6f, 6f, 0.5f, signed(p.taste.bass)) { v -> taste { it.copy(bass = v) } }
            LevelSlider("गर्माहट", p.taste.warmth, -6f, 6f, 0.5f, signed(p.taste.warmth)) { v -> taste { it.copy(warmth = v) } }
            LevelSlider("गायक की आवाज़", p.taste.vocal, -6f, 6f, 0.5f, signed(p.taste.vocal)) { v -> taste { it.copy(vocal = v) } }
            LevelSlider("चमक", p.taste.sparkle, -6f, 6f, 0.5f, signed(p.taste.sparkle)) { v -> taste { it.copy(sparkle = v) } }
            if (p.style != Style.FLAT) LevelSlider(
                "ट्यूनिंग का असर", p.strength, 0f, 1.5f, 0.05f, "${(p.strength * 100).roundToInt()}%"
            ) { v -> Engine.edit { it.copy(strength = v) } }
            Spacer(Modifier.height(6.dp))
            BigButton("कान से चुनकर ट्यून करें", Modifier.fillMaxWidth(), Icons.EarHearing) { go(Page.EarTest) }
        }

        Panel {
            SwitchRow("बस मोड", "शोर में दबने वाले धीमे हिस्से भी सुनाई देंगे", p.busMode) { v -> Engine.edit { it.copy(busMode = v) } }
            SwitchRow("धीमी आवाज़ पर भी भरा बेस", "वॉल्यूम कम होते ही बेस खुद बढ़ेगा", p.quietBass) { v -> Engine.edit { it.copy(quietBass = v) } }
            SwitchRow("थोड़ी तेज़ आवाज़", "बहुत तेज़ हिस्से हल्के दब सकते हैं", p.louder) { v -> Engine.edit { it.copy(louder = v) } }
        }

        Panel {
            LinkRow(Icons.Equalizer, "बारीक EQ", if (p.eq.any { it != 0f }) "आपके बदलाव लगे हैं" else "10 बैंड, उँगली से खींचें") { go(Page.Eq) }
            LinkRow(Icons.Headphones, "ईयरफ़ोन और असर", if (s.output.kind == Kind.SPEAKER) "फ़ोन का स्पीकर" else p.gear.label.takeIf { p.gearChosen } ?: "अभी चुना नहीं") { go(Page.Reach) }
            LinkRow(Icons.SineWave, "आवाज़ का रास्ता", "फ़ाइल से कान तक क्या हो रहा है") { go(Page.Path) }
        }
    }
}

@Composable
private fun GearPicker() = Panel {
    Text("कौन-सा ईयरफ़ोन लगा है?", style = Type.Title)
    Text("ट्यूनिंग इसी के हिसाब से बनेगी।", color = Tone.Mist)
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (g in Gear.values()) BigButton(g.label, Modifier.fillMaxWidth(), quiet = true) {
            Engine.edit { it.copy(gear = g, gearChosen = true) }
        }
    }
}

@Composable
private fun HoldToCompare(enabled: Boolean) {
    var held by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (held) Engine.listen(Listening.Tuned) } }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp))
            .background(if (held) Tone.Teal else Tone.Lifted)
            .semantics {
                role = Role.Button
                onClick("असली और सँवरी आवाज़ बदलें") {
                    held = !held
                    Engine.listen(if (held) Listening.Original else Listening.Tuned)
                    true
                }
            }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures(onPress = {
                    held = true
                    Engine.listen(Listening.Original)
                    tryAwaitRelease()
                    held = false
                    Engine.listen(Listening.Tuned)
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (held) "यह असली आवाज़ है" else "दबाकर रखें: असली आवाज़ सुनें",
            style = Type.Item, color = if (held) Tone.Ink else if (enabled) Tone.Cream else Tone.Mist
        )
    }
}

fun waveletInstalled(c: android.content.Context) =
    runCatching { c.packageManager.getPackageInfo("com.pittvandewitt.wavelet", 0) }.isSuccess

@Composable
fun EqScreen(back: () -> Unit) {
    val s by Engine.state.collectAsState()
    val p = s.profile
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar("बारीक EQ", back) {
            if (p.eq.any { it != 0f }) Chip("सब शून्य", false) { Engine.edit { it.copy(eq = List(10) { 0f }) } }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Panel {
                CurveView(
                    remember(p, s.volume) { Engine.curve(p) }, Modifier.fillMaxWidth().height(320.dp), s.active, p.eq
                ) { i, v -> Engine.edit { it.copy(eq = it.eq.toMutableList().apply { this[i] = v }) } }
            }
            Text(
                "बिंदी को ऊपर-नीचे खींचें। सुनहरी लाइन पूरी आवाज़ का असर दिखाती है, इसमें आपकी ट्यूनिंग भी जुड़ी है।",
                color = Tone.Mist
            )
            HoldToCompare(s.active)
            Panel {
                LevelSlider(
                    "बायाँ / दायाँ", s.profile.balance, -0.5f, 0.5f, 0.05f,
                    if (p.balance == 0f) "बराबर" else if (p.balance < 0) "बायाँ ज़्यादा" else "दायाँ ज़्यादा"
                ) { v -> Engine.edit { it.copy(balance = v) } }
            }
        }
    }
}

@Composable
fun EarTestScreen(back: () -> Unit) {
    val context = LocalContext.current
    val start = remember { Engine.state.value.profile.taste }
    var tuner by remember { mutableStateOf(EarTuner(start)) }
    var round by remember { mutableIntStateOf(0) }
    var playA by remember { mutableStateOf(true) }
    var music by remember { mutableStateOf(true) }
    val s by Engine.state.collectAsState()
    val finished = round >= EarTuner.ROUNDS

    LaunchedEffect(round, playA, tuner) {
        if (finished) Engine.edit { it.copy(taste = tuner.taste) }
        Engine.listen(if (finished) Listening.Tuned else Listening.Compare(tuner.a, tuner.b, playA))
    }
    LaunchedEffect(Unit) {
        while (true) {
            music = context.getSystemService(AudioManager::class.java).isMusicActive
            delay(700)
        }
    }
    DisposableEffect(Unit) { onDispose { Engine.listen(Listening.Tuned) } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar("कान से ट्यूनिंग", back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (finished) {
                Text("हो गया, यह आपकी आवाज़ है", style = Type.Hero)
                Text("${s.output.name} जुड़ते ही यही ट्यूनिंग अपने आप लगेगी।", color = Tone.Mist)
                Panel {
                    CurveView(Engine.curve(s.profile), Modifier.fillMaxWidth().height(190.dp))
                }
                HoldToCompare(s.active)
                BigButton("ठीक है", Modifier.fillMaxWidth(), Icons.Check, onClick = back)
                BigButton("फिर से करें", Modifier.fillMaxWidth(), quiet = true) {
                    tuner = EarTuner(Taste())
                    round = 0
                    playA = true
                }
                if (s.profile.taste != start) BigButton("पहले जैसा कर दें", Modifier.fillMaxWidth(), quiet = true) {
                    Engine.edit { it.copy(taste = start) }
                }
                return@Column
            }
            Text("कौन-सी ज़्यादा अच्छी लगी?", style = Type.Hero)
            Text("किसी भी ऐप में अपना जाना-पहचाना गाना चलाएँ। दोनों बराबर तेज़ हैं, बस आवाज़ का मिज़ाज अलग है।", color = Tone.Mist)
            if (!s.active) Notice("साउंड इंजन बंद है।", "चालू करें") { Engine.setMaster(true) }
            else if (!music) Notice("अभी कोई गाना नहीं चल रहा। पहले गाना चलाएँ।")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (side in listOf(true, false)) Box(
                    Modifier.weight(1f).height(150.dp).clip(RoundedCornerShape(24.dp))
                        .background(if (playA == side) Tone.Teal else Tone.Raised)
                        .semantics {
                            role = Role.RadioButton
                            onClick { playA = side; true }
                        }
                        .pointerInput(Unit) { detectTapGestures { playA = side } },
                    contentAlignment = Alignment.Center
                ) {
                    val ink = if (playA == side) Tone.Ink else Tone.Cream
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (side) "A" else "B", style = Type.Hero.copy(fontSize = Type.Hero.fontSize * 1.6f, lineHeight = Type.Hero.lineHeight * 1.5f), color = ink)
                        Text(if (playA == side) "अभी यही सुन रहे हैं" else "सुनने के लिए दबाएँ", style = Type.Small, color = ink)
                    }
                }
            }
            fun choose(p: EarTuner.Pick) {
                tuner.choose(p)
                playA = true
                round = tuner.round
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("A अच्छी", Modifier.weight(1f)) { choose(EarTuner.Pick.A) }
                BigButton("B अच्छी", Modifier.weight(1f)) { choose(EarTuner.Pick.B) }
            }
            BigButton("फ़र्क़ नहीं लगा", Modifier.fillMaxWidth(), quiet = true) { choose(EarTuner.Pick.SAME) }
            Text("${round + 1} / ${EarTuner.ROUNDS}", Modifier.fillMaxWidth(), color = Tone.Mist, textAlign = TextAlign.Center)
        }
    }
}
