package id.web.azx.softdroid.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import id.web.azx.softdroid.core.*
import kotlinx.coroutines.*

private class Hit(val title: String, val note: String, val icon: String, val words: String = "", val open: () -> Unit)

/** Pencarian menyeluruh: fitur, aplikasi, folder, dan file. */
@Composable
fun SearchScreen() {
    val context = LocalContext.current
    var q by remember { mutableStateOf("") }
    fun go(s: Screen): () -> Unit = { Nav.go(s) }
    val features = remember {
        listOf(
            Hit("SoftEngine", "Game booster", "game", "boost performa fps", go(Screen.SoftEngine)),
            Hit("Pembersih", "RAM, cache, aplikasi latar", "clean", "cleaner cache sampah boost", go(Screen.Cleaner)),
            Hit("Desktop", "Linux XFCE", "desktop", "linux x11 xfce", ::openDesktop),
            Hit("Terminal", "Shell, ADB, root", "terminal", "console modul ubuntu debian kali", go(Screen.Terminal)),
            Hit("ADB & root", "Sambungan nirkabel", "gear", "debugging pairing", go(Screen.Adb)),
            Hit("Penyimpanan", "Ruang dan kartu SD", "gear", "storage memori", go(Screen.Storage)),
            Hit("Analisis penyimpanan", "Duplikat dan file besar", "search", "analyzer bersih", go(Screen.Analyzer)),
            Hit("Aplikasi", "Cadangkan dan copot", "apps", "apk uninstall", go(Screen.Apps)),
            Hit("Server FTP", "Akses dari PC", "gear", "transfer komputer", go(Screen.Ftp)),
            Hit("Add-ons", "Office, media, OCR", "add", "plugin pdf word ffmpeg", go(Screen.Addons)),
            Hit("Tempat sampah", "File terhapus", "gear", "trash pulihkan", go(Screen.Trash)),
            Hit("Pengaturan", "Tema dan bahasa", "gear", "setting opsi", go(Screen.Options)),
            Hit("Tentang", "Info SoftDroid", "info", "about versi pengembang", go(Screen.About)),
        )
    }
    val apps by produceState(emptyList<Hit>()) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinct()
                .map { (id, label) -> Hit(label, "Aplikasi", "apps") { pm.getLaunchIntentForPackage(id)?.let(context::startActivity) } }
        }
    }
    val files by produceState(emptyList<Item>(), q) {
        value = emptyList()
        if (q.trim().length < 2) return@produceState
        delay(300)
        value = withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            runCatching { MediaIndex.search(BrowserState.home, q.trim(), null, 80) { job.ensureActive() } }.getOrDefault(emptyList())
        }
    }
    val text = q.trim()
    val found = if (text.isEmpty()) features else (features + apps).filter {
        it.title.contains(text, true) || it.words.contains(text, true)
    }

    Page(tr("Cari")) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
            placeholder = { Text("Cari fitur, aplikasi, file, folder") }, leadingIcon = { Icon(ic("search"), null) })
        LazyColumn(Modifier.weight(1f)) {
            items(found) { SearchRow(it.title, it.note, it.icon, it.open) }
            items(files) { f ->
                SearchRow(f.name, f.path.substringBeforeLast('/'), if (f.dir) "folder" else "file") {
                    // Folder dibuka; file ditampilkan di foldernya.
                    BrowserState.enter(if (f.dir) f.path else f.path.substringBeforeLast('/'))
                    if (!f.dir) { BrowserState.searching = true; BrowserState.query = f.name }
                    Nav.go(Screen.Browser)
                }
            }
        }
    }
}

@Composable
private fun SearchRow(title: String, note: String, icon: String, open: () -> Unit) =
    ListItem(headlineContent = { Text(title, maxLines = 1) }, supportingContent = { Text(note, maxLines = 1) },
        leadingContent = { Icon(ic(icon), null) }, modifier = Modifier.clickable(onClick = open))

/** Buka Desktop; bila belum terpasang, arahkan ke halaman modul di terminal. */
internal fun openDesktop() {
    TerminalRequest.page = if (id.web.azx.softdroid.term.Modules.ready(id.web.azx.softdroid.term.Modules.desktop)) 3 else 1
    if (TerminalRequest.page == 1) Ops.say("Desktop belum terpasang. Pasang modul Desktop dulu.")
    Nav.go(Screen.Terminal)
}
