package app.lumo

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

val Accents = listOf(0xFFB69CFF, 0xFF7FD6C2, 0xFFFF9E80, 0xFFFFD166, 0xFF6EA8FF, 0xFFFF7EB6).map { Color(it) }

class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("lumo", Context.MODE_PRIVATE)
    var mode by mutableIntStateOf(p.getInt("mode", 0))          // 0 dark, 1 light, 2 amoled
    var adaptive by mutableStateOf(p.getBoolean("adaptive", true))
    var accent by mutableIntStateOf(p.getInt("accent", 0))
    var favs by mutableStateOf(p.getStringSet("favs", emptySet())!!.toSet())       // track ids
    var pinned by mutableStateOf(p.getStringSet("pinned", emptySet())!!.toSet())   // album ids

    var jamendoKey by mutableStateOf(p.getString("jm", "") ?: "")
    fun saveJamendo(k: String) { jamendoKey = k.trim(); p.edit().putString("jm", jamendoKey).apply() }

    fun save() { p.edit().putInt("mode", mode).putBoolean("adaptive", adaptive).putInt("accent", accent).apply() }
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
}

val LocalSettings = staticCompositionLocalOf<Settings> { error("Settings not provided") }

object LibraryEvents { var version by mutableIntStateOf(0) }
