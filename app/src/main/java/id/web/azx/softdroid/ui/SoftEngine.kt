package id.web.azx.softdroid.ui

import id.web.azx.softdroid.core.tr
import android.app.ActivityManager
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import id.web.azx.softdroid.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import id.web.azx.softdroid.adb.Adb
import java.io.File
import kotlinx.coroutines.*

private val Red = Color(0xFFFF0A2F)

private fun DrawScope.poly(vararg p: Float, fill: Color = Color(0xF2120C10), edge: Color = Red.copy(.55f), close: Boolean = true) {
    val path = Path().apply {
        moveTo(p[0], p[1])
        for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
        if (close) close()
    }
    if (close) drawPath(path, fill)
    drawPath(path, edge.copy(edge.alpha * .25f), style = Stroke(10f))
    drawPath(path, edge, style = Stroke(2.5f))
}

/** Bingkai latar, koordinat mengikuti mockup 1672x941. */
private fun DrawScope.frame(ram: Float, spin: Float, glow: Float, e: Float) {
    val m = e / 2
    translate(m, 0f) {
    poly(470f, 0f, 580f, 130f, 540f, 210f, 450f, 0f, edge = Red.copy(.2f))
    poly(1200f, 0f, 1090f, 130f, 1125f, 210f, 1225f, 0f, edge = Red.copy(.2f))
    poly(1262f + m, 116f, 1372f + m, 6f, edge = Red, close = false)
    poly(540f, 520f, 615f, 577f, 540f, 660f, edge = Red.copy(.3f), close = false)
    poly(1132f, 520f, 1057f, 577f, 1132f, 660f, edge = Red.copy(.3f), close = false)
    }
    poly(20f,188f, 52f,168f, 460f,168f, 494f,200f, 494f,300f, 524f,368f, 516f,640f, 440f,702f, 58f,702f, 20f,660f)
    translate(e, 0f) { poly(1186f,195f, 1212f,178f, 1350f,150f, 1620f,150f, 1650f,185f, 1652f,652f, 1612f,700f, 1214f,700f, 1176f,665f, 1146f,430f, 1186f,300f) }
    for (x in listOf(68f, 1470f + e)) poly(x, 150f, x + 90f, 150f, edge = Red, close = false)
    poly(24f, 662f, 58f, 701f, 190f, 701f, edge = Red, close = false)
    poly(1455f + e, 696f, 1612f + e, 696f, 1648f + e, 656f, edge = Red, close = false)
    translate(m, 0f) {
    drawLine(Red.copy(glow), Offset(836f, 0f), Offset(836f, 750f), 2f)
    val c = Offset(836f, 336f)
    drawCircle(Brush.radialGradient(listOf(Red.copy(glow * .5f), Color.Transparent), c, 280f), 280f, c)
    drawCircle(Color(0xFF0D080B), 198f, c)
    drawCircle(Red.copy(.35f), 198f, c, style = Stroke(3f))
    rotate(spin, c) { for (i in 0 until 90) rotate(i * 4f, c) { drawLine(Color.White.copy(.16f), Offset(836f, 151f), Offset(836f, 160f), 2f) } }
    val o = Offset(680f, 180f); val z = androidx.compose.ui.geometry.Size(312f, 312f)
    drawCircle(Color.White.copy(.1f), 156f, c, style = Stroke(26f))
    drawArc(Red.copy(.25f), 123f, 320f * ram, false, o, z, style = Stroke(40f))
    drawArc(Red, 123f, 320f * ram, false, o, z, style = Stroke(26f))
    poly(645f,232f, 613f,290f, 613f,395f, 656f,455f, edge = Red, close = false)
    poly(1027f,232f, 1058f,290f, 1058f,395f, 1016f,455f, edge = Red, close = false)
    for (y in listOf(137f, 531f)) drawCircle(Color.White, 6f, Offset(836f, y))
    poly(575f,671f, 625f,622f, 1048f,622f, 1100f,671f, 1048f,720f, 625f,720f, edge = Red)
    poly(598f,671f, 634f,628f, 1040f,628f, 1076f,671f, 1040f,714f, 634f,714f, fill = Color(0xFFB00722).copy(.6f + glow), edge = Red)
    poly(310f,790f, 380f,742f, 1290f,742f, 1365f,790f, edge = Red.copy(.3f))
    }
    poly(16f,878f, 84f,800f, 1590f + e,800f, 1656f + e,878f, 1616f + e,912f, 58f,912f, edge = Red)
    for (x in listOf(300f, 583f, 817f)) drawLine(Red.copy(.6f), Offset(x, 826f), Offset(x, 884f), 2f)
}

