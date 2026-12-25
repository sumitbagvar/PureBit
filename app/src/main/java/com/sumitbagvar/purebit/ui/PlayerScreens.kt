package com.sumitbagvar.purebit.ui

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.Lyrics
import com.sumitbagvar.purebit.data.LyricsStore
import com.sumitbagvar.purebit.data.Net
import com.sumitbagvar.purebit.data.Playlists
import com.sumitbagvar.purebit.data.Quality
import com.sumitbagvar.purebit.data.Radio
import com.sumitbagvar.purebit.data.clock
import com.sumitbagvar.purebit.data.khz
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.engine.Engine
import com.sumitbagvar.purebit.player.PlayerHub
import com.sumitbagvar.purebit.player.RateMatcher
import kotlinx.coroutines.delay

@Composable
fun RadioScreen() {
    val player by PlayerHub.state.collectAsState()
    val air by PlayerHub.onAir.collectAsState()
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp, 14.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(tr("रेडियो", "Radio"), style = Type.Hero)
        Text(tr("Radio Paradise, बिना विज्ञापन और FLAC में। एक घंटे में करीब 400 MB तक डेटा लग सकता है, इसलिए Wi-Fi अच्छा रहेगा।", "Radio Paradise, ad-free and in FLAC. It can use up to about 400 MB an hour, so Wi-Fi is best."), color = Tone.Mist)
        for (s in Radio.stations) {
            val on = player.track?.id == s.id
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (on) Tone.Lifted else Tone.Raised)
                    .clickable { if (on) PlayerHub.toggle() else PlayerHub.play(listOf(s), 0) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Art(if (on) air?.cover else null, 64.dp, 14.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(s.title, style = Type.Title, color = if (on) Tone.Brass else Tone.Cream)
                    val now = air
                    Text(
                        if (on && now != null) "${now.title} · ${now.artist}" else s.radio!!.mood,
                        color = Tone.Mist, style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                if (on && player.buffering) CircularProgressIndicator(Modifier.size(26.dp), color = Tone.Brass, strokeWidth = 3.dp)
                else Icon(if (on && player.playing) Icons.Pause else Icons.Play, null, Modifier.size(30.dp), tint = Tone.Brass)
            }
        }
        if (player.track?.radio != null) player.error?.let { Notice(it, tr("फिर से", "Retry")) { PlayerHub.toggle() } }
    }
}

