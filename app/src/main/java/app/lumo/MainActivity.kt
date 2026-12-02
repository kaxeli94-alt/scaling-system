package app.lumo

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LumoStudioApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LumoStudioApp() {
    val context = LocalContext.current

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        )
    }

    var tracks by remember {
        mutableStateOf(if (hasPermission) MusicRepository.loadLocalTracks(context) else emptyList())
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            tracks = MusicRepository.loadLocalTracks(context)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(audioPermission)
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var onlyFavorites by remember { mutableStateOf(false) }
    var favoriteIds by remember { mutableStateOf(setOf<Long>()) }

    var activeTrack by remember { mutableStateOf<TrackItem?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var bassBoost by remember { mutableFloatStateOf(0.25f) }
    var showStudioDrawer by remember { mutableStateOf(false) }

    var sleepTimerMinutes by remember { mutableStateOf<Int?>(null) }
    var remainingSeconds by remember { mutableIntStateOf(0) }

    var trackPendingDelete by remember { mutableStateOf<TrackItem?>(null) }
    var pendingConsentTrack by remember { mutableStateOf<TrackItem?>(null) }

    var controller by remember { mutableStateOf<MediaController?>(null) }

    DisposableEffect(context) {
        val sessionToken = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        future.addListener(
            {
                val mc = future.get()
                controller = mc
                mc.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        val id = mediaItem?.mediaId?.toLongOrNull()
                        if (id != null) {
                            activeTrack = tracks.firstOrNull { it.id == id }
                        }
                    }
                })
            },
            ContextCompat.getMainExecutor(context)
        )

        onDispose {
            MediaController.releaseFuture(future)
        }
    }

    LaunchedEffect(playbackSpeed, controller) {
        controller?.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes != null && remainingSeconds > 0) {
            while (remainingSeconds > 0) {
                delay(1000L)
                remainingSeconds -= 1
            }
            controller?.pause()
            isPlaying = false
            sleepTimerMinutes = null
            Toast.makeText(context, "Sleep timer finished — playback paused", Toast.LENGTH_SHORT).show()
        }
    }

    val filteredTracks = remember(tracks, searchQuery, onlyFavorites, favoriteIds) {
        tracks.filter { item ->
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.artist.contains(searchQuery, ignoreCase = true) ||
                item.album.contains(searchQuery, ignoreCase = true)
            val matchesFav = !onlyFavorites || favoriteIds.contains(item.id)
            matchesQuery && matchesFav
        }
    }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val target = pendingConsentTrack
        pendingConsentTrack = null
        if (MusicRepository.isDeleteResultGranted(result.resultCode) && target != null) {
            tracks = tracks.filterNot { it.id == target.id }
            favoriteIds = favoriteIds - target.id
            if (activeTrack?.id == target.id) {
                val next = tracks.firstOrNull()
                activeTrack = next
                if (next != null) {
                    controller?.setMediaItem(
                        MediaItem.Builder()
                            .setMediaId(next.id.toString())
                            .setUri(next.uri)
                            .build()
                    )
                    controller?.prepare()
                } else {
                    controller?.stop()
                    isPlaying = false
                }
            }
            Toast.makeText(context, "Deleted \"${target.title}\"", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Delete cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    fun playTrack(track: TrackItem) {
        activeTrack = track
        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.uri)
            .build()
        controller?.apply {
            setMediaItem(mediaItem)
            setPlaybackSpeed(playbackSpeed)
            prepare()
            play()
        }
    }

    val colorScheme = darkColorScheme(
        primary = Color(0xFF26E8FF),
        secondary = Color(0xFF8B5CF6),
        background = Color(0xFF07090E),
        surface = Color(0xFF101520),
        surfaceVariant = Color(0xFF192234),
        onBackground = Color(0xFFF5F8FC),
        onSurface = Color(0xFFF5F8FC),
        error = Color(0xFFFF5252)
    )

    MaterialTheme(colorScheme = colorScheme) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "LUMO",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black
                            )
                            val timerSuffix = sleepTimerMinutes?.let {
                                " • Sleep ${remainingSeconds / 60}:${"%02d".format(remainingSeconds % 60)}"
                            } ?: ""
                            Text(
                                text = "${filteredTracks.size} tracks • ${"%.2f".format(playbackSpeed)}x$timerSuffix",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { onlyFavorites = !onlyFavorites }) {
                            Icon(
                                imageVector = if (onlyFavorites) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favorites Filter",
                                tint = if (onlyFavorites) Color(0xFFFF4D8D) else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = { showStudioDrawer = !showStudioDrawer }) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Sound Studio",
                                tint = if (showStudioDrawer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = {
                                val nextMin = when (sleepTimerMinutes) {
                                    null -> 15
                                    15 -> 30
                                    30 -> 60
                                    else -> null
                                }
                                sleepTimerMinutes = nextMin
                                remainingSeconds = (nextMin ?: 0) * 60
                                Toast.makeText(
                                    context,
                                    if (nextMin != null) "Sleep timer: $nextMin min" else "Sleep timer off",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (sleepTimerMinutes != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = {
                                if (hasPermission) {
                                    tracks = MusicRepository.loadLocalTracks(context)
                                    Toast.makeText(context, "Library synced", Toast.LENGTH_SHORT).show()
                                } else {
                                    permissionLauncher.launch(audioPermission)
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            },
            bottomBar = {
                activeTrack?.let { current ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 10.dp,
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            LiveWaveformBar(isPlaying = isPlaying)
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = current.title,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = current.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (isPlaying) controller?.pause() else controller?.play()
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.PauseCircleFilled else Icons.Rounded.PlayCircleFilled,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                                IconButton(onClick = { trackPendingDelete = current }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete Track",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0E1729),
                                MaterialTheme.colorScheme.background
                            )
                        )
                    )
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 10.dp),
                    singleLine = true,
                    placeholder = { Text("Search tracks, artists, albums...") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp)
                )

                if (showStudioDrawer) {
                    StudioTuningCard(
                        playbackSpeed = playbackSpeed,
                        onSpeedChange = { playbackSpeed = it },
                        bassBoost = bassBoost,
                        onBassChange = { bassBoost = it },
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                if (!hasPermission) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Audio permission is required",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = { permissionLauncher.launch(audioPermission) }) {
                                Text("Grant Access")
                            }
                        }
                    }
                } else if (filteredTracks.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No matching tracks",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredTracks, key = { it.id }) { track ->
                            val isSelected = activeTrack?.id == track.id
                            val isFav = favoriteIds.contains(track.id)

                            Surface(
                                onClick = { playTrack(track) },
                                shape = RoundedCornerShape(18.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.surfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.background),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isSelected && isPlaying) {
                                                Icons.Rounded.GraphicEq
                                            } else {
                                                Icons.Rounded.MusicNote
                                            },
                                            contentDescription = null,
                                            tint = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                            }
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${track.artist} • ${track.album}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            favoriteIds = if (isFav) {
                                                favoriteIds - track.id
                                            } else {
                                                favoriteIds + track.id
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = "Favorite",
                                            tint = if (isFav) Color(0xFFFF4D8D) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                        )
                                    }

                                    IconButton(onClick = { trackPendingDelete = track }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete ${track.title}",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        trackPendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { trackPendingDelete = null },
                title = { Text("Delete track?") },
                text = {
                    Text("Permanently remove \"${target.title}\" from device storage?")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            trackPendingDelete = null
                            pendingConsentTrack = target
                            MusicRepository.launchDeleteIfNeeded(
                                context = context,
                                track = target,
                                launcher = deleteConsentLauncher,
                                onDeletedImmediately = {
                                    pendingConsentTrack = null
                                    tracks = tracks.filterNot { it.id == target.id }
                                    favoriteIds = favoriteIds - target.id
                                    if (activeTrack?.id == target.id) {
                                        val next = tracks.firstOrNull()
                                        activeTrack = next
                                        if (next != null) {
                                            playTrack(next)
                                        } else {
                                            controller?.stop()
                                            isPlaying = false
                                        }
                                    }
                                    Toast.makeText(context, "Deleted \"${target.title}\"", Toast.LENGTH_SHORT).show()
                                },
                                onError = { err ->
                                    pendingConsentTrack = null
                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { trackPendingDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
