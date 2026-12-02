package app.lumo

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import kotlin.math.abs
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat

@Stable
class PlayerUi(val c: MediaController, val settings: Settings) {
    var current by mutableStateOf(c.currentMediaItem)
    var playing by mutableStateOf(c.isPlaying)
    var shuffle by mutableStateOf(c.shuffleModeEnabled)
    var repeat by mutableIntStateOf(c.repeatMode)
    var pos by mutableLongStateOf(0L)
    var dur by mutableLongStateOf(0L)
    var qv by mutableIntStateOf(0)
    var sleepAt by mutableLongStateOf(0L)

    private val l = object : Player.Listener {
        override fun onEvents(p: Player, e: Player.Events) {
            current = p.currentMediaItem; playing = p.isPlaying
            shuffle = p.shuffleModeEnabled; repeat = p.repeatMode
            dur = p.duration.coerceAtLeast(0)
            qv++
        }
    }
    init { c.addListener(l) }

    fun refresh() {
        pos = c.currentPosition
        dur = c.duration.coerceAtLeast(0)
        sleepAt = PlaybackService.sleepAt
    }
    fun release() = c.removeListener(l)

    fun playList(tracks: List<Track>, index: Int, shuffleOn: Boolean = false) {
        if (tracks.isEmpty()) return
        c.shuffleModeEnabled = shuffleOn
        c.setMediaItems(tracks.map { it.toItem() }, index.coerceIn(0, tracks.lastIndex), 0L)
        c.prepare(); c.play()
    }
    fun playItems(items: List<MediaItem>, index: Int) {
        if (items.isEmpty()) return
        c.shuffleModeEnabled = false
        c.setMediaItems(items, index.coerceIn(0, items.lastIndex), 0L)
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

// ---------- Mini player ----------
@Composable
fun MiniPlayer(ui: PlayerUi, onOpen: () -> Unit) {
    val item = ui.current ?: return
    val cs = MaterialTheme.colorScheme
    val s = LocalSettings.current
    val fav = item.mediaId in s.favs
    Surface(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).pointerInput(Unit) {
            var dx = 0f
            detectHorizontalDragGestures(
                onDragStart = { dx = 0f },
                onDragEnd = { if (dx < -120f) ui.c.seekToNext() else if (dx > 120f) ui.c.seekToPreviousMediaItem() },
                onHorizontalDrag = { _, d -> dx += d }
            )
        },
        shape = RoundedCornerShape(20.dp), color = cs.surface, shadowElevation = 6.dp
    ) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(item.artUri(), 128, Modifier.size(46.dp), 10)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.mediaMetadata.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Text(item.mediaMetadata.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurface.copy(0.6f), fontSize = 12.sp)
                }
                IconButton({ item.mediaId.toLongOrNull()?.let { s.toggleFav(it) } }) {
                    Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, Modifier.size(22.dp), tint = if (fav) cs.primary else cs.onSurface.copy(0.6f))
                }
                IconButton({ ui.toggle() }) { Icon(if (ui.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(30.dp)) }
                IconButton({ ui.c.seekToNext() }) { Icon(Icons.Rounded.SkipNext, null) }
            }
            LinearProgressIndicator(
                progress = { if (ui.dur > 0) ui.pos / ui.dur.toFloat() else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp), color = cs.primary, trackColor = Color.Transparent
            )
        }
    }
}

