package app.lumo

import android.media.audiofx.Visualizer
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Spectrum data: real FFT from the player's audio session, or a smooth simulation as fallback. */
class Spectrum(val n: Int = 48) {
    var bars by mutableStateOf(FloatArray(n))
    var live by mutableStateOf(false)
    private var vis: Visualizer? = null
    private val sm = FloatArray(n)

    fun bass(): Float {
        val b = bars
        return ((b[0] + b[1] + b[2] + b[3]) / 4f).coerceIn(0f, 1f)
    }

    fun start(session: Int) {
        stop()
        try {
            val v = Visualizer(session)
            v.setCaptureSize(Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024))
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) feed(fft)
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true)
            v.setEnabled(true)
            vis = v
            live = true
        } catch (e: Throwable) {
            vis = null
            live = false
        }
    }

    fun stop() {
        try { vis?.setEnabled(false); vis?.release() } catch (e: Throwable) { }
        vis = null
        live = false
    }

    private fun feed(fft: ByteArray) {
        val nb = fft.size / 2
        if (nb < 8) return
        val maxBin = (nb * 0.8f).toInt()
        val top = (maxBin - 1).toFloat()
        val out = FloatArray(n)
        for (i in 0 until n) {
            val a = top.pow(i.toFloat() / n)
            val b = top.pow((i + 1).toFloat() / n)
            val s = a.toInt().coerceAtLeast(1)
            val e = maxOf(b.toInt(), s + 1).coerceAtMost(maxBin)
            var peak = 0f
            var sum = 0f
            var c = 0
            for (k in s until e) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                val m = sqrt(re * re + im * im)
                if (m > peak) peak = m
                sum += m
                c++
            }
            val m = if (c == 0) 0f else peak * 0.6f + (sum / c) * 0.4f
            val tilt = 0.9f + 1.6f * i / n
            val lvl = (ln(1f + m) / ln(61f) * tilt).coerceIn(0f, 1f)
            val prev = sm[i]
            sm[i] = if (lvl > prev) prev * 0.35f + lvl * 0.65f else prev * 0.88f + lvl * 0.12f
            out[i] = sm[i]
        }
        bars = out
    }

    fun decay() {
        if ((bars.maxOrNull() ?: 0f) < 0.003f) return
        for (i in 0 until n) sm[i] *= 0.88f
        bars = sm.copyOf()
    }

    fun fallback() {
        val t = System.nanoTime() / 1e9f
        for (i in 0 until n) {
            val x = i.toFloat() / n
            val a = 0.5f + 0.5f * sin(t * 3.1f + i * 0.55f)
            val b = 0.5f + 0.5f * sin(t * 1.7f - i * 0.9f)
            val c = 0.5f + 0.5f * sin(t * 6.3f + i * 0.2f)
            val v = ((a * b * 0.7f + c * 0.3f) * (1.05f - 0.55f * x)).coerceIn(0f, 1f)
            val prev = sm[i]
            sm[i] = if (v > prev) prev * 0.5f + v * 0.5f else prev * 0.85f + v * 0.15f
        }
        bars = sm.copyOf()
    }
}

@Composable
fun MiniBars(sp: Spectrum, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val b = sp.bars
        val count = 36
        val gap = size.width * 0.010f
        val bw = (size.width - gap * (count - 1)) / count
        for (i in 0 until count) {
            val v = b[(i * b.size / count).coerceAtMost(b.size - 1)]
            val h = maxOf(bw, v * size.height)
            drawRoundRect(
                color.copy(alpha = 0.35f + 0.65f * v),
                Offset(i * (bw + gap), size.height - h), Size(bw, h), CornerRadius(bw / 2)
            )
        }
    }
}

