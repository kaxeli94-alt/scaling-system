package app.lumo

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Accent = Color(0xFFB69CFF)
private val Bg = Color(0xFF0E0E10)
private val Surf = Color(0xFF1A1A1F)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Surf)) {
                Surface(Modifier.fillMaxSize(), color = Bg) { App() }
            }
        }
    }
}

// ---------- Player state ----------
@Stable
class PlayerUi(val c: MediaController) {
    var current by mutableStateOf(c.currentMediaItem)
    var playing by mutableStateOf(c.isPlaying)
    var shuffle by mutableStateOf(c.shuffleModeEnabled)
    var repeat by mutableIntStateOf(c.repeatMode)
    var pos by mutableLongStateOf(0L)
    var dur by mutableLongStateOf(0L)
    private val l = object : Player.Listener {
        override fun onEvents(p: Player, e: Player.Events) {
            current = p.currentMediaItem; playing = p.isPlaying
            shuffle = p.shuffleModeEnabled; repeat = p.repeatMode
            dur = p.duration.coerceAtLeast(0)
        }
    }
    init { c.addListener(l) }
    fun refresh() { pos = c.currentPosition; dur = c.duration.coerceAtLeast(0) }
    fun release() = c.removeListener(l)
    fun playList(tracks: List<Track>, index: Int) {
        c.setMediaItems(tracks.map { it.toItem() }, index, 0L)
        c.prepare(); c.play()
    }
    fun toggle() { if (c.isPlaying) c.pause() else c.play() }
    fun cycleRepeat() {
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
}

private fun Track.toItem() = MediaItem.Builder()
    .setMediaId(id.toString()).setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
            .setArtworkUri(Uri.parse("content://media/external/audio/albumart/$albumId")).build()
    ).build()

// ---------- Artwork ----------
private val artCache = LruCache<String, Bitmap>(80)

@Composable
fun rememberArt(uri: Uri?, px: Int): Bitmap? {
    val ctx = LocalContext.current
    return produceState<Bitmap?>(null, uri, px) {
        if (uri == null) return@produceState
        val key = "$uri@$px"
        value = artCache[key] ?: withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(uri, Size(px, px), null) }.getOrNull()
        }?.also { artCache.put(key, it) }
    }.value
}

@Composable
fun Art(uri: Uri?, size: Int, modifier: Modifier, radius: Int = 12) {
    val bmp = rememberArt(uri, size)
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(Surf), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(0.3f))
    }
}

// ---------- App ----------
@Composable
fun App() {
    val ctx = LocalContext.current
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = it[perm] == true }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(
            if (Build.VERSION.SDK_INT >= 33) arrayOf(perm, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(perm)
        )
    }
    val tracks by produceState(emptyList<Track>(), granted) {
        if (granted) value = withContext(Dispatchers.IO) { MusicRepository.load(ctx) }
    }
    val ui by produceState<PlayerUi?>(null) {
        val f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync()
        var holder: PlayerUi? = null
        f.addListener({ holder = PlayerUi(f.get()); value = holder }, ContextCompat.getMainExecutor(ctx))
        awaitDispose { holder?.release(); MediaController.releaseFuture(f) }
    }
    LaunchedEffect(ui) { while (true) { ui?.refresh(); delay(400) } }

    var showNow by remember { mutableStateOf(false) }
    BackHandler(showNow) { showNow = false }

    Box(Modifier.fillMaxSize()) {
        if (!granted) {
            Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(64.dp), tint = Accent)
                Spacer(Modifier.height(16.dp))
                Text("მუსიკის ფაილებზე წვდომა საჭიროა", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { launcher.launch(arrayOf(perm)) }) { Text("ნებართვის მიცემა") }
            }
        } else {
            Library(tracks, ui)
        }
        val p = ui
        if (p?.current != null) {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(10.dp)) {
                MiniPlayer(p) { showNow = true }
            }
        }
        AnimatedVisibility(
            showNow && p != null, enter = slideInVertically(tween(300)) { it }, exit = slideOutVertically(tween(250)) { it }
        ) { if (p != null) NowPlaying(p) { showNow = false } }
    }
}

