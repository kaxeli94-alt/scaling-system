package app.lumo

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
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

data class JmTrack(
    val id: String, val title: String, val artist: String, val album: String, val duration: Int,
    val image: String, val streamUrl: String, val downloadUrl: String, val canDownload: Boolean
)

fun JmTrack.toItem(): MediaItem = MediaItem.Builder()
    .setMediaId("jm:$id").setUri(streamUrl)
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist(artist)
            .setAlbumTitle(album.ifBlank { "Jamendo" }).setArtworkUri(Uri.parse(image)).build()
    ).build()

object Jamendo {
    fun search(key: String, query: String): List<JmTrack> {
        val base = "https://api.jamendo.com/v3.0/tracks/?client_id=$key&format=json&limit=30&imagesize=300" +
            "&audioformat=mp32&type=single%20albumtrack"
        val url = if (query.isBlank()) "$base&order=popularity_month"
        else base + "&search=" + URLEncoder.encode(query, "UTF-8")
        val root = JSONObject(httpGet(url))
        val h = root.getJSONObject("headers")
        if (h.optString("status") != "success") throw IOException(h.optString("error_message", "API error"))
        val arr = root.getJSONArray("results")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val dl = o.optString("audiodownload")
            JmTrack(
                o.optString("id"), o.optString("name"), o.optString("artist_name"), o.optString("album_name"),
                o.optInt("duration"), o.optString("image"), o.optString("audio"), dl,
                o.optBoolean("audiodownload_allowed") && dl.isNotBlank()
            )
        }
    }

    private fun httpGet(u: String): String {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }

    private fun safe(s: String) = s.replace(Regex("""[\\/:*?"<>|]"""), "_")

    /** Saves into Music/Lumo through MediaStore, so the track appears in the library. */
    fun download(ctx: Context, t: JmTrack): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, safe("${t.artist} - ${t.title}") + ".mp3")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Lumo")
            put(MediaStore.Audio.Media.TITLE, t.title)
            put(MediaStore.Audio.Media.ARTIST, t.artist)
            put(MediaStore.Audio.Media.ALBUM, t.album.ifBlank { t.title })
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val coll = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(coll, values) ?: return false
        return try {
            val c = URL(t.downloadUrl).openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.inputStream.use { input ->
                val out = resolver.openOutputStream(uri) ?: throw IOException("no output")
                out.use { input.copyTo(it) }
            }
            c.disconnect()
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }
}

@Composable
fun JamendoPanel(ui: PlayerUi?) {
    val s = LocalSettings.current
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var keyInput by remember { mutableStateOf("") }
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<JmTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var downloading by remember { mutableStateOf(setOf<String>()) }
    var done by remember { mutableStateOf(setOf<String>()) }

    fun search() {
        scope.launch {
            loading = true
            error = null
            try {
                results = withContext(Dispatchers.IO) { Jamendo.search(s.jamendoKey, q) }
            } catch (e: Exception) {
                error = "ძებნა ვერ მოხერხდა: ${e.message ?: "ქსელის შეცდომა"}"
            }
            loading = false
        }
    }

    if (s.jamendoKey.isBlank()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("უფასო ლეგალური მუსიკა", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Jamendo-ზე ათასობით ჩანაწერია Creative Commons ლიცენზიით. მოსასმენად და ჩამოსატვირთად საჭიროა უფასო Client ID:",
                color = cs.onBackground.copy(0.7f)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "1. გახსენი devportal.jamendo.com და შექმენი ანგარიში\n2. შექმენი აპლიკაცია (Create an application)\n3. დააკოპირე Client ID და ჩასვი აქ",
                color = cs.onBackground.copy(0.85f), lineHeight = 22.sp
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(keyInput, { keyInput = it }, singleLine = true, label = { Text("Client ID") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Button(onClick = { s.saveJamendo(keyInput) }, enabled = keyInput.isNotBlank()) { Text("შენახვა") }
        }
    } else {
        LaunchedEffect(Unit) { if (results.isEmpty()) search() }
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                q, { q = it }, singleLine = true, placeholder = { Text("სიმღერა, შემსრულებელი, ჟანრი") },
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
                    val t = results[i]
                    val active = ui?.current?.mediaId == "jm:${t.id}"
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (active) cs.primary.copy(0.10f) else Color.Transparent)
                            .clickable { ui?.playItems(results.map { it.toItem() }, i) }
                            .padding(16.dp, 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Art(Uri.parse(t.image), 128, Modifier.size(52.dp), 10)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) cs.primary else cs.onBackground, fontWeight = FontWeight.Medium)
                            Text("${t.artist} • ${fmt(t.duration * 1000L)}", maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onBackground.copy(0.6f), fontSize = 13.sp)
                        }
                        if (t.canDownload) {
                            if (t.id in downloading) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else if (t.id in done) {
                                Icon(Icons.Rounded.Check, null, tint = cs.primary)
                            } else {
                                IconButton(onClick = {
                                    scope.launch {
                                        downloading = downloading + t.id
                                        val ok = withContext(Dispatchers.IO) { Jamendo.download(ctx, t) }
                                        downloading = downloading - t.id
                                        if (ok) {
                                            done = done + t.id
                                            delay(800)
                                            LibraryEvents.version++
                                        } else error = "ჩამოტვირთვა ვერ მოხერხდა"
                                    }
                                }) { Icon(Icons.Rounded.Download, null) }
                            }
                        }
                    }
                }
                item {
                    Text(
                        "მუსიკა: Jamendo, Creative Commons ლიცენზიით, პირადი მოსმენისთვის. ჩამოტვირთვა შესაძლებელია იქ, სადაც ავტორმა ნება დართო.",
                        fontSize = 11.sp, color = cs.onBackground.copy(0.5f), modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}
