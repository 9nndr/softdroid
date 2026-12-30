package id.web.azx.softdroid.ui

import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import id.web.azx.softdroid.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import id.web.azx.softdroid.core.*
import kotlinx.coroutines.*

private fun partColor(name: String) = Color(when (name) {
    "Gambar" -> 0xFF3DC46A
    "Video" -> 0xFFF04B50
    "Audio" -> 0xFFFC9A3C
    "Dokumen" -> 0xFF3B82F6
    "APK" -> 0xFF27BBD3
    "Arsip" -> 0xFFFBC23A
    "Lainnya" -> 0xFF8B6CF0
    else -> 0xFF7A7A7E
})

/** Teks pada koordinat gambar acuan (lebar 768): x kiri dan y tengah. */
@Composable
private fun At(u: Dp, text: String, x: Float, y: Float, size: Float, color: Color,
               weight: FontWeight = FontWeight.Normal, style: FontStyle = FontStyle.Normal, width: Float? = null) {
    // Ukuran ikut kartu (bukan skala font sistem) supaya susunan tidak pecah.
    val sp = with(LocalDensity.current) { (u * size).toSp() }
    Box(Modifier.offset(u * x, u * (y - size * .7f)).height(u * (size * 1.4f))
        .then(if (width != null) Modifier.width(u * width) else Modifier),
        contentAlignment = Alignment.CenterStart) {
        val line = @Composable {
            Text(text, color = color, fontSize = sp, lineHeight = sp * 1.2f, fontWeight = weight,
                fontStyle = style, maxLines = 1, softWrap = false)
        }
        if (width != null) PingPong(content = line) else line()
    }
}

private fun DrawScope.shadowed(path: Path, color: Color) = drawIntoCanvas {
    val paint = Paint().apply { this.color = color }
    paint.asFrameworkPaint().setShadowLayer(40f, 0f, 9f, 0x1A202040)
    it.drawPath(path, paint)
}

