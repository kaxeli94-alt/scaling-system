package app.lumo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

private fun List<Track>.albums(): List<Track> = groupBy { it.albumId }.values.map { it.first() }

// ===================================== HOME =====================================
@Composable
fun HomeScreen(all: List<Track>, ui: PlayerUi?, onAlbum: (Long) -> Unit, onArtist: (String) -> Unit) {
    val s = LocalSettings.current
    val recentAlbums = remember(all) {
        all.groupBy { it.albumId }.values.sortedByDescending { g -> g.maxOf { it.dateAdded } }.map { it.first() }
    }
    val pinned = remember(all, s.pinned) { all.albums().filter { it.albumId.toString() in s.pinned } }
    val artists = remember(all) {
        all.groupBy { it.artist }.entries.sortedByDescending { it.value.size }.map { it.key to it.value.first() }
    }
    val recent = remember(all) { all.sortedByDescending { it.dateAdded }.take(15) }
    val top = remember(all, s.plays) {
        all.filter { (s.plays[it.id] ?: 0) > 0 }.sortedByDescending { s.plays[it.id] ?: 0 }.take(10)
    }
    val history = remember(all, s.recent) {
        val byId = all.associateBy { it.id }
        s.recent.mapNotNull { byId[it] }.take(10)
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text("Lumo", fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 12.dp))
            PlayShuffle(
                onPlay = { ui?.playList(all, 0) },
                onShuffle = { if (all.isNotEmpty()) ui?.playList(all, Random.nextInt(all.size), true) }
            )
        }
        if (all.isEmpty()) item {
            Text(
                "No songs found yet. Check Settings > Library, or tap \"Update library\".",
                color = MaterialTheme.colorScheme.onBackground.copy(0.6f), modifier = Modifier.padding(16.dp, 24.dp)
            )
        }
        if (pinned.isNotEmpty()) item {
            SectionTitle("Pinned")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(pinned) { t ->
                    Row(
                        Modifier.width(220.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface)
                            .clickable { onAlbum(t.albumId) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Art(t.uri, 128, Modifier.size(48.dp), 10)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(t.album, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            Text("Album", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                        }
                    }
                }
            }
        }
        if (history.isNotEmpty()) item {
            SectionTitle("Recently played")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(history.size) { i -> TrackCard(history[i], null, Modifier.width(130.dp)) { ui?.playList(history, i) } }
            }
        }
        if (top.isNotEmpty()) item {
            SectionTitle("Most played")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(top.size) { i ->
                    TrackCard(top[i], "${s.plays[top[i].id] ?: 0} plays", Modifier.width(130.dp)) { ui?.playList(top, i) }
                }
            }
        }
        if (recentAlbums.isNotEmpty()) item {
            SectionTitle("Albums")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(recentAlbums.take(15)) { t -> AlbumCard(t, Modifier.width(150.dp)) { onAlbum(t.albumId) } }
            }
        }
        if (artists.isNotEmpty()) item {
            SectionTitle("Artists")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(artists.take(15)) { (name, t) -> ArtistBubble(name, t) { onArtist(name) } }
            }
        }
        if (recent.isNotEmpty()) item { SectionTitle("Recently added") }
        items(recent.size) { i ->
            val t = recent[i]
            TrackRow(t, ui.isActive(t)) { ui?.playList(recent, i) }
        }
    }
}

// ===================================== SEARCH =====================================
@Composable
fun SearchScreen(all: List<Track>, ui: PlayerUi?, onAlbum: (Long) -> Unit, onArtist: (String) -> Unit) {
    var mode by remember { mutableIntStateOf(0) }
    val modes = listOf("My music", "Jamendo (free)", "Internet Archive", "My server")
    Column(Modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(modes.size) { i -> FilterChip(selected = mode == i, onClick = { mode = i }, label = { Text(modes[i]) }) }
        }
        when (mode) {
            0 -> LocalSearch(all, ui, onAlbum, onArtist)
            1 -> JamendoPanel(ui)
            2 -> ArchivePanel(ui)
            else -> SubsonicPanel(ui)
        }
    }
}

