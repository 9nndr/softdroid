package id.web.azx.softdroid.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Ekspor dan impor seluruh data aplikasi dalam satu arsip tar.gz: modul Linux, kunci ADB,
 * latar kartu, dan semua pengaturan. Memakai /system/bin/tar seperti pencadangan modul,
 * jadi arsip yang ditulis bisa dibaca balik oleh aplikasi ini.
 */
object Backup {
    private const val NAME = "softdroid"
    private const val JSON = "softdroid.json"
    private const val TAR = "/system/bin/tar"

    /** Perkiraan ukuran isi, untuk progres dan pemeriksaan ruang kosong. */
    fun size(context: Context): Long =
        dirSize(context.filesDir) + dirSize(File(context.dataDir, "shared_prefs")) + 4096

    private fun dirSize(dir: File): Long =
        if (!dir.exists()) 0 else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Semua pengaturan sebagai JSON, termasuk penanda dan latar. */
    fun prefsJson(context: Context): String {
        val obj = JSONObject()
        obj.put("app", "SoftDroid")
        obj.put("format", 1)
        obj.put("version", runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty())
        obj.put("exported", System.currentTimeMillis())
        val prefs = JSONObject()
        for ((key, value) in context.getSharedPreferences(NAME, Context.MODE_PRIVATE).all) {
            val entry = JSONObject()
            when (value) {
                is Boolean -> { entry.put("t", "b"); entry.put("v", value) }
                is Int -> { entry.put("t", "i"); entry.put("v", value) }
                is Long -> { entry.put("t", "l"); entry.put("v", value) }
                is String -> { entry.put("t", "s"); entry.put("v", value) }
                is Set<*> -> {
                    entry.put("t", "set")
                    entry.put("v", JSONArray(value.map { it.toString() }))
                }
                else -> continue
            }
            prefs.put(key, entry)
        }
        obj.put("prefs", prefs)
        return obj.toString(2)
    }

    private fun applyPrefs(context: Context, json: String): Int {
        val obj = runCatching { JSONObject(json) }.getOrNull()
            ?: throw SdException(tr("File cadangan tidak valid"))
        if (obj.optString("app") != "SoftDroid") throw SdException(tr("File cadangan tidak valid"))
        val prefs = obj.optJSONObject("prefs") ?: throw SdException(tr("File cadangan tidak valid"))
        val edit = context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
        var count = 0
        for (key in prefs.keys()) {
            val entry = prefs.optJSONObject(key) ?: continue
            when (entry.optString("t")) {
                "b" -> edit.putBoolean(key, entry.optBoolean("v"))
                "i" -> edit.putInt(key, entry.optInt("v"))
                "l" -> edit.putLong(key, entry.optLong("v"))
                "s" -> edit.putString(key, entry.optString("v"))
                "set" -> {
                    val array = entry.optJSONArray("v") ?: JSONArray()
                    val set = mutableSetOf<String>()
                    for (i in 0 until array.length()) set.add(array.optString(i))
                    edit.putStringSet(key, set)
                }
                else -> continue
            }
            count++
        }
        edit.commit()
        return count
    }

    /** Tulis arsip tar.gz ke [out] (mis. aliran dari pemilih file). */
    fun export(context: Context, out: OutputStream, report: (Progress) -> Unit) {
        val stage = File(context.dataDir, JSON)
        stage.writeText(prefsJson(context))
        val shared = File(context.dataDir, "shared_prefs")
        val total = size(context)
        val log = File(context.cacheDir, "backup.log")
        val entries = mutableListOf("files")
        if (shared.isDirectory) entries += "shared_prefs"
        entries += JSON
        val p = ProcessBuilder(listOf(TAR, "-cf", "-", "-C", context.dataDir.path) + entries)
            .redirectError(log).start()
        try {
            GZIPOutputStream(out.buffered(), 1 shl 16).use { gz ->
                val buf = ByteArray(1 shl 16)
                var done = 0L
                while (true) {
                    if (Ops.cancelled) { p.destroy(); throw SdException(tr("Dibatalkan")) }
                    val n = p.inputStream.read(buf)
                    if (n < 0) break
                    gz.write(buf, 0, n)
                    done += n
                    report(Progress(done, total, tr("Cadangan")))
                }
            }
            // Socket atau file tanpa izin baca membuat tar keluar dengan kode bukan nol,
            // padahal arsipnya tetap lengkap. Yang penting alirannya selesai.
            p.waitFor()
        } finally {
            p.destroy()
            stage.delete()
        }
    }

    /**
     * Baca balik arsip tar.gz. Isinya diekstrak dulu ke folder sementara supaya arsip yang
     * salah tidak menimpa data, lalu dipindahkan ke tempatnya. Mengembalikan jumlah file.
     */
    fun import(context: Context, input: InputStream, size: Long, report: (Progress) -> Unit): Int {
        val stage = File(context.cacheDir, "restore")
        if (size > 0) {
            check(context.cacheDir.usableSpace >= size * 3) {
                tr("Ruang kosong kurang, butuh sekitar {0} MB", (size * 3) shr 20)
            }
        }
        stage.deleteRecursively()
        stage.mkdirs()
        val log = File(context.cacheDir, "restore.log")
        val p = ProcessBuilder(TAR, "-xpf", "-", "-C", stage.path)
            .redirectErrorStream(true).redirectOutput(log).start()
        try {
            GZIPInputStream(input.buffered()).use { gz ->
                val buf = ByteArray(1 shl 16)
                var done = 0L
                val out = p.outputStream
                while (true) {
                    if (Ops.cancelled) { p.destroy(); throw SdException(tr("Dibatalkan")) }
                    val n = gz.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    report(Progress(done, 0, tr("Memulihkan")))
                }
                out.close()
            }
            p.waitFor()
            val files = File(stage, "files")
            val shared = File(stage, "shared_prefs")
            // Arsip dari terminal versi lama tidak berisi softdroid.json; itu tetap sah.
            if (!files.isDirectory && !shared.isDirectory) throw SdException(tr("File cadangan tidak valid"))
            if (dirCount(files) + dirCount(shared) == 0) throw SdException(tr("Arsip rusak atau ekstraksi gagal"))
            File(stage, JSON).takeIf { it.isFile }?.readText()?.let { applyPrefs(context, it) }
            // lib adalah symlink ke folder native milik paket lama; dibuat ulang saat dijalankan.
            File(files, "lib").deleteRecursively()
            return move(files, context.filesDir) +
                move(shared, File(context.dataDir, "shared_prefs"))
        } finally {
            p.destroy()
            stage.deleteRecursively()
        }
    }

    /** Pindahkan isi [from] ke [to]; ganti yang sudah ada. Rename dulu, salin bila gagal. */
    private fun move(from: File, to: File): Int {
        if (!from.isDirectory) return 0
        to.mkdirs()
        var count = 0
        for (f in from.listFiles().orEmpty()) {
            val target = File(to, f.name)
            target.deleteRecursively()
            if (f.renameTo(target)) { count += if (f.isDirectory) dirCount(target) else 1; continue }
            count += if (f.isDirectory) {
                f.copyRecursively(target, overwrite = true)
                dirCount(target)
            } else {
                f.copyTo(target, overwrite = true); 1
            }
        }
        return count
    }

    private fun dirCount(dir: File): Int =
        dir.walkTopDown().count { it.isFile }
}
