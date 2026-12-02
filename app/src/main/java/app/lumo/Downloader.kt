package app.lumo

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Downloader {
    private fun safe(s: String) = s.replace(Regex("""[\\/:*?"<>|]"""), "_")

    private fun mimeFor(ext: String) = when (ext.lowercase()) {
        "flac" -> "audio/flac"
        "m4a", "aac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/x-wav"
        else -> "audio/mpeg"
    }

    /** Saves a remote audio file into Music/Lumo through MediaStore, so it shows up in the library. */
    fun save(ctx: Context, url: String, title: String, artist: String, album: String, ext: String = "mp3"): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, safe("$artist - $title") + "." + ext)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeFor(ext))
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Lumo")
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.ARTIST, artist)
            put(MediaStore.Audio.Media.ALBUM, album.ifBlank { title })
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val coll = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(coll, values) ?: return false
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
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