@Composable
fun VisualizerPage(sp: Spectrum, uri: Uri?, hasRec: Boolean, onRequestRec: () -> Unit) {
    var style by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            listOf("წრე", "ბარები", "ტალღა").forEachIndexed { i, l ->
                FilterChip(selected = style == i, onClick = { style = i }, label = { Text(l) }, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (style) {
                0 -> RingVis(sp, uri)
                1 -> BarsVis(sp)
                else -> WaveVis(sp)
            }
        }
        if (!hasRec) {
            TextButton(onClick = onRequestRec, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("ხმის რეალური სპექტრის ჩართვა", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun BarsVis(sp: Spectrum) {
    val cs = MaterialTheme.colorScheme
    val primary = cs.primary
    val ink = cs.onBackground
    val peaks = remember { FloatArray(sp.n) }
    Canvas(Modifier.fillMaxSize()) {
        val b = sp.bars
        val n = b.size
        val gap = size.width * 0.012f
        val bw = (size.width - gap * (n - 1)) / n
        val baseY = size.height * 0.62f
        val maxH = size.height * 0.58f
        for (i in 0 until n) {
            val v = b[i]
            val h = maxOf(bw, v * maxH)
            val x = i * (bw + gap)
            peaks[i] = if (v > peaks[i]) v else maxOf(0f, peaks[i] - 0.006f)
            val grad = Brush.verticalGradient(listOf(primary, primary.copy(0.35f)), startY = baseY - h, endY = baseY)
            drawRoundRect(grad, Offset(x, baseY - h), Size(bw, h), CornerRadius(bw / 2))
            drawRoundRect(primary.copy(0.16f), Offset(x, baseY + gap), Size(bw, h * 0.45f), CornerRadius(bw / 2))
            drawCircle(ink.copy(0.8f), bw * 0.28f, Offset(x + bw / 2, baseY - peaks[i] * maxH - bw))
        }
    }
}

@Composable
private fun RingVis(sp: Spectrum, uri: Uri?) {
    val cs = MaterialTheme.colorScheme
    val primary = cs.primary
    val ink = cs.onBackground
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val d = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) {
            val b = sp.bars
            val n = b.size
            val dd = minOf(size.width, size.height)
            val c = center
            val r0 = dd * 0.29f
            val bass = sp.bass()
            drawCircle(
                Brush.radialGradient(listOf(primary.copy(0.10f + 0.30f * bass), Color.Transparent), center = c, radius = dd * 0.5f),
                radius = dd * 0.5f, center = c
            )
            drawCircle(
                primary.copy(0.25f + 0.35f * bass), radius = r0 - dd * 0.012f + bass * dd * 0.02f,
                center = c, style = Stroke(width = dd * 0.008f)
            )
            val total = n * 2
            val step = (2.0 * Math.PI / total).toFloat()
            for (k in 0 until total) {
                val idx = if (k < n) k else total - 1 - k
                val v = b[idx]
                val a = (Math.PI / 2).toFloat() + (k + 0.5f) * step
                val len = dd * 0.012f + v * dd * 0.16f
                val ca = cos(a)
                val sa = sin(a)
                drawLine(
                    color = lerp(primary.copy(0.55f), ink, v * v),
                    start = Offset(c.x + ca * r0, c.y + sa * r0),
                    end = Offset(c.x + ca * (r0 + len), c.y + sa * (r0 + len)),
                    strokeWidth = dd * 0.011f, cap = StrokeCap.Round
                )
            }
        }
        Art(
            uri, 600,
            Modifier.size(d * 0.5f).graphicsLayer { val s = 1f + sp.bass() * 0.07f; scaleX = s; scaleY = s },
            circle = true
        )
    }
}

private fun wavePath(b: FloatArray, w: Float, midY: Float, amp: Float, shift: Int): Path {
    val n = b.size
    val xs = FloatArray(n + 2)
    val ys = FloatArray(n + 2)
    xs[0] = 0f; ys[0] = midY
    for (i in 0 until n) {
        xs[i + 1] = w * (i + 0.5f) / n
        ys[i + 1] = midY - b[(i + shift) % n] * amp
    }
    xs[n + 1] = w; ys[n + 1] = midY
    val p = Path()
    p.moveTo(xs[0], ys[0])
    for (i in 1..n + 1) {
        val mx = (xs[i - 1] + xs[i]) / 2f
        val my = (ys[i - 1] + ys[i]) / 2f
        p.quadraticBezierTo(xs[i - 1], ys[i - 1], mx, my)
    }
    p.lineTo(xs[n + 1], ys[n + 1])
    return p
}

@Composable
private fun WaveVis(sp: Spectrum) {
    val primary = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val b = sp.bars
        val midY = size.height * 0.5f
        val amp = size.height * 0.40f
        for (layer in 0..1) {
            val alpha = if (layer == 0) 0.35f else 0.9f
            val shift = if (layer == 0) 3 else 0
            val scale = if (layer == 0) 0.8f else 1f
            for (sign in intArrayOf(1, -1)) {
                val a = amp * scale * sign
                val open = wavePath(b, size.width, midY, a, shift)
                val fill = Path()
                fill.addPath(open)
                fill.lineTo(size.width, midY)
                fill.lineTo(0f, midY)
                fill.close()
                val far = midY - a
                drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha * 0.8f), primary.copy(0.02f)), startY = far, endY = midY))
                drawPath(open, primary.copy(alpha), style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}
