package app.lumo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LyricLine(val timeMs: Long, val text: String, val words: List<Pair<Long, String>> = emptyList())

object Lyrics {
    private val re = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]""")
    private val wre = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>""")

    private fun time(m: MatchResult): Long {
        val min = m.groupValues[1].toLong()
        val sec = m.groupValues[2].toLong()
        val frac = m.groupValues[3]
        val milli = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
        return min * 60000 + sec * 1000 + milli
    }

    fun parse(text: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (raw in text.lines()) {
            val ms = re.findAll(raw).toList()
            if (ms.isEmpty()) continue
            val content = raw.substring(ms.last().range.last + 1).trim()
            val wm = wre.findAll(content).toList()
            val words = ArrayList<Pair<Long, String>>()
            for ((k, w) in wm.withIndex()) {
                val end = if (k + 1 < wm.size) wm[k + 1].range.first else content.length
                val t = content.substring(w.range.last + 1, end)
                if (t.isNotBlank()) words += time(w) to t
            }
            val plain = if (wm.isEmpty()) content else wre.replace(content, "").trim()
            for (m in ms) out += LyricLine(time(m), plain, words)
        }
        return out.sortedBy { it.timeMs }
    }

    private fun file(ctx: Context, id: Long) = File(ctx.filesDir, "lyrics/$id.lrc")

    fun load(ctx: Context, id: Long): List<LyricLine> = runCatching {
        val f = file(ctx, id)
        if (f.exists()) parse(f.readText()) else emptyList()
    }.getOrDefault(emptyList())

    fun save(ctx: Context, id: Long, text: String) {
        val f = file(ctx, id)
        f.parentFile?.mkdirs()
        f.writeText(text)
    }
    private fun noneFile(ctx: Context, id: Long) = File(ctx.filesDir, "lyrics/$id.none")
    fun hasNone(ctx: Context, id: Long) = noneFile(ctx, id).exists()
    fun markNone(ctx: Context, id: Long) {
        val f = noneFile(ctx, id)
        f.parentFile?.mkdirs()
        f.writeText("1")
    }

    /** Looks up time-synced lyrics on LRCLIB (free, open service). Returns LRC text or null. */
    fun fetch(title: String, artist: String, album: String, durationSec: Int): String? {
        fun get(url: String): String? {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", "Lumo/1.0 (Android music player)")
            return try {
                if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
            } finally { c.disconnect() }
        }
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val body = get("https://lrclib.net/api/get?artist_name=${enc(artist)}&track_name=${enc(title)}&album_name=${enc(album)}&duration=$durationSec")
        if (body != null) {
            val synced = JSONObject(body).optString("syncedLyrics")
            if (synced.isNotBlank() && synced != "null") return synced
        }
        val sb = get("https://lrclib.net/api/search?artist_name=${enc(artist)}&track_name=${enc(title)}")
        if (sb != null) {
            val arr = JSONArray(sb)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val d = o.optDouble("duration", -1.0)
                val s = o.optString("syncedLyrics")
                if (s.isNotBlank() && s != "null" && (durationSec <= 0 || Math.abs(d - durationSec) <= 3.0)) return s
            }
        }
        return null
    }
}
