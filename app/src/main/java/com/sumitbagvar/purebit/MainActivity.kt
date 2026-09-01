package com.sumitbagvar.purebit

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen()
                }
            }
        }
    }
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(false) }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var current by remember { mutableStateOf<Track?>(null) }
    var showCaps by remember { mutableStateOf(false) }

    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok -> granted = ok }

    LaunchedEffect(Unit) {
        PlayerHolder.connect(context)
        launcher.launch(permission)
    }

    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { MusicLibrary.loadTracks(context) }
        tracks = loaded
        loaded.forEachIndexed { index, track ->
            val full = withContext(Dispatchers.IO) { MusicLibrary.enrich(context, track) }
            tracks = tracks.toMutableList().also { it[index] = full }
        }
    }

    if (!granted) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("PureBit", style = MaterialTheme.typography.displayMedium)
            Text("Audio permission chahiye")
            Button(onClick = { launcher.launch(permission) }) {
                Text("Permission dein")
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("PureBit", style = MaterialTheme.typography.headlineMedium)
        Text(
            tracks.size.toString() + " tracks  +  " + Radio.stations.size + " radio   ·   AUDIO INFO",
            modifier = Modifier.clickable { showCaps = !showCaps }
        )
        if (showCaps) {
            Text(
                AudioCaps.report(context) + "\n" + BitPerfect.supportReport(context),
                style = MaterialTheme.typography.bodySmall
            )
        }

        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(Radio.stations + tracks) { track ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            RateMatcher.apply(context, track)
                            PlayerHolder.play(context, track)
                            current = track
                        }
                        .padding(vertical = 10.dp)
                ) {
                    Text(track.title, style = MaterialTheme.typography.bodyLarge)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall)
                    Text(track.qualityLabel, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        current?.let { track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { PlayerHolder.toggle(context) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.bodyMedium)
                    Text(track.qualityLabel, style = MaterialTheme.typography.bodySmall)
                }
                Text(RateMatcher.lastStatus + "\n\nPlay / Pause")
            }
        }
    }
}