// ---------- Library ----------
@Composable
fun Library(all: List<Track>, ui: PlayerUi?) {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var albumFilter by remember { mutableStateOf<Long?>(null) }
    val shown = remember(all, query, albumFilter) {
        all.filter { t ->
            (albumFilter == null || t.albumId == albumFilter) &&
                (query.isBlank() || t.title.contains(query, true) || t.artist.contains(query, true) || t.album.contains(query, true))
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("მუსიკა", fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(20.dp, 16.dp, 20.dp, 8.dp))
        OutlinedTextField(
            query, { query = it }, singleLine = true, placeholder = { Text("ძებნა") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        TabRow(tab, containerColor = Color.Transparent, contentColor = Accent) {
            Tab(tab == 0, { tab = 0 }, text = { Text("სიმღერები") })
            Tab(tab == 1, { tab = 1 }, text = { Text("ალბომები") })
        }
        if (albumFilter != null) {
            AssistChip(
                onClick = { albumFilter = null }, label = { Text("ფილტრის გასუფთავება") },
                trailingIcon = { Icon(Icons.Rounded.Close, null, Modifier.size(16.dp)) },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        if (tab == 0) {
            LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                items(shown.size, key = { shown[it].id }) { i ->
                    val t = shown[i]
                    val active = ui?.current?.mediaId == t.id.toString()
                    Row(
                        Modifier.fillMaxWidth().clickable { ui?.playList(shown, i) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Art(t.uri, 128, Modifier.size(52.dp), 10)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) Accent else Color.White, fontWeight = FontWeight.Medium)
                            Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(0.6f), fontSize = 13.sp)
                        }
                        Text(fmt(t.durationMs), color = Color.White.copy(0.5f), fontSize = 12.sp)
                    }
                }
            }
        } else {
            val albums = remember(shown) { shown.groupBy { it.albumId }.values.map { it.first() } }
            LazyVerticalGrid(
                GridCells.Fixed(2), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 110.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(albums, key = { it.albumId }) { t ->
                    Column(Modifier.clickable { albumFilter = t.albumId; tab = 0 }) {
                        Art(t.uri, 400, Modifier.fillMaxWidth().aspectRatio(1f), 16)
                        Spacer(Modifier.height(8.dp))
                        Text(t.album, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(0.6f), fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

// ---------- Mini player ----------
@Composable
fun MiniPlayer(ui: PlayerUi, onOpen: () -> Unit) {
    val item = ui.current ?: return
    Surface(Modifier.fillMaxWidth().clickable(onClick = onOpen), shape = RoundedCornerShape(20.dp), color = Surf, shadowElevation = 8.dp) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(item.localConfiguration?.uri, 128, Modifier.size(46.dp), 10)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.mediaMetadata.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(item.mediaMetadata.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White.copy(0.6f), fontSize = 12.sp)
                }
                IconButton({ ui.toggle() }) { Icon(if (ui.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(30.dp)) }
                IconButton({ ui.c.seekToNext() }) { Icon(Icons.Rounded.SkipNext, null) }
            }
            LinearProgressIndicator(
                progress = { if (ui.dur > 0) ui.pos / ui.dur.toFloat() else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp), color = Accent, trackColor = Color.Transparent
            )
        }
    }
}

// ---------- Now playing ----------
@Composable
fun NowPlaying(ui: PlayerUi, onClose: () -> Unit) {
    val item = ui.current
    val uri = item?.localConfiguration?.uri
    val bmp = rememberArt(uri, 600)
    val tint by produceState(Color(0xFF2A2340), bmp) {
        val b = bmp ?: return@produceState
        value = withContext(Dispatchers.Default) {
            Color(Palette.from(b).generate().getDarkMutedColor(0xFF2A2340.toInt()))
        }
    }
    val bg by animateColorAsState(tint, tween(600), label = "bg")
    var drag by remember { mutableStateOf<Float?>(null) }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bg, Bg)))
            .statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(32.dp)) }
            Spacer(Modifier.weight(1f))
            Text("ახლა უკრავს", color = Color.White.copy(0.7f), fontSize = 13.sp)
            Spacer(Modifier.weight(1f)); Spacer(Modifier.size(48.dp))
        }
        Spacer(Modifier.weight(1f))
        Art(uri, 600, Modifier.fillMaxWidth().aspectRatio(1f), 28)
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth()) {
            Text(item?.mediaMetadata?.title?.toString() ?: "", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item?.mediaMetadata?.artist?.toString() ?: "", fontSize = 16.sp, color = Color.White.copy(0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        val frac = drag ?: if (ui.dur > 0) ui.pos / ui.dur.toFloat() else 0f
        Slider(
            value = frac.coerceIn(0f, 1f), onValueChange = { drag = it },
            onValueChangeFinished = { drag?.let { ui.c.seekTo((it * ui.dur).toLong()) }; drag = null },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(0.25f))
        )
        Row(Modifier.fillMaxWidth()) {
            Text(fmt((frac * ui.dur).toLong()), fontSize = 12.sp, color = Color.White.copy(0.6f))
            Spacer(Modifier.weight(1f))
            Text(fmt(ui.dur), fontSize = 12.sp, color = Color.White.copy(0.6f))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton({ ui.c.shuffleModeEnabled = !ui.shuffle }) {
                Icon(Icons.Rounded.Shuffle, null, tint = if (ui.shuffle) Accent else Color.White.copy(0.7f))
            }
            IconButton({ ui.c.seekToPrevious() }) { Icon(Icons.Rounded.SkipPrevious, null, Modifier.size(40.dp)) }
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(Color.White).clickable { ui.toggle() },
                contentAlignment = Alignment.Center
            ) { Icon(if (ui.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(40.dp), tint = Color.Black) }
            IconButton({ ui.c.seekToNext() }) { Icon(Icons.Rounded.SkipNext, null, Modifier.size(40.dp)) }
            IconButton({ ui.cycleRepeat() }) {
                Icon(
                    if (ui.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, null,
                    tint = if (ui.repeat != Player.REPEAT_MODE_OFF) Accent else Color.White.copy(0.7f)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