@Composable
private fun LocalSearch(all: List<Track>, ui: PlayerUi?, onAlbum: (Long) -> Unit, onArtist: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val res = remember(all, q) {
        if (q.isBlank()) emptyList()
        else all.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }
    }
    val albums = remember(res) { res.albums().take(10) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OutlinedTextField(
                q, { q = it }, singleLine = true, placeholder = { Text("Song, artist or album") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 12.dp)
            )
        }
        if (albums.isNotEmpty()) item {
            SectionTitle("Albums")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(albums) { t -> AlbumCard(t, Modifier.width(140.dp)) { onAlbum(t.albumId) } }
            }
        }
        if (res.isNotEmpty()) item { SectionTitle("Songs") }
        items(res.size) { i ->
            val t = res[i]
            TrackRow(t, ui.isActive(t)) { ui?.playList(res, i) }
        }
    }
}

// ===================================== LIBRARY =====================================
@Composable
fun LibraryScreen(
    all: List<Track>, ui: PlayerUi?, onAlbum: (Long) -> Unit, onArtist: (String) -> Unit, onPlaylist: (String) -> Unit
) {
    val s = LocalSettings.current
    val cs = MaterialTheme.colorScheme
    var tab by remember { mutableIntStateOf(0) }
    var sort by remember { mutableIntStateOf(0) }
    val labels = listOf("Songs", "Albums", "Artists", "Favorites", "Playlists", "Folders")
    val sortLabels = listOf("A-Z", "Artist", "Newest", "Most played")
    val albums = remember(all) { all.albums().sortedBy { it.album.lowercase() } }
    val artists = remember(all) { all.groupBy { it.artist }.entries.sortedBy { it.key.lowercase() } }
    val favTracks = remember(all, s.favs) { all.filter { it.id.toString() in s.favs } }
    val sorted = remember(all, sort, s.plays) {
        when (sort) {
            1 -> all.sortedWith(compareBy<Track>({ it.artist.lowercase() }, { it.title.lowercase() }))
            2 -> all.sortedByDescending { it.dateAdded }
            3 -> all.sortedByDescending { s.plays[it.id] ?: 0 }
            else -> all.sortedBy { it.title.lowercase() }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Text("Library", fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(labels.size) { i -> FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(labels[i]) }) }
        }
        if (tab == 0) {
            Spacer(Modifier.height(6.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sortLabels.size) { i ->
                    AssistChip(
                        onClick = { sort = i },
                        label = { Text(sortLabels[i], fontSize = 12.sp) },
                        colors = if (sort == i) AssistChipDefaults.assistChipColors(containerColor = cs.primary.copy(0.25f)) else AssistChipDefaults.assistChipColors()
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        when (tab) {
            0 -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(sorted.size, key = { sorted[it].id }) { i ->
                    val t = sorted[i]
                    TrackRow(t, ui.isActive(t)) { ui?.playList(sorted, i) }
                }
            }
            1 -> LazyVerticalGrid(
                GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
            ) { items(albums, key = { it.albumId }) { t -> AlbumCard(t) { onAlbum(t.albumId) } } }
            2 -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(artists.size) { i ->
                    val e = artists[i]
                    Row(
                        Modifier.fillMaxWidth().clickable { onArtist(e.key) }.padding(16.dp, 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Art(e.value.first().uri, 200, Modifier.size(56.dp), circle = true)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(e.key, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${e.value.size} songs", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
                        }
                    }
                }
            }
            3 -> if (favTracks.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No favorites yet. Tap the heart in the player.", color = cs.onBackground.copy(0.6f))
                }
            } else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(favTracks.size) { i ->
                    val t = favTracks[i]
                    TrackRow(t, ui.isActive(t)) { ui?.playList(favTracks, i) }
                }
            }
            4 -> PlaylistsTab(all, onPlaylist)
            else -> FolderTab(all, ui)
        }
    }
}

