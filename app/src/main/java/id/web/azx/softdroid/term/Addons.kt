package id.web.azx.softdroid.term

import android.media.MediaScannerConnection
import id.web.azx.softdroid.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Modul tambahan: alat besar diunduh saat dibutuhkan, tidak ikut di APK.
 * Teks berbahasa Indonesia (diterjemahkan saat ditampilkan). [needMb]: ruang kosong minimum.
 */
class Addon(val id: String, val title: String, val summary: String, val size: String, val needMb: Long,
    val packages: String)

/** Semua modul berbagi satu Alpine kecil yang terpisah dari modul terminal milik pengguna. */
object Addons {
    val OFFICE = Addon("office", "Dokumen Office", "Word, Excel, PowerPoint, dan PDF (LibreOffice)", "±700 MB", 1500,
        "libreoffice-writer libreoffice-calc libreoffice-impress libreoffice-draw font-liberation font-dejavu")
    val PANDOC = Addon("pandoc", "Markdown dan e-book", "Ubah ke DOCX, HTML, Markdown, EPUB (Pandoc)", "±200 MB", 500,
        "pandoc-cli")
    val MEDIA = Addon("media", "Audio dan video", "Konversi dan kompres (FFmpeg)", "±150 MB", 400, "ffmpeg")
    val IMAGE = Addon("image", "Gambar lanjutan", "TIFF, GIF, dan perbaikan foto (ImageMagick)", "±50 MB", 200,
        "imagemagick imagemagick-jpeg imagemagick-webp imagemagick-tiff")
    val OCR = Addon("ocr", "Baca teks dari gambar", "OCR Indonesia dan Inggris (Tesseract)", "±80 MB", 250,
        "tesseract-ocr tesseract-ocr-data-ind tesseract-ocr-data-eng")

    /** Fitur baru yang butuh alat besar: tambahkan satu [Addon] di sini. */
    val all = listOf(OFFICE, PANDOC, MEDIA, IMAGE, OCR)

    val base = Module("addons", "Alpine", "apk")
    val installed = MutableStateFlow<Set<String>>(emptySet())

    private fun marker(a: Addon) = File(Modules.dir(base), ".sdaddon-${a.id}")
    private fun has(a: Addon) = Modules.ready(base) && marker(a).exists()
    fun refresh() { installed.value = all.filter(::has).map { it.id }.toSet() }

    fun install(a: Addon) = Modules.task(tr("Menyiapkan {0}…", tr(a.title)), base.id) {
        try {
            Modules.needSpace(Engine.app.filesDir, a.needMb shl 20)
            if (!Modules.ready(base)) Modules.setup(base)
            Modules.apk(base, "apk update && apk add ${a.packages}", tr(a.title))
            marker(a).createNewFile()
            tr("{0} terpasang", tr(a.title))
        } catch (e: Exception) {
            // Belum ada modul lain: buang sisa unduhan supaya tidak makan ruang.
            if (all.none(::has)) Modules.wipe(Modules.dir(base))
            throw e
        } finally {
            refresh()
        }
    }

    fun remove(a: Addon) = Modules.task(tr("Menghapus…"), base.id) {
        if (all.none { it != a && has(it) }) Modules.wipe(Modules.dir(base))
        else {
            Modules.apk(base, "apk del ${a.packages}", tr(a.title))
            marker(a).delete()
        }
        refresh()
        null
    }

    /** Untuk tiap (input → hasil): [command] memakai "$in", "$out", dan folder sementara "$tmp". */
    fun script(command: String) = """
        tmp=${'$'}(mktemp -d) || exit 1
        fail=0
        while [ ${'$'}# -ge 2 ]; do
          in=${'$'}1; out=${'$'}2; shift 2
          echo "${'$'}{in##*/}"
          mkdir -p "${'$'}{out%/*}"
          { $command ; } </dev/null && [ -s "${'$'}out" ] || fail=1
        done
        rm -rf "${'$'}tmp"
        exit ${'$'}fail
    """.trimIndent()

    private fun commonDir(files: List<File>): File {
        var dir = files.first().absoluteFile.parentFile!!
        while (files.any { !it.absolutePath.startsWith(dir.path.trimEnd('/') + "/") }) dir = dir.parentFile!!
        return dir
    }

    /** Jalankan di latar belakang dengan dialog progres. Hanya folder bersama file yang terlihat oleh modul. */
    fun convert(a: Addon, jobs: List<Pair<File, File>>, command: String) {
        if (Modules.busy.value) return Ops.say(tr("Tunggu operasi sebelumnya selesai"))
        var message = ""
        Ops.run(tr(a.title), { report ->
            check(has(a)) { tr("Modul belum terpasang") }
            val dir = commonDir(jobs.flatMap { listOf(it.first, it.second) })
            // ':' adalah pemisah opsi -b milik proot.
            check(':' !in dir.path) { tr("Nama folder tidak boleh berisi titik dua") }
            fun guest(f: File) = "/mnt/work/" + f.absolutePath.removePrefix(dir.path).trimStart('/')
            File(Modules.dir(base), "mnt/work").mkdirs()
            val (argv, env) = Modules.launch(base, false, "${dir.path}:/mnt/work")
            val args = jobs.flatMap { listOf(guest(it.first), guest(it.second)) }
            val pb = ProcessBuilder(listOf(*argv, "-c", script(command), "sh") + args).redirectErrorStream(true)
            pb.environment().putAll(env)
            val p = pb.start()
            Thread { while (p.isAlive) { if (Ops.cancelled) p.destroyForcibly(); Thread.sleep(300) } }.start()
            var last = ""
            val code = try {
                p.inputStream.bufferedReader().forEachLine {
                    if (it.isNotBlank()) { last = it; report(Progress(0, 0, it.take(80))) }
                }
                p.waitFor()
            } finally {
                p.destroy()
            }
            val done = jobs.map { it.second }.filter { it.length() > 0 }
            MediaScannerConnection.scanFile(Engine.app, done.map { it.path }.toTypedArray(), null, null)
            if (code != 0) {
                jobs.forEach { it.second.parentFile?.delete() } // hanya terhapus bila kosong
                error(tr("Gagal: {0}", last))
            }
            message = if (jobs.size == 1) tr("Tersimpan: {0}", jobs[0].second.name) else tr("Konversi selesai")
        }) { Ops.say(message) }
    }
}
