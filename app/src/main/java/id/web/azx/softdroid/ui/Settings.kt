@file:OptIn(ExperimentalMaterial3Api::class)

package id.web.azx.softdroid.ui

import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.chrisbanes.haze.*
import id.web.azx.softdroid.core.*
import id.web.azx.softdroid.term.TermOptions
import java.io.File
import kotlinx.coroutines.*

private val SORTS get() = listOf(tr("Nama"), tr("Ukuran"), tr("Tanggal"), tr("Jenis"))

@Composable
fun OptionsScreen() {
    val context = LocalContext.current
    val haze = remember { HazeState() }
    val changes by Ops.changes.collectAsState()
    var font by remember { mutableFloatStateOf(TermOptions.font.toFloat()) }
    var sdcard by remember { mutableStateOf(TermOptions.sdcard) }
    var awake by remember { mutableStateOf(TermOptions.awake) }
    var antiKill by remember { mutableStateOf(TermOptions.antiKill) }
    var wrap by remember { mutableStateOf(Prefs(context).editorWrap) }
    var adbAuto by remember { mutableStateOf(Prefs(context).adbAuto) }
    var marks by remember(changes) { mutableIntStateOf(Prefs(context).bookmarks.size) }
    val se = remember { context.getSharedPreferences("softengine", android.content.Context.MODE_PRIVATE) }
    var seMode by remember { mutableIntStateOf(se.getInt("mode", 1)) }
    var forget by remember { mutableStateOf(false) }
    var cleared by remember { mutableIntStateOf(0) }
    val cache by produceState<Long?>(null, cleared) {
        value = withContext(Dispatchers.IO) {
            listOf(Engine.previewDir(), File(context.externalCacheDir ?: context.cacheDir, "bridge"))
                .sumOf { dir -> dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxSize().hazeSource(haze), contentAlignment = Alignment.TopCenter) {
            Backdrop()
            Column(Modifier.widthIn(max = 600.dp).fillMaxSize().statusBarsPadding()
                .verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(16.dp, 4.dp, 16.dp, 96.dp)) {
                IconBtn("back", tr("Kembali")) { Nav.back() }
                Text(tr("Pengaturan"), Modifier.padding(4.dp, 4.dp, 4.dp, 16.dp), fontSize = 32.sp,
                    fontWeight = FontWeight.Bold)

                SettingGroup(null) {
                    SettingLine("SoftDroid", tr("Versi {0}", Updater.current(context)), last = true, icon = "folder",
                        onClick = { Nav.go(Screen.About) })
                }

                SettingGroup(tr("Tampilan")) {
                    Column(Modifier.padding(16.dp, 12.dp)) {
                        Text(tr("Tema"), fontSize = 16.sp)
                        Row(Modifier.padding(top = 4.dp)) {
                            listOf(tr("Sistem"), tr("Terang"), tr("Gelap")).forEachIndexed { i, label ->
                                FilterChip(selected = Opts.theme == i, onClick = { Opts.theme = i; Opts.save() },
                                    label = { Text(label) }, modifier = Modifier.padding(end = 8.dp))
                            }
                        }
                    }
                    SettingRule()
                    Column(Modifier.padding(16.dp, 12.dp)) {
                        Text(tr("Bahasa"), fontSize = 16.sp)
                        Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState())) {
                            listOf("العربية", "English", "Indonesia").forEachIndexed { i, label ->
                                FilterChip(selected = Language.choice == i, onClick = { Language.set(context, i) },
                                    label = { Text(label) }, modifier = Modifier.padding(end = 8.dp))
                            }
                        }
                    }
                }

                SettingGroup(tr("Penjelajah file")) {
                    SettingToggle(tr("Tampilan kotak"), Opts.grid) { Opts.grid = it; Opts.save() }
                    SettingLine(tr("Urutkan berdasarkan"), value = SORTS.getOrElse(Opts.sortBy) { SORTS[0] },
                        onClick = { Opts.sortBy = (Opts.sortBy + 1) % SORTS.size; Opts.save() })
                    SettingToggle(tr("Urutan menurun"), Opts.sortDesc) { Opts.sortDesc = it; Opts.save() }
                    SettingToggle(tr("Tampilkan file tersembunyi"), Opts.hidden) { Opts.hidden = it; Opts.save() }
                    SettingToggle(tr("Hapus ke tempat sampah dulu"), Opts.trash) { Opts.trash = it; Opts.save() }
                    SettingLine(tr("Hapus semua penanda"), value = "$marks", last = true,
                        onClick = { if (marks > 0) forget = true })
                }

                SettingGroup(tr("Data aplikasi")) {
                    SettingLine(tr("Cadangkan dan pulihkan"), tr("Ekspor pengaturan, penanda, dan tampilan."),
                        icon = "folder", onClick = { Nav.go(Screen.Backup) })
                }

                SettingGroup(tr("Penyimpanan")) {
                    SettingLine(tr("Pembersih"), onClick = { Nav.go(Screen.Cleaner) })
                    SettingLine(tr("Analisis penyimpanan"), onClick = { Nav.go(Screen.Analyzer) })
                    SettingLine(tr("Tempat sampah"), onClick = { Nav.go(Screen.Trash) })
                    SettingLine(tr("Bersihkan cache sementara"), value = cache?.let { fmtSize(context, it) } ?: "…",
                        last = true, onClick = {
                            Ops.scope.launch {
                                withContext(Dispatchers.IO) { Engine.clearBridge() }
                                cleared++
                                Ops.say(tr("Cache dibersihkan"))
                            }
                        })
                }

                SettingGroup("Game · SoftEngine") {
                    SettingLine("SoftEngine", tr("Game booster dan panel dalam game"), onClick = { Nav.go(Screen.SoftEngine) })
                    SettingLine(tr("Mode performa"), value = listOf("Hemat", "Seimbang", "Performa")[seMode], onClick = {
                        seMode = (seMode + 1) % 3; se.edit().putInt("mode", seMode).apply()
                    })
                    EngineToggle(se, "clean", tr("Bersihkan RAM saat mulai game"), true)
                    EngineToggle(se, "dnd", tr("Jangan ganggu saat bermain"), false)
                    EngineToggle(se, "hz", tr("Refresh rate maksimum"), false, last = true)
                }

                SettingGroup(tr("Terminal dan Desktop")) {
                    SettingLine("Terminal", onClick = { Nav.go(Screen.Terminal) })
                    SettingLine("Desktop", "Linux", onClick = { openDesktop() })
                    SettingLine(tr("Modul tambahan"), onClick = { Nav.go(Screen.Addons) })
                    Column(Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)) {
                        Text(tr("Ukuran huruf terminal: {0}", font.toInt()), fontSize = 16.sp)
                        Slider(font, { font = it; TermOptions.font = it.toInt() }, valueRange = 8f..28f)
                    }
                    SettingRule()
                    SettingToggle(tr("Akses /sdcard di modul"), sdcard, null) {
                        sdcard = it; TermOptions.sdcard = it
                    }
                    SettingToggle(tr("Layar terminal tetap menyala"), awake) { awake = it; TermOptions.awake = it }
                    SettingToggle(tr("Jaga sesi tetap aktif"), antiKill, null, last = true) {
                        antiKill = it
                        TermOptions.antiKill = it
                        KeepAlive.update()
                        if (it) allowBattery(context)
                    }
                }

                SettingGroup("Editor") {
                    SettingToggle(tr("Bungkus kata di editor"), wrap, last = true) { wrap = it; Prefs(context).editorWrap = it }
                }

                SettingGroup(tr("Koneksi")) {
                    SettingLine(tr("ADB dan root"), onClick = { Nav.go(Screen.Adb) })
                    SettingToggle(tr("Sambungkan ADB otomatis"), adbAuto) { adbAuto = it; Prefs(context).adbAuto = it }
                    SettingLine("Server FTP", last = true, onClick = { Nav.go(Screen.Ftp) })
                }

                SettingGroup(tr("Izin")) {
                    SettingLine(if (Build.VERSION.SDK_INT >= 30) tr("Izin akses semua file") else tr("Izin penyimpanan"),
                        onClick = { openFileAccessSettings(context) })
                    SettingLine(tr("Tampil di atas aplikasi lain"), tr("Untuk panel dalam game"), onClick = {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:${context.packageName}")))
                    })
                    SettingLine(tr("Abaikan penghemat baterai"), last = true, onClick = { allowBattery(context) })
                }

                SettingGroup(tr("Aplikasi")) {
                    SettingLine(tr("Kelola aplikasi"), onClick = { Nav.go(Screen.Apps) })
                    SettingLine(tr("Cari semua"), onClick = { Nav.go(Screen.Search) })
                    SettingLine(tr("Periksa pembaruan"), onClick = { Updater.check(context) })
                    SettingLine(tr("Tentang"), last = true, onClick = { Nav.go(Screen.About) })
                }
            }
        }
        MainBar(haze, 2, Modifier.align(Alignment.BottomCenter))
    }

    if (forget) Confirm(tr("Hapus semua penanda?"), tr("Folder tidak ikut terhapus."), { forget = false }) {
        Prefs(context).bookmarks = emptySet()
        marks = 0
        Ops.refresh()
    }
}

