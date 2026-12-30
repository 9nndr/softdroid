package id.web.azx.softdroid.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.web.azx.softdroid.core.*
import id.web.azx.softdroid.term.Modules
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun suggestedName(): String {
    val time = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    return "SoftDroid-backup-$time.tar.gz"
}

private fun sizeOf(context: Context, uri: Uri): Long = runCatching {
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(android.provider.OpenableColumns.SIZE)
        if (i >= 0 && c.moveToFirst()) c.getLong(i) else 0L
    } ?: 0L
}.getOrDefault(0L)

private fun displayName(context: Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
    }
}.getOrNull() ?: uri.lastPathSegment ?: suggestedName()

/** Muat ulang pengaturan ke layar setelah impor. */
private fun applyAll(context: Context) {
    runCatching { Opts.load(context) }
    runCatching { Language.set(context, Prefs(context).language) }
    runCatching { Modules.refresh() }
    Ops.refresh()
}

private fun restart(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    (context as? Activity)?.finishAffinity()
}

@Composable
fun BackupScreen() {
    val context = LocalContext.current
    var result by remember { mutableStateOf<String?>(null) }
    var imported by remember { mutableStateOf(false) }
    val size = remember { Backup.size(context) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        Ops.run(tr("Menulis cadangan…"), { report ->
            val out = context.contentResolver.openOutputStream(uri)
                ?: throw SdException(tr("Tidak bisa membuat file"))
            out.use { Backup.export(context, it, report) }
        }) {
            result = tr("Cadangan diekspor: {0}", displayName(context, uri))
            imported = false
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        Ops.run(tr("Membaca cadangan…"), { report ->
            val input = context.contentResolver.openInputStream(uri)
                ?: throw SdException(tr("File tidak ditemukan atau tidak bisa dibaca"))
            input.use { Backup.import(context, it, sizeOf(context, uri), report) }
        }) {
            applyAll(context)
            imported = true
            result = tr("Cadangan dipulihkan. Aplikasi dimulai ulang.")
        }
    }

    Page(tr("Cadangkan dan pulihkan")) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cardColor(isDark()))
                .padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("Data aplikasi"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(tr("Ukuran: {0}", fmtSize(context, size)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }

            Button({ save.launch(suggestedName()) }, Modifier.fillMaxWidth()) { Text(tr("Ekspor sekarang")) }
            Text(tr("Pengaturan, penanda, tema, dan latar disimpan ke satu file JSON."),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

            OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text(tr("Pulihkan sekarang")) }
            Text(tr("Pulihkan dari file cadangan. Data saat ini diganti."),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

            result?.let {
                Text(it, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            if (imported) {
                Button({ restart(context) }, Modifier.fillMaxWidth()) { Text(tr("Mulai ulang")) }
            }
        }
    }
}
