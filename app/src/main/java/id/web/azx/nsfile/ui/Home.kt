package id.web.azx.nsfile.ui

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.StatFs
import android.os.storage.StorageManager
import android.text.format.Formatter
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import id.web.azx.nsfile.core.*
import dev.chrisbanes.haze.*
import java.io.File
import kotlinx.coroutines.*

// Disimpan di luar composable supaya posisi beranda tidak hilang saat kembali.
private val homeScroll = ScrollState(0)
private var sourcesOpen by mutableStateOf(true)

@Composable
private fun Modifier.card(): Modifier = elevatedCard(RoundedCornerShape(22.dp))

/** Total dan sisa penyimpanan internal, sesuai angka di Pengaturan Android. */
private fun storage(context: Context): Pair<Long, Long> = runCatching {
    val s = context.getSystemService(StorageStatsManager::class.java)!!
    s.getTotalBytes(StorageManager.UUID_DEFAULT) to s.getFreeBytes(StorageManager.UUID_DEFAULT)
}.getOrElse { StatFs(BrowserState.home).let { it.totalBytes to it.availableBytes } }

private fun browse(dir: String = BrowserState.home, category: Category? = null, search: Boolean = false) {
    BrowserState.enter(dir, category)
    BrowserState.searching = search
    Nav.go(Screen.Browser)
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val haze = remember { HazeState() }
    val home = BrowserState.home
    val changes by Ops.changes.collectAsState()
    val space by produceState<Pair<Long, Long>?>(null, changes) {
        value = withContext(Dispatchers.IO) { runCatching { storage(context) }.getOrNull() }
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxSize().hazeSource(haze), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Backdrop()
                Column(Modifier.widthIn(max = 600.dp).fillMaxSize().statusBarsPadding()
                    .verticalScroll(homeScroll).navigationBarsPadding().padding(16.dp, 4.dp, 16.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        IconBtn("search", tr("Cari file")) { browse(search = true) }
                    }

                    // Kartu penyimpanan: ketuk untuk menjelajah.
                    StorageCard(space, changes, open = { browse() }, openSd = { browse(it) })

                    Heading(tr("Akses cepat"))
                    Tiles(listOf(
                        Quick("download", tr("Unduhan"), Accent.Blue) { browse("$home/Download") },
                        Quick("analyze", tr("Analisis"), Accent.Violet) { openAnalyzer() },
                        Quick("apps", tr("Aplikasi"), Accent.Green) { Nav.go(Screen.Apps) },
                        Quick("trash", tr("Sampah"), Accent.Slate) { Nav.go(Screen.Trash) },
                        Quick("ftp", "FTP", Accent.Orange) { Nav.go(Screen.Ftp) },
                        Quick("adb", tr("ADB dan root"), Accent.Blue) { Nav.go(Screen.Adb) },
                    ))

                    Heading(tr("Kategori"))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                        Arrangement.spacedBy(8.dp)) {
                        CATEGORIES.filter { it.exts != null }.forEach { c ->
                            CategoryChip(c) { browse(category = c) }
                        }
                    }

                    Row(Modifier.fillMaxWidth().clickable { sourcesOpen = !sourcesOpen },
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Heading(tr("Sumber")) }
                        Icon(ic(if (sourcesOpen) "up" else "down"), if (sourcesOpen) tr("Tutup") else tr("Buka"))
                    }
                    if (sourcesOpen) {
                        val volumes = remember(changes) { storageVolumes(context).filter { !it.primary } }
                        Column(Modifier.fillMaxWidth().card()) {
                            Source("drive", tr("Penyimpanan internal")) { browse() }
                            volumes.forEach { v -> Source("drive", v.name) { browse(v.path) } }
                            listOf("$home/Download/Bluetooth", "$home/Bluetooth").firstOrNull { File(it).isDirectory }
                                ?.let { dir -> Source("bluetooth", "Bluetooth") { browse(dir) } }
                            remember(changes) { Prefs(context).bookmarks.sorted() }.forEach { m ->
                                Source("folder", File(m).name.ifEmpty { "/" }) { browse(m) }
                            }
                            Source("folder", "Android/data") { browse("$home/Android/data") }
                            Source("folder", "Android/obb") { browse("$home/Android/obb") }
                            Source("drive", "Root") { browse("/") }
                        }
                    }
                }
            }
        }
        LiquidBar(listOf(
            BarItem("home", tr("Beranda")) {},
            BarItem("folder", "File") { browse() },
            BarItem("reload", tr("Terbaru")) { browse(category = CATEGORIES.first()) },
            BarItem("terminal", "Terminal") { openTerminalAt(home) },
            BarItem("gear", tr("Pengaturan")) { Nav.go(Screen.Options) },
        ), haze, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp, 8.dp).widthIn(max = 420.dp),
            selected = 0)
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, Modifier.padding(top = 8.dp, start = 4.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)

@Composable
private fun CategoryChip(c: Category, go: () -> Unit) {
    val icon = when (c.title) {
        "Gambar" -> "image"
        "Video" -> "video"
        "Audio" -> "music"
        "APK" -> "cube"
        "Arsip" -> "archive"
        else -> "file"
    }
    Row(Modifier.elevatedCard(RoundedCornerShape(16.dp)).clickable(onClick = go).padding(14.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(ic(icon), null, Modifier.size(22.dp))
        Text(categoryName(c.title), Modifier.padding(start = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

private class Quick(val icon: String, val title: String, val color: Color, val go: () -> Unit)

@Composable
private fun Tiles(items: List<Quick>) {
    items.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
            row.forEach { q ->
                Column(Modifier.weight(1f).fillMaxHeight().card().clickable(onClick = q.go).padding(6.dp, 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(duo(q.icon), null, Modifier.size(36.dp), tint = q.color)
                    Text(q.title, Modifier.padding(top = 10.dp), fontSize = 13.sp, lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Source(icon: String, label: String, go: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = go).padding(16.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(ic(icon), null, Modifier.size(22.dp))
        Text(label, Modifier.weight(1f).padding(start = 14.dp), maxLines = 1, fontSize = 14.sp)
        Icon(ic("chevron"), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Hasil pindai terakhir, supaya warna langsung tampil saat kembali ke beranda. */
private var usageCache by mutableStateOf<LongArray?>(null)

/** Byte per kategori di penyimpanan bersama; elemen terakhir = file lainnya. */
private fun CoroutineScope.scanUsage(home: String): LongArray {
    val types = CATEGORIES.mapNotNull { it.exts }
    val sum = LongArray(types.size + 1)
    File(home).walkTopDown().forEach { f ->
        ensureActive()
        if (f.isFile) {
            val ext = f.extension.lowercase()
            val i = types.indexOfFirst { ext in it && ext != "ts" }
            sum[if (i < 0) types.size else i] += f.length()
        }
    }
    return sum
}

@Composable
internal fun rememberUsage(changes: Any?): LongArray? {
    val context = LocalContext.current
    LaunchedEffect(changes) {
        val prefs = Prefs(context)
        if (usageCache == null) usageCache = prefs.usage
        val fresh = withContext(Dispatchers.IO) {
            val home = BrowserState.home
            val check = { ensureActive() }
            MediaIndex.orElse(
                { MediaIndex.usage(home, CATEGORIES.mapNotNull { it.exts }, check) },
                { scanUsage(home) })
        }
        usageCache = fresh
        prefs.usage = fresh
    }
    return usageCache
}
