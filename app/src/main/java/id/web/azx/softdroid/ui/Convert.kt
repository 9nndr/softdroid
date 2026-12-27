package id.web.azx.softdroid.ui

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import id.web.azx.softdroid.core.*
import id.web.azx.softdroid.term.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** run = konversi bawaan; selain itu dijalankan di modul dengan alat tertentu. */
private class Conversion(val label: String, val ext: String, val tool: String? = null, val run: ((File) -> Unit)? = null)

private val OFFICE = setOf("doc", "docx", "ppt", "pptx", "xls", "xlsx", "odt", "odp", "ods", "rtf")

private fun group(f: File): String {
    val e = f.extension.lowercase()
    return when {
        e in OFFICE -> "office"
        e == "pdf" -> "pdf"
        e == "md" -> "md"
        e in IMAGE_EXT -> "image"
        e in AUDIO_EXT -> "audio"
        e == "ts" || e in TEXT_EXT -> "text"
        e in VIDEO_EXT -> "video"
        else -> ""
    }
}

private fun target(source: File, ext: String): File {
    val plain = File(source.parentFile, "${source.nameWithoutExtension}.$ext")
    return if (!plain.exists()) plain
    else File(source.parentFile, "${source.nameWithoutExtension}_${System.currentTimeMillis()}.$ext")
}

private fun write(out: File, block: (java.io.OutputStream) -> Unit) {
    try { out.outputStream().use(block) } catch (e: Throwable) { out.delete(); throw e }
    MediaScannerConnection.scanFile(Engine.app, arrayOf(out.path), null, null)
}

private fun picture(f: File): Bitmap = decodeImage(f)

private fun toImage(f: File, ext: String, format: Bitmap.CompressFormat) {
    var b = picture(f)
    if (ext == "jpg" && b.hasAlpha()) {
        // JPG tidak punya transparansi: latar diisi putih.
        val flat = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(b, 0f, 0f, null) }
        b = flat
    }
    write(target(f, ext)) { check(b.compress(format, 92, it)) }
}

private fun imageToPdf(f: File) {
    val b = picture(f)
    val doc = PdfDocument()
    try {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(b.width, b.height, 1).create())
        page.canvas.drawBitmap(b, 0f, 0f, null)
        doc.finishPage(page)
        write(target(f, "pdf")) { doc.writeTo(it) }
    } finally { doc.close() }
}

/** A4 dalam satuan poin. */
private fun textToPdf(f: File) {
    check(f.length() <= 1_000_000) { tr("Teks lebih dari 1 MB") }
    val text = f.readText()
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; typeface = Typeface.MONOSPACE }
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 515).build()
    val doc = PdfDocument()
    try {
        var line = 0
        var number = 1
        do {
            val top = layout.getLineTop(line)
            var end = line + 1
            while (end < layout.lineCount && layout.getLineBottom(end) - top <= 762) end++
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, number++).create())
            page.canvas.translate(40f, 40f - top)
            page.canvas.clipRect(0, top, 515, layout.getLineBottom(end - 1))
            layout.draw(page.canvas)
            doc.finishPage(page)
            line = end
        } while (line < layout.lineCount)
        write(target(f, "pdf")) { doc.writeTo(it) }
    } finally { doc.close() }
}

