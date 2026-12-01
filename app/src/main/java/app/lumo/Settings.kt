package app.lumo

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

val Accents = listOf(0xFFB69CFF, 0xFF7FD6C2, 0xFFFF9E80, 0xFFFFD166, 0xFF6EA8FF, 0xFFFF7EB6).map { Color(it) }

class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("lumo", Context.MODE_PRIVATE)
    var mode by mutableIntStateOf(p.getInt("mode", 0))          // 0 dark, 1 light, 2 amoled
    var adaptive by mutableStateOf(p.getBoolean("adaptive", true))
    var accent by mutableIntStateOf(p.getInt("accent", 0))
    var showAll by mutableStateOf(p.getBoolean("showAll", false))
    var autoLyrics by mutableStateOf(p.getBoolean("autoLyrics", true))
    var favs by mutableStateOf(p.getStringSet("favs", emptySet())!!.toSet())       // track ids
    var pinned by mutableStateOf(p.getStringSet("pinned", emptySet())!!.toSet())   // album ids
    var jamendoKey by mutableStateOf(p.getString("jm", "") ?: "")
    var playlists by mutableStateOf(loadPlaylists())
    var plays by mutableStateOf(loadPlays())
    var recent by mutableStateOf(loadRecent())

    fun saveJamendo(k: String) { jamendoKey = k.trim(); p.edit().putString("jm", jamendoKey).apply() }

    fun save() {
        p.edit().putInt("mode", mode).putBoolean("adaptive", adaptive).putInt("accent", accent)
            .putBoolean("showAll", showAll).putBoolean("autoLyrics", autoLyrics).apply()
    }

    fun toggleFav(trackId: Long) {
        val k = trackId.toString()
        favs = if (k in favs) favs - k else favs + k
        p.edit().putStringSet("favs", favs).apply()
    }

    fun togglePin(albumId: Long) {
        val k = albumId.toString()
        pinned = if (k in pinned) pinned - k else pinned + k
        p.edit().putStringSet("pinned", pinned).apply()
    }

    // ---- playlists ----
    private fun loadPlaylists(): Map<String, List<Long>> {
        val m = LinkedHashMap<String, List<Long>>()
        try {
            val o = JSONObject(p.getString("pl", "{}") ?: "{}")
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val a = o.getJSONArray(k)
                m[k] = (0 until a.length()).map { i -> a.getLong(i) }
            }
        } catch (e: Exception) { }
        return m
    }

    private fun savePlaylists() {
        val o = JSONObject()
        playlists.forEach { (k, v) -> o.put(k, JSONArray(v)) }
        p.edit().putString("pl", o.toString()).apply()
    }

    fun createPlaylist(name: String) {
        if (name.isBlank() || name in playlists) return
        playlists = playlists + (name to emptyList<Long>())
        savePlaylists()
    }

    fun deletePlaylist(name: String) { playlists = playlists - name; savePlaylists() }

    fun addToPlaylist(name: String, id: Long) {
        val cur = playlists[name] ?: return
        if (id in cur) return
        playlists = playlists + (name to (cur + id))
        savePlaylists()
    }

    fun removeFromPlaylist(name: String, id: Long) {
        val cur = playlists[name] ?: return
        playlists = playlists + (name to cur.filter { it != id })
        savePlaylists()
    }

    // ---- play counts / history ----
    private fun loadPlays(): Map<Long, Int> {
        val m = HashMap<Long, Int>()
        try {
            val o = JSONObject(p.getString("plays", "{}") ?: "{}")
            val keys = o.keys()
            while (keys.hasNext()) { val k = keys.next(); m[k.toLong()] = o.getInt(k) }
        } catch (e: Exception) { }
        return m
    }

    private fun loadRecent(): List<Long> = try {
        val a = JSONArray(p.getString("recent", "[]") ?: "[]")
        (0 until a.length()).map { a.getLong(it) }
    } catch (e: Exception) { emptyList() }

    fun countPlay(id: Long) {
        plays = plays + (id to ((plays[id] ?: 0) + 1))
        recent = (listOf(id) + recent.filter { it != id }).take(50)
        val o = JSONObject()
        plays.forEach { (k, v) -> o.put(k.toString(), v) }
        p.edit().putString("plays", o.toString()).putString("recent", JSONArray(recent).toString()).apply()
    }
}

val LocalSettings = staticCompositionLocalOf<Settings> { error("Settings not provided") }

object LibraryEvents { var version by mutableIntStateOf(0) }
