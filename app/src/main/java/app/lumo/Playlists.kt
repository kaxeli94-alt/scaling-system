package app.lumo

import android.content.Intent
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

@Composable
fun NameDialog(title: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onOk(text.trim()) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AddToPlaylistDialog(trackId: Long, onDismiss: () -> Unit) {
    val s = LocalSettings.current
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("New playlist", { creating = false }) {
            s.createPlaylist(it)
            s.addToPlaylist(it, trackId)
            onDismiss()
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Add to playlist") },
            text = {
                Column {
                    TextButton(onClick = { creating = true }) { Text("+ New playlist") }
                    s.playlists.keys.forEach { name ->
                        TextButton(onClick = { s.addToPlaylist(name, trackId); onDismiss() }) { Text(name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
        )
    }
}

@Composable
fun PlaylistsTab(all: List<Track>, onOpen: (String) -> Unit) {
    val s = LocalSettings.current
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var creating by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(u)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            val docName = runCatching {
                ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            if (text != null) {
                val wanted = text.lines().map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }
                    .map { it.substringAfterLast('/').substringAfterLast('\\').lowercase() }
                val byName = all.groupBy { it.fileName.lowercase() }
                val ids = wanted.mapNotNull { byName[it]?.firstOrNull()?.id }.distinct()
                val base = (docName ?: "Imported").substringBeforeLast('.').ifBlank { "Imported" }
                var name = base
                var n = 2
                while (name in s.playlists) { name = "$base ($n)"; n++ }
                s.setPlaylist(name, ids)
                Toast.makeText(ctx, "Imported ${ids.size} of ${wanted.size} songs", Toast.LENGTH_LONG).show()
            }
        }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().clickable { creating = true }.padding(16.dp, 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(cs.primary.copy(0.18f)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Add, null, tint = cs.primary) }
                Spacer(Modifier.width(14.dp))
                Text("New playlist", fontWeight = FontWeight.Medium, color = cs.primary)
            }
            Row(
                Modifier.fillMaxWidth().clickable { picker.launch(arrayOf("*/*")) }.padding(16.dp, 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(cs.primary.copy(0.18f)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.FileOpen, null, tint = cs.primary) }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Import M3U file", fontWeight = FontWeight.Medium, color = cs.primary)
                    Text("Matches songs by file name", fontSize = 12.sp, color = cs.onBackground.copy(0.6f))
                }
            }
        }
        items(s.playlists.keys.toList()) { name ->
            val ids = s.playlists[name] ?: emptyList()
            val first = all.firstOrNull { it.id in ids }
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(name) }.padding(16.dp, 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Art(first?.uri, 128, Modifier.size(52.dp), 10)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${ids.size} songs", fontSize = 13.sp, color = cs.onBackground.copy(0.6f))
                }
            }
        }
    }
    if (creating) NameDialog("New playlist", { creating = false }) { s.createPlaylist(it); creating = false }
}

@Composable
fun PlaylistScreen(name: String, all: List<Track>, ui: PlayerUi?, onBack: () -> Unit) {
    val s = LocalSettings.current
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val ids = s.playlists[name] ?: emptyList()
    val tracks = remember(all, ids) {
        val byId = all.associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }
    var confirm by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack, Modifier.padding(4.dp)) { Icon(Icons.Rounded.ArrowBack, null) }
                Spacer(Modifier.weight(1f))
                IconButton({
                    val m3u = buildString {
                        append("#EXTM3U\n")
                        tracks.forEach { append("#EXTINF:${it.durationMs / 1000},${it.artist} - ${it.title}\n${it.fileName}\n") }
                    }
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "$name.m3u")
                        putExtra(Intent.EXTRA_TEXT, m3u)
                    }
                    ctx.startActivity(Intent.createChooser(send, "Export playlist (M3U)"))
                }) { Icon(Icons.Rounded.Share, null, tint = cs.onBackground.copy(0.7f)) }
                IconButton({ confirm = true }) { Icon(Icons.Rounded.Delete, null, tint = cs.onBackground.copy(0.7f)) }
            }
            Text(name, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${tracks.size} songs", fontSize = 13.sp, color = cs.onBackground.copy(0.6f), modifier = Modifier.padding(16.dp, 2.dp, 16.dp, 14.dp))
            PlayShuffle(
                onPlay = { ui?.playList(tracks, 0) },
                onShuffle = { if (tracks.isNotEmpty()) ui?.playList(tracks, Random.nextInt(tracks.size), true) }
            )
            if (tracks.isEmpty()) {
                Text(
                    "This playlist is empty. Tap the three dots on any song and choose \"Add to playlist\".",
                    color = cs.onBackground.copy(0.6f), modifier = Modifier.padding(16.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        items(tracks.size) { i ->
            val t = tracks[i]
            TrackRow(t, ui.isActive(t), onRemove = { s.removeFromPlaylist(name, t.id) }) { ui?.playList(tracks, i) }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete playlist") },
        text = { Text("The playlist \"$name\" will be deleted. Songs stay on your phone.") },
        confirmButton = { TextButton(onClick = { confirm = false; s.deletePlaylist(name); onBack() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
}
