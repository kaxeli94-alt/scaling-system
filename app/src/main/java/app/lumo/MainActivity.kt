package app.lumo

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

sealed interface Route
data class AlbumR(val id: Long) : Route
data class ArtistR(val name: String) : Route
data class PlR(val name: String) : Route
object EqR : Route

val LocalPlayer = staticCompositionLocalOf<PlayerUi?> { null }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

private fun shiftHue(c: Color, deg: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(c.toArgb(), hsl)
    hsl[0] = (hsl[0] + deg) % 360f
    hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
    hsl[2] = hsl[2].coerceIn(0.4f, 0.7f)
    return Color(ColorUtils.HSLToColor(hsl))
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val settings = LumoApp.settings
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = it[perm] == true }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(
            if (Build.VERSION.SDK_INT >= 33) arrayOf(perm, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(perm)
        )
    }
    val tracks by produceState(emptyList<Track>(), granted, LibraryEvents.version, settings.showAll, settings.edits) {
        if (granted) value = withContext(Dispatchers.IO) { MusicRepository.load(ctx, settings.showAll, settings.edits) }
    }
    val ui by produceState<PlayerUi?>(null) {
        val f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync()
        var holder: PlayerUi? = null
        f.addListener({ holder = PlayerUi(f.get(), settings); value = holder }, ContextCompat.getMainExecutor(ctx))
        awaitDispose { holder?.release(); MediaController.releaseFuture(f) }
    }
    LaunchedEffect(ui) { while (true) { ui?.refresh(); delay(250) } }

    val p = ui
    val smallArt = rememberArt(p?.current?.artUri(), 96)
    val art by produceState<ArtColors?>(null, smallArt) {
        val b = smallArt
        value = if (b == null) null else withContext(Dispatchers.Default) {
            val pal = Palette.from(b).generate()
            val fb = pal.getDominantColor(0xFFB69CFF.toInt())
            ArtColors(Color(pal.getVibrantColor(fb)), Color(pal.getDarkMutedColor(fb)))
        }
    }
    var lastArt by remember { mutableStateOf<ArtColors?>(null) }
    LaunchedEffect(art) { if (art != null) lastArt = art }

    val deleter = rememberDeleter { t ->
        p?.let { pl ->
            for (i in pl.c.mediaItemCount - 1 downTo 0) {
                if (pl.c.getMediaItemAt(i).mediaId == t.id.toString()) pl.c.removeMediaItem(i)
            }
        }
        LibraryEvents.version++
        Toast.makeText(ctx, "Deleted \"${t.title}\"", Toast.LENGTH_SHORT).show()
    }

    LumoTheme(settings, lastArt) {
        CompositionLocalProvider(
            LocalSettings provides settings, LocalPlayer provides p,
            LocalDeleter provides deleter, LocalTracks provides tracks
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Root(settings, granted, { launcher.launch(arrayOf(perm)) }, tracks, p)
            }
        }
    }
}

@Composable
fun Root(settings: Settings, granted: Boolean, onRequest: () -> Unit, tracks: List<Track>, ui: PlayerUi?) {
    val cs = MaterialTheme.colorScheme
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    var tab by remember { mutableIntStateOf(0) }
    val stack = remember { mutableStateListOf<Route>() }
    var showNow by remember { mutableStateOf(false) }
    BackHandler(showNow) { showNow = false }
    BackHandler(!showNow && stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
    LaunchedEffect(ui?.current) { if (ui?.current == null) showNow = false }

    fun openAlbum(id: Long) { stack.add(AlbumR(id)) }
    fun openArtist(n: String) { stack.add(ArtistR(n)) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    val top = stack.lastOrNull()
    val tintUri: Uri? = when (top) {
        is AlbumR -> tracks.firstOrNull { it.albumId == top.id }?.uri
        is ArtistR -> tracks.firstOrNull { it.artist == top.name }?.uri
        else -> null
    }
    val artTint = rememberArtTint(tintUri)
    val pageTint = when {
        artTint != null -> artTint
        top is PlR || top is EqR -> shiftHue(cs.primary, 200f)
        tab == 0 -> cs.primary
        tab == 1 -> shiftHue(cs.primary, 70f)
        tab == 2 -> shiftHue(cs.primary, 150f)
        else -> shiftHue(cs.primary, 250f)
    }
    val glow by animateColorAsState(pageTint, tween(600), label = "glow")
    val nav = listOf(
        "Home" to Icons.Rounded.Home,
        "Search" to Icons.Rounded.Search,
        "Library" to Icons.Rounded.LibraryMusic,
        "Settings" to Icons.Rounded.Settings
    )

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = cs.background,
            bottomBar = {
                Column {
                    if (ui?.current != null) {
                        Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) { MiniPlayer(ui) { showNow = true } }
                    }
                    if (!wide) {
                        NavigationBar(containerColor = cs.surface) {
                            nav.forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(
                                    selected = tab == i, onClick = { tab = i; stack.clear() },
                                    icon = { Icon(icon, null) }, label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        indicatorColor = cs.primary.copy(0.2f), selectedIconColor = cs.primary, selectedTextColor = cs.primary
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { pad ->
            Row(Modifier.padding(pad)) {
                if (wide) {
                    NavigationRail(containerColor = cs.surface) {
                        Spacer(Modifier.height(12.dp))
                        nav.forEachIndexed { i, (label, icon) ->
                            NavigationRailItem(
                                selected = tab == i, onClick = { tab = i; stack.clear() },
                                icon = { Icon(icon, null) }, label = { Text(label, fontSize = 11.sp) },
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = cs.primary.copy(0.2f), selectedIconColor = cs.primary, selectedTextColor = cs.primary
                                )
                            )
                        }
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(glow.copy(0.34f), glow.copy(0.10f), Color.Transparent), endY = 1500f))
                        .statusBarsPadding()
                ) {
                    if (!granted) {
                        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(64.dp), tint = cs.primary)
                            Spacer(Modifier.height(16.dp))
                            Text("Lumo needs access to your music files", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = onRequest) { Text("Grant permission") }
                        }
                    } else {
                        when {
                            top is AlbumR -> AlbumScreen(top.id, tracks, ui, { back() }) { openArtist(it) }
                            top is ArtistR -> ArtistScreen(top.name, tracks, ui, { back() }) { openAlbum(it) }
                            top is PlR -> PlaylistScreen(top.name, tracks, ui) { back() }
                            top is EqR -> EqualizerScreen(ui) { back() }
                            tab == 0 -> HomeScreen(tracks, ui, { openAlbum(it) }) { openArtist(it) }
                            tab == 1 -> SearchScreen(tracks, ui, { openAlbum(it) }) { openArtist(it) }
                            tab == 2 -> LibraryScreen(tracks, ui, { openAlbum(it) }, { openArtist(it) }) { stack.add(PlR(it)) }
                            else -> SettingsScreen(settings, tracks.size) { stack.add(EqR) }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            showNow && ui != null,
            enter = slideInVertically(tween(300)) { it }, exit = slideOutVertically(tween(250)) { it }
        ) { if (ui != null) NowPlaying(ui) { showNow = false } }
    }
}
