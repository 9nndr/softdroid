package id.web.azx.softdroid.ui

import android.media.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.*
import kotlin.random.Random

/** Efek suara SoftEngine, disintesis saat dipakai sehingga tidak perlu berkas audio. */
internal object SeSound {
    var on = true
    private const val RATE = 22050
    private val cache = HashMap<String, AudioTrack>()

    /** Tiap nada: frekuensi awal, frekuensi akhir, mulai (detik), lama (detik). */
    private fun note(f0: Float, f1: Float, at: Float, len: Float) = floatArrayOf(f0, f1, at, len)

    private fun build(notes: Array<out FloatArray>): AudioTrack {
        val size = (notes.maxOf { it[2] + it[3] } * RATE).toInt() + 1
        val mix = FloatArray(size)
        for ((f0, f1, at, len) in notes) {
            val start = (at * RATE).toInt()
            val n = (len * RATE).toInt()
            var phase = 0f
            for (i in 0 until n) {
                val x = i.toFloat() / n
                phase += 2 * PI.toFloat() * f0 * (f1 / f0).pow(x) / RATE
                mix[start + i] += sin(phase) * min(1f, i / (RATE * .006f)) * (1 - x) * (1 - x) * .4f
            }
        }
        val pcm = ShortArray(size) { (mix[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(size * 2).build()
            .also { it.write(pcm, 0, size) }
    }

    private fun play(key: String, vararg notes: FloatArray) {
        if (!on) return
        runCatching { cache.getOrPut(key) { build(notes) }.apply { stop(); reloadStaticData(); play() } }
    }

    fun tap() = play("tap", note(900f, 600f, 0f, .06f))
    fun back() = play("back", note(440f, 180f, 0f, .18f))
    fun mode(i: Int) {
        val f = floatArrayOf(330f, 440f, 587f)[i]
        play("mode$i", note(f, f * 1.5f, 0f, .16f), note(f * 1.5f, f * 2, .08f, .2f))
    }
    fun start() = play("start", note(110f, 880f, 0f, .7f), note(523f, 523f, .12f, .25f),
        note(659f, 659f, .21f, .25f), note(784f, 784f, .3f, .25f))
    fun ready() = play("ready", note(784f, 784f, 0f, .22f), note(1047f, 1047f, .07f, .22f), note(1568f, 1568f, .14f, .22f))
}

private val Neon = Color(0xFFFF0A2F)

/** Waktu animasi dalam detik; hanya dibaca saat menggambar agar tidak memicu rekomposisi. */
@Composable
internal fun seTime(): State<Float> = produceState(0f) {
    val begin = withFrameNanos { it }
    while (true) withFrameNanos { value = (it - begin) / 1e9f }
}

internal fun DrawScope.aurora(t: Float, width: Float) {
    for (i in 0..2) {
        val c = Offset(width * (.18f + .32f * i) + sin(t * .4f + i * 2) * 200, 330 + cos(t * .3f + i) * 190)
        drawCircle(Brush.radialGradient(listOf(Neon.copy(.13f), Color.Transparent), c, 460f), 460f, c)
    }
    for (i in 0 until 22) {
        val u = (t * (.02f + i % 5 * .006f) + i * .137f) % 1f
        drawCircle(Neon.copy(sin(u * PI.toFloat()).coerceIn(0f, 1f) * .45f), 2f + i % 4,
            Offset((i * .618f % 1f) * width + sin(t + i) * 26, 941 * (1 - u)))
    }
}

/** Dua komet tenang; petir hanya sebentar setelah masuk mode Performa. */
internal fun DrawScope.reactorFx(t: Float, c: Offset, burst: Float) {
    fun at(a: Float, r: Float) = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
    for (i in 0..1) {
        val dir = if (i == 0) 1f else -1f
        for (j in 0 until 14) drawCircle(Neon.copy((1 - j / 14f) * .6f), 6f - j * .35f,
            at(t * (.6f + i * .2f) * dir + i * 3 - j * .035f * dir, if (i == 0) 236f else 177f))
    }
    if (burst > .05f) for (i in 0 until 6) {
        val a = i * PI.toFloat() / 3 + t
        var last = at(a, 110f)
        for (j in 1..6) {
            val next = at(a + if (j < 6) (Random.nextFloat() - .5f) * .2f else 0f, 110f + j * 22)
            drawLine(Color.White.copy(burst.coerceIn(0f, 1f) * .8f), last, next, 2.5f)
            last = next
        }
    }
}

/** Kilau yang menyapu tombol Mulai Game saja. */
internal fun DrawScope.shine(t: Float, m: Float) {
    val hex = Path().apply {
        moveTo(598f + m, 671f); lineTo(634f + m, 628f); lineTo(1040f + m, 628f)
        lineTo(1076f + m, 671f); lineTo(1040f + m, 714f); lineTo(634f + m, 714f); close()
    }
    clipPath(hex) {
        val x = 500f + m + (t * .6f % 1.7f) * 640
        drawLine(Color.White.copy(.22f), Offset(x + 55, 620f), Offset(x, 722f), 40f)
    }
}
