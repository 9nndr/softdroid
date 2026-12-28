package id.web.azx.softdroid.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.BitmapFactory
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.chrisbanes.haze.*
import id.web.azx.softdroid.R
import id.web.azx.softdroid.core.*
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.*

private val dashScroll = ScrollState(0)

private fun prop(key: String): String = runCatching {
    Runtime.getRuntime().exec(arrayOf("getprop", key)).inputStream.bufferedReader().use { it.readText().trim() }
}.getOrDefault("")

private class Device(val brand: String, val name: String, val chip: String, val chipLogo: Int?)

private fun device(context: Context): Device {
    val brand = Build.BRAND.replaceFirstChar { it.uppercase() }
    val market = listOf("ro.vendor.oplus.market.name", "ro.oppo.market.name", "ro.product.marketname",
        "ro.config.marketing_name", "ro.vivo.market.name").map(::prop).firstOrNull { it.isNotEmpty() }
        ?: Settings.Global.getString(context.contentResolver, "device_name") ?: Build.MODEL
    val maker = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else ""
    val model = (if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else "")
        .takeUnless { it.isEmpty() || it == Build.UNKNOWN } ?: prop("ro.board.platform").ifEmpty { Build.HARDWARE }
    val all = "$maker $model ${Build.HARDWARE} ${prop("ro.board.platform")}".lowercase()
    fun has(p: String) = Regex("\\b($p)").containsMatchIn(all)
    val (family, logo) = when {
        has("qti|qualcomm|qcom|msm|sdm|sm\\d") -> "Snapdragon" to R.drawable.chip_snapdragon
        has("mediatek|mt\\d") -> "MediaTek" to R.drawable.chip_mediatek
        has("samsung|exynos|s5e|universal\\d") -> "Exynos" to R.drawable.chip_exynos
        has("unisoc|spreadtrum|ums\\d|sp\\d|sc\\d|ud\\d") -> "Unisoc" to R.drawable.chip_unisoc
        has("hisilicon|kirin|hi\\d") -> "Kirin" to R.drawable.chip_kirin
        else -> "Chipset" to null
    }
    val name = if (market.startsWith(brand, true)) market else "$brand $market"
    return Device(brand, name, "$family · ${model.uppercase()}", logo)
}

