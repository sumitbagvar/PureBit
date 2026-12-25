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
import com.sumitbagvar.purebit.data.Lang
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.dsp.Gear
import com.sumitbagvar.purebit.dsp.Room
import com.sumitbagvar.purebit.dsp.Style
import com.sumitbagvar.purebit.dsp.Taste
import com.sumitbagvar.purebit.engine.EarTuner
import com.sumitbagvar.purebit.engine.Engine
import com.sumitbagvar.purebit.engine.EngineService
import com.sumitbagvar.purebit.engine.EverywhereService
import com.sumitbagvar.purebit.engine.Kind
import com.sumitbagvar.purebit.engine.Listening
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun SoundScreen(go: (Page) -> Unit) {
    val context = LocalContext.current
    val s by Engine.state.collectAsState()
    val reach by EngineService.reach.collectAsState()
    val everywhere by EverywhereService.state.collectAsState()
    val p = s.profile
    val gains = remember(p, s.volume) { Engine.curve(p) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(if (s.active) tr("आवाज़ सँवर रही है", "Your sound is tuned") else tr("साउंड इंजन बंद है", "Sound engine is off"), style = Type.Hero)
                Text(s.output.label + " · " + s.output.kind.label, color = Tone.Mist)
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

        if (s.active && p.verified == null) Notice(tr("पहली बार? देख लें कि आवाज़ सच में बदल रही है।", "First time? Check that the sound really changes."), tr("जाँचें", "Check"), calm = true) { go(Page.Reach) }
        if (s.active && (p.verified == false || reach.failed)) Notice(tr("इस ईयरफ़ोन पर असर नहीं पहुँच रहा।", "The effect is not reaching these earphones."), tr("ठीक करें", "Fix")) { go(Page.Reach) }
        if (remember { waveletInstalled(context) }) Notice(tr("Wavelet भी फ़ोन में है। उसे बंद रखें, वरना असर दोहरा होगा।", "Wavelet is also installed. Keep it off, or the effect will be doubled."))

        Panel {
            Text(tr("अपनी पसंद", "Your taste"), style = Type.Title)
            Spacer(Modifier.height(10.dp))
            Text(
                if (p.style == Style.MINE && p.tune.taste == Taste() && p.tune.base == null) tr("यहाँ अभी कुछ नहीं है। कान से चुनकर ट्यून करें, या स्लाइडर हिलाएँ।", "Nothing here yet. Tune by ear, or move the sliders.")
                else tr("ये सिर्फ़ \"${p.style.label}\" पर लगते हैं। हर ट्यूनिंग की अपनी सेटिंग है।", "These apply only to \"${p.style.label}\". Every tuning keeps its own."),
                style = Type.Small, color = Tone.Mist
            )
            Spacer(Modifier.height(8.dp))
            fun taste(f: (Taste) -> Taste) = Engine.edit { it.tuned { t -> t.copy(taste = f(t.taste)) } }
            LevelSlider(tr("बेस", "Bass"), p.tune.taste.bass, -6f, 6f, 0.5f, signed(p.tune.taste.bass)) { v -> taste { it.copy(bass = v) } }
            LevelSlider(tr("गर्माहट", "Warmth"), p.tune.taste.warmth, -6f, 6f, 0.5f, signed(p.tune.taste.warmth)) { v -> taste { it.copy(warmth = v) } }
            LevelSlider(tr("गायक की आवाज़", "Vocals"), p.tune.taste.vocal, -6f, 6f, 0.5f, signed(p.tune.taste.vocal)) { v -> taste { it.copy(vocal = v) } }
            LevelSlider(tr("चमक", "Sparkle"), p.tune.taste.sparkle, -6f, 6f, 0.5f, signed(p.tune.taste.sparkle)) { v -> taste { it.copy(sparkle = v) } }
            if (p.style != Style.MINE || p.tune.base != null) LevelSlider(
                tr("ट्यूनिंग का असर", "Tuning strength"), p.tune.strength, 0f, 1.5f, 0.05f, "${(p.tune.strength * 100).roundToInt()}%"
            ) { v -> Engine.edit { it.tuned { t -> t.copy(strength = v) } } }
            Spacer(Modifier.height(6.dp))
            BigButton(tr("कान से चुनकर ट्यून करें", "Tune by ear"), Modifier.fillMaxWidth(), Icons.EarHearing) { go(Page.EarTest) }
            if (p.style == Style.MINE && p.pastMine != null) {
                Spacer(Modifier.height(8.dp))
                BigButton(tr("पिछली \"मेरी\" लगाएँ", "Use the previous \"Mine\""), Modifier.fillMaxWidth(), quiet = true) {
                    Engine.edit { it.copy(pastMine = it.tune).tuned { _ -> it.pastMine ?: it.tune } }
                }
            }
        }

        Panel {
            SwitchRow(tr("3D आवाज़", "3D sound"), tr("साज़ आपके चारों तरफ़, गायक सामने", "Instruments all around you, singer in front"), p.space) { v ->
                Engine.edit { it.copy(space = v) }
            }
            if (p.space) {
                Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((r, name) in listOf(
                        Room.STUDIO to tr("स्टूडियो", "Studio"), Room.THEATRE to tr("थिएटर", "Theatre"), Room.CONCERT to tr("कॉन्सर्ट", "Concert")
                    )) Chip(name, p.room == r, Modifier.weight(1f)) { Engine.edit { it.copy(room = r) } }
                }
                LevelSlider(tr("घेराव", "Immersion"), p.spaceAmount, 0.1f, 1f, 0.05f, "${(p.spaceAmount * 100).roundToInt()}%") { v ->
                    Engine.edit { it.copy(spaceAmount = v) }
                }
                LevelSlider(
                    tr("कान का नाप", "Ear size"), p.ear, 0.84f, 1.16f, 0.04f,
                    if (p.ear < 0.98f) tr("छोटा", "Smaller") else if (p.ear > 1.02f) tr("बड़ा", "Larger") else tr("सामान्य", "Average")
                ) { v -> Engine.edit { it.copy(ear = v) } }
                Text(
                    tr("कान का नाप धीरे-धीरे बदलें और वहाँ रुकें जहाँ आवाज़ सिर से सबसे बाहर लगे।", "Move ear size slowly and stop where the sound feels furthest outside your head."),
                    style = Type.Small, color = Tone.Mist
                )
            }
            Spacer(Modifier.height(4.dp))
            LinkRow(
                Icons.Headphones, tr("सभी ऐप में 3D", "3D in all apps"),
                if (everywhere.running) tr("चालू है", "On") else tr("Amazon Music, YouTube और बाकी ऐप", "Amazon Music, YouTube and others")
            ) { go(Page.Everywhere) }
        }

        Panel {
            SwitchRow(tr("बस मोड", "Bus mode"), tr("शोर में दबने वाले धीमे हिस्से भी सुनाई देंगे", "Quiet parts stay audible over road noise"), p.busMode) { v -> Engine.edit { it.copy(busMode = v) } }
            SwitchRow(tr("धीमी आवाज़ पर भी भरा बेस", "Full bass at low volume"), tr("वॉल्यूम कम होते ही बेस खुद बढ़ेगा", "Bass rises by itself as you turn down"), p.quietBass) { v -> Engine.edit { it.copy(quietBass = v) } }
            SwitchRow(tr("थोड़ी तेज़ आवाज़", "A little louder"), tr("बहुत तेज़ हिस्से हल्के दब सकते हैं", "The loudest parts may be held back slightly"), p.louder) { v -> Engine.edit { it.copy(louder = v) } }
        }

        Panel {
            LinkRow(Icons.Equalizer, tr("बारीक EQ", "Fine EQ"), if (p.tune.eq.any { it != 0f }) tr("आपके बदलाव लगे हैं", "Your changes are on") else tr("10 बैंड, उँगली से खींचें", "10 bands, drag with a finger")) { go(Page.Eq) }
            LinkRow(Icons.Headphones, tr("ईयरफ़ोन और असर", "Earphones and reach"), if (s.output.kind == Kind.SPEAKER) tr("फ़ोन का स्पीकर", "Phone speaker") else p.gear.label.takeIf { p.gearChosen } ?: tr("अभी चुना नहीं", "Not chosen yet")) { go(Page.Reach) }
            LinkRow(Icons.SineWave, tr("आवाज़ का रास्ता", "Signal path"), tr("फ़ाइल से कान तक क्या हो रहा है", "What happens from file to ear")) { go(Page.Path) }
        }

        Panel {
            Text("भाषा / Language", style = Type.Title)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((en, name) in listOf(false to "हिंदी", true to "English")) Chip(name, Lang.english == en, Modifier.weight(1f)) {
                    Lang.use(en)
                    Library.refresh()
                    EngineService.sync(context)
                }
            }
        }
    }
}

