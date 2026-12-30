package id.web.azx.softdroid.ui

import id.web.azx.softdroid.core.tr
import android.app.ActivityManager
import android.content.*
import android.content.pm.ApplicationInfo
import android.os.*
import android.os.storage.StorageManager
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.web.azx.softdroid.adb.Adb
import id.web.azx.softdroid.core.Ops
import java.io.File
import kotlinx.coroutines.*

private class Junk(val key: String, val title: String, val icon: ImageVector, val color: Long,
    val size: Long = 0, val files: List<File> = emptyList(), val needsAdb: Boolean = false, val checked: Boolean = true)

private fun ramUsed(c: Context) = ActivityManager.MemoryInfo()
    .also { c.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.let { it.totalMem - it.availMem to it.totalMem }

/** Kumpulkan yang bisa dibersihkan: file sampah, cache, dan aplikasi yang jalan di latar. */
private fun scan(c: Context): List<Junk> {
    val temp = ArrayList<File>(); val thumbs = ArrayList<File>(); val apks = ArrayList<File>()
    val root = Environment.getExternalStorageDirectory()
    runCatching {
        root.walkTopDown().maxDepth(6).onEnter { it != File(root, "Android") }.filter { it.isFile }.forEach {
            val ext = it.extension.lowercase()
            when {
                it.path.contains("/.thumbnails/") -> thumbs += it
                ext == "tmp" || ext == "temp" || ext == "log" -> temp += it
                ext == "apk" && it.path.startsWith("$root/Download/") -> apks += it
            }
        }
    }
    fun files(key: String, title: String, icon: ImageVector, color: Long, list: List<File>, on: Boolean = true) =
        Junk(key, title, icon, color, list.sumOf { it.length() }, list, checked = on && list.isNotEmpty())
    val adb = Adb.isConnected()
    val cache = if (!adb) 0L else runCatching {
        Regex("App Cache Size: (\\d+)").find(Adb.exec("dumpsys diskstats"))?.groupValues?.get(1)?.toLong()
    }.getOrNull() ?: 0L
    val out = mutableListOf(
        Junk("ram", "RAM", Icons.Rounded.Memory, 0xFF3D7BFF, needsAdb = true),
        Junk("cache", "Cache aplikasi", Icons.Rounded.CleaningServices, 0xFFF08A24, cache),
        files("temp", "File sementara dan log", Icons.Rounded.DeleteSweep, 0xFFB45CE0, temp),
        files("thumb", "Cache thumbnail", Icons.Rounded.Image, 0xFF2FB98A, thumbs),
        files("apk", "APK di Unduhan", Icons.Rounded.Android, 0xFF7C8CF8, apks, on = false),
    )
    if (adb) runCatching {
        val running = Adb.exec("ps -A -o NAME").lines().map { it.trim().substringBefore(':') }.toSet()
        val pm = c.packageManager
        val keep = setOf(c.packageName,
            pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName,
            android.provider.Settings.Secure.getString(c.contentResolver, "default_input_method")?.substringBefore('/'))
        // Aplikasi pesan tidak dicentang agar notifikasinya tidak ikut mati tanpa disengaja.
        val chat = listOf("whatsapp", "telegram", "discord", "android.gm", "messaging")
        pm.getInstalledApplications(0).filter {
            it.packageName in running && it.packageName !in keep && it.flags and ApplicationInfo.FLAG_SYSTEM == 0
        }.forEach { a ->
            out += Junk("app:${a.packageName}", a.loadLabel(pm).toString(), Icons.Rounded.Apps, 0xFF64748B,
                needsAdb = true, checked = chat.none { a.packageName.contains(it) })
        }
    }
    return out
}

/** Jalankan pembersihan satu baris. */
private fun clean(c: Context, j: Junk) {
    when {
        j.key == "ram" -> Adb.exec("am kill-all")
        j.key == "cache" && Adb.isConnected() -> Adb.exec("pm trim-caches 999999999999")
        j.key == "cache" -> c.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        j.key.startsWith("app:") -> Adb.exec("am force-stop ${j.key.removePrefix("app:")}")
        else -> j.files.forEach { it.delete() }
    }
}

@Composable
fun CleanerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var round by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val picked = remember { mutableStateMapOf<String, Boolean>() }
    val done = remember { mutableStateListOf<String>() }
    val items by produceState<List<Junk>?>(null, round) {
        value = null
        value = withContext(Dispatchers.IO) { scan(context) }
        picked.clear(); value?.forEach { picked[it.key] = it.checked }
    }
    val list = items.orEmpty()
    val adb = Adb.isConnected()
    val total = list.filter { picked[it.key] == true }.sumOf { it.size }
    val ram = remember(items) { ramUsed(context) }
    fun size(b: Long) = Formatter.formatShortFileSize(context, b)
    BackHandler(detail && busy == null) { detail = false }

    fun run() = scope.launch {
        done.clear()
        list.filter { picked[it.key] == true && (!it.needsAdb || adb) }.forEach {
            busy = it.key
            withContext(Dispatchers.IO) { runCatching { clean(context, it) } }
            delay(350)
            done += it.key
        }
        busy = null
        // Tanpa ADB, cache aplikasi lain hanya bisa dihapus lewat dialog sistem.
        if (!adb && picked["cache"] == true && Build.VERSION.SDK_INT >= 30)
            runCatching { context.startActivity(Intent(StorageManager.ACTION_CLEAR_APP_CACHE)) }
        Ops.say(tr("Selesai dibersihkan"))
        delay(900)
        done.clear(); round++
    }

    val loop = rememberInfiniteTransition(label = "bersih")
    val spin by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(if (busy != null || items == null) 1400 else 12000, easing = LinearEasing)), label = "putar")
    val pulse by loop.animateFloat(.94f, 1.04f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "denyut")
    val primary = MaterialTheme.colorScheme.primary
    val card = cardColor(isDark())

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (detail) detail = false else Nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Kembali") }
            Text(tr("Pembersih"), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            IconButton({ Nav.go(Screen.Options) }) { Icon(Icons.Rounded.Settings, "Pengaturan") }
        }
        AnimatedContent(detail, transitionSpec = {
            (slideInHorizontally { if (targetState) it else -it } + fadeIn()) togetherWith (slideOutHorizontally { if (targetState) -it else it } + fadeOut())
        }, label = "halaman") { open ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                val level by animateFloatAsState(if (items == null) .15f else (ram.first.toFloat() / ram.second), tween(1200), label = "cincin")
                Box(Modifier.size(if (open) 220.dp else 230.dp).clickable { detail = true }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2 * .82f
                        if (open) for (i in 0..4) {
                            // Gumpalan: beberapa oval transparan yang berputar berlawanan.
                            val a = Math.toRadians((spin * (if (i % 2 == 0) 1 else -1) + i * 72).toDouble())
                            val c = center + Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * (r * .09f)
                            drawCircle(primary.copy(.13f), r * pulse, c)
                        } else {
                            drawCircle(primary.copy(.07f), r * 1.2f * pulse)
                            val box = androidx.compose.ui.geometry.Size(r * 2, r * 2)
                            val at = center - Offset(r, r)
                            val line = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(primary.copy(.15f), 0f, 360f, false, at, box, style = line)
                            drawArc(primary, spin - 90, 360f * level, false, at, box, style = line)
                            for (i in 0..5) {
                                val a = Math.toRadians((-spin + i * 60).toDouble())
                                drawCircle(primary.copy(.7f), (2 + i % 3 * 2).dp.toPx(),
                                    center + Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * (r * 1.16f))
                            }
                        }
                        drawCircle(card, r * .78f)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (items == null) "…" else size(total), fontSize = 32.sp, fontWeight = FontWeight.Black)
                        Text(if (items == null) "Memindai" else "bisa dibersihkan", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!open) {
                    Button({ detail = true }, enabled = items != null) {
                        Icon(Icons.Rounded.RocketLaunch, null, Modifier.padding(end = 8.dp).size(18.dp)); Text(tr("Bersihkan Pintar"))
                    }
                    val apps = list.count { it.key.startsWith("app:") }
                    listOf(
                        Triple(Icons.Rounded.Memory, "RAM", "${size(ram.first)} / ${size(ram.second)}"),
                        Triple(Icons.Rounded.CleaningServices, "Cache", if (adb) size(list.firstOrNull { it.key == "cache" }?.size ?: 0) else "Lewat sistem"),
                        Triple(Icons.Rounded.DeleteSweep, "File sampah", size(list.filter { it.files.isNotEmpty() }.sumOf { it.size })),
                        Triple(Icons.Rounded.Apps, "Latar belakang", if (adb) "$apps aplikasi" else "Butuh ADB"),
                    ).chunked(2).forEach { row ->
                        Row(Modifier.padding(16.dp, 12.dp, 16.dp, 0.dp), Arrangement.spacedBy(12.dp)) {
                            row.forEach { (icon, title, note) ->
                                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(card)
                                    .clickable { detail = true }.padding(16.dp)) {
                                    Box(Modifier.size(40.dp).background(primary.copy(.12f), CircleShape), Alignment.Center) { Icon(icon, null, tint = primary) }
                                    Text(title, Modifier.padding(top = 14.dp), fontWeight = FontWeight.Bold)
                                    Text(note, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                        }
                    }
                } else {
                    Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(card).navigationBarsPadding().padding(16.dp)) {
                        LazyColumn(Modifier.weight(1f)) {
                            items(list, key = { it.key }) { j ->
                                val usable = !j.needsAdb || adb
                                Row(Modifier.fillMaxWidth().clickable(usable && busy == null) { picked[j.key] = picked[j.key] != true }
                                    .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(44.dp).background(Color(j.color), CircleShape), Alignment.Center) { Icon(j.icon, null, tint = Color.White) }
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        Text(j.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                        Text(when {
                                            busy == j.key -> "Membersihkan…"
                                            j.key in done -> "Selesai"
                                            !usable -> "Butuh ADB"
                                            j.files.isNotEmpty() -> "${j.files.size} file"
                                            else -> "Siap"
                                        }, fontSize = 12.sp, color = if (j.key in done) primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (j.size > 0) Text(size(j.size), fontSize = 12.sp)
                                    if (busy == j.key) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp)
                                    else Checkbox(usable && picked[j.key] == true, { picked[j.key] = it }, enabled = usable && busy == null)
                                }
                            }
                        }
                        if (!adb) TextButton({ Nav.go(Screen.Adb) }, Modifier.align(Alignment.CenterHorizontally)) { Text(tr("Sambungkan ADB")) }
                        Button({ confirm = true }, Modifier.fillMaxWidth().height(50.dp),
                            enabled = busy == null && picked.values.any { it }) { Text(tr("Bersihkan Sekarang")) }
                    }
                }
            }
        }
    }
    if (confirm) Confirm("Bersihkan yang dicentang?", "File yang dicentang dihapus permanen dan aplikasi yang dicentang ditutup paksa.",
        { confirm = false }) { confirm = false; run() }
}