/** Bar utama, dipakai Beranda, Penyimpanan, dan Pengaturan. */
@Composable
internal fun MainBar(haze: HazeState, selected: Int, modifier: Modifier) {
    fun open(s: Screen) { Nav.home(); Nav.go(s) }
    LiquidBar(listOf(
        BarItem("home", tr("Beranda")) { Nav.home() },
        BarItem("folder", tr("Penyimpanan")) { if (selected != 1) open(Screen.Storage) },
        BarItem("gear", tr("Pengaturan")) { if (selected != 2) open(Screen.Options) },
    ), haze, modifier.navigationBarsPadding().padding(12.dp, 8.dp).widthIn(max = 420.dp), selected = selected)
}

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val haze = remember { HazeState() }
    val home = BrowserState.home
    val changes by Ops.changes.collectAsState()
    val hour by produceState(Calendar.getInstance()[Calendar.HOUR_OF_DAY]) {
        while (true) { delay(60_000); value = Calendar.getInstance()[Calendar.HOUR_OF_DAY] }
    }
    val (sky, greeting) = when (hour) {
        in 4..10 -> R.drawable.sky_pagi to "Selamat pagi"
        in 11..14 -> R.drawable.sky_siang to "Selamat siang"
        in 15..17 -> R.drawable.sky_sore to "Selamat sore"
        else -> R.drawable.sky_malam to "Selamat malam"
    }
    val dev by produceState<Device?>(null) { value = withContext(Dispatchers.IO) { device(context) } }
    val space by produceState<Pair<Long, Long>?>(null, changes) {
        value = withContext(Dispatchers.IO) { runCatching { storage(context) }.getOrNull() }
    }
    val ram = remember {
        ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java)!!.getMemoryInfo(it) }
    }
    val battery = remember {
        context.getSystemService(BatteryManager::class.java)!!.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }
    fun size(b: Long) = Formatter.formatShortFileSize(context, b)

    val banner = ImageBitmap.imageResource(sky)
    val ratio = banner.width.toFloat() / banner.height
    val bannerHeight = (LocalConfiguration.current.screenWidthDp / ratio).dp.coerceAtMost(300.dp)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxSize().hazeSource(haze), contentAlignment = Alignment.TopCenter) {
            Backdrop()
            // Banner langit: makin ke bawah makin pudar, ikut memudar saat digulir.
            // Foto langit dari tepi atas, memudar ke bawah.
            val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            Image(banner, null, Modifier.fillMaxWidth().height(bannerHeight)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    translationY = -dashScroll.value * .4f
                    alpha = (1f - dashScroll.value / size.height).coerceIn(0f, 1f)
                }
                .drawWithContent {
                    drawContent()
                    // Sedikit gelap di atas supaya logo tetap terbaca.
                    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(.3f), Color.Transparent), endY = size.height * .4f))
                    drawRect(Brush.verticalGradient(.4f to Color.Black, .62f to Color.Black.copy(.8f),
                        .82f to Color.Black.copy(.35f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }, contentScale = ContentScale.Crop)

            Column(Modifier.widthIn(max = 600.dp).fillMaxSize().statusBarsPadding().verticalScroll(dashScroll)
                .navigationBarsPadding().padding(16.dp, 4.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.Top) {
                    Image(painterResource(R.drawable.logo_softdroid), "SoftDroid", Modifier.width(200.dp))
                    Spacer(Modifier.weight(1f))
                    IconButton({ BrowserState.enter(home); BrowserState.searching = true; Nav.go(Screen.Browser) }) {
                        Icon(ic("search"), tr("Cari file"), tint = Color.White)
                    }
                }
                Spacer(Modifier.height((bannerHeight - WindowInsets.statusBars.asPaddingValues().calculateTopPadding() - 114.dp).coerceAtLeast(0.dp)))
                DeviceCard(dev, tr(greeting))

                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    Stat("ram", (ram.totalMem - ram.availMem).toFloat() / ram.totalMem, "RAM", size(ram.totalMem - ram.availMem), "/ " + size(ram.totalMem))
                    Stat("sdcard", space?.let { (it.first - it.second).toFloat() / it.first } ?: 0f, tr("Memori"), space?.let { size(it.first - it.second) } ?: "…",
                        space?.let { "/ " + size(it.first) } ?: "") { Nav.go(Screen.Storage) }
                    Stat("battery", battery / 100f, tr("Baterai"), "$battery%", "Android ${Build.VERSION.RELEASE}")
                }

                Text(tr("Pintasan"), Modifier.padding(start = 4.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                listOf(
                    Triple("game", "SoftEngine") { Nav.go(Screen.SoftEngine) },
                    Triple("apps", "Aplikasi") { Nav.go(Screen.Apps) },
                    Triple("analyze", "Analisis") { openAnalyzer() },
                    Triple("download", "Unduhan") { BrowserState.enter("$home/Download"); Nav.go(Screen.Browser) },
                    Triple("terminal", "Terminal") { openTerminalAt(home) },
                    Triple("adb", "ADB dan root") { Nav.go(Screen.Adb) },
                    Triple("ftp", "FTP") { Nav.go(Screen.Ftp) },
                    Triple("trash", "Sampah") { Nav.go(Screen.Trash) },
                    Triple("reload", "Terbaru") { BrowserState.enter(home, CATEGORIES.first()); Nav.go(Screen.Browser) },
                ).chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        row.forEach { (icon, title, go) ->
                            Column(Modifier.weight(1f).elevatedCard(RoundedCornerShape(18.dp)).clickable(onClick = go)
                                .padding(4.dp, 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(if (icon == "game" || icon == "reload" || icon == "terminal") ic(icon) else duo(icon), null, Modifier.size(28.dp))
                                PingPong(Modifier.padding(top = 8.dp)) { Text(tr(title), fontSize = 11.sp, maxLines = 1, softWrap = false) }
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        MainBar(haze, 0, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun RowScope.Stat(icon: String, level: Float, title: String, value: String, sub: String, go: () -> Unit = {}) {
    Column(Modifier.weight(1f).elevatedCard(RoundedCornerShape(18.dp)).clickable(onClick = go).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(ic(icon), null, Modifier.size(18.dp))
            Text(title, Modifier.padding(start = 6.dp), fontSize = 10.sp, maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, Modifier.padding(top = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(3.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(.1f), RoundedCornerShape(2.dp))) {
            Box(Modifier.fillMaxWidth(level.coerceIn(0f, 1f)).fillMaxHeight()
                .background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun DeviceCard(dev: Device?, greeting: String) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    var bg by remember { mutableStateOf(prefs.cardBg) }
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun set(v: String) { bg = v; prefs.cardBg = v; menu = false }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val out = File(context.filesDir, "cardbg_${System.currentTimeMillis()}")
                    context.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
                    context.filesDir.listFiles()?.filter { it.name.startsWith("cardbg_") && it != out }?.forEach { it.delete() }
                    out.path
                }.getOrNull()
            }
            if (path != null) set(path)
        }
    }
    val image = remember(bg) {
        if (!bg.startsWith("/")) null else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(bg, o)
            o.inSampleSize = maxOf(1, o.outWidth / 1080)
            o.inJustDecodeBounds = false
            BitmapFactory.decodeFile(bg, o)?.asImageBitmap()
        }
    }
    val tint = bg.takeIf { it.startsWith("#") }?.let { Color(android.graphics.Color.parseColor(it)) }
    val ink = if (tint != null || image != null) Color.White else MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(24.dp)

    Box(Modifier.fillMaxWidth().elevatedCard(shape).clip(shape).then(if (tint != null) Modifier.background(tint) else Modifier)) {
        if (image != null) {
            Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Color.Black.copy(.4f)))
        }
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(greeting, color = ink, fontSize = 13.sp)
                // Logo merek berupa tulisan.
                Text(dev?.brand?.uppercase() ?: "", color = ink, fontSize = 25.sp, fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp, maxLines = 1)
                Text(dev?.name ?: "…", color = ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(dev?.chip ?: "", color = ink.copy(.75f), fontSize = 13.sp)
                Text(tr("Ubah latar"), Modifier.clickable { menu = true }.padding(top = 10.dp, bottom = 2.dp),
                    color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                DropdownMenu(menu, { menu = false }) {
                    listOf("Polos" to "", "Hitam" to "#161616", "Biru" to "#1D4E89", "Hijau" to "#1F6B45", "Ungu" to "#4B3A7A")
                        .forEach { (n, v) -> DropdownMenuItem({ Text(tr(n)) }, { set(v) }) }
                    DropdownMenuItem({ Text(tr("Pilih gambar")) }, { menu = false; pick.launch("image/*") })
                }
            }
            dev?.chipLogo?.let {
                Image(ImageBitmap.imageResource(it), dev.chip, Modifier.size(102.dp).clip(RoundedCornerShape(14.dp)))
            }
        }
    }
}
