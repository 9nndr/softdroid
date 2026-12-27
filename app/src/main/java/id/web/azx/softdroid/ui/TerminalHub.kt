package id.web.azx.softdroid.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import id.web.azx.softdroid.adb.Adb
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import id.web.azx.softdroid.core.*
import id.web.azx.softdroid.term.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun openModule(m: Module, command: String? = null) {
    if (Modules.working == m.id) return
    TerminalRequest.current = Terminals.open(Access.APP, BrowserState.home, m, command).id
}

@Composable
private fun Line(title: String, sub: String = "", content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        content()
    }

@Composable
private fun Head(text: String) = Text(text, Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleMedium)

internal fun allowBattery(context: Context) {
    if (context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) return
    runCatching {
        context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")))
    }
}

private suspend fun disablePhantomKiller(): String = withContext(Dispatchers.IO) {
    val key = "settings_enable_monitor_phantom_procs"
    val out = StringBuilder()
    runCatching {
        val s = Adb.open("shell:settings put global $key false; settings get global $key")
        val buf = ByteArray(256)
        runCatching {
            while (true) {
                val n = s.read(buf, 0, buf.size)
                if (n < 0) break
                out.append(String(buf, 0, n))
            }
        }
        s.close()
    }
    if (out.trim().toString() == "false") tr("Pembatas proses anak sudah dimatikan") else tr("Gagal mematikan pembatas")
}

