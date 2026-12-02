package app.lumo

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val artCache = LruCache<String, Bitmap>(120)

@Composable
fun rememberArt(uri: Uri?, px: Int): Bitmap? {
    val ctx = LocalContext.current
    return produceState<Bitmap?>(null, uri, px) {
        if (uri == null) { value = null; return@produceState }
        val key = "$uri@$px"
        value = artCache[key] ?: withContext(Dispatchers.IO) {
            runCatching {
                if (uri.scheme == "http" || uri.scheme == "https")
                    java.net.URL(uri.toString()).openStream().use { android.graphics.BitmapFactory.decodeStream(it) }
                else ctx.contentResolver.loadThumbnail(uri, Size(px, px), null)
            }.getOrNull()
        }?.also { artCache.put(key, it) }
    }.value
}

@Composable
fun Art(uri: Uri?, size: Int, modifier: Modifier, radius: Int = 12, circle: Boolean = false) {
    val bmp = rememberArt(uri, size)
    val cs = MaterialTheme.colorScheme
    val shape = if (circle) CircleShape else RoundedCornerShape(radius.dp)
    Box(modifier.clip(shape).background(cs.surface), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, tint = cs.onSurface.copy(0.3f))
    }
}

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

fun Track.toItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString()).setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
            .setArtworkUri(Uri.parse("content://media/external/audio/albumart/$albumId")).build()
    ).build()

fun MediaItem.artUri(): Uri? {
    val u = localConfiguration?.uri
    return if (u != null && u.scheme == "content") u else mediaMetadata.artworkUri
}

fun PlayerUi?.isActive(t: Track): Boolean = this?.current?.mediaId == t.id.toString()

@Composable
fun SectionTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 22.dp, 16.dp, 10.dp))
}

@Composable
fun TrackRow(t: Track, active: Boolean, index: Int? = null, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val s = LocalSettings.current
    val player = LocalPlayer.current
    val deleter = LocalDeleter.current
    val isFav = t.id.toString() in s.favs
    var menu by remember { mutableStateOf(false) }
    var addPl by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(if (active) cs.primary.copy(0.10f) else Color.Transparent)
            .clickable(onClick = onClick).padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (index != null) {
            Box(Modifier.width(30.dp)) {
                if (active) Icon(Icons.Rounded.MusicNote, null, Modifier.size(16.dp), tint = cs.primary)
                else Text("${index + 1}", color = cs.onBackground.copy(0.5f), fontSize = 13.sp)
            }
        } else { Art(t.uri, 128, Modifier.size(52.dp), 10); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) cs.primary else cs.onBackground, fontWeight = FontWeight.Medium)
            Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground.copy(0.6f), fontSize = 13.sp)
        }
        if (isFav) { Icon(Icons.Rounded.Favorite, null, Modifier.size(16.dp), tint = cs.primary); Spacer(Modifier.width(8.dp)) }
        Text(fmt(t.durationMs), color = cs.onBackground.copy(0.5f), fontSize = 12.sp)
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.MoreVert, null, tint = cs.onBackground.copy(0.6f))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Play next") }, onClick = {
                    menu = false
                    player?.let { it.c.addMediaItem(minOf(it.c.currentMediaItemIndex + 1, it.c.mediaItemCount), t.toItem()) }
                })
                DropdownMenuItem(text = { Text("Add to queue") }, onClick = {
                    menu = false
                    player?.c?.addMediaItem(t.toItem())
                })
                DropdownMenuItem(text = { Text(if (isFav) "Remove from favorites" else "Add to favorites") }, onClick = {
                    menu = false
                    s.toggleFav(t.id)
                })
                DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; addPl = true })
                if (onRemove != null) {
                    DropdownMenuItem(text = { Text("Remove from this playlist") }, onClick = { menu = false; onRemove() })
                }
                DropdownMenuItem(text = { Text("Edit details") }, onClick = { menu = false; edit = true })
                DropdownMenuItem(
                    text = { Text("Delete from device", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; deleter(t) }
                )
            }
        }
    }
    if (addPl) AddToPlaylistDialog(t.id) { addPl = false }
    if (edit) EditTrackDialog(t) { edit = false }
}

@Composable
fun EditTrackDialog(t: Track, onDismiss: () -> Unit) {
    val s = LocalSettings.current
    var title by remember { mutableStateOf(t.title) }
    var artist by remember { mutableStateOf(t.artist) }
    var album by remember { mutableStateOf(t.album) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, singleLine = true, label = { Text("Title") })
                OutlinedTextField(artist, { artist = it }, singleLine = true, label = { Text("Artist") })
                OutlinedTextField(album, { album = it }, singleLine = true, label = { Text("Album") })
                Text(
                    "Saved inside Lumo. The audio file itself is not changed.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.6f)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                s.setEdit(t.id, title.trim(), artist.trim(), album.trim())
                LibraryEvents.version++
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { s.clearEdit(t.id); LibraryEvents.version++; onDismiss() }) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun TrackCard(t: Track, subtitle: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        Art(t.uri, 300, Modifier.fillMaxWidth().aspectRatio(1f), 16)
        Spacer(Modifier.height(8.dp))
        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Text(subtitle ?: t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground.copy(0.6f), fontSize = 12.sp)
    }
}

@Composable
fun AlbumCard(t: Track, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        Art(t.uri, 400, Modifier.fillMaxWidth().aspectRatio(1f), 16)
        Spacer(Modifier.height(8.dp))
        Text(t.album, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground.copy(0.6f), fontSize = 13.sp)
    }
}

@Composable
fun ArtistBubble(name: String, t: Track, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Art(t.uri, 300, Modifier.size(104.dp), circle = true)
        Spacer(Modifier.height(8.dp))
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, modifier = Modifier.width(104.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun PlayShuffle(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play")
        }
        FilledTonalButton(onClick = onShuffle, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle")
        }
    }
}