// ---------- Now playing ----------
@Composable
fun NowPlaying(ui: PlayerUi, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val item = ui.current
    val uri = item?.artUri()
    val bmp = rememberArt(uri, 600)
    val cs = MaterialTheme.colorScheme
    val pager = rememberPagerState { 4 }
    val scope = rememberCoroutineScope()
    var drag by remember { mutableStateOf<Float?>(null) }

    var showSleep by remember { mutableStateOf(false) }
    if (showSleep) AlertDialog(
        onDismissRequest = { showSleep = false },
        title = { Text("Sleep timer") },
        text = {
            Column {
                listOf(10, 20, 30, 45, 60).forEach { m ->
                    TextButton(onClick = { PlaybackService.setSleep(m * 60_000L); showSleep = false }) { Text("$m min") }
                }
                if (ui.sleepAt > 0) TextButton(onClick = { PlaybackService.setSleep(0L); showSleep = false }) { Text("Turn off") }
            }
        },
        confirmButton = { TextButton(onClick = { showSleep = false }) { Text("Close") } }
    )
    val spectrum = remember { Spectrum() }
    var hasRec by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val recLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasRec = it }
    DisposableEffect(hasRec, item?.mediaId, ui.playing) {
        if (hasRec && ui.playing) {
            val sid = PlaybackService.player?.audioSessionId ?: 0
            if (sid != 0) spectrum.start(sid)
        }
        onDispose { spectrum.stop() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            if (!ui.playing) spectrum.decay() else if (!spectrum.live) spectrum.fallback()
            delay(40)
        }
    }

    Box(Modifier.fillMaxSize().background(cs.background)) {
        if (bmp != null) Image(
            bmp.asImageBitmap(), null,
            Modifier.fillMaxSize().blur(70.dp).alpha(0.45f), contentScale = ContentScale.Crop
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, cs.background.copy(0.9f)))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(32.dp)) }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("Cover", "Visual", "Lyrics", "Queue").forEachIndexed { i, t ->
                        Text(
                            t, fontWeight = FontWeight.Medium, fontSize = 12.sp,
                            color = if (pager.currentPage == i) cs.primary else cs.onBackground.copy(0.6f),
                            modifier = Modifier.clip(RoundedCornerShape(20.dp))
                                .clickable { scope.launch { pager.animateScrollToPage(i) } }
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                        )
                    }
                }
                IconButton({ showSleep = true }) {
                    Icon(Icons.Rounded.Timer, null, tint = if (ui.sleepAt > 0) cs.primary else cs.onBackground.copy(0.7f))
                }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                when (page) {
                    0 -> CoverPage(uri, item, spectrum)
                    1 -> VisualizerPage(spectrum, uri, hasRec) { recLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    2 -> LyricsPage(ui)
                    else -> QueuePage(ui)
                }
            }
            val frac = drag ?: if (ui.dur > 0) ui.pos / ui.dur.toFloat() else 0f
            Slider(
                value = frac.coerceIn(0f, 1f), onValueChange = { drag = it },
                onValueChangeFinished = { drag?.let { ui.c.seekTo((it * ui.dur).toLong()) }; drag = null },
                colors = SliderDefaults.colors(
                    thumbColor = cs.primary, activeTrackColor = cs.primary, inactiveTrackColor = cs.onBackground.copy(0.2f)
                )
            )
            Row(Modifier.fillMaxWidth()) {
                Text(fmt((frac * ui.dur).toLong()), fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
                Spacer(Modifier.weight(1f))
                Text(fmt(ui.dur), fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton({ ui.c.shuffleModeEnabled = !ui.shuffle }) {
                    Icon(Icons.Rounded.Shuffle, null, tint = if (ui.shuffle) cs.primary else cs.onBackground.copy(0.7f))
                }
                IconButton({ ui.c.seekToPrevious() }) { Icon(Icons.Rounded.SkipPrevious, null, Modifier.size(40.dp)) }
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(cs.primary).clickable { ui.toggle() },
                    contentAlignment = Alignment.Center
                ) { Icon(if (ui.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(40.dp), tint = cs.onPrimary) }
                IconButton({ ui.c.seekToNext() }) { Icon(Icons.Rounded.SkipNext, null, Modifier.size(40.dp)) }
                IconButton({ ui.cycleRepeat() }) {
                    Icon(
                        if (ui.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, null,
                        tint = if (ui.repeat != Player.REPEAT_MODE_OFF) cs.primary else cs.onBackground.copy(0.7f)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CoverPage(uri: Uri?, item: MediaItem?, sp: Spectrum) {
    val cs = MaterialTheme.colorScheme
    val s = LocalSettings.current
    val tracks = LocalTracks.current
    val deleter = LocalDeleter.current
    val fav = item?.mediaId in s.favs
    val track = remember(item?.mediaId, tracks) { tracks.firstOrNull { it.id.toString() == item?.mediaId } }
    var menu by remember { mutableStateOf(false) }
    var addPl by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Art(uri, 600, Modifier.fillMaxWidth(0.8f).aspectRatio(1f), 28)
        Spacer(Modifier.height(14.dp))
        MiniBars(sp, Modifier.fillMaxWidth().height(44.dp))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item?.mediaMetadata?.title?.toString() ?: "", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(item?.mediaMetadata?.artist?.toString() ?: "", fontSize = 16.sp, color = cs.onBackground.copy(0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item?.mediaMetadata?.albumTitle?.toString() ?: "", fontSize = 13.sp, color = cs.onBackground.copy(0.5f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ item?.mediaId?.toLongOrNull()?.let { s.toggleFav(it) } }) {
                Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, Modifier.size(28.dp), tint = if (fav) cs.primary else cs.onBackground.copy(0.7f))
            }
            if (track != null) {
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, null, tint = cs.onBackground.copy(0.7f)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; addPl = true })
                        DropdownMenuItem(text = { Text("Edit details") }, onClick = { menu = false; edit = true })
                        DropdownMenuItem(
                            text = { Text("Delete from device", color = cs.error) },
                            onClick = { menu = false; deleter(track) }
                        )
                    }
                }
            }
        }
    }
    if (addPl && track != null) AddToPlaylistDialog(track.id) { addPl = false }
    if (edit && track != null) EditTrackDialog(track) { edit = false }
}