@Composable
private fun GearPicker() = Panel {
    Text(tr("कौन-सा ईयरफ़ोन लगा है?", "Which earphones are these?"), style = Type.Title)
    Text(tr("ट्यूनिंग इसी के हिसाब से बनेगी।", "The tuning is built around them."), color = Tone.Mist)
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
                onClick(tr("असली और सँवरी आवाज़ बदलें", "Switch between original and tuned")) {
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
            if (held) tr("यह असली आवाज़ है", "This is the original") else tr("दबाकर रखें: असली आवाज़ सुनें", "Hold to hear the original"),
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
        TopBar(tr("बारीक EQ", "Fine EQ"), back) {
            if (p.tune.eq.any { it != 0f }) Chip(tr("सब शून्य", "Reset all"), false) { Engine.edit { it.tuned { t -> t.copy(eq = List(10) { 0f }) } } }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Panel {
                CurveView(
                    remember(p, s.volume) { Engine.curve(p) }, Modifier.fillMaxWidth().height(320.dp), s.active, p.tune.eq
                ) { i, v -> Engine.edit { it.tuned { t -> t.copy(eq = t.eq.toMutableList().apply { this[i] = v }) } } }
            }
            Text(
                tr("बिंदी को ऊपर-नीचे खींचें। सुनहरी लाइन पूरी आवाज़ का असर दिखाती है, इसमें आपकी ट्यूनिंग भी जुड़ी है।", "Drag the dots up or down. The golden line shows the complete result, including your tuning."),
                color = Tone.Mist
            )
            HoldToCompare(s.active)
            Panel {
                LevelSlider(
                    tr("बायाँ / दायाँ", "Left / right"), s.profile.balance, -0.5f, 0.5f, 0.05f,
                    if (p.balance == 0f) tr("बराबर", "Even") else if (p.balance < 0) tr("बायाँ ज़्यादा", "More left") else tr("दायाँ ज़्यादा", "More right")
                ) { v -> Engine.edit { it.copy(balance = v) } }
            }
        }
    }
}

