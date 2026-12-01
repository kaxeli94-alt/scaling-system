package app.lumo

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
        if (pinned.isNotEmpty()) item {
            SectionTitle("ჩამაგრებული")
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
                            Text("ალბომი", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                        }
                    }
                }
            }
        }
        if (history.isNotEmpty()) item {
            SectionTitle("ბოლოს მოსმენილი")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(history.size) { i -> TrackCard(history[i], null, Modifier.width(130.dp)) { ui?.playList(history, i) } }
            }
        }
        if (top.isNotEmpty()) item {
            SectionTitle("ხშირად მოსმენილი")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(top.size) { i ->
                    TrackCard(top[i], "${s.plays[top[i].id] ?: 0} მოსმენა", Modifier.width(130.dp)) { ui?.playList(top, i) }
                }
            }
        }
        if (recentAlbums.isNotEmpty()) item {
            SectionTitle("ალბომები")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(recentAlbums.take(15)) { t -> AlbumCard(t, Modifier.width(150.dp)) { onAlbum(t.albumId) } }
            }
        }
        if (artists.isNotEmpty()) item {
            SectionTitle("შემსრულებლები")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(artists.take(15)) { (name, t) -> ArtistBubble(name, t) { onArtist(name) } }
            }
        }
        if (recent.isNotEmpty()) item { SectionTitle("ახლად დამატებული") }
        items(recent.size) { i ->
            val t = recent[i]
            TrackRow(t, ui.isActive(t)) { ui?.playList(recent, i) }
        }
    }
}

@Composable
fun SearchScreen(all: List<Track>, ui: PlayerUi?, onAlbum: (Long) -> Unit, onArtist: (String) -> Unit) {
    var mode by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("ჩემი მუსიკა") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("უფასო მუსიკა (Jamendo)") })
        }
        if (mode == 0) LocalSearch(all, ui, onAlbum, onArtist) else JamendoPanel(ui)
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
                q, { q = it }, singleLine = true, placeholder = { Text("სიმღერა, შემსრულებელი, ალბომი") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            )
        }
        if (albums.isNotEmpty()) item {
            SectionTitle("ალბომები")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(albums) { t -> AlbumCard(t, Modifier.width(140.dp)) { onAlbum(t.albumId) } }
            }
        }
        if (res.isNotEmpty()) item { SectionTitle("სიმღერები") }
        items(res.size) { i ->
            val t = res[i]
            TrackRow(t, ui.isActive(t)) { ui?.playList(res, i) }
        }
    }
}

@Composable
fun LibraryScreen(all: List<Track>, ui: PlayerUi?, onAlbum: (Long) -> Unit, onArtist: (String) -> Unit, onPlaylist: (String) -> Unit) {
    val s = LocalSettings.current
    val cs = MaterialTheme.colorScheme
    var tab by remember { mutableIntStateOf(0) }
    val labels = listOf("სიმღერები", "ალბომები", "შემსრულებლები", "ფავორიტები", "სიები")
    val albums = remember(all) { all.albums().sortedBy { it.album.lowercase() } }
    val artists = remember(all) { all.groupBy { it.artist }.entries.sortedBy { it.key.lowercase() } }
    val favTracks = remember(all, s.favs) { all.filter { it.id.toString() in s.favs } }
    Column(Modifier.fillMaxSize()) {
        Text("ბიბლიოთეკა", fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(labels.size) { i -> FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(labels[i]) }) }
        }
        Spacer(Modifier.height(8.dp))
        when (tab) {
            0 -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(all.size, key = { all[it].id }) { i ->
                    val t = all[i]
                    TrackRow(t, ui.isActive(t)) { ui?.playList(all, i) }
                }
            }
            1 -> LazyVerticalGrid(
                GridCells.Fixed(2), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp),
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
                            Text("${e.value.size} სიმღერა", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
                        }
                    }
                }
            }
            4 -> PlaylistsTab(all, onPlaylist)
            else -> if (favTracks.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("ფავორიტები ცარიელია. დააჭირე გულს პლეერში.", color = cs.onBackground.copy(0.6f))
                }
            } else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(favTracks.size) { i ->
                    val t = favTracks[i]
                    TrackRow(t, ui.isActive(t)) { ui?.playList(favTracks, i) }
                }
            }
        }
    }
}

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
                    Text("ალბომი", fontSize = 11.sp, letterSpacing = 1.sp, color = cs.onBackground.copy(0.6f))
                    Text(first.album, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        first.artist, color = cs.primary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onArtist(first.artist) }
                    )
                    Text("${tracks.size} სიმღერა • ${fmt(tracks.sumOf { it.durationMs })}", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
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
                    Text(if (showPause) "პაუზა" else "დაკვრა")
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
                    Text("შემსრულებელი", fontSize = 11.sp, letterSpacing = 1.sp, color = cs.onBackground.copy(0.6f))
                    Text(name, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${albums.size} ალბომი • ${tracks.size} სიმღერა", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
                }
            }
            PlayShuffle(
                onPlay = { ui?.playList(tracks, 0) },
                onShuffle = { ui?.playList(tracks, Random.nextInt(tracks.size), true) }
            )
            SectionTitle("სიმღერები")
        }
        items(shown.size) { i ->
            val t = shown[i]
            TrackRow(t, ui.isActive(t), index = i) { ui?.playList(tracks, tracks.indexOf(t)) }
        }
        if (tracks.size > 5) item {
            TextButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(if (showAll) "ნაკლების ჩვენება" else "ყველას ჩვენება")
            }
        }
        item {
            SectionTitle("გამოშვებები")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val labels = listOf("ყველა", "სინგლები", "ალბომები", "EP")
                items(labels.size) { i -> FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(labels[i]) }) }
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(releases) { t -> AlbumCard(t, Modifier.width(150.dp)) { onAlbum(t.albumId) } }
            }
        }
    }
}