@Composable
private fun LyricsPage(ui: PlayerUi) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val s = LocalSettings.current
    val id = ui.current?.mediaId?.toLongOrNull()
    var version by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    val lines = remember(id, version) { if (id == null) emptyList() else Lyrics.load(ctx, id) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null && id != null) {
            runCatching {
                val t = ctx.contentResolver.openInputStream(u)?.bufferedReader()?.use { it.readText() }
                if (t != null) Lyrics.save(ctx, id, t)
            }
            version++
        }
    }
    LaunchedEffect(id, version, s.autoLyrics) {
        if (id == null || !s.autoLyrics || lines.isNotEmpty() || Lyrics.hasNone(ctx, id)) return@LaunchedEffect
        val md = ui.current?.mediaMetadata ?: return@LaunchedEffect
        val title = md.title?.toString() ?: return@LaunchedEffect
        val artist = md.artist?.toString() ?: return@LaunchedEffect
        if (artist == "Unknown artist") return@LaunchedEffect
        val album = md.albumTitle?.toString() ?: ""
        val secs = (ui.c.duration.coerceAtLeast(0L) / 1000).toInt()
        searching = true
        var failed = false
        val res = withContext(Dispatchers.IO) {
            try { Lyrics.fetch(title, artist, album, secs) } catch (e: Exception) { failed = true; null }
        }
        searching = false
        if (res != null) { Lyrics.save(ctx, id, res); version++ } else if (!failed) Lyrics.markNone(ctx, id)
    }
    if (lines.isEmpty()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (searching) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                Spacer(Modifier.height(12.dp))
                Text("Searching for lyrics...", color = cs.onBackground.copy(0.7f))
            } else {
                Text("No lyrics for this song", color = cs.onBackground.copy(0.7f))
                Spacer(Modifier.height(6.dp))
                Text("Supports .lrc, including word-by-word sync", fontSize = 12.sp, color = cs.onBackground.copy(0.5f))
                Spacer(Modifier.height(12.dp))
                Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Add LRC file") }
            }
        }
    } else {
        val cur = lines.indexOfLast { it.timeMs <= ui.pos }.coerceAtLeast(0)
        val state = rememberLazyListState()
        LaunchedEffect(cur) { state.animateScrollToItem(cur, -240) }
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.align(Alignment.End)) { Text("Replace", fontSize = 12.sp) }
            LazyColumn(Modifier.weight(1f), state = state, contentPadding = PaddingValues(vertical = 120.dp)) {
                itemsIndexed(lines) { i, l ->
                    val dist = abs(i - cur)
                    val a by animateFloatAsState(when (dist) { 0 -> 1f; 1 -> 0.55f; 2 -> 0.4f; else -> 0.28f }, label = "lyricA")
                    val br by animateDpAsState((dist * 1.5f).coerceAtMost(5f).dp, label = "lyricB")
                    val ink = cs.onBackground
                    val text: AnnotatedString =
                        if (i == cur && l.words.isNotEmpty()) buildAnnotatedString {
                            l.words.forEach { (t, w) ->
                                withStyle(SpanStyle(color = if (ui.pos >= t) ink else ink.copy(0.45f))) { append(w) }
                            }
                        } else AnnotatedString(l.text.ifBlank { "♪ ♪ ♪" })
                    Text(
                        text, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp,
                        color = ink.copy(alpha = a),
                        modifier = Modifier.fillMaxWidth()
                            .clickable { ui.c.seekTo(l.timeMs) }
                            .padding(vertical = 8.dp)
                            .blur(br, BlurredEdgeTreatment.Unbounded)
                    )
                }
            }
        }
    }
}

@Composable
private fun QueuePage(ui: PlayerUi) {
    val cs = MaterialTheme.colorScheme
    val ver = ui.qv
    val items = remember(ver) { (0 until ui.c.mediaItemCount).map { ui.c.getMediaItemAt(it) } }
    val curIdx = ui.c.currentMediaItemIndex
    val now = items.getOrNull(curIdx)
    LazyColumn(Modifier.fillMaxSize()) {
        if (now != null) {
            item {
                Text(
                    "Now playing · ${now.mediaMetadata.albumTitle ?: ""}", fontSize = 11.sp, letterSpacing = 1.sp,
                    color = cs.onBackground.copy(0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                )
                QueueRow(now, true) { }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Up next", fontSize = 11.sp, letterSpacing = 1.sp, color = cs.onBackground.copy(0.6f), modifier = Modifier.weight(1f))
                TextButton(onClick = { if (curIdx + 1 < ui.c.mediaItemCount) ui.c.removeMediaItems(curIdx + 1, ui.c.mediaItemCount) }) {
                    Text("Clear", fontSize = 12.sp)
                }
            }
        }
        itemsIndexed(items.drop(curIdx + 1)) { k, m ->
            val real = curIdx + 1 + k
            QueueRow(m, false) { ui.c.seekTo(real, 0L); ui.c.play() }
        }
    }
}

@Composable
private fun QueueRow(m: MediaItem, active: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(m.artUri(), 128, Modifier.size(46.dp), 10)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.mediaMetadata.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) cs.primary else cs.onBackground, fontWeight = FontWeight.Medium)
            Text(m.mediaMetadata.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground.copy(0.6f), fontSize = 12.sp)
        }
    }
}