@Composable
private fun FolderTab(all: List<Track>, ui: PlayerUi?) {
    val cs = MaterialTheme.colorScheme
    var open by remember { mutableStateOf<String?>(null) }
    val groups = remember(all) { all.groupBy { it.folder }.entries.sortedBy { it.key.lowercase() } }
    BackHandler(open != null) { open = null }
    fun label(key: String) = key.trimEnd('/').substringAfterLast('/').ifBlank { "Root" }
    val cur = open
    if (cur == null) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(groups.size) { i ->
                val g = groups[i]
                Row(
                    Modifier.fillMaxWidth().clickable { open = g.key }.padding(16.dp, 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(cs.primary.copy(0.18f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Folder, null, tint = cs.primary) }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(label(g.key), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${g.value.size} songs  ·  ${g.key}", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground.copy(0.6f))
                    }
                }
            }
        }
    } else {
        val list = groups.firstOrNull { it.key == cur }?.value ?: emptyList()
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ open = null }) { Icon(Icons.Rounded.ArrowBack, null) }
                    Text(label(cur), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PlayShuffle(
                    onPlay = { ui?.playList(list, 0) },
                    onShuffle = { if (list.isNotEmpty()) ui?.playList(list, Random.nextInt(list.size), true) }
                )
                Spacer(Modifier.height(8.dp))
            }
            items(list.size) { i ->
                val t = list[i]
                TrackRow(t, ui.isActive(t)) { ui?.playList(list, i) }
            }
        }
    }
}

// ===================================== ALBUM =====================================
@Composable
fun AlbumScreen(albumId: Long, all: List<Track>, ui: PlayerUi?, onBack: () -> Unit, onArtist: (String) -> Unit) {
    val s = LocalSettings.current
    val tracks = remember(all, albumId) { all.filter { it.albumId == albumId }.sortedBy { it.trackNo } }
    val first = tracks.firstOrNull() ?: return
    val cs = MaterialTheme.colorScheme
    val albumPlaying = tracks.any { ui.isActive(it) }
    val saved = albumId.toString() in s.pinned
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            IconButton(onBack, Modifier.padding(4.dp)) { Icon(Icons.Rounded.ArrowBack, null) }
            Row(Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 16.dp), verticalAlignment = Alignment.Bottom) {
                Art(first.uri, 400, Modifier.size(132.dp), 14)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("ALBUM", fontSize = 11.sp, letterSpacing = 1.sp, color = cs.onBackground.copy(0.6f))
                    Text(first.album, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        first.artist, color = cs.primary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onArtist(first.artist) }
                    )
                    Text("${tracks.size} songs • ${fmt(tracks.sumOf { it.durationMs })}", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val showPause = albumPlaying && ui?.playing == true
                Button(
                    onClick = { if (albumPlaying) ui?.toggle() else ui?.playList(tracks, 0) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(if (showPause) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (showPause) "Pause" else "Play")
                }
                FilledTonalIconButton(onClick = { s.togglePin(albumId) }) {
                    Icon(if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, tint = if (saved) cs.primary else cs.onSurface)
                }
                FilledTonalIconButton(onClick = { ui?.playList(tracks, Random.nextInt(tracks.size), true) }) {
                    Icon(Icons.Rounded.Shuffle, null)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        items(tracks.size) { i ->
            val t = tracks[i]
            TrackRow(t, ui.isActive(t), index = i) { ui?.playList(tracks, i) }
        }
    }
}

// ===================================== ARTIST =====================================
@Composable
fun ArtistScreen(name: String, all: List<Track>, ui: PlayerUi?, onBack: () -> Unit, onAlbum: (Long) -> Unit) {
    val s = LocalSettings.current
    val tracks = remember(all, name, s.plays) { all.filter { it.artist == name }.sortedByDescending { s.plays[it.id] ?: 0 } }
    val first = tracks.firstOrNull() ?: return
    val albums = remember(tracks) { tracks.albums() }
    val cs = MaterialTheme.colorScheme
    var filter by remember { mutableIntStateOf(0) }     // 0 all, 1 singles, 2 albums, 3 EP
    var showAll by remember { mutableStateOf(false) }
    val releases = remember(albums, filter) {
        albums.filter { a ->
            val n = tracks.count { it.albumId == a.albumId }
            when (filter) { 1 -> n <= 3; 2 -> n >= 7; 3 -> n in 4..6; else -> true }
        }
    }
    val shown = if (showAll) tracks else tracks.take(5)
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            IconButton(onBack, Modifier.padding(4.dp)) { Icon(Icons.Rounded.ArrowBack, null) }
            Row(Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 16.dp), verticalAlignment = Alignment.Bottom) {
                Art(first.uri, 500, Modifier.size(112.dp), circle = true)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("ARTIST", fontSize = 11.sp, letterSpacing = 1.sp, color = cs.onBackground.copy(0.6f))
                    Text(name, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${albums.size} albums • ${tracks.size} songs", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
                }
            }
            PlayShuffle(
                onPlay = { ui?.playList(tracks, 0) },
                onShuffle = { ui?.playList(tracks, Random.nextInt(tracks.size), true) }
            )
            SectionTitle("Popular")
        }
        items(shown.size) { i ->
            val t = shown[i]
            TrackRow(t, ui.isActive(t), index = i) { ui?.playList(tracks, tracks.indexOf(t)) }
        }
        if (tracks.size > 5) item {
            TextButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(if (showAll) "Show less" else "Show all")
            }
        }
        item {
            SectionTitle("Releases")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val labels = listOf("All", "Singles", "Albums", "EPs")
                items(labels.size) { i -> FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(labels[i]) }) }
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(releases) { t -> AlbumCard(t, Modifier.width(150.dp)) { onAlbum(t.albumId) } }
            }
        }
    }
}