@Composable
fun SettingsScreen(s: Settings, count: Int, onEq: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("პარამეტრები", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surface).clickable(onClick = onEq).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.GraphicEq, null, tint = cs.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("ეკვალაიზერი", fontWeight = FontWeight.SemiBold)
                Text("სიხშირეები, ბასი, სივრცითი ხმა, სიჩქარე", fontSize = 12.sp, color = cs.onSurface.copy(0.6f))
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurface.copy(0.6f))
        }
        Spacer(Modifier.height(24.dp))
        Text("თემა", fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ბნელი", "ნათელი", "AMOLED").forEachIndexed { i, l ->
                FilterChip(selected = s.mode == i, onClick = { s.mode = i; s.save() }, label = { Text(l) })
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ალბომის ფერებზე მორგება", fontWeight = FontWeight.SemiBold)
                Text("ინტერფეისი ყდის ფერებს იღებს", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
            }
            Switch(checked = s.adaptive, onCheckedChange = { s.adaptive = it; s.save() })
        }
        Spacer(Modifier.height(20.dp))
        Text("აქცენტის ფერი", fontWeight = FontWeight.SemiBold)
        Text("გამოიყენება, როცა ალბომზე მორგება გამორთულია ან ყდა არ არის", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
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
        Text("ბიბლიოთეკა", fontWeight = FontWeight.SemiBold)
        Text("ნაპოვნია $count სიმღერა", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ყველა აუდიო ფაილის ჩვენება")
                Text("მოკლე ფაილები, ჩანაწერები და WhatsApp-ის აუდიოც", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
            }
            Switch(checked = s.showAll, onCheckedChange = { s.showAll = it; s.save() })
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { LibraryEvents.version++ }) { Text("ბიბლიოთეკის განახლება") }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ტექსტების ავტომატური ძებნა")
                Text("სინქრონიზებულ ტექსტს ინტერნეტში (LRCLIB) ეძებს", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
            }
            Switch(checked = s.autoLyrics, onCheckedChange = { s.autoLyrics = it; s.save() })
        }
        Spacer(Modifier.height(24.dp))
        var jm by remember { mutableStateOf(s.jamendoKey) }
        Text("Jamendo Client ID", fontWeight = FontWeight.SemiBold)
        Text("უფასო მუსიკის ძებნისა და ჩამოტვირთვისთვის", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(jm, { jm = it }, singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { s.saveJamendo(jm) }) { Text("შენახვა") }
        }
        Spacer(Modifier.height(28.dp))
        Text("Lumo · ლოკალური მუსიკის პლეერი", fontSize = 12.sp, color = cs.onBackground.copy(0.5f))
    }
}
