package id.web.azx.softdroid.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import id.web.azx.softdroid.ui.*
import java.io.File

/** "Buka dengan" dan "Bagikan ke": salin kiriman ke Download/SoftDroid lalu tampilkan. */
fun receive(context: Context, intent: Intent) {
    val sent: List<Uri> = when (intent.action) {
        Intent.ACTION_VIEW -> listOfNotNull(intent.data)
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> return
    }
    // Tolak file:// dan provider milik sendiri, supaya aplikasi lain tidak bisa menyuruh kita
    // menyalin file privat (mis. kunci ADB) ke folder Download.
    val own = setOf(context.packageName + ".files", context.packageName + ".documents")
    val uris = sent.filter { it.scheme == "content" && it.authority?.substringAfterLast('@') !in own }
    if (uris.isEmpty()) return Ops.say(tr("Tidak ada file yang bisa diterima"))
    if (!hasFileAccess(context)) return Ops.say(tr("Izinkan akses file dulu, lalu kirim ulang"))

    val resolver = context.applicationContext.contentResolver
    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "SoftDroid")
    var last: File? = null
    Ops.run(tr("Menerima file"), { report ->
        if (!dir.isDirectory && !dir.mkdirs()) throw SdException(tr("Tidak bisa membuat folder tujuan"))
        for (uri in uris) {
            var name = uri.lastPathSegment.orEmpty()
            var size = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) {
                    it.getString(0)?.let { n -> name = n }
                    size = it.getLong(1)
                }
            }
            name = name.substringAfterLast('/').filter { it >= ' ' }.takeLast(80)
            if (name.isBlank() || name == "." || name == "..") name = "berkas"
            val temp = File.createTempFile(".softdroid-part-", null, dir)
            try {
                val input = resolver.openInputStream(uri) ?: throw SdException(tr("Tidak bisa membaca {0}", name))
                input.use { src ->
                    temp.outputStream().use { out ->
                        val buf = ByteArray(1 shl 18)
                        var done = 0L
                        while (true) {
                            if (Ops.cancelled) throw SdException(tr("Dibatalkan"))
                            val n = src.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            report(Progress(done, size, name))
                        }
                        out.fd.sync()
                    }
                }
                val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
                var target = File(dir, name)
                var i = 1
                while (target.exists()) target = File(dir, "${name.take(dot)} (${i++})${name.drop(dot)}")
                if (!temp.renameTo(target)) throw SdException(tr("Gagal menyimpan {0}", name))
                syncMedia("touch", listOf(target.path))
                last = target
            } finally {
                temp.delete()
            }
        }
    }) {
        val file = last ?: return@run
        BrowserState.enter(dir.absolutePath)
        BrowserState.reveal = file.absolutePath
        Nav.browse()
        val kind = kindFor(file.extension.lowercase())
        if (intent.action == Intent.ACTION_VIEW && kind != null) Nav.go(Screen.Viewer(file.absolutePath, kind))
        Ops.say(tr("Disimpan di Download/SoftDroid"))
    }
}