@Composable
private fun At(x: Int, y: Int, w: Int, h: Int, mod: Modifier = Modifier, center: Boolean = true, content: @Composable BoxScope.() -> Unit) =
    Box(Modifier.offset(x.dp, y.dp).size(w.dp, h.dp).then(mod), if (center) Alignment.Center else Alignment.CenterStart, content = content)

@Composable
private fun T(text: String, size: Int, color: Color = Color.White, bold: Boolean = false) =
    Text(text, color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, maxLines = 1)

@Composable
private fun I(name: String, size: Int, tint: Color = Color(0xFFD5D3DA)) = Icon(seIcon(name), null, Modifier.size(size.dp), tint = tint)

private fun cut(r: Int) = CutCornerShape(topStart = r.dp, bottomEnd = r.dp)

private fun Modifier.box(on: Boolean, r: Int = 18) = clip(cut(r))
    .background(if (on) Brush.verticalGradient(listOf(Color(0xFF8E0A20), Color(0xFF3A0610))) else SolidColor(Color.White.copy(.06f)))
    .border(2.dp, if (on) Red else Color.White.copy(.1f), cut(r))

private val Panel = Color(0xFF17181C)
private val Muted = Color(0xFF9A969F)
internal val MODES = listOf("Hemat" to "battery", "Seimbang" to "standard", "Performa" to "performance")

private class Game(val pkg: String, val name: String, val icon: ImageBitmap, val isGame: Boolean)

private fun launchable(c: Context): List<Game> {
    val pm = c.packageManager
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(query, 0).map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }.filter { it.packageName != c.packageName }.map { a ->
            val bmp = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
            a.loadIcon(pm).apply { setBounds(0, 0, 96, 96); draw(android.graphics.Canvas(bmp)) }
            @Suppress("DEPRECATION")
            val game = a.category == ApplicationInfo.CATEGORY_GAME || a.flags and ApplicationInfo.FLAG_IS_GAME != 0
            Game(a.packageName, a.loadLabel(pm).toString(), bmp.asImageBitmap(), game)
        }.sortedBy { it.name.lowercase() }
}

/** Frekuensi inti tercepat saat ini; null bila sistem tidak mengizinkan membaca. */
internal fun cpuGhz(): Float? = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
    runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq").readText().trim().toFloat() }.getOrNull()
}.maxOrNull()?.div(1_000_000f)

private val KEYS = listOf("system peak_refresh_rate", "system min_refresh_rate", "global zen_mode")

/** Simpan setelan asli, lalu terapkan boost lewat ADB. */
private fun boost(p: SharedPreferences, pkg: String, mode: String, clean: Boolean, dnd: Boolean, hz: Int?) {
    if (!p.getBoolean("boosted", false)) {
        val e = p.edit()
        KEYS.forEach { e.putString(it, Adb.exec("settings get $it")) }
        e.putBoolean("boosted", true).commit()
    }
    Adb.exec("cmd game mode $mode $pkg")
    if (clean) Adb.exec("am kill-all")
    if (dnd) Adb.exec("cmd notification set_dnd priority")
    if (hz != null) KEYS.take(2).forEach { Adb.exec("settings put $it $hz") }
}

private fun restore(p: SharedPreferences) {
    if (!p.getBoolean("boosted", false) || !Adb.isConnected()) return
    KEYS.take(2).forEach {
        val old = p.getString(it, "null")
        Adb.exec(if (old == "null") "settings delete $it" else "settings put $it $old")
    }
    if (p.getString(KEYS[2], "0") == "0") Adb.exec("cmd notification set_dnd off")
    p.edit().putBoolean("boosted", false).apply()
}

