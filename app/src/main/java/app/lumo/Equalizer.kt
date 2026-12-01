package app.lumo

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** System audio effects attached to the player's audio session (lives with the playback service). */
object AudioFx {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var prefs: SharedPreferences? = null
    var tick by mutableIntStateOf(0)

    fun init(ctx: Context, session: Int) {
        val pr = ctx.getSharedPreferences("fx", Context.MODE_PRIVATE)
        prefs = pr
        release()
        try {
            val e = Equalizer(0, session)
            val n = e.numberOfBands.toInt()
            for (i in 0 until n) {
                val lvl = pr.getInt("b$i", Int.MIN_VALUE)
                if (lvl != Int.MIN_VALUE) e.setBandLevel(i.toShort(), lvl.toShort())
            }
            eq = e
        } catch (e: Throwable) { eq = null }
        try {
            val b = BassBoost(0, session)
            if (b.strengthSupported) b.setStrength(pr.getInt("bass", 0).toShort())
            bass = b
        } catch (e: Throwable) { bass = null }
        try {
            val v = Virtualizer(0, session)
            if (v.strengthSupported) v.setStrength(pr.getInt("virt", 0).toShort())
            virt = v
        } catch (e: Throwable) { virt = null }
        applyEnabled()
        tick++
    }

    fun release() {
        try { eq?.release() } catch (e: Throwable) { }
        try { bass?.release() } catch (e: Throwable) { }
        try { virt?.release() } catch (e: Throwable) { }
        eq = null; bass = null; virt = null
    }

    fun isOn(): Boolean = prefs?.getBoolean("on", false) ?: false

    fun setOn(on: Boolean) {
        prefs?.edit()?.putBoolean("on", on)?.apply()
        applyEnabled()
        tick++
    }

    private fun applyEnabled() {
        val on = isOn()
        try { eq?.setEnabled(on) } catch (e: Throwable) { }
        try { bass?.setEnabled(on && bassStrength() > 0) } catch (e: Throwable) { }
        try { virt?.setEnabled(on && virtStrength() > 0) } catch (e: Throwable) { }
    }

    fun bandCount(): Int = eq?.numberOfBands?.toInt() ?: 0

    fun range(): Pair<Int, Int> {
        val r = eq?.bandLevelRange ?: return Pair(-1500, 1500)
        return Pair(r[0].toInt(), r[1].toInt())
    }

    fun freqHz(i: Int): Int = (eq?.getCenterFreq(i.toShort()) ?: 0) / 1000

    fun level(i: Int): Int = eq?.getBandLevel(i.toShort())?.toInt() ?: 0

    fun setLevel(i: Int, lvl: Int) {
        try {
            eq?.setBandLevel(i.toShort(), lvl.toShort())
            prefs?.edit()?.putInt("b$i", lvl)?.apply()
        } catch (e: Throwable) { }
        tick++
    }

    fun presets(): List<String> {
        val e = eq ?: return emptyList()
        return try { (0 until e.numberOfPresets.toInt()).map { e.getPresetName(it.toShort()) } } catch (x: Throwable) { emptyList() }
    }

    fun usePreset(i: Int) {
        try {
            eq?.usePreset(i.toShort())
            val ed = prefs?.edit()
            for (b in 0 until bandCount()) ed?.putInt("b$b", level(b))
            ed?.apply()
        } catch (e: Throwable) { }
        tick++
    }

    fun bassStrength(): Int = prefs?.getInt("bass", 0) ?: 0
    fun virtStrength(): Int = prefs?.getInt("virt", 0) ?: 0

    fun setBass(v: Int) {
        prefs?.edit()?.putInt("bass", v)?.apply()
        try { if (bass?.strengthSupported == true) bass?.setStrength(v.toShort()) } catch (e: Throwable) { }
        applyEnabled()
        tick++
    }

    fun setVirt(v: Int) {
        prefs?.edit()?.putInt("virt", v)?.apply()
        try { if (virt?.strengthSupported == true) virt?.setStrength(v.toShort()) } catch (e: Throwable) { }
        applyEnabled()
        tick++
    }
}

@Composable
fun EqualizerScreen(ui: PlayerUi?, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tick = AudioFx.tick   // subscribe to changes
    val on = AudioFx.isOn()
    val n = AudioFx.bandCount()
    val range = AudioFx.range()
    val presets = AudioFx.presets()
    var speed by remember { mutableFloatStateOf(ui?.c?.playbackParameters?.speed ?: 1f) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        IconButton(onBack, Modifier.padding(4.dp)) { Icon(Icons.Rounded.ArrowBack, null) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ეკვალაიზერი", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Switch(checked = on, onCheckedChange = { AudioFx.setOn(it) })
        }
        if (n == 0) {
            Text(
                "ამ მოწყობილობაზე ეკვალაიზერი მიუწვდომელია",
                color = cs.onBackground.copy(0.6f), modifier = Modifier.padding(16.dp)
            )
        } else {
            if (presets.isNotEmpty()) {
                SectionTitle("პრესეტები")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(presets.size) { i ->
                        FilterChip(selected = false, onClick = { AudioFx.usePreset(i) }, label = { Text(presets[i]) })
                    }
                }
            }
            SectionTitle("სიხშირეები")
            for (i in 0 until n) {
                val hz = AudioFx.freqHz(i)
                val label = if (hz >= 1000) "${"%.1f".format(hz / 1000f)} kHz" else "$hz Hz"
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.width(70.dp), fontSize = 13.sp, color = cs.onBackground.copy(0.7f))
                    Slider(
                        value = AudioFx.level(i).toFloat(),
                        onValueChange = { AudioFx.setLevel(i, it.toInt()) },
                        valueRange = range.first.toFloat()..range.second.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                    Text("%+d dB".format(AudioFx.level(i) / 100), Modifier.width(56.dp), fontSize = 12.sp, textAlign = TextAlign.End, color = cs.onBackground.copy(0.7f))
                }
            }
            SectionTitle("ბასი და სივრცე")
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("ბასის გაძლიერება", fontSize = 13.sp, color = cs.onBackground.copy(0.7f))
                Slider(value = AudioFx.bassStrength().toFloat(), onValueChange = { AudioFx.setBass(it.toInt()) }, valueRange = 0f..1000f)
                Text("სივრცითი ხმა", fontSize = 13.sp, color = cs.onBackground.copy(0.7f))
                Slider(value = AudioFx.virtStrength().toFloat(), onValueChange = { AudioFx.setVirt(it.toInt()) }, valueRange = 0f..1000f)
                if (!on) Text("ეფექტები მუშაობს, როცა ზემოთ ჩართულია ეკვალაიზერი", fontSize = 12.sp, color = cs.onBackground.copy(0.5f))
            }
        }
        SectionTitle("დაკვრის სიჩქარე")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.75f, 1f, 1.25f, 1.5f).forEach { sp ->
                FilterChip(
                    selected = speed == sp,
                    onClick = { speed = sp; ui?.c?.setPlaybackSpeed(sp) },
                    label = { Text(if (sp == 1f) "ნორმალური" else "${sp}x") }
                )
            }
        }
    }
}