@Composable
private fun ManualInstall(m: Module, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf("/sdcard/Download/${Modules.fileName(m)}") }
    var note by remember { mutableStateOf(tr("Unduh file, lalu tekan Pasang.")) }
    fun copy(curl: Boolean) {
        scope.launch {
            note = withContext(Dispatchers.IO) { runCatching { Modules.url(m) } }.fold({
                copyText(context, if (curl) "curl -L -o '$path' '$it'" else it)
                tr("Tersalin")
            }, { tr("Gagal mengambil link: {0}", it.message) })
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(tr("Pasang {0} manual", m.label)) },
        text = {
            Column {
                Text(note)
                OutlinedTextField(path, { path = it }, label = { Text(tr("Lokasi file")) })
                Row {
                    TextButton({ copy(false) }) { Text(tr("Salin link")) }
                    TextButton({ copy(true) }) { Text(tr("Salin curl")) }
                }
            }
        },
        confirmButton = { TextButton({ onDismiss(); Modules.install(m, File(path.trim())) }) { Text(tr("Pasang")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Batal")) } })
}

@Composable
fun ModulePage(onBack: () -> Unit, onClose: () -> Unit, onDesktop: () -> Unit) {
    BackHandler(onBack = onBack)
    val installed by Modules.installed.collectAsState()
    val status by Modules.status.collectAsState()
    val sessions by Terminals.sessions.collectAsState()
    var pick by remember { mutableStateOf<Pair<String, String>?>(null) }
    var delete by remember { mutableStateOf<Module?>(null) }
    val busy by Modules.busy.collectAsState()
    val context = LocalContext.current
    val backups = remember(busy) { Modules.backups() }
    var more by remember { mutableStateOf<Module?>(null) }
    var restore by remember { mutableStateOf<Pair<Module, File>?>(null) }
    var manual by remember { mutableStateOf<Module?>(null) }
    LaunchedEffect(Unit) { Modules.refresh() }
    Page(tr("Modul dan sesi"), onBack = onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            status?.let { s ->
                Line(s) {
                    if (!busy) TextButton({ Modules.status.value = null }) { Text("OK") }
                    else if (!s.startsWith(tr("Menghapus"))) TextButton({ Modules.cancel() }) { Text(tr("Batal")) }
                }
            }
            Head(tr("Sesi aktif"))
            sessions.forEach { s ->
                Line(s.title) {
                    TextButton({ TerminalRequest.current = s.id; onClose() }) { Text(tr("Buka")) }
                    TextButton({ Terminals.close(s) }) { Text(tr("Tutup")) }
                }
            }
            Head("Desktop")
            val desk = Modules.desktop
            val hasDesk = desk.id in installed
            Line("Desktop", (if (hasDesk) tr("Terpasang") else tr("Ukuran {0}", Modules.moduleSize[desk.id])) +
                "") {}
            Row(Modifier.padding(horizontal = 8.dp)) {
                if (hasDesk) {
                    Button(onDesktop, enabled = !busy) { Text(tr("Jalankan desktop")) }
                    TextButton({ openModule(desk); onClose() }, enabled = !busy) { Text("Shell") }
                    TextButton({ more = desk }, enabled = !busy) { Text(tr("Lainnya")) }
                } else {
                    Button({ Modules.install(desk) }, enabled = !busy) { Text(tr("Pasang desktop")) }
                    TextButton({ manual = desk }, enabled = !busy) { Text("Manual") }
                }
            }
            Head(tr("Modul · {0} tersedia", fmtSize(context, Modules.freeSpace())))
            Modules.all.filter { it != Modules.desktop }.forEach { m ->
                val has = m.id in installed
                val info by key(m.id) {
                    produceState(tr("Mengecek ukuran…"), has) {
                        value = withContext(Dispatchers.IO) {
                            if (has) tr("Terpasang · {0}", fmtSize(context, Modules.stat(m).bytes))
                            else {
                                val n = Modules.downloadSize(m)
                                val down = if (n > 0) fmtSize(context, n) else tr("tidak diketahui")
                                tr("Unduhan {0}", down)
                            }
                        }
                    }
                }
                Line(m.label, info) {
                    if (has) {
                        TextButton({ openModule(m); onClose() }) { Text(tr("Buka")) }
                        TextButton({ more = m }, enabled = !busy) { Text(tr("Lainnya")) }
                    } else {
                        TextButton({ Modules.install(m) }, enabled = !busy) { Text(tr("Unduh")) }
                        TextButton({ manual = m }, enabled = !busy) { Text("Manual") }
                    }
                }
            }
            if (backups.isNotEmpty()) Head(tr("Cadangan tersimpan"))
            backups.forEach { f ->
                Modules.all.find { f.name.startsWith(it.id + "-") }?.let { m ->
                    Line(f.name, fmtSize(context, f.length())) {
                        TextButton({ restore = m to f }, enabled = !busy) { Text(tr("Pulihkan")) }
                    }
                }
            }
            Head(tr("Bahasa dan alat"))
            Modules.packages.forEach { p -> Line(tr(p.first), "${Modules.packageSize[p.first]}") { TextButton({ pick = p }) { Text(tr("Pasang")) } } }
        }
    }
    more?.let { m -> Menu(m.label, listOf(tr("Cadangkan") to { Modules.backup(m) }, tr("Hapus") to { delete = m })) { more = null } }
    restore?.let { (m, f) ->
        Confirm(tr("Pulihkan {0}?", m.label), tr("Isi modul saat ini diganti dengan {0}.", f.name), { restore = null }) { Modules.restore(m, f) }
    }
    manual?.let { m -> ManualInstall(m) { manual = null } }
    pick?.let { (name, spec) ->
        val targets = Modules.all.filter { it.id in installed }
        if (targets.isEmpty()) Info(name, tr("Pasang Termux atau salah satu Linux dulu."), { pick = null })
        else Menu(tr("Pasang {0} di…", tr(name)), targets.map { m -> m.label to { openModule(m, Modules.command(m, spec)); onClose() } }) { pick = null }
    }
    delete?.let { m -> Confirm(tr("Hapus {0}?", m.label), tr("Semua file di dalam modul ini hilang."), { delete = null }) { Modules.remove(listOf(m)) } }
}

@Composable
fun TerminalSettings(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val installed by Modules.installed.collectAsState()
    val status by Modules.status.collectAsState()
    val busy by Modules.busy.collectAsState()
    var font by remember { mutableFloatStateOf(TermOptions.font.toFloat()) }
    var sdcard by remember { mutableStateOf(TermOptions.sdcard) }
    var awake by remember { mutableStateOf(TermOptions.awake) }
    var anti by remember { mutableStateOf(TermOptions.antiKill) }
    var result by remember { mutableStateOf<String?>(null) }
    val adbOn by Adb.connected.collectAsState()
    val scope = rememberCoroutineScope()
    var reset by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf<List<Pair<Module, Modules.Stat>>?>(null) }
    LaunchedEffect(Unit) { Modules.refresh() }
    LaunchedEffect(installed, busy) {
        stats = null
        stats = withContext(Dispatchers.IO) { Modules.all.filter { it.id in installed }.map { it to Modules.stat(it) } }
    }
    Page(tr("Pengaturan terminal"), onBack = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Head(tr("Tampilan dan sesi"))
            Line(tr("Ukuran huruf: {0}", font.toInt())) {}
            Slider(font, { font = it; TermOptions.font = it.toInt() }, Modifier.padding(horizontal = 16.dp), valueRange = 8f..28f)
            Line(tr("Akses /sdcard di modul"), "") { Switch(sdcard, { sdcard = it; TermOptions.sdcard = it }) }
            Line(tr("Layar tetap menyala")) { Switch(awake, { awake = it; TermOptions.awake = it }) }
            Head(tr("Proses latar belakang"))
            Line(tr("Jaga sesi tetap aktif"), "") {
                Switch(anti, {
                    anti = it
                    TermOptions.antiKill = it
                    KeepAlive.update()
                    if (it) allowBattery(context)
                })
            }
            Line(tr("Pembatas proses anak"), if (adbOn) tr("Matikan lewat ADB") else tr("Sambungkan ADB dulu")) {
                TextButton({ scope.launch { result = disablePhantomKiller() } }, enabled = adbOn) { Text(tr("Matikan")) }
            }
            result?.let { Line(it) {} }
            Head(tr("Statistik modul"))
            val list = stats
            if (list == null) Line(tr("Menghitung…")) {} else {
                Line(tr("Total: {0} modul", list.size), tr("{0} file · {1}", list.sumOf { it.second.files }, fmtSize(context, list.sumOf { it.second.bytes }))) {}
                list.forEach { (m, s) ->
                    Line(m.label, tr("{0} file · {1}", s.files, fmtSize(context, s.bytes)) + (s.packages?.let { tr(" · {0} paket", it) } ?: "")) {}
                }
            }
            status?.let { Line(it) {} }
            TextButton({ reset = true }, Modifier.padding(8.dp), enabled = !busy) {
                Text(tr("Reset semua modul"), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (reset) Confirm(tr("Reset semua modul?"), tr("Semua modul, paket, dan file di dalamnya dihapus permanen."), { reset = false }) {
        Modules.remove(Modules.all)
    }
}
