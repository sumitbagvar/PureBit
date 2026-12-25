package com.sumitbagvar.purebit.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.Playlists
import com.sumitbagvar.purebit.data.Quality
import com.sumitbagvar.purebit.data.Track
import com.sumitbagvar.purebit.data.tr
import com.sumitbagvar.purebit.player.PlayerHub

private enum class Shelf(private val hi: String, private val en: String) {
    SONGS("गाने", "Songs"), ALBUMS("एल्बम", "Albums"), ARTISTS("कलाकार", "Artists"),
    FOLDERS("फ़ोल्डर", "Folders"), PLAYLISTS("प्लेलिस्ट", "Playlists");

    val label get() = tr(hi, en)
}

private enum class Order(private val hi: String, private val en: String) {
    NAME("नाम से", "By name"), NEW("नए पहले", "Newest"), LONG("लंबे पहले", "Longest");

    val label get() = tr(hi, en)
}

@Composable
fun Art(model: Any?, size: Dp, corner: Dp = 10.dp, modifier: Modifier = Modifier) = Box(
    modifier.then(if (size > 0.dp) Modifier.size(size) else Modifier.fillMaxWidth().aspectRatio(1f))
        .clip(RoundedCornerShape(corner)).background(Tone.Lifted),
    contentAlignment = Alignment.Center
) {
    @Composable
    fun blank() = Icon(Icons.MusicNote, null, Modifier.size(if (size > 0.dp) size * 0.45f else 56.dp), tint = Tone.Teal)
    if (model == null) blank()
    else SubcomposeAsyncImage(
        model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
        error = { Box(contentAlignment = Alignment.Center) { blank() } }
    )
}

@Composable
fun LibraryScreen(allowed: Boolean, ask: () -> Unit, go: (Page) -> Unit) {
    val all by Library.tracks.collectAsState()
    val playlists by Playlists.all.collectAsState()
    var shelf by rememberSaveable { mutableStateOf(Shelf.SONGS) }
    var order by rememberSaveable { mutableStateOf(Order.NAME) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Track?>(null) }
    var naming by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text(tr("आपके गाने", "Your songs"), Modifier.padding(start = 16.dp, top = 14.dp, bottom = 10.dp), style = Type.Hero)
        if (!allowed) {
            Empty(Icons.MusicNote, tr("गाने दिखाने की अनुमति चाहिए", "Permission needed to show your songs"), tr("PureBit सिर्फ़ फ़ोन के गाने पढ़ेगा, कहीं भेजेगा नहीं।", "PureBit only reads the songs on this phone and sends them nowhere."), tr("अनुमति दें", "Allow"), ask)
            return@Column
        }
        val tracks = all ?: return@Column
        SearchBox(query) { query = it }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) { for (x in Shelf.values()) Chip(x.label, shelf == x) { shelf = x } }

        val found = remember(tracks, query, order) {
            val q = query.trim()
            val f = if (q.isEmpty()) tracks else tracks.filter {
                it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
            }
            when (order) {
                Order.NAME -> f
                Order.NEW -> f.sortedByDescending { it.added }
                Order.LONG -> f.sortedByDescending { it.durationMs }
            }
        }
        if (tracks.isEmpty() && shelf != Shelf.PLAYLISTS) {
            Empty(Icons.MusicNote, tr("फ़ोन में अभी कोई गाना नहीं है", "No songs on this phone yet"), tr("गाने डाउनलोड या कॉपी करते ही यहाँ दिखने लगेंगे। तब तक रेडियो सुनिए।", "Songs show up here as soon as you download or copy them. Until then, try the radio."))
            return@Column
        }
        when (shelf) {
            Shelf.SONGS -> SongList(found, { menu = it }, header = {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("${found.size} गाने", "${found.size} songs"), Modifier.weight(1f), color = Tone.Mist)
                    Row(
                        Modifier.clip(RoundedCornerShape(14.dp)).clickable {
                            order = Order.values()[(order.ordinal + 1) % Order.values().size]
                        }.padding(12.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Sort, null, Modifier.size(20.dp), tint = Tone.Teal)
                        Text(order.label, Modifier.padding(start = 6.dp), style = Type.Item)
                    }
                    RoundIcon(Icons.Shuffle, tr("सब मिलाकर चलाएँ", "Shuffle all"), tint = Tone.Brass) {
                        if (found.isNotEmpty()) PlayerHub.play(found, found.indices.random(), shuffle = true)
                    }
                }
            })
            Shelf.ALBUMS -> {
                val albums = remember(found) { found.groupBy { it.albumId }.values.sortedBy { it[0].album.lowercase() } }
                LazyVerticalGrid(
                    GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(albums, key = { it[0].albumId }) { a ->
                        Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                            go(Page.Group(a[0].album, a.sortedBy { it.trackNo }.map { it.id }))
                        }) {
                            Art(a[0].art, 0.dp, 16.dp)
                            Text(a[0].album, Modifier.padding(top = 8.dp), style = Type.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a[0].artist, style = Type.Small, color = Tone.Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Shelf.ARTISTS -> Groups(remember(found) { found.groupBy { it.artist }.toList().sortedBy { it.first.lowercase() } }, Icons.AccountMusicOutline, { it }, go)
            Shelf.FOLDERS -> Groups(remember(found) { found.groupBy { it.folder }.toList().sortedBy { it.first.lowercase() } }, Icons.FolderOutline, { it.substringAfterLast('/') }, go)
            Shelf.PLAYLISTS -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Entry(Icons.Plus, tr("नई प्लेलिस्ट", "New playlist"), null) { naming = true }
                }
                items(playlists, key = { it.id }) { p ->
                    Entry(if (p.id == Playlists.FAVOURITES) Icons.Heart else Icons.PlaylistMusic, name(p), tr("${p.tracks.size} गाने", "${p.tracks.size} songs")) {
                        go(Page.Group(name(p), emptyList(), p.id))
                    }
                }
            }
        }
    }
    menu?.let { TrackSheet(it, null) { menu = null } }
    if (naming) NameSheet(null) { naming = false }
}

