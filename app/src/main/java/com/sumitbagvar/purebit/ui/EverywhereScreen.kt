package com.sumitbagvar.purebit.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.engine.Engine
import com.sumitbagvar.purebit.engine.EverywhereService
import com.sumitbagvar.purebit.engine.Hush
import com.sumitbagvar.purebit.engine.Problem
import com.sumitbagvar.purebit.engine.ShizukuGrant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EverywhereScreen(back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by EverywhereService.state.collectAsState()
    val engine by Engine.state.collectAsState()
    var advice by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableStateOf(ShizukuGrant.step(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            step = ShizukuGrant.step(context)
            delay(1500)
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == android.app.Activity.RESULT_OK && data != null) EverywhereService.start(context, data)
        else advice = tr("अनुमति के बिना दूसरे ऐप की आवाज़ नहीं मिल सकती।", "Without that permission other apps cannot be heard.")
    }

    fun consentNow() {
        val m = context.getSystemService(MediaProjectionManager::class.java)
        consent.launch(
            if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else m.createScreenCaptureIntent()
        )
    }

    val record = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) consentNow() else advice = tr("यह अनुमति ज़रूरी है। माइक इस्तेमाल नहीं होगा।", "This permission is required. The microphone is not used.")
    }

    fun begin() {
        advice = null
        if (!engine.active) Engine.setMaster(true)
        if (!engine.profile.space) Engine.edit { it.copy(space = true) }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) consentNow()
        else record.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** Moves to the next way of silencing the original and says what to do. */
    fun another() {
        val order = if (EverywhereService.hasShizukuGrant(context)) listOf(Hush.APPS, Hush.LANES, Hush.VOLUME) else listOf(Hush.LANES, Hush.VOLUME)
        val next = order[(order.indexOf(s.hush) + 1) % order.size]
        EverywhereService.stop(context)
        EverywhereService.remember(context, next)
        advice = if (next == order.first()) tr("सारे तरीके आज़मा लिए। नीचे Shizuku वाला तरीका सबसे पक्का है।", "All ways tried. The Shizuku way below is the most reliable.")
        else tr("तरीका बदल दिया। अब फिर से चालू करें।", "Switched to another way. Turn it on again.")
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        TopBar(tr("सभी ऐप में 3D", "3D in all apps"), back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (Build.VERSION.SDK_INT < 29) {
                Notice(tr("इसके लिए Android 10 या नया चाहिए।", "This needs Android 10 or newer."))
                return@Column
            }
            Panel {
                Text(
                    when {
                        !s.running -> tr("अभी बंद है", "Off right now")
                        s.hearing -> tr("ऐप की आवाज़ 3D में बज रही है", "The app is playing in 3D")
                        else -> tr("चालू है, गाना चलाएँ", "On. Play a song")
                    }, style = Type.Title
                )
                Text(
                    tr(
                        "दूसरे ऐप की आवाज़ PureBit से होकर बजेगी, आपकी ट्यूनिंग और 3D के साथ। Android इसे स्क्रीन रिकॉर्ड वाली अनुमति से देता है, पर PureBit न स्क्रीन लेता है, न माइक, न कुछ सेव करता है।",
                        "Other apps play through PureBit, with your tuning and 3D. Android offers this under the screen recording permission, but PureBit takes no picture, no microphone, and saves nothing."
                    ), color = Tone.Mist
                )
                Spacer(Modifier.height(14.dp))
                if (s.running) BigButton(tr("बंद करें", "Turn off"), Modifier.fillMaxWidth(), quiet = true) { EverywhereService.stop(context) }
                else BigButton(tr("चालू करें", "Turn on"), Modifier.fillMaxWidth(), Icons.Headphones) { begin() }
            }
            when (s.problem) {
                Problem.REFUSED -> Notice(tr("Android ने अनुमति नहीं दी। फिर से कोशिश करें।", "Android did not give permission. Try again."))
                Problem.NO_OUTPUT -> Notice(tr("यह फ़ोन इस तरीके से आवाज़ नहीं दे रहा।", "This phone does not provide sound this way."))
                null -> {}
            }
            advice?.let { Notice(it, calm = true) }

            if (s.running && s.hush == Hush.VOLUME) Panel {
                LevelSlider(tr("वॉल्यूम", "Volume"), s.volume.toFloat(), 0f, s.volumeTop.toFloat(), 1f, "${s.volume} / ${s.volumeTop}") { v ->
                    EverywhereService.loudness(v.toInt())
                }
                Text(
                    tr("इस तरीके में वॉल्यूम का ऊपर वाला बटन चलेगा, कम यहाँ से करें। बंद करते ही फ़ोन का वॉल्यूम वापस आ जाएगा।", "In this way the volume-up key works; turn down from here. The phone's own volume returns when you turn this off."),
                    style = Type.Small, color = Tone.Mist
                )
            }

            if (s.running) Panel {
                Text(tr("कैसा सुनाई दे रहा है?", "How does it sound?"), style = Type.Title)
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(tr("सब ठीक है", "All good"), Modifier.fillMaxWidth(), Icons.Check, quiet = true) {
                        EverywhereService.remember(context, s.hush)
                        advice = tr("बढ़िया। अगली बार यही तरीका लगेगा।", "Great. The same way will be used next time.")
                    }
                    BigButton(tr("आवाज़ बिल्कुल बंद हो गई", "No sound at all"), Modifier.fillMaxWidth(), quiet = true) { another() }
                    BigButton(tr("दो आवाज़ें या गूँज आ रही है", "I hear it twice or an echo"), Modifier.fillMaxWidth(), quiet = true) { another() }
                }
                if (!s.hearing) Text(
                    tr("गाना चल रहा है फिर भी कुछ नहीं मिल रहा? Spotify और Chrome जैसे ऐप अपनी आवाज़ किसी को नहीं देते।", "Playing but nothing arrives? Apps such as Spotify and Chrome do not share their sound."),
                    Modifier.padding(top = 10.dp), style = Type.Small, color = Tone.Mist
                )
            }

            Panel {
                Text(tr("सबसे पक्का तरीका: Shizuku", "The most reliable way: Shizuku"), style = Type.Title)
                Text(
                    when (step) {
                        ShizukuGrant.Step.DONE -> tr("अनुमति मिल चुकी है। अब Developer options बंद कर सकते हैं।", "Permission granted. You can turn Developer options off now.")
                        ShizukuGrant.Step.NOT_INSTALLED -> tr("ऊपर वाला तरीका न चले, तभी यह करें। Shizuku मुफ़्त ऐप है और कंप्यूटर नहीं चाहिए।", "Only if the way above fails. Shizuku is a free app and needs no computer.")
                        ShizukuGrant.Step.NOT_RUNNING -> tr("Shizuku खोलें और Wireless debugging से उसे चालू करें। Wi-Fi जुड़ा होना चाहिए।", "Open Shizuku and start it with Wireless debugging. Wi-Fi must be connected.")
                        ShizukuGrant.Step.NOT_ALLOWED -> tr("Shizuku चालू है। अब PureBit को अनुमति दें।", "Shizuku is running. Now allow PureBit.")
                        ShizukuGrant.Step.READY -> tr("बस एक बटन बाकी है।", "One button left.")
                    }, color = Tone.Mist
                )
                Spacer(Modifier.height(12.dp))
                when (step) {
                    ShizukuGrant.Step.DONE -> if (s.hush != Hush.APPS) BigButton(tr("इसी तरीके से चलाएँ", "Use this way"), Modifier.fillMaxWidth(), quiet = true) {
                        EverywhereService.stop(context)
                        EverywhereService.remember(context, Hush.APPS)
                        advice = tr("हो गया। अब फिर से चालू करें।", "Done. Turn it on again.")
                    }
                    ShizukuGrant.Step.NOT_INSTALLED -> BigButton(tr("Shizuku डाउनलोड करें", "Get Shizuku"), Modifier.fillMaxWidth(), quiet = true) {
                        val store = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api"))
                        runCatching { context.startActivity(store) }
                    }
                    ShizukuGrant.Step.NOT_RUNNING -> BigButton(tr("Shizuku खोलें", "Open Shizuku"), Modifier.fillMaxWidth(), quiet = true) {
                        context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { runCatching { context.startActivity(it) } }
                    }
                    ShizukuGrant.Step.NOT_ALLOWED -> BigButton(tr("अनुमति दें", "Allow"), Modifier.fillMaxWidth(), quiet = true) { ShizukuGrant.ask() }
                    ShizukuGrant.Step.READY -> BigButton(tr("पक्का करें", "Finish"), Modifier.fillMaxWidth()) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { ShizukuGrant.grant(context) }
                            step = ShizukuGrant.step(context)
                            advice = if (ok) {
                                EverywhereService.stop(context)
                                EverywhereService.remember(context, Hush.APPS)
                                tr("हो गया। अब ऊपर से फिर चालू करें।", "Done. Turn it on again above.")
                            } else tr("फ़ोन ने यह अनुमति नहीं दी।", "The phone did not allow it.")
                        }
                    }
                }
            }
            Text(
                tr("आवाज़ थोड़ी देर से आती है, इसलिए वीडियो देखते समय इसे बंद रखें।", "Sound arrives slightly late, so keep this off while watching videos."),
                style = Type.Small, color = Tone.Mist
            )
        }
    }
}
