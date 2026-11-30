package app.lumo

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

sealed interface Route
data class AlbumR(val id: Long) : Route
data class ArtistR(val name: String) : Route

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val settings = remember { Settings(ctx) }
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = it[perm] == true }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(
            if (Build.VERSION.SDK_INT >= 33) arrayOf(perm, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(perm)
        )
    }
    val tracks by produceState(emptyList<Track>(), granted, LibraryEvents.version) {
        if (granted) value = withContext(Dispatchers.IO) { MusicRepository.load(ctx) }
    }
    val ui by produceState<PlayerUi?>(null) {
        val f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync()
        var holder: PlayerUi? = null
        f.addListener({ holder = PlayerUi(f.get()); value = holder }, ContextCompat.getMainExecutor(ctx))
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

    LumoTheme(settings, lastArt) {
        CompositionLocalProvider(LocalSettings provides settings) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Root(settings, granted, { launcher.launch(arrayOf(perm)) }, tracks, p)
            }
        }
    }
}

@Composable
fun Root(settings: Settings, granted: Boolean, onRequest: () -> Unit, tracks: List<Track>, ui: PlayerUi?) {
    val cs = MaterialTheme.colorScheme
    var tab by remember { mutableIntStateOf(0) }
    val stack = remember { mutableStateListOf<Route>() }
    var showNow by remember { mutableStateOf(false) }
    BackHandler(showNow) { showNow = false }
    BackHandler(!showNow && stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }

    fun openAlbum(id: Long) { stack.add(AlbumR(id)) }
    fun openArtist(n: String) { stack.add(ArtistR(n)) }
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = cs.background,
            bottomBar = {
                Column {
                    if (ui?.current != null) {
                        Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) { MiniPlayer(ui) { showNow = true } }
                    }
                    NavigationBar(containerColor = cs.surface) {
                        listOf(
                            "მთავარი" to Icons.Rounded.Home,
                            "ძებნა" to Icons.Rounded.Search,
                            "ბიბლიოთეკა" to Icons.Rounded.LibraryMusic,
                            "პარამეტრები" to Icons.Rounded.Settings
                        ).forEachIndexed { i, (label, icon) ->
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
        ) { pad ->
            Box(Modifier.background(Brush.verticalGradient(listOf(cs.primary.copy(0.22f), Color.Transparent), endY = 1200f)).padding(pad).statusBarsPadding()) {
                if (!granted) {
                    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(64.dp), tint = cs.primary)
                        Spacer(Modifier.height(16.dp))
                        Text("მუსიკის ფაილებზე წვდომა საჭიროა", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onRequest) { Text("ნებართვის მიცემა") }
                    }
                } else {
                    val top = stack.lastOrNull()
                    when {
                        top is AlbumR -> AlbumScreen(top.id, tracks, ui, { back() }) { openArtist(it) }
                        top is ArtistR -> ArtistScreen(top.name, tracks, ui, { back() }) { openAlbum(it) }
                        tab == 0 -> HomeScreen(tracks, ui, { openAlbum(it) }) { openArtist(it) }
                        tab == 1 -> SearchScreen(tracks, ui, { openAlbum(it) }) { openArtist(it) }
                        tab == 2 -> LibraryScreen(tracks, ui, { openAlbum(it) }) { openArtist(it) }
                        else -> SettingsScreen(settings)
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
