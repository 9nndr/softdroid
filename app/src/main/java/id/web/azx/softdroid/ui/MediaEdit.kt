package id.web.azx.softdroid.ui

import android.content.Context
import android.graphics.*
import android.media.*
import android.os.Environment
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import id.web.azx.softdroid.core.*
import id.web.azx.softdroid.term.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.ByteBuffer

/** File hasil selalu baru; file asli tidak pernah ditimpa. */
private fun output(source: File, ext: String): File {
    val shared = Environment.getExternalStorageDirectory()
    val dir = source.parentFile?.takeIf { it.path.startsWith(shared.path) && it.canWrite() } ?: File(shared, "Download")
    return File(dir, "${source.nameWithoutExtension}_edit_${System.currentTimeMillis()}.$ext")
}

private fun saved(context: Context, f: File) {
    MediaScannerConnection.scanFile(context, arrayOf(f.path), null, null)
    Ops.say(tr("Tersimpan: {0}", f.name))
}

/** Edit lanjutan: dijalankan di modul tambahan. */
@Composable
private fun Advanced(file: File, video: Boolean, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { Addons.refresh() }
    val installed by Addons.installed.collectAsState()
    var task by remember { mutableStateOf<Pair<String, String>?>(null) }
    val addon = if (video) Addons.MEDIA else Addons.IMAGE
    fun start(spec: String) {
        val (ext, args) = spec.split("|")
        val command = if (video) "ffmpeg -nostdin -n -i \"${'$'}in\" $args \"${'$'}out\""
            else "magick \"${'$'}in\" ${args.replace("2048x2048>", "'2048x2048>'")} \"${'$'}out\""
        Addons.convert(addon, listOf(file to output(file, ext)), command)
    }
    // label → "ekstensi hasil|argumen"
    val actions = if (video) listOf(tr("Kompres 720p") to "mp4|-vf scale=-2:720 -b:v 1500k",
        tr("Ambil audio MP3") to "mp3|-vn", tr("Jadikan GIF") to "gif|-vf fps=10,scale=480:-1",
        tr("Percepat 2x") to "mp4|-vf setpts=0.5*PTS -an", tr("Kurangi guncangan") to "mp4|-vf deshake")
    else listOf(tr("Perbaiki otomatis") to "jpg|-auto-level -auto-gamma", tr("Pertajam") to "jpg|-sharpen 0x1.5",
        tr("Perbesar 2x") to "png|-filter Lanczos -resize 200%", tr("Efek sketsa") to "png|-colorspace gray -sketch 0x20+120",
        tr("Kompres") to "jpg|-resize 2048x2048> -quality 75")
    val chosen = task
    if (chosen == null) AlertDialog(onDismissRequest = onDismiss,
        title = { Text(tr("Lanjutan")) },
        text = {
            Column {
                actions.forEach { a ->
                    TextButton({
                        if (addon.id in installed) { onDismiss(); start(a.second) } else task = a
                    }, Modifier.fillMaxWidth()) { Text(a.first) }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(tr("Tutup")) } })
    else AddonDialog(addon, onDismiss) { start(chosen.second) }
}

private val PENS = listOf(Color.RED, Color.YELLOW, Color.GREEN, Color.BLUE, Color.BLACK, Color.WHITE)

@Composable
fun PhotoEditor(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history = remember { mutableStateListOf<Bitmap>() }
    var crop by remember { mutableStateOf(false) }
    var area by remember { mutableStateOf<RectF?>(null) }
    var pen by remember { mutableIntStateOf(Color.RED) }
    val points = remember { mutableStateListOf<PointF>() }
    var leaving by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(file) {
        val b = withContext(Dispatchers.IO) {
            runCatching {
                // HP RAM kecil dibatasi 2048 px supaya riwayat urungkan tidak menghabiskan memori.
                decodeImage(file, if (Opts.lowEnd) 2048 else 4096).copy(Bitmap.Config.ARGB_8888, true)
            }.getOrNull()
        }
        if (b == null) failed = true else history.add(b)
    }
    fun push(b: Bitmap) {
        history.add(b)
        if (history.size > 6) history.removeAt(0)
    }
    fun paint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = pen; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    fun path() = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    fun transform(m: Matrix) { history.lastOrNull()?.let { push(Bitmap.createBitmap(it, 0, 0, it.width, it.height, m, true)) } }
    fun filter(cm: ColorMatrix) {
        val src = history.lastOrNull() ?: return
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
        push(out)
    }
    fun light(v: Float) = filter(ColorMatrix().apply { setScale(v, v, v, 1f) })
    val back: () -> Unit = { if (history.size > 1) leaving = true else onClose() }
    BackHandler(onBack = back)
    Page(tr("Edit foto"), onBack = back, actions = {
        TextButton({ history.removeLastOrNull() }, enabled = history.size > 1) { Text(tr("Urungkan")) }
        TextButton({
            val b = history.lastOrNull() ?: return@TextButton
            val png = file.extension.lowercase() == "png"
            val out = output(file, if (png) "png" else "jpg")
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        out.outputStream().use {
                            b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it)
                        }
                    }.getOrDefault(false)
                }
                if (ok) { saved(context, out); onClose() } else Ops.say(tr("Gagal menyimpan"))
            }
        }, enabled = history.isNotEmpty()) { Text(tr("Simpan")) }
    }) {
        val image = history.lastOrNull()
        if (image == null) Text(if (failed) tr("Gambar tidak bisa dibuka") else tr("Memuat…"), Modifier.weight(1f).padding(16.dp))
        else androidx.compose.foundation.Canvas(Modifier.weight(1f).fillMaxWidth().pointerInput(image, crop, pen) {
            fun toImage(x: Float, y: Float): PointF {
                val s = minOf(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
                return PointF(((x - (size.width - image.width * s) / 2) / s).coerceIn(0f, image.width.toFloat()),
                    ((y - (size.height - image.height * s) / 2) / s).coerceIn(0f, image.height.toFloat()))
            }
            var first = PointF()
            detectDragGestures(
                onDragStart = { first = toImage(it.x, it.y); points.clear(); points.add(first); area = null },
                onDragEnd = {
                    if (!crop) {
                        val out = image.copy(Bitmap.Config.ARGB_8888, true)
                        Canvas(out).drawPath(path(), paint().apply { strokeWidth = out.width / 120f })
                        push(out)
                    }
                    points.clear()
                },
            ) { change, _ ->
                val p = toImage(change.position.x, change.position.y)
                if (crop) area = RectF(minOf(first.x, p.x), minOf(first.y, p.y), maxOf(first.x, p.x), maxOf(first.y, p.y))
                else points.add(p)
            }
        }) {
            val s = minOf(size.width / image.width, size.height / image.height)
            drawIntoCanvas { c ->
                val n = c.nativeCanvas
                n.save()
                n.translate((size.width - image.width * s) / 2, (size.height - image.height * s) / 2)
                n.scale(s, s)
                n.drawBitmap(image, 0f, 0f, null)
                if (!crop && points.size > 1) n.drawPath(path(), paint().apply { strokeWidth = image.width / 120f })
                area?.let { n.drawRect(it, paint().apply { color = Color.WHITE; strokeWidth = 4f / s }) }
                n.restore()
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton({ crop = false; area = null }) { Text(if (!crop) tr("● Coret") else tr("Coret")) }
            TextButton({ crop = true }) { Text(if (crop) tr("● Potong") else tr("Potong")) }
            area?.takeIf { it.width() >= 1 && it.height() >= 1 }?.let { r ->
                Button({
                    push(Bitmap.createBitmap(image!!, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt()))
                    area = null
                }) { Text(tr("Terapkan")) }
            }
            TextButton({ area = null; transform(Matrix().apply { postRotate(90f) }) }) { Text(tr("Putar")) }
            TextButton({ area = null; transform(Matrix().apply { postScale(-1f, 1f) }) }) { Text(tr("Cermin")) }
            TextButton({ filter(ColorMatrix().apply { setSaturation(0f) }) }) { Text(tr("Hitam-putih")) }
            TextButton({ light(1.15f) }) { Text(tr("Terang")) }
            TextButton({ light(.85f) }) { Text(tr("Gelap")) }
            TextButton({ advanced = true }) { Text(tr("Lanjutan…")) }
        }
        if (!crop) Row(Modifier.padding(8.dp)) {
            PENS.forEach { c ->
                Box(Modifier.padding(6.dp).size(if (pen == c) 32.dp else 24.dp)
                    .background(androidx.compose.ui.graphics.Color(c)).clickable { pen = c })
            }
        }
    }
    if (advanced) Advanced(file, false) { advanced = false }
    if (leaving) Confirm(tr("Buang perubahan?"), tr("Perubahan belum disimpan."), { leaving = false }, onClose)
}

/** Potong tanpa encode ulang: cepat, titik awal mengikuti keyframe terdekat sebelumnya. */
private fun trim(source: File, out: File, startMs: Int, endMs: Int, mute: Boolean, turn: Int) {
    val x = MediaExtractor()
    var muxer: MediaMuxer? = null
    try {
        x.setDataSource(source.path)
        val info = MediaMetadataRetriever()
        info.setDataSource(source.path)
        val rotation = info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
        info.release()
        val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
        m.setOrientationHint((rotation + turn) % 360)
        val tracks = HashMap<Int, Int>()
        var capacity = 4 shl 20
        for (i in 0 until x.trackCount) {
            val f = x.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (!mime.startsWith("video/") && (mute || !mime.startsWith("audio/"))) continue
            x.selectTrack(i)
            tracks[i] = m.addTrack(f)
            if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) capacity = maxOf(capacity, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
        }
        m.start()
        x.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val base = x.sampleTime
        val buf = ByteBuffer.allocate(capacity)
        val sample = MediaCodec.BufferInfo()
        while (true) {
            val track = x.sampleTrackIndex
            if (track < 0) break
            val time = x.sampleTime
            if (time > endMs * 1000L) x.unselectTrack(track)
            else {
                val n = x.readSampleData(buf, 0)
                if (n < 0) break
                if (time >= base) {
                    val key = if (x.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    sample.set(0, n, time - base, key)
                    m.writeSampleData(tracks.getValue(track), buf, sample)
                }
                x.advance()
            }
        }
        m.stop()
    } finally {
        x.release()
        runCatching { muxer?.release() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoEditor(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var video by remember { mutableStateOf<VideoView?>(null) }
    var duration by remember { mutableFloatStateOf(0f) }
    var range by remember { mutableStateOf(0f..1f) }
    var mute by remember { mutableStateOf(false) }
    var turn by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    BackHandler { if (!busy) onClose() }
    Page(tr("Edit video"), onBack = { if (!busy) onClose() }, actions = {
        TextButton({
            busy = true
            val out = output(file, "mp4")
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { trim(file, out, range.start.toInt(), range.endInclusive.toInt(), mute, turn) }
                        .onFailure { out.delete() }
                }
                busy = false
                if (result.isSuccess) { saved(context, out); onClose() }
                else Ops.say(tr("Format ini tidak bisa dipotong langsung, coba Lanjutan"))
            }
        }, enabled = !busy && duration > 0) { Text(if (busy) tr("Menyimpan…") else tr("Simpan")) }
    }) {
        AndroidView(factory = { c ->
            VideoView(c).apply {
                setVideoPath(file.path)
                setOnPreparedListener {
                    duration = it.duration.coerceAtLeast(0).toFloat()
                    range = 0f..duration
                    seekTo(1)
                }
                setOnErrorListener { _, _, _ -> Ops.say(tr("Format tidak didukung pemutar bawaan")); true }
                video = this
            }
        }, modifier = Modifier.weight(1f).fillMaxWidth(), onRelease = { it.stopPlayback() })
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(tr("Potong: %.1f – %.1f detik").format(range.start / 1000, range.endInclusive / 1000))
            RangeSlider(range, {
                video?.pause()
                video?.seekTo((if (it.start != range.start) it.start else it.endInclusive).toInt())
                range = it
            }, valueRange = 0f..duration.coerceAtLeast(1f))
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ video?.let { if (it.isPlaying) it.pause() else it.start() } }) { Text(tr("Putar / jeda")) }
                TextButton({ turn = (turn + 90) % 360 }) { Text(tr("Rotasi {0}°", turn)) }
                TextButton({ mute = !mute }) { Text(if (mute) tr("Suara: buang") else tr("Suara: simpan")) }
                TextButton({ advanced = true }) { Text(tr("Lanjutan…")) }
            }
        }
    }
    if (advanced) Advanced(file, true) { advanced = false }
}