@Composable
fun SoftEngineScreen() {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val prefs = remember { context.getSharedPreferences("softengine", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val apps by produceState<List<Game>?>(null) { value = withContext(Dispatchers.IO) { launchable(context) } }
    var added by remember { mutableStateOf(prefs.getStringSet("added", emptySet())!!.toSet()) }
    var selected by remember { mutableStateOf(prefs.getString("last", null)) }
    var mode by remember { mutableIntStateOf(prefs.getInt("mode", 1)) }
    var clean by remember { mutableStateOf(prefs.getBoolean("clean", true)) }
    var dnd by remember { mutableStateOf(prefs.getBoolean("dnd", false)) }
    var maxHz by remember { mutableStateOf(prefs.getBoolean("hz", false)) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val adb by Adb.connected.collectAsState()

    val stats by produceState(Triple<Float?, Float, Float>(null, 0f, 0f)) {
        val manager = context.getSystemService(ActivityManager::class.java)!!
        while (true) {
            value = withContext(Dispatchers.IO) {
                val m = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
                val temp = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
                Triple(cpuGhz(), 1f - m.availMem.toFloat() / m.totalMem, temp / 10f)
            }
            delay(1500)
        }
    }

    DisposableEffect(Unit) {
        val before = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        // Kembali dari game: pulihkan setelan asli.
        val watch = LifecycleEventObserver { _, event ->
            // Sebagian game sempat memunculkan layar ini sekejap, jadi tunggu dulu sebelum memulihkan.
            if (event == Lifecycle.Event.ON_RESUME) scope.launch {
                delay(4000)
                if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                    withContext(Dispatchers.IO) { runCatching { restore(prefs) } }
            }
        }
        activity.lifecycle.addObserver(watch)
        onDispose {
            activity.lifecycle.removeObserver(watch)
            activity.requestedOrientation = before
        }
    }

    val games = apps.orEmpty().filter { it.isGame || it.pkg in added }
    val current = games.firstOrNull { it.pkg == selected } ?: games.firstOrNull()

    val progress = remember { Animatable(0f) }
    var snd by remember { mutableStateOf(prefs.getBoolean("snd", true).also { SeSound.on = it }) }
    var launching by remember { mutableStateOf<Job?>(null) }
    fun stop() {
        val job = launching ?: return
        job.cancel()
        busy = false
        SeSound.back()
        // Tunggu perintah ADB yang sedang jalan selesai, baru pulihkan setelan.
        scope.launch { job.join(); withContext(Dispatchers.IO) { runCatching { restore(prefs) } } }
    }
    fun start(g: Game) {
        busy = true
        SeSound.start()
        prefs.edit().putString("last", g.pkg).apply()
        launching = scope.launch {
            val job = async(Dispatchers.IO) {
                if (Adb.isConnected()) runCatching {
                    @Suppress("DEPRECATION")
                    val hz = activity.windowManager.defaultDisplay.supportedModes.maxOf { it.refreshRate }.toInt()
                    boost(prefs, g.pkg, MODES[mode].second, clean, dnd, hz.takeIf { maxHz })
                }.isSuccess else false
            }
            progress.snapTo(0f)
            progress.animateTo(1f, tween(2200, easing = FastOutSlowInEasing))
            job.await().let { ok -> if (!ok) Toast.makeText(context, tr("Game dibuka tanpa boost (ADB tidak aktif)"), Toast.LENGTH_SHORT).show() }
            if (Adb.isConnected()) withContext(Dispatchers.IO) {
                runCatching {
                    Adb.exec("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
                    // Kecualikan dari penghematan baterai agar panel tidak mudah dimatikan.
                    Adb.exec("dumpsys deviceidle whitelist +${context.packageName}")
                    Adb.exec("cmd appops set ${context.packageName} RUN_ANY_IN_BACKGROUND allow")
                }
            }
            if (android.provider.Settings.canDrawOverlays(context)) {
                context.startForegroundService(Intent(context, GamePanel::class.java).putExtra("pkg", g.pkg).putExtra("mode", mode))
            } else if (!prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                Toast.makeText(context, tr("Izinkan SoftDroid tampil di atas aplikasi lain, lalu tekan Mulai Game lagi"), Toast.LENGTH_LONG).show()
                context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:${context.packageName}")))
                busy = false
                return@launch
            }
            SeSound.ready()
            context.packageManager.getLaunchIntentForPackage(g.pkg)?.let { context.startActivity(it) }
            busy = false
        }
    }

    var help by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(true) }
    LaunchedEffect(full) {
        val bars = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val types = androidx.core.view.WindowInsetsCompat.Type.systemBars()
        if (full) bars.hide(types) else bars.show(types)
    }
    DisposableEffect(Unit) {
        onDispose {
            androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }
    val loop = rememberInfiniteTransition(label = "se")
    val spin by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(if (busy) 1200 else 24000, easing = LinearEasing)), label = "putar")
    val glow by loop.animateFloat(.15f, .4f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "nyala")
    val ram by animateFloatAsState(stats.second, tween(900), label = "ram")
    val ghz = stats.first?.let { "%.2f".format(it) } ?: "–"
    val percent = "${(stats.second * 100).toInt()}%"
    val temp = "%.1f°C".format(stats.third)

    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(.6f, 110f)) }
    val time = seTime()
    val burst = remember { Animatable(0f) }
    LaunchedEffect(mode) { if (mode == 2) { burst.snapTo(1f); burst.animateTo(0f, tween(1100)) } else burst.snapTo(0f) }
    val slide by animateIntAsState(mode * 142, spring(.65f, 500f), label = "mode")
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF08050A)), contentAlignment = Alignment.Center) {
        val scale = minOf(constraints.maxWidth / 1672f, constraints.maxHeight / 941f)
        // 1.dp = 1 piksel mockup, sehingga posisi sama persis di semua layar.
        val extra = (constraints.maxWidth / scale - 1672).toInt().coerceAtLeast(0)
        CompositionLocalProvider(LocalDensity provides Density(scale, 1f), LocalTextStyle provides TextStyle(color = Color.White)) {
            Box(Modifier.requiredSize((1672 + extra).dp, 941.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    scale(density, Offset.Zero) {
                        aurora(time.value, 1672f + extra)
                        frame(ram, spin, glow, extra.toFloat())
                        reactorFx(time.value, Offset(836f + extra / 2f, 336f), burst.value)
                        shine(time.value, extra / 2f)
                    }
                }
                At(37, 40, 90, 66, Modifier.press { Nav.back() }.box(false)) { I("back", 48) }
                At(176, 18, 122, 112) { Image(painterResource(R.drawable.logo_softengine), null, Modifier.fillMaxSize()) }
                At(334, 34, 500, 58, center = false) { T("SoftEngine", 46, bold = true) }
                At(334, 90, 500, 28, center = false) { T("SoftDroid", 20) }
                At(1140 + extra, 36, 200, 68, Modifier.press { Nav.go(Screen.Adb) }.box(false)) {
                    T(if (adb) "● ADB " + tr("Tersambung") else "● ADB " + tr("Terputus"), 20, if (adb) Color(0xFF35E08A) else Muted)
                }
                At(1352 + extra, 36, 68, 68, Modifier.press(sound = false) {
                    snd = !snd
                    SeSound.on = snd
                    prefs.edit().putBoolean("snd", snd).apply()
                    SeSound.tap()
                }.box(false)) { I(if (snd) "music" else "mute", 36) }
                At(1433 + extra, 36, 200, 68, Modifier.box(false, 34)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { I("temp", 40); T(" $temp", 28) }
                }
                Box(Modifier.fillMaxSize().slideIn(enter.value, -520f, 0f)) {
                LazyColumn(Modifier.offset(34.dp, 192.dp).size(432.dp, 388.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(games, key = { it.pkg }) { game ->
                        val on = game.pkg == current?.pkg
                        Row(Modifier.fillMaxWidth().height(85.dp).press(!busy) { selected = game.pkg }.box(on)
                            .padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(game.icon, null, Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)))
                            Box(Modifier.weight(1f).padding(start = 46.dp)) { T(game.name, 25) }
                            if (on) Box(Modifier.size(5.dp, 44.dp).background(Red))
                        }
                    }
                }
                At(53, 594, 378, 66, Modifier.press(apps != null) { picking = true }.box(false)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { I("add", 40); T("  Tambah game", 24) }
                }
                }
                Box(Modifier.fillMaxSize().slideIn(enter.value, 520f, 0f).offset(x = extra.dp)) {
                At(1228, 198, 40, 40) { I("bolt", 38, Red) }
                At(1277, 198, 280, 40, center = false) { T("Mode performa", 25) }
                At(1578, 196, 44, 44, Modifier.clickable { help = true }) { I("info", 32) }
                At(1204, 256, 426, 104, Modifier.box(false, 14)) {}
                At(1204 + slide, 256, 142, 104, Modifier.box(true, 14)) {}
                MODES.forEachIndexed { i, (label, _) ->
                    At(1204 + i * 142, 256, 142, 104, Modifier.press(sound = false) {
                        mode = i
                        prefs.edit().putInt("mode", i).apply()
                        SeSound.mode(i)
                        Toast.makeText(context, listOf("Hemat: baterai lebih awet", "Seimbang: untuk harian", "Performa: mode game performa")[i], Toast.LENGTH_SHORT).show()
                    }) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            I(listOf("leaf", "gauge", "rocket")[i], 40); T(label, 22)
                        }
                    }
                }
                listOf(Triple("ram", "Bersihkan RAM", clean), Triple("dnd", "Jangan ganggu", dnd), Triple("reload", "Refresh rate maks", maxHz))
                    .forEachIndexed { i, (icon, label, on) ->
                        val y = 408 + i * 76
                        val knob by animateDpAsState(if (on) 40.dp else 4.dp, label = "sakelar")
                        At(1226, y + 14, 44, 44) { I(icon, 42) }
                        At(1296, y, 230, 72, center = false) { T(label, 23) }
                        At(1536, y + 14, 80, 44, Modifier.clip(CircleShape).background(if (on) Red else Color(0xFF34303A)).clickable {
                            SeSound.tap()
                            when (i) {
                                0 -> { clean = !on; prefs.edit().putBoolean("clean", !on).apply() }
                                1 -> { dnd = !on; prefs.edit().putBoolean("dnd", !on).apply() }
                                else -> { maxHz = !on; prefs.edit().putBoolean("hz", !on).apply() }
                            }
                        }, center = false) { Box(Modifier.offset(x = knob).size(36.dp).background(Color.White, CircleShape)) }
                    }
                }
                Box(Modifier.fillMaxSize().slideIn(enter.value, 0f, -90f).offset(x = (extra / 2).dp)) {
                At(736, 250, 200, 105) { T(ghz, 90, bold = true) }
                At(736, 350, 200, 36) { T("GHz CPU", 27, Muted) }
                At(758, 392, 156, 42, Modifier.box(true, 21)) { T("RAM $percent", 24) }
                At(636, 554, 400, 46) { T(current?.name ?: if (apps == null) "Memuat…" else "Belum ada game", 32, bold = true) }
                At(625, 628, 423, 86, Modifier.press(current != null && !busy, sound = false) { current?.let(::start) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) { I("play", 44, Color.White); T(if (busy) "  Menyiapkan…" else "  Mulai Game", 34, bold = true) }
                }
                }
                Box(Modifier.fillMaxSize().slideIn(enter.value, 0f, 200f)) {
                At(160, 812, 92, 88) { Image(painterResource(R.drawable.logo_softengine), null, Modifier.fillMaxSize()) }
                listOf(listOf("gauge", ghz + " GHz", "CPU", 346), listOf("ram", percent, "RAM", 632), listOf("temp", temp, "Suhu", 862)).forEach { (icon, value, label, x) ->
                    At(x as Int, 830, 44, 44) { I(icon as String, 44) }
                    At(x + 72, 822, 180, 44, center = false) { T(value as String, 30) }
                    At(x + 72, 860, 180, 30, center = false) { T(label as String, 20, Muted) }
                }
                listOf("minus" to { Nav.back() }, "game" to { picking = true }, "square" to { full = !full }, "gear" to { Nav.go(Screen.Adb) })
                    .forEachIndexed { i, (icon, go) ->
                        At(1158 + extra + i * 103, 822, 66, 66, Modifier.press { go() }.clip(CircleShape).background(Color.White.copy(.07f))) { I(icon, 36) }
                    }
                }
                if (busy) current?.let { g ->
                    LaunchOverlay(g.icon, g.name, listOfNotNull("Menyiapkan game", "Mode ${MODES[mode].first}".takeIf { adb },
                        "Membersihkan RAM".takeIf { adb && clean }, "Meluncurkan"), { stop() }) { progress.value }
                }
            }
        }
    }
    if (help) Info("Tentang boost", if (adb) "ADB tersambung: mode game, pembersihan RAM, dan setelan lain diterapkan saat Mulai Game."
        else "Sambungkan ADB lewat tombol roda gigi agar boost bekerja.", { help = false })

    if (picking) AlertDialog(onDismissRequest = { picking = false }, title = { Text("Tambah game") },
        text = {
            LazyColumn {
                items(apps.orEmpty().filter { !it.isGame }, key = { it.pkg }) { a ->
                    Toggle(a.name, a.pkg in added) { on ->
                        added = if (on) added + a.pkg else added - a.pkg
                        prefs.edit().putStringSet("added", added).apply()
                    }
                }
            }
        },
        confirmButton = { TextButton({ picking = false }) { Text("Selesai") } })
}

@Composable
private fun Toggle(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp)
        Switch(on, change, colors = SwitchDefaults.colors(checkedTrackColor = Red))
    }
}