@Composable
fun StorageCard(space: Pair<Long, Long>?, changes: Any?, open: () -> Unit, openSd: (String) -> Unit) {
    val context = LocalContext.current
    val dark = isDark()
    val panel = if (dark) Color(0xFF1E1E21) else Color(0xFFFBFBFD)
    val ink = if (dark) Color(0xFFF2F2F4) else Color(0xFF2B2B35)
    val muted = if (dark) Color(0xFFABABB0) else Color(0xFF74747C)
    val track = if (dark) Color(0xFF3A3A3F) else Color(0xFFE3E3E7)

    val total = space?.first ?: 0L
    val used = total - (space?.second ?: 0L)
    fun size(b: Long) = if (space == null) "…" else Formatter.formatFileSize(context, b)

    // Kartu SD: (path, terpakai, total).
    val sd by produceState<Triple<String, Long, Long>?>(null, changes) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val volumes = storageVolumes(context).filter { !it.primary }
                val v = volumes.firstOrNull { it.name.contains("SD", true) } ?: volumes.firstOrNull()
                v?.let { val s = StatFs(it.path); Triple(it.path, s.totalBytes - s.availableBytes, s.totalBytes) }
            }.getOrNull()
        }
    }

    val scan = rememberUsage(changes)
    val names = CATEGORIES.filter { it.exts != null }.map { it.title } + "Lainnya" + "Sistem & aplikasi"
    // Sisa terpakai yang tidak bisa dipindai dianggap sistem dan aplikasi.
    val parts = if (scan == null) emptyList() else scan.toList() + (used - scan.sum()).coerceAtLeast(0)
    val order = parts.indices.filter { parts[it] > 0 }.sortedByDescending { parts[it] }

    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(768f / 505f)) {
        val u = maxWidth / 768f
        Canvas(Modifier.fillMaxSize()) {
            scale(size.width / 768f, pivot = Offset.Zero) {
                // Tab folder kuning.
                drawPath(Path().apply {
                    moveTo(0f, 150f); lineTo(0f, 39f); quadraticTo(0f, 1f, 38f, 1f)
                    lineTo(93f, 1f); cubicTo(136f, 1f, 133f, 44f, 170f, 44f)
                    lineTo(245f, 44f); quadraticTo(295f, 47f, 300f, 90f); lineTo(300f, 150f); close()
                }, Color(0xFFFCCB5F))
                // Panel MicroSD: menerus sampai di bawah panel putih, jadi tanpa celah.
                drawPath(Path().apply {
                    moveTo(330f, 44f); lineTo(598f, 44f); cubicTo(635f, 44f, 632f, 1f, 675f, 1f)
                    lineTo(730f, 1f); quadraticTo(768f, 1f, 768f, 39f); lineTo(768f, 230f)
                    lineTo(330f, 230f); close()
                }, Color(if (dark) 0xFF3A3B47 else 0xFF33343F))
                // Panel putih: tab penyimpanan + badan kartu.
                shadowed(Path().apply {
                    moveTo(0f, 90f); quadraticTo(0f, 44f, 46f, 44f)
                    lineTo(340f, 44f); quadraticTo(383f, 44f, 383f, 87f)
                    lineTo(383f, 138f); quadraticTo(383f, 180f, 426f, 180f)
                    lineTo(730f, 180f); quadraticTo(768f, 180f, 768f, 218f)
                    lineTo(768f, 459f); quadraticTo(768f, 505f, 722f, 505f)
                    lineTo(46f, 505f); quadraticTo(0f, 505f, 0f, 459f); close()
                }, panel)

                // Cincin persentase.
                val ring = Offset(40f, 83f)
                val box = Size(78f, 78f)
                drawArc(track, 0f, 360f, false, ring, box, style = Stroke(17f))
                if (total > 0) drawArc(Color(0xFF6A6A6F), -90f, 360f * used / total, false, ring, box,
                    style = Stroke(17f, cap = StrokeCap.Round))

                // Bar penyimpanan.
                val bar = Path().apply { addRoundRect(RoundRect(32f, 199f, 736f, 229f, CornerRadius(15f))) }
                clipPath(bar) {
                    drawRect(track, Offset(32f, 199f), Size(704f, 30f))
                    if (total > 0 && scan == null)
                        drawRect(partColor(""), Offset(32f, 199f), Size(704f * used / total, 30f))
                    else if (total > 0) {
                        val k = 704f / maxOf(total, parts.sum())
                        var x = 32f
                        order.forEach { i ->
                            val w = maxOf(parts[i] * k, 8f)
                            drawRect(partColor(names[i]), Offset(x, 199f), Size(w - 2f, 30f))
                            x += w
                        }
                    }
                }
                order.forEachIndexed { n, i ->
                    drawCircle(partColor(names[i]), 11f,
                        Offset(if (n % 2 == 0) 48f else 387f, 277f + n / 2 * 60f))
                }

                // Ikon microSD (sudut kanan atas terpotong).
                drawPath(Path().apply {
                    moveTo(438f, 74f); lineTo(474f, 74f); lineTo(495f, 94f); lineTo(495f, 134f)
                    quadraticTo(495f, 146f, 483f, 146f); lineTo(438f, 146f)
                    quadraticTo(426f, 146f, 426f, 134f); lineTo(426f, 86f)
                    quadraticTo(426f, 74f, 438f, 74f); close()
                }, Color(0xFFE2E2E6))

                // Hiasan jalur sirkuit dan panah.
                val line = Color(0xFF6C6D79)
                val pen = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(Path().apply {
                    moveTo(705f, 81f); lineTo(705f, 177f)
                    moveTo(677f, 108f); lineTo(683f, 122f); lineTo(705f, 133f)
                    moveTo(737f, 104f); lineTo(731f, 119f); lineTo(705f, 133f)
                    moveTo(686f, 145f); lineTo(705f, 160f)
                    lineTo(728f, 156f); lineTo(737f, 142f)
                    moveTo(730f, 66f); lineTo(739f, 74f); lineTo(730f, 82f)
                }, line, style = pen)
                listOf(Offset(705f, 72f), Offset(673f, 100f), Offset(741f, 96f), Offset(678f, 140f),
                    Offset(742f, 134f)).forEach { drawCircle(line, 9f, it, style = pen) }
            }
        }

        // Area ketuk: seluruh panel penyimpanan, lalu panel MicroSD di atasnya.
        Box(Modifier.offset(y = u * 44f).size(u * 768f, u * 461f)
            .clickable(remember { MutableInteractionSource() }, null, onClick = open))
        Box(Modifier.offset(u * 383f, u * 1f).size(u * 385f, u * 179f)
            .clickable(remember { MutableInteractionSource() }, null) {
                sd?.let { openSd(it.first) } ?: Ops.say(tr("Kartu SD tidak terpasang"))
            })

        // Nama aplikasi di lekukan atas, di antara tab kuning dan tab MicroSD.
        val nameSp = with(LocalDensity.current) { (u * 40f).toSp() }
        Row(Modifier.offset(u * 174f, u * -14f).size(u * 420f, u * 56f),
            Arrangement.Center, Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo_softdroid), null, Modifier.size(u * 52f).clip(RoundedCornerShape(u * 14f)))
            Text("SoftDroid", Modifier.padding(start = u * 10f), color = ink, fontSize = nameSp,
                lineHeight = nameSp * 1.2f, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }

        At(u, tr("Penyimpanan"), 148f, 79f, 25f, muted)
        At(u, size(used), 148f, 122f, 46f, ink, FontWeight.Bold)
        At(u, tr("dari {0}", size(total)), 148f, 165f, 22f, muted)

        val black = Color(0xFF26262E)
        At(u, "micro", 434f, 100f, 21f, black, FontWeight.Black, FontStyle.Italic)
        At(u, "SD", 438f, 125f, 34f, black, FontWeight.Black, FontStyle.Italic)
        fun short(b: Long) = Formatter.formatShortFileSize(context, b)
        At(u, "MicroSD", 522f, 76f, 25f, Color.White)
        At(u, sd?.let { short(it.second) } ?: "—", 522f, 113f, 30f, Color.White, FontWeight.Bold)
        At(u, sd?.let { tr("dari {0}", short(it.third)) } ?: tr("Tidak ada"), 522f, 149f, 21f, Color(0xFFD0D0D8))

        if (scan == null) At(u, tr("Menghitung isi…"), 37f, 277f, 26f, muted)
        order.forEachIndexed { n, i ->
            At(u, "${categoryName(names[i])} ${short(parts[i])}", if (n % 2 == 0) 76f else 415f,
                277f + n / 2 * 60f, 27f, ink, width = if (n % 2 == 0) 290f else 325f)
        }
    }
}