private fun pdfToPng(f: File) {
    PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
        val dir = File(f.parentFile, "${f.nameWithoutExtension}_png_${System.currentTimeMillis()}")
        check(dir.mkdirs()) { tr("Tidak bisa membuat folder") }
        for (i in 0 until pdf.pageCount) pdf.openPage(i).use { p ->
            val width = minOf(p.width * 2, 2000)
            val b = Bitmap.createBitmap(width, width * p.height / p.width, Bitmap.Config.ARGB_8888)
            b.eraseColor(Color.WHITE)
            p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            write(File(dir, "hal_${i + 1}.png")) { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
    }
}

@Suppress("DEPRECATION") // WEBP_LOSSY baru ada di Android 11
private fun webp() = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

private fun options(group: String): List<Conversion> {
    fun module(tool: String, vararg ext: String) = ext.map { Conversion("${it.uppercase()}", it, tool) }
    return when (group) {
        "image" -> listOf("jpg" to Bitmap.CompressFormat.JPEG, "png" to Bitmap.CompressFormat.PNG,
            "webp" to webp()).map { (ext, format) ->
                Conversion(ext.uppercase(), ext) { toImage(it, ext, format) }
            } + Conversion("PDF", "pdf") { imageToPdf(it) } + module("convert", "tiff", "gif") +
            Conversion("TXT (OCR)", "txt", "tesseract")
        "text" -> listOf(Conversion("PDF", "pdf") { textToPdf(it) })
        "md" -> listOf(Conversion(tr("PDF teks"), "pdf") { textToPdf(it) }) + module("pandoc", "docx", "html")
        "pdf" -> listOf(Conversion(tr("PNG per halaman"), "png") { pdfToPng(it) }) + module("libreoffice", "docx")
        "office" -> module("libreoffice", "pdf") + module("pandoc", "md", "html", "epub")
        "video" -> module("ffmpeg", "mp4", "mkv", "webm", "mp3")
        "audio" -> module("ffmpeg", "mp3", "wav", "ogg", "m4a")
        else -> emptyList()
    }
}

private fun addon(tool: String) = when (tool) {
    "libreoffice" -> Addons.OFFICE
    "pandoc" -> Addons.PANDOC
    "ffmpeg" -> Addons.MEDIA
    "tesseract" -> Addons.OCR
    else -> Addons.IMAGE
}

private fun inAddon(c: Conversion, files: List<File>) {
    val dir = File(files[0].parentFile, "Konversi_${System.currentTimeMillis()}")
    val used = HashSet<String>()
    val jobs = files.map { f ->
        var name = "${f.nameWithoutExtension}.${c.ext}"
        var n = 1
        while (!used.add(name.lowercase())) name = "${f.nameWithoutExtension} (${n++}).${c.ext}"
        f to File(dir, name)
    }
    val command = when (c.tool) {
        "libreoffice" -> {
            val filter = if (c.ext == "docx") "--infilter=writer_pdf_import " else ""
            "so=$(command -v libreoffice || command -v soffice || echo /usr/lib/libreoffice/program/soffice); " +
                "n=${'$'}{in##*/}; \"${'$'}so\" --headless $filter--convert-to ${c.ext} --outdir \"${'$'}tmp\" \"${'$'}in\" && " +
                "mv \"${'$'}tmp/${'$'}{n%.*}.${c.ext}\" \"${'$'}out\""
        }
        "ffmpeg" -> "ffmpeg -nostdin -n -i \"${'$'}in\" \"${'$'}out\""
        "pandoc" -> "pandoc -s \"${'$'}in\" -o \"${'$'}out\""
        "tesseract" -> "tesseract \"${'$'}in\" \"${'$'}{out%.txt}\" -l ind+eng"
        else -> "magick \"${'$'}in\" \"${'$'}out\""
    }
    Addons.convert(addon(c.tool!!), jobs, command)
}

@Composable
fun ConvertDialog(files: List<File>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Addons.refresh() }
    val installed by Addons.installed.collectAsState()
    var chosen by remember { mutableStateOf<Conversion?>(null) }
    val kind = group(files[0])
    if (kind.isEmpty() || files.any { group(it) != kind || !it.isFile || !it.canRead() })
        return Info(tr("Konversi"), tr("Pilih file sejenis yang formatnya didukung dan bisa dibaca."), onDismiss)
    val c = chosen
    if (c != null) {
        AddonDialog(addon(c.tool!!), onDismiss) { inAddon(c, files) }
        return
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(tr("Ubah {0} file menjadi", files.size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options(kind).forEach { o ->
                    val missing = o.tool != null && addon(o.tool).id !in installed
                    TextButton({
                        val run = o.run
                        if (run != null) {
                            onDismiss()
                            Ops.say(tr("Mengonversi…"))
                            Ops.scope.launch {
                                val failed = withContext(Dispatchers.IO) { files.count { runCatching { run(it) }.isFailure } }
                                MediaScannerConnection.scanFile(context.applicationContext, files.map { it.parent }.toTypedArray(), null, null)
                                Ops.say(if (failed == 0) tr("Konversi selesai") else tr("{0} file gagal dikonversi", failed))
                            }
                        } else if (missing) chosen = o
                        else {
                            onDismiss()
                            inAddon(o, files)
                        }
                    }, Modifier.fillMaxWidth()) { Text(if (missing) "${o.label}  ⤓" else o.label) }
                }
                if (options(kind).any { it.tool != null && addon(it.tool).id !in installed })
                    Text(tr("⤓ perlu unduh modul"), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(tr("Tutup")) } })
}