@Composable
private fun SearchBox(value: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(Tone.Raised)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Magnify, null, Modifier.size(22.dp), tint = Tone.Mist)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            if (value.isEmpty()) Text(tr("गाना, कलाकार या एल्बम खोजें", "Search songs, artists, albums"), color = Tone.Mist, maxLines = 1)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth(), singleLine = true, textStyle = Type.Body.copy(color = Tone.Cream),
                cursorBrush = SolidColor(Tone.Brass), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions { focus.clearFocus() }
            )
        }
        if (value.isNotEmpty()) RoundIcon(Icons.Close, tr("खोज मिटाएँ", "Clear search"), size = 44.dp, glyph = 20.dp) { onChange("") }
    }
}

@Composable
private fun Groups(groups: List<Pair<String, List<Track>>>, icon: ImageVector, name: (String) -> String, go: (Page) -> Unit) =
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        items(groups, key = { it.first }) { (k, list) ->
            Entry(icon, name(k).ifEmpty { tr("फ़ोन", "Phone") }, tr("${list.size} गाने", "${list.size} songs")) { go(Page.Group(name(k), list.map { it.id })) }
        }
    }

@Composable
private fun Entry(icon: ImageVector, title: String, hint: String?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Box(Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)).background(Tone.Raised), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = Tone.Teal)
    }
    Column(Modifier.padding(start = 14.dp)) {
        Text(title, style = Type.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (hint != null) Text(hint, style = Type.Small, color = Tone.Mist)
    }
}

private fun name(p: com.sumitbagvar.purebit.data.Playlist) =
    if (p.id == Playlists.FAVOURITES) tr("पसंदीदा", "Favourites") else p.name