// ===================================== SETTINGS =====================================
@Composable
fun SettingsScreen(s: Settings, count: Int, onEq: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Settings", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface).clickable(onClick = onEq).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.GraphicEq, null, tint = cs.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Equalizer", fontWeight = FontWeight.SemiBold)
                Text("Frequencies, bass, surround, speed", fontSize = 12.sp, color = cs.onSurface.copy(0.6f))
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurface.copy(0.6f))
        }
        Spacer(Modifier.height(24.dp))
        Text("Theme", fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Dark", "Light", "AMOLED").forEachIndexed { i, l ->
                FilterChip(selected = s.mode == i, onClick = { s.mode = i; s.save() }, label = { Text(l) })
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Adapt to album colors", fontWeight = FontWeight.SemiBold)
                Text("The interface takes its colors from the cover art", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
            }
            Switch(checked = s.adaptive, onCheckedChange = { s.adaptive = it; s.save() })
        }
        Spacer(Modifier.height(20.dp))
        Text("Accent color", fontWeight = FontWeight.SemiBold)
        Text("Used when album colors are off or there is no cover", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Accents.forEachIndexed { i, c ->
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(c)
                        .then(if (s.accent == i) Modifier.border(3.dp, cs.onBackground, CircleShape) else Modifier)
                        .clickable { s.accent = i; s.save() }
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Playback", fontWeight = FontWeight.SemiBold)
        Text("Smooth transitions: volume fades out and in around track changes", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 3, 6).forEach { v ->
                FilterChip(
                    selected = s.fadeSec == v,
                    onClick = { s.fadeSec = v; s.save() },
                    label = { Text(if (v == 0) "Off" else "$v s") }
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Library", fontWeight = FontWeight.SemiBold)
        Text("$count songs found", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Show all audio files")
                Text("Includes short clips, recordings and WhatsApp audio", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
            }
            Switch(checked = s.showAll, onCheckedChange = { s.showAll = it; s.save() })
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { LibraryEvents.version++ }) { Text("Update library") }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Find lyrics automatically")
                Text("Looks up synced lyrics online (LRCLIB)", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
            }
            Switch(checked = s.autoLyrics, onCheckedChange = { s.autoLyrics = it; s.save() })
        }
        Spacer(Modifier.height(24.dp))
        var jm by remember { mutableStateOf(s.jamendoKey) }
        Text("Jamendo Client ID", fontWeight = FontWeight.SemiBold)
        Text("For searching and downloading free music", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(jm, { jm = it }, singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { s.saveJamendo(jm) }) { Text("Save") }
        }
        Spacer(Modifier.height(28.dp))
        Text("Lumo · local music player", fontSize = 12.sp, color = cs.onBackground.copy(0.5f))
    }
}