@Composable
fun EarTestScreen(back: () -> Unit) {
    val context = LocalContext.current
    val first = remember { Engine.state.value.profile }
    // Grows from whatever is playing now and is saved as "Mine"; the tuning it began from stays as it was.
    val seed = remember {
        if (first.style == Style.MINE) first.tune else first.tune.copy(base = first.style)
    }
    var tuner by remember { mutableStateOf(EarTuner(seed.taste)) }
    var round by remember { mutableIntStateOf(0) }
    var playA by remember { mutableStateOf(true) }
    var music by remember { mutableStateOf(true) }
    val s by Engine.state.collectAsState()
    val finished = round >= EarTuner.ROUNDS

    LaunchedEffect(round, playA, tuner) {
        if (finished) Engine.edit {
            it.copy(style = Style.MINE, pastMine = first.tunes[Style.MINE] ?: it.pastMine).tuned { seed.copy(taste = tuner.taste) }
        }
        Engine.listen(if (finished) Listening.Tuned else Listening.Compare(seed.copy(taste = tuner.a), seed.copy(taste = tuner.b), playA))
    }
    LaunchedEffect(Unit) {
        while (true) {
            music = context.getSystemService(AudioManager::class.java).isMusicActive
            delay(700)
        }
    }
    DisposableEffect(Unit) { onDispose { Engine.listen(Listening.Tuned) } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(tr("कान से ट्यूनिंग", "Tune by ear"), back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (finished) {
                Text(tr("हो गया, यह आपकी आवाज़ है", "Done, this is your sound"), style = Type.Hero)
                Text(tr("${s.output.label}: यह \"मेरी\" नाम से सेव हो गई है।", "Saved as \"Mine\" for ${s.output.label}."), color = Tone.Mist)
                Panel {
                    CurveView(Engine.curve(s.profile), Modifier.fillMaxWidth().height(190.dp))
                }
                HoldToCompare(s.active)
                BigButton(tr("ठीक है", "Done"), Modifier.fillMaxWidth(), Icons.Check, onClick = back)
                BigButton(tr("फिर से करें", "Do it again"), Modifier.fillMaxWidth(), quiet = true) {
                    tuner = EarTuner(Taste())
                    round = 0
                    playA = true
                }
                BigButton(tr("पहले जैसा कर दें", "Put it back as before"), Modifier.fillMaxWidth(), quiet = true) {
                    Engine.edit { it.copy(style = first.style, tunes = first.tunes, pastMine = first.pastMine) }
                    back()
                }
                return@Column
            }
            Text(tr("कौन-सी ज़्यादा अच्छी लगी?", "Which one sounds better?"), style = Type.Hero)
            Text(tr("किसी भी ऐप में अपना जाना-पहचाना गाना चलाएँ। दोनों बराबर तेज़ हैं, बस आवाज़ का मिज़ाज अलग है।", "Play a song you know well in any app. Both are equally loud, only the character differs."), color = Tone.Mist)
            if (!s.active) Notice(tr("साउंड इंजन बंद है।", "The sound engine is off."), tr("चालू करें", "Turn on")) { Engine.setMaster(true) }
            else if (!music) Notice(tr("अभी कोई गाना नहीं चल रहा। पहले गाना चलाएँ।", "Nothing is playing. Start a song first."))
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
                        Text(if (playA == side) tr("अभी यही सुन रहे हैं", "Playing this one") else tr("सुनने के लिए दबाएँ", "Tap to listen"), style = Type.Small, color = ink)
                    }
                }
            }
            fun choose(p: EarTuner.Pick) {
                tuner.choose(p)
                playA = true
                round = tuner.round
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(tr("A अच्छी", "A is better"), Modifier.weight(1f)) { choose(EarTuner.Pick.A) }
                BigButton(tr("B अच्छी", "B is better"), Modifier.weight(1f)) { choose(EarTuner.Pick.B) }
            }
            BigButton(tr("फ़र्क़ नहीं लगा", "No difference"), Modifier.fillMaxWidth(), quiet = true) { choose(EarTuner.Pick.SAME) }
            Text("${round + 1} / ${EarTuner.ROUNDS}", Modifier.fillMaxWidth(), color = Tone.Mist, textAlign = TextAlign.Center)
        }
    }
}