@Composable
fun MiniPlayer(open: () -> Unit) {
    val s by PlayerHub.state.collectAsState()
    val air by PlayerHub.onAir.collectAsState()
    val t = s.track ?: return
    val now = air.takeIf { t.radio != null }
    Row(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Tone.Lifted)
            .clickable(onClickLabel = tr("प्लेयर खोलें", "Open player"), onClick = open).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Art(now?.cover ?: t.art, 46.dp, 12.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(now?.title ?: t.title, style = Type.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                s.error ?: now?.artist ?: t.artist, style = Type.Small, color = if (s.error != null) Tone.Coral else Tone.Mist,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        RoundIcon(if (s.playing || s.buffering) Icons.Pause else Icons.Play, if (s.playing) tr("रोकें", "Pause") else tr("चलाएँ", "Play"), glyph = 30.dp, tint = Tone.Brass) { PlayerHub.toggle() }
        if (t.radio == null) RoundIcon(Icons.SkipNext, tr("अगला गाना", "Next song"), glyph = 28.dp) { PlayerHub.next() }
    }
}

/** A dark tint and a bright accent taken from the cover, so each album gets its own room. */
@Composable
private fun coverTones(model: Any?): Pair<Color, Color> {
    val context = LocalContext.current
    val picked by produceState<Pair<Color, Color>?>(null, model) {
        value = null
        if (model == null) return@produceState
        val r = context.imageLoader.execute(
            ImageRequest.Builder(context).data(model).allowHardware(false).size(160).build()
        ) as? SuccessResult ?: return@produceState
        val bitmap = (r.drawable as? BitmapDrawable)?.bitmap ?: return@produceState
        val p = Palette.from(bitmap).generate()
        val deep = p.darkVibrantSwatch ?: p.darkMutedSwatch ?: p.dominantSwatch
        val glow = p.lightVibrantSwatch ?: p.vibrantSwatch ?: p.lightMutedSwatch
        value = (deep?.let { d ->
            // Bright covers are pulled further down so the text on top always stays readable.
            val c = Color(d.rgb)
            lerp(c, Tone.Ground, (0.25f + c.luminance() * 1.6f).coerceAtMost(0.8f))
        } ?: Tone.Lifted) to
            (glow?.let { lerp(Color(it.rgb), Tone.Cream, 0.3f) } ?: Tone.Brass)
    }
    val a by animateColorAsState(picked?.first ?: Tone.Lifted, tween(700), label = "deep")
    val b by animateColorAsState(picked?.second ?: Tone.Brass, tween(700), label = "glow")
    return a to b
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(back: () -> Unit, go: (Page) -> Unit) {
    val s by PlayerHub.state.collectAsState()
    val air by PlayerHub.onAir.collectAsState()
    val engine by Engine.state.collectAsState()
    val path by RateMatcher.path.collectAsState()
    val sleepAt by PlayerHub.sleepAt.collectAsState()
    val playlists by Playlists.all.collectAsState()
    val t = s.track
    if (t == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val now = air.takeIf { t.radio != null }
    val cover: Any? = now?.cover ?: t.art
    val (deep, glow) = coverTones(cover)
    var words by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf(false) }
    var sleep by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(PlayerHub.position) }
    var preview by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(t.id, s.playing) {
        while (true) {
            position = PlayerHub.position
            delay(if (s.playing) 250 else 1000)
        }
    }
    val q by produceState<Quality?>(Library.cachedQuality(t), t.id) { value = Library.quality(t) }

    Column(
        Modifier.fillMaxSize().background(Tone.Ground).background(Brush.verticalGradient(listOf(deep, Tone.Ground)))
            .statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.ChevronDown, tr("प्लेयर बंद करें", "Close player"), glyph = 32.dp, onClick = back)
            Text(t.radio?.mood ?: t.album, Modifier.weight(1f), color = Tone.Cream.copy(alpha = 0.8f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RoundIcon(Icons.Sleep, tr("सोने का टाइमर", "Sleep timer"), tint = if (sleepAt > 0) glow else Tone.Cream) { sleep = true }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (words) LyricsView(
                now?.title ?: t.title, now?.artist ?: t.artist, now?.album ?: t.album,
                if (now == null) t.durationMs else 0, if (now == null) position else null, glow
            ) { PlayerHub.seek(it) }
            else Art(cover, min(maxWidth, maxHeight) - 12.dp, 24.dp)
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(now?.title ?: t.title, style = Type.Title.copy(fontSize = Type.Title.fontSize * 1.15f, lineHeight = Type.Title.lineHeight * 1.15f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(now?.artist ?: t.artist, color = Tone.Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (t.radio == null) {
                val fav = playlists.firstOrNull { it.id == Playlists.FAVOURITES }?.tracks.orEmpty().contains(t.id)
                RoundIcon(if (fav) Icons.Heart else Icons.HeartOutline, if (fav) tr("पसंदीदा से हटाएँ", "Remove from favourites") else tr("पसंदीदा में डालें", "Add to favourites"), glyph = 28.dp, tint = if (fav) glow else Tone.Cream) {
                    Playlists.toggleFavourite(t.id)
                }
            }
        }
        s.error?.let {
            Spacer(Modifier.height(8.dp))
            Notice(it, tr("फिर से", "Retry")) { PlayerHub.toggle() }
        }
        if (t.radio == null) {
            Seek(preview ?: position, PlayerHub.duration, glow, {
                position = it
                PlayerHub.seek(it)
            }) { preview = it }
            Row {
                Text(clock(preview ?: position), Modifier.weight(1f), style = Type.Digits, color = Tone.Mist)
                Text(clock(PlayerHub.duration), style = Type.Digits, color = Tone.Mist)
            }
        } else Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            if (t.radio == null) {
                RoundIcon(Icons.Shuffle, if (s.shuffle) tr("मिलाकर चलाना बंद करें", "Turn shuffle off") else tr("मिलाकर चलाएँ", "Shuffle"), tint = if (s.shuffle) glow else Tone.Mist) { PlayerHub.toggleShuffle() }
                RoundIcon(Icons.SkipPrevious, tr("पिछला गाना", "Previous song"), size = 60.dp, glyph = 40.dp) { PlayerHub.previous() }
            } else Spacer(Modifier.size(1.dp))
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(glow)
                    .clickable(role = Role.Button, onClickLabel = if (s.playing) tr("रोकें", "Pause") else tr("चलाएँ", "Play")) { PlayerHub.toggle() },
                contentAlignment = Alignment.Center
            ) {
                if (s.buffering) CircularProgressIndicator(Modifier.size(34.dp), color = Tone.Ink, strokeWidth = 3.dp)
                else Icon(if (s.playing) Icons.Pause else Icons.Play, if (s.playing) tr("रोकें", "Pause") else tr("चलाएँ", "Play"), Modifier.size(42.dp), tint = Tone.Ink)
            }
            if (t.radio == null) {
                RoundIcon(Icons.SkipNext, tr("अगला गाना", "Next song"), size = 60.dp, glyph = 40.dp) { PlayerHub.next() }
                RoundIcon(
                    if (s.repeat == Player.REPEAT_MODE_ONE) Icons.RepeatOnce else Icons.Repeat,
                    when (s.repeat) {
                        Player.REPEAT_MODE_OFF -> tr("दोहराना बंद है", "Repeat is off")
                        Player.REPEAT_MODE_ALL -> tr("पूरी सूची दोहरा रहे हैं", "Repeating the list")
                        else -> tr("यही गाना दोहरा रहे हैं", "Repeating this song")
                    }, tint = if (s.repeat == Player.REPEAT_MODE_OFF) Tone.Mist else glow
                ) { PlayerHub.cycleRepeat() }
            } else Spacer(Modifier.size(1.dp))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundIcon(Icons.TuneVariant, tr("आवाज़ की सेटिंग", "Sound settings"), tint = if (engine.active) glow else Tone.Mist) { go(Page.Sound) }
            val line = q?.label(t.format) ?: (t.format + if (path.sourceHz > 0) " · " + khz(path.sourceHz) + " kHz" else "")
            Text(
                line, Modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, Tone.Cream.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                    .clickable(onClickLabel = tr("आवाज़ का रास्ता देखें", "See the signal path")) { go(Page.Path) }.padding(horizontal = 14.dp, vertical = 9.dp),
                style = Type.Digits, maxLines = 1
            )
            Row {
                RoundIcon(Icons.Text, tr("गाने के बोल", "Lyrics"), tint = if (words) glow else Tone.Cream) { words = !words }
                if (t.radio == null) RoundIcon(Icons.PlaylistMusic, tr("आगे के गाने", "Up next")) { queue = true }
            }
        }
    }

    if (sleep) ModalBottomSheet({ sleep = false }, containerColor = Tone.Raised) {
        Column(Modifier.navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("कितनी देर बाद बंद हो?", "Stop after how long?"), style = Type.Title)
            if (sleepAt > 0) Text(tr("${((sleepAt - System.currentTimeMillis()) / 60000 + 1).coerceAtLeast(1)} मिनट बाकी", "${((sleepAt - System.currentTimeMillis()) / 60000 + 1).coerceAtLeast(1)} minutes left"), color = Tone.Mist)
            for (m in listOf(15, 30, 45, 60)) BigButton(tr("$m मिनट", "$m minutes"), Modifier.fillMaxWidth(), quiet = true) {
                PlayerHub.sleepIn(m)
                sleep = false
            }
            if (sleepAt > 0) BigButton(tr("टाइमर हटाएँ", "Remove timer"), Modifier.fillMaxWidth()) {
                PlayerHub.sleepIn(0)
                sleep = false
            }
        }
    }
    if (queue) ModalBottomSheet({ queue = false }, containerColor = Tone.Raised) {
        val list = rememberLazyListState((s.index - 1).coerceAtLeast(0))
        Text(tr("आगे के गाने", "Up next"), Modifier.padding(horizontal = 20.dp), style = Type.Title)
        LazyColumn(state = list, contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
            itemsIndexed(s.queue) { i, x ->
                Row(
                    Modifier.fillMaxWidth().clickable { PlayerHub.jump(i) }.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(x.title, style = Type.Item, color = if (i == s.index) Tone.Brass else Tone.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(x.artist, style = Type.Small, color = Tone.Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (i != s.index) RoundIcon(Icons.Close, tr("सूची से हटाएँ", "Remove from list"), glyph = 20.dp, tint = Tone.Mist) { PlayerHub.removeAt(i) }
                }
            }
        }
    }
}

private sealed interface Found {
    data object Looking : Found
    data object None : Found
    data object Offline : Found
    data class Got(val lyrics: Lyrics) : Found
}

@Composable
private fun LyricsView(title: String, artist: String, album: String, ms: Long, position: Long?, tint: Color, seek: (Long) -> Unit) {
    val context = LocalContext.current
    val found by produceState<Found>(Found.Looking, title, artist) {
        value = Found.Looking
        value = try {
            LyricsStore.find(context, title, artist, album, ms)?.let { Found.Got(it) } ?: Found.None
        } catch (e: Net.Offline) {
            Found.Offline
        }
    }
    when (val f = found) {
        Found.Looking -> CircularProgressIndicator(color = tint)
        Found.None -> Text(tr("इस गाने के बोल नहीं मिले।", "No lyrics found for this song."), color = Tone.Mist, textAlign = TextAlign.Center)
        Found.Offline -> Text(tr("बोल लाने के लिए इंटरनेट चाहिए।", "Lyrics need the internet."), color = Tone.Mist, textAlign = TextAlign.Center)
        is Found.Got -> {
            val synced = f.lyrics.synced && position != null
            val at = if (synced) f.lyrics.lines.indexOfLast { it.at <= position!! + 200 } else -1
            val list = rememberLazyListState()
            LaunchedEffect(at) { if (at > 1) list.animateScrollToItem(at - 2) }
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(vertical = 24.dp)) {
                itemsIndexed(f.lyrics.lines) { i, l ->
                    Text(
                        l.text.ifEmpty { if (synced) "♪" else " " },
                        Modifier.fillMaxWidth().then(if (synced) Modifier.clickable { seek(l.at) } else Modifier).padding(vertical = 7.dp),
                        style = Type.Title, color = if (!synced || i == at) Tone.Cream else Tone.Cream.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}
