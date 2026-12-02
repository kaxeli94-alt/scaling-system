package app.lumo

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class SubSong(
    val id: String, val title: String, val artist: String, val album: String,
    val duration: Int, val coverArt: String, val suffix: String
)

/** One search result with stable (not re-salted) URLs, so cover images are not re-downloaded on recomposition. */
data class SubBatch(val songs: List<SubSong>, val items: List<MediaItem>, val covers: List<String>, val downloads: List<String>)

/** Client for Subsonic-compatible servers (Navidrome, Airsonic, Gonic and others). */
object Subsonic {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun base(url: String) = url.trim().trimEnd('/')

    private fun auth(user: String, pass: String): String {
        val salt = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
        return "u=${enc(user)}&t=${md5(pass + salt)}&s=$salt&v=1.16.1&c=Lumo&f=json"
    }

    private fun call(u: String): JSONObject {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 20000
        val body = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
        val r = JSONObject(body).getJSONObject("subsonic-response")
        if (r.optString("status") != "ok") {
            throw IOException(r.optJSONObject("error")?.optString("message") ?: "Server error")
        }
        return r
    }

    fun ping(url: String, user: String, pass: String) {
        call("${base(url)}/rest/ping.view?${auth(user, pass)}")
    }

    fun songs(url: String, user: String, pass: String, query: String): SubBatch {
        val b = base(url)
        val a = auth(user, pass)
        val r = if (query.isBlank()) call("$b/rest/getRandomSongs.view?$a&size=40").optJSONObject("randomSongs")
        else call("$b/rest/search3.view?$a&query=${enc(query)}&songCount=40&albumCount=0&artistCount=0").optJSONObject("searchResult3")
        val arr = r?.optJSONArray("song")
        val songs = if (arr == null) emptyList() else (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SubSong(
                o.optString("id"), o.optString("title"), o.optString("artist"), o.optString("album"),
                o.optInt("duration"), o.optString("coverArt"), o.optString("suffix", "mp3")
            )
        }
        val covers = songs.map { if (it.coverArt.isBlank()) "" else "$b/rest/getCoverArt.view?id=${enc(it.coverArt)}&size=300&$a" }
        val items = songs.mapIndexed { i, s ->
            MediaItem.Builder()
                .setMediaId("sub:${s.id}")
                .setUri("$b/rest/stream.view?id=${enc(s.id)}&$a")
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album)
                        .setArtworkUri(if (covers[i].isBlank()) null else Uri.parse(covers[i])).build()
                ).build()
        }
        val downloads = songs.map { "$b/rest/download.view?id=${enc(it.id)}&$a" }
        return SubBatch(songs, items, covers, downloads)
    }
}

@Composable
fun SubsonicPanel(ui: PlayerUi?) {
    val s = LocalSettings.current
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(s.subUrl) }
    var user by remember { mutableStateOf(s.subUser) }
    var pass by remember { mutableStateOf(s.subPass) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    var q by remember { mutableStateOf("") }
    var batch by remember { mutableStateOf<SubBatch?>(null) }
    var downloading by remember { mutableStateOf(setOf<String>()) }
    var done by remember { mutableStateOf(setOf<String>()) }

    fun search() {
        scope.launch {
            busy = true
            status = null
            try {
                batch = withContext(Dispatchers.IO) { Subsonic.songs(s.subUrl, s.subUser, s.subPass, q) }
            } catch (e: Exception) {
                status = "Search failed: ${e.message ?: "network error"}"
            }
            busy = false
        }
    }

    if (s.subUrl.isBlank()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Your own music server", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Connect to a Subsonic-compatible server such as Navidrome, Airsonic or Gonic and stream or download your library.",
                color = cs.onBackground.copy(0.7f)
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(url, { url = it }, singleLine = true, label = { Text("Server address") }, placeholder = { Text("http://192.168.1.10:4533") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(user, { user = it }, singleLine = true, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                pass, { pass = it }, singleLine = true, label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Button(
                enabled = !busy && url.isNotBlank() && user.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        status = null
                        try {
                            withContext(Dispatchers.IO) { Subsonic.ping(url, user, pass) }
                            s.saveSub(url, user, pass)
                        } catch (e: Exception) {
                            status = "Could not connect: ${e.message ?: "network error"}"
                        }
                        busy = false
                    }
                }
            ) { Text(if (busy) "Connecting..." else "Connect") }
            status?.let { Text(it, color = cs.error, modifier = Modifier.padding(top = 10.dp)) }
        }
    } else {
        LaunchedEffect(Unit) { if (batch == null) search() }
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                q, { q = it }, singleLine = true, placeholder = { Text("Search your server") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { IconButton(onClick = { search() }) { Icon(Icons.Rounded.Search, null) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
            status?.let { Text(it, color = cs.error, modifier = Modifier.padding(16.dp, 4.dp)) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            val b = batch
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                if (b != null) items(b.songs.size) { i ->
                    val t = b.songs[i]
                    val active = ui?.current?.mediaId == "sub:${t.id}"
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (active) cs.primary.copy(0.10f) else Color.Transparent)
                            .clickable { ui?.playItems(b.items, i) }
                            .padding(16.dp, 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Art(if (b.covers[i].isBlank()) null else Uri.parse(b.covers[i]), 128, Modifier.size(52.dp), 10)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) cs.primary else cs.onBackground, fontWeight = FontWeight.Medium)
                            Text("${t.artist} • ${fmt(t.duration * 1000L)}", maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground.copy(0.6f), fontSize = 13.sp)
                        }
                        if (t.id in downloading) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else if (t.id in done) {
                            Icon(Icons.Rounded.Check, null, tint = cs.primary)
                        } else {
                            IconButton(onClick = {
                                scope.launch {
                                    downloading = downloading + t.id
                                    val ok = withContext(Dispatchers.IO) {
                                        Downloader.save(ctx, b.downloads[i], t.title, t.artist, t.album, t.suffix.ifBlank { "mp3" })
                                    }
                                    downloading = downloading - t.id
                                    if (ok) {
                                        done = done + t.id
                                        delay(800)
                                        LibraryEvents.version++
                                    } else status = "Download failed"
                                }
                            }) { Icon(Icons.Rounded.Download, null) }
                        }
                    }
                }
                item {
                    TextButton(onClick = { s.saveSub("", "", ""); batch = null }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("Disconnect from ${s.subUrl}", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
