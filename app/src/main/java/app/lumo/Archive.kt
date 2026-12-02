package app.lumo

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ArcItem(val id: String, val title: String, val creator: String)
private data class ArcFile(val name: String, val title: String, val format: String)

object Archive {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun encPath(s: String) = s.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun get(u: String): String {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 25000
        c.setRequestProperty("User-Agent", "Lumo/1.0 (Android music player)")
        return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }

    private fun str(v: Any?): String = when (v) {
        is JSONArray -> if (v.length() > 0) v.optString(0) else ""
        is String -> v
        else -> ""
    }

    fun search(q: String): List<ArcItem> {
        val cleaned = q.replace('"', ' ').trim()
        val query = if (cleaned.isBlank()) "mediatype:(audio) AND collection:(opensource_audio)"
        else "($cleaned) AND mediatype:(audio)"
        val url = "https://archive.org/advancedsearch.php?q=${enc(query)}" +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&rows=30&page=1&output=json&sort%5B%5D=downloads+desc"
        val docs = JSONObject(get(url)).getJSONObject("response").getJSONArray("docs")
        return (0 until docs.length()).map { i ->
            val o = docs.getJSONObject(i)
            ArcItem(o.optString("identifier"), str(o.opt("title")).ifBlank { o.optString("identifier") }, str(o.opt("creator")))
        }
    }

    fun tracks(id: String): List<MediaItem> {
        val root = JSONObject(get("https://archive.org/metadata/${enc(id)}"))
        val meta = root.optJSONObject("metadata")
        val album = str(meta?.opt("title")).ifBlank { id }
        val artist = str(meta?.opt("creator")).ifBlank { "Internet Archive" }
        val files = root.optJSONArray("files") ?: return emptyList()
        val list = ArrayList<ArcFile>()
        for (i in 0 until files.length()) {
            val o = files.getJSONObject(i)
            val name = o.optString("name")
            if (name.endsWith(".mp3", true)) list += ArcFile(name, o.optString("title"), o.optString("format"))
        }
        val vbr = list.filter { it.format.contains("VBR", true) }
        val chosen = (if (vbr.isNotEmpty()) vbr else list).sortedBy { it.name }
        val art = Uri.parse("https://archive.org/services/img/${enc(id)}")
        return chosen.map { f ->
            MediaItem.Builder()
                .setMediaId("ia:$id/${f.name}")
                .setUri("https://archive.org/download/${enc(id)}/${encPath(f.name)}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(f.title.ifBlank { f.name.substringBeforeLast('.') })
                        .setArtist(artist).setAlbumTitle(album).setArtworkUri(art).build()
                ).build()
        }
    }
}

@Composable
fun ArchivePanel(ui: PlayerUi?) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ArcItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var openingId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun search() {
        scope.launch {
            loading = true
            error = null
            try {
                results = withContext(Dispatchers.IO) { Archive.search(q) }
            } catch (e: Exception) {
                error = "Search failed: ${e.message ?: "network error"}"
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { if (results.isEmpty()) search() }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, singleLine = true, placeholder = { Text("Concerts, radio, old records...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { IconButton(onClick = { search() }) { Icon(Icons.Rounded.Search, null) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        error?.let { Text(it, color = cs.error, modifier = Modifier.padding(16.dp, 4.dp)) }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(results.size) { i ->
                val r = results[i]
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (openingId == r.id) cs.primary.copy(0.10f) else Color.Transparent)
                        .clickable {
                            scope.launch {
                                openingId = r.id
                                error = null
                                try {
                                    val items = withContext(Dispatchers.IO) { Archive.tracks(r.id) }
                                    if (items.isEmpty()) error = "No MP3 files in this item" else ui?.playItems(items, 0)
                                } catch (e: Exception) {
                                    error = "Could not load: ${e.message ?: "network error"}"
                                }
                                openingId = null
                            }
                        }
                        .padding(16.dp, 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Art(Uri.parse("https://archive.org/services/img/${r.id}"), 128, Modifier.size(52.dp), 10)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        if (r.creator.isNotBlank()) Text(r.creator, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground.copy(0.6f), fontSize = 13.sp)
                    }
                    if (openingId == r.id) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }
            item {
                Text(
                    "Internet Archive: free public recordings. Streaming only. Tap an item to play all of its tracks.",
                    fontSize = 11.sp, color = cs.onBackground.copy(0.5f), modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}
