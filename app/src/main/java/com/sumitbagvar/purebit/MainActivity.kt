package com.sumitbagvar.purebit

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.engine.EngineService
import com.sumitbagvar.purebit.player.PlayerHub
import com.sumitbagvar.purebit.ui.EarTestScreen
import com.sumitbagvar.purebit.ui.EqScreen
import com.sumitbagvar.purebit.ui.EverywhereScreen
import com.sumitbagvar.purebit.ui.GroupScreen
import com.sumitbagvar.purebit.ui.Icons
import com.sumitbagvar.purebit.ui.LibraryScreen
import com.sumitbagvar.purebit.ui.MiniPlayer
import com.sumitbagvar.purebit.ui.Page
import com.sumitbagvar.purebit.ui.PathScreen
import com.sumitbagvar.purebit.ui.PlayerScreen
import com.sumitbagvar.purebit.ui.PureBitTheme
import com.sumitbagvar.purebit.ui.RadioScreen
import com.sumitbagvar.purebit.ui.ReachScreen
import com.sumitbagvar.purebit.ui.SoundScreen
import com.sumitbagvar.purebit.ui.Tone
import com.sumitbagvar.purebit.ui.Type

class MainActivity : ComponentActivity() {

    private var openPlayer by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(clear), SystemBarStyle.dark(clear))
        openPlayer = intent.getBooleanExtra(OPEN_PLAYER, false)
        setContent { PureBitTheme { Root(openPlayer) { openPlayer = false } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(OPEN_PLAYER, false)) openPlayer = true
    }

    override fun onStart() {
        super.onStart()
        EngineService.sync(this)
        PlayerHub.connect()
        if (Library.tracks.value == null) Library.refresh()
    }

    companion object {
        const val OPEN_PLAYER = "open_player"
    }
}

@Composable
private fun Root(openPlayer: Boolean, opened: () -> Unit) {
    val kept = rememberSaveableStateHolder()
    val stack = remember { mutableStateListOf<Page>() }
    var tab by remember { mutableStateOf<Page>(Page.Sound) }
    var allowed by remember { mutableStateOf(Library.allowed()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = Library.allowed()
        Library.refresh()
    }
    fun request() = ask.launch(
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Library.permission, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(Library.permission)
    )
    LaunchedEffect(Unit) { if (!allowed) request() }
    LaunchedEffect(openPlayer) {
        if (openPlayer) {
            if (stack.lastOrNull() != Page.Player) stack.add(Page.Player)
            opened()
        }
    }
    val back: () -> Unit = { stack.removeLastOrNull() }
    val go: (Page) -> Unit = { p ->
        if (p == Page.Sound) {
            stack.clear()
            tab = Page.Sound
        } else if (stack.lastOrNull() != p) stack.add(p)
    }
    BackHandler(stack.isNotEmpty() || tab != Page.Sound) {
        if (stack.isNotEmpty()) back() else tab = Page.Sound
    }

    Box(Modifier.fillMaxSize().background(Tone.Ground)) {
        val top = stack.lastOrNull()
        if (top == null || top is Page.Group) Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                // Keeps scroll position and search when coming back from another screen.
                kept.SaveableStateProvider(if (top is Page.Group) top.title else tab.toString()) {
                    if (top is Page.Group) GroupScreen(top, back) else when (tab) {
                        Page.Library -> LibraryScreen(allowed, { request() }, go)
                        Page.Radio -> RadioScreen()
                        else -> SoundScreen(go)
                    }
                }
            }
            MiniPlayer { go(Page.Player) }
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 4.dp)) {
                for ((p, icon, label) in listOf(
                    Triple(Page.Sound, Icons.TuneVariant, tr("आवाज़", "Sound")),
                    Triple(Page.Library, Icons.MusicNote, tr("गाने", "Songs")),
                    Triple(Page.Radio, Icons.Radio, tr("रेडियो", "Radio"))
                )) {
                    val on = tab == p
                    Column(
                        Modifier.weight(1f).clickable(role = Role.Tab) {
                            stack.clear()
                            tab = p
                        }.semantics { selected = on }.padding(vertical = 8.dp),
                        Arrangement.Center, Alignment.CenterHorizontally
                    ) {
                        Icon(icon, null, Modifier.size(26.dp), tint = if (on) Tone.Brass else Tone.Mist)
                        Text(label, style = Type.Small, color = if (on) Tone.Brass else Tone.Mist)
                    }
                }
            }
        } else when (top) {
            Page.Player -> PlayerScreen(back, go)
            Page.Eq -> EqScreen(back)
            Page.EarTest -> EarTestScreen(back)
            Page.Reach -> ReachScreen(back)
            Page.Path -> PathScreen(back)
            Page.Everywhere -> EverywhereScreen(back)
            else -> {}
        }
    }
}