@Composable
fun SongList(tracks: List<Track>, onMenu: (Track) -> Unit, header: @Composable () -> Unit = {}) {
    val player by PlayerHub.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { header() }
        itemsIndexed(tracks, key = { i, t -> t.id + ":" + i }) { i, t ->
            SongRow(t, player.track?.id == t.id, { PlayerHub.play(tracks, i) }, { onMenu(t) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(t: Track, current: Boolean, onPlay: () -> Unit, onMenu: () -> Unit) = Row(
    Modifier.fillMaxWidth().combinedClickable(onClick = onPlay, onLongClick = onMenu).padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    val q by produceState<Quality?>(Library.cachedQuality(t), t.id) { value = Library.quality(t) }
    Art(t.art, 50.dp)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(t.title, style = Type.Item, color = if (current) Tone.Brass else Tone.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.artist, style = Type.Small, color = Tone.Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
        q?.let { Text(it.label(t.format), style = Type.Small, color = if (it.lossless) Tone.Teal else Tone.Mist, maxLines = 1) }
    }
    RoundIcon(Icons.DotsVertical, tr("${t.title} के विकल्प", "Options for ${t.title}"), tint = Tone.Mist, onClick = onMenu)
}

@Composable
fun GroupScreen(page: Page.Group, back: () -> Unit) {
    val all by Library.tracks.collectAsState()
    val playlists by Playlists.all.collectAsState()
    var menu by remember { mutableStateOf<Track?>(null) }
    val ids = if (page.playlist != null) playlists.firstOrNull { it.id == page.playlist }?.tracks.orEmpty() else page.ids
    val tracks = remember(all, ids) {
        val m = all.orEmpty().associateBy { it.id }
        ids.mapNotNull { m[it] }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopBar(page.title, back) {
            if (page.playlist != null && page.playlist != Playlists.FAVOURITES) RoundIcon(Icons.DeleteOutline, tr("प्लेलिस्ट हटाएँ", "Delete playlist"), tint = Tone.Mist) {
                Playlists.delete(page.playlist)
                back()
            }
        }
        if (tracks.isEmpty()) Empty(Icons.PlaylistMusic, tr("यहाँ अभी कोई गाना नहीं", "No songs here yet"), tr("किसी गाने के तीन बिंदु दबाकर उसे यहाँ जोड़ें।", "Tap the three dots on a song to add it here."))
        else SongList(tracks, { menu = it }, header = {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(tr("चलाएँ", "Play"), Modifier.weight(1f), Icons.Play) { PlayerHub.play(tracks, 0) }
                BigButton(tr("मिलाकर", "Shuffle"), Modifier.weight(1f), Icons.Shuffle, quiet = true) {
                    PlayerHub.play(tracks, tracks.indices.random(), shuffle = true)
                }
            }
        })
    }
    menu?.let { TrackSheet(it, page.playlist) { menu = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackSheet(t: Track, from: String?, close: () -> Unit) {
    val playlists by Playlists.all.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        NameSheet(t.id, close)
        return
    }
    ModalBottomSheet(close, containerColor = Tone.Raised) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(Modifier.padding(16.dp, 0.dp, 16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(t.art, 52.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(t.title, style = Type.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, style = Type.Small, color = Tone.Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (choosing) {
                Entry(Icons.Plus, tr("नई प्लेलिस्ट", "New playlist"), null) { naming = true }
                playlists.filter { it.id != Playlists.FAVOURITES }.forEach { p ->
                    Entry(Icons.PlaylistMusic, p.name, tr("${p.tracks.size} गाने", "${p.tracks.size} songs")) {
                        Playlists.add(p.id, t.id)
                        close()
                    }
                }
            } else {
                val fav = playlists.firstOrNull { it.id == Playlists.FAVOURITES }?.tracks.orEmpty().contains(t.id)
                Entry(Icons.PlaylistPlay, tr("इसके बाद चलाएँ", "Play next"), null) { PlayerHub.playNext(t); close() }
                Entry(if (fav) Icons.Heart else Icons.HeartOutline, if (fav) tr("पसंदीदा से हटाएँ", "Remove from favourites") else tr("पसंदीदा में डालें", "Add to favourites"), null) {
                    Playlists.toggleFavourite(t.id)
                    close()
                }
                Entry(Icons.PlaylistPlus, tr("प्लेलिस्ट में डालें", "Add to playlist"), null) { choosing = true }
                if (from != null && from != Playlists.FAVOURITES) Entry(Icons.DeleteOutline, tr("इस प्लेलिस्ट से हटाएँ", "Remove from this playlist"), null) {
                    Playlists.remove(from, t.id)
                    close()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NameSheet(first: String?, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    ModalBottomSheet(close, containerColor = Tone.Raised) {
        Column(Modifier.navigationBarsPadding().padding(20.dp, 0.dp, 20.dp, 20.dp)) {
            Text(tr("प्लेलिस्ट का नाम", "Playlist name"), style = Type.Title)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tone.Lifted).padding(16.dp)) {
                if (name.isEmpty()) Text(tr("जैसे: सफ़र के गाने", "For example: Travel songs"), color = Tone.Mist)
                BasicTextField(
                    name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = Type.Body.copy(color = Tone.Cream), cursorBrush = SolidColor(Tone.Brass)
                )
            }
            Spacer(Modifier.height(16.dp))
            BigButton(tr("बनाएँ", "Create"), Modifier.fillMaxWidth()) {
                if (name.isNotBlank()) {
                    Playlists.create(name, first)
                    close()
                }
            }
        }
    }
}