@Composable
private fun EngineToggle(p: android.content.SharedPreferences, key: String, title: String, default: Boolean, last: Boolean = false) {
    var on by remember { mutableStateOf(p.getBoolean(key, default)) }
    SettingToggle(title, on, last = last) { on = it; p.edit().putBoolean(key, it).apply() }
}

@Composable
private fun SettingGroup(title: String?, content: @Composable ColumnScope.() -> Unit) {
    if (title != null) Text(title, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp), fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.fillMaxWidth().elevatedCard(RoundedCornerShape(22.dp)), content = content)
}

@Composable
private fun SettingRule() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = .5.dp,
    color = MaterialTheme.colorScheme.onSurface.copy(.12f))

@Composable
private fun SettingLine(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    last: Boolean = false,
    icon: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .heightIn(min = 56.dp).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(ic(icon), null, Modifier.padding(end = 14.dp).size(32.dp),
            tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (value != null) Text(value, Modifier.padding(start = 8.dp), fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (trailing != null) trailing()
        else if (onClick != null) Icon(ic("chevron"), null, Modifier.padding(start = 8.dp).size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!last) SettingRule()
}

@Composable
private fun SettingToggle(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    last: Boolean = false,
    change: (Boolean) -> Unit,
) {
    SettingLine(title, subtitle, last = last, onClick = { change(!checked) }) {
        Switch(checked, change, Modifier.padding(start = 12.dp), colors = SwitchDefaults.colors(
            checkedThumbColor = androidx.compose.ui.graphics.Color.White, checkedTrackColor = Accent.Green,
            checkedBorderColor = Accent.Green, uncheckedThumbColor = androidx.compose.ui.graphics.Color.White,
            uncheckedTrackColor = Accent.Slate.copy(.35f),
            uncheckedBorderColor = androidx.compose.ui.graphics.Color.Transparent))
    }
}
