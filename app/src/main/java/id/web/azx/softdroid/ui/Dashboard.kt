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

/** Kode chipset ke nama pasaran; awalan yang lebih spesifik ditulis lebih dulu. */
private val CHIPS = ("MT6769V/CZ=Helio G85,MT6769Z=Helio G85,MT6769V/CU=Helio G80,MT6769T=Helio G80,MT6769V/CB=Helio G70," +
    "MT6769H=Helio G88,MT6769=Helio G Series,MT6768=Helio G Series,MT6762G=Helio G25,MT6762=Helio P22,MT6765G=Helio G35," +
    "MT6765H=Helio G37,MT6765=Helio P35,MT6781=Helio G96,MT6785=Helio G90 Series,MT6789=Helio G99,MT6833=Dimensity 700 Series," +
    "MT6835=Dimensity 6100+,MT6853=Dimensity 720,MT6855=Dimensity 7020,MT6877=Dimensity 900 Series,MT6878=Dimensity 7300," +
    "MT6886=Dimensity 7200,MT6893=Dimensity 1200,MT6895=Dimensity 8100,MT6897=Dimensity 8300,MT6983=Dimensity 9000," +
    "MT6985=Dimensity 9200,MT6989=Dimensity 9300,MT6991=Dimensity 9400," +
    "SM4250=460,SM4350=480,SM4375=4 Gen 1,SM4450=4 Gen 2,SM6115=662,SM6125=665,SM6150=675,SM6225=680,SM6350=690," +
    "SM6375=695,SM6450=6 Gen 1,SM7125=720G,SM7150=730,SM7225=750G,SM7250=765G,SM7325=778G,SM7450=7 Gen 1,SM7550=7 Gen 3," +
    "SM7675=7+ Gen 3,SM8150=855,SM8250=865,SM8350=888,SM8450=8 Gen 1,SM8475=8+ Gen 1,SM8550=8 Gen 2,SM8635=8s Gen 3," +
    "SM8650=8 Gen 3,SM8750=8 Elite,SDM439=439,SDM450=450,SDM636=636,SDM660=660,SDM670=670,SDM710=710,SDM845=845," +
    "MSM8953=625,MSM8996=820,MSM8998=835,S5E3830=850,S5E8825=1280,S5E8535=1330,S5E8835=1380,S5E8845=1480," +
    "S5E9840=2100,S5E9925=2200,S5E9945=2400,UMS312=T310,UMS512=T618,UMS9230=T606 Series,UMS9620=T820,SP9863=SC9863A,SC9863=SC9863A," +
    "MT6761=Helio A22,MT6763=Helio P23,MT6757=Helio P25 Series,MT6771=Helio P60 Series,MT6779=Helio P90,MT6797=Helio X20 Series," +
    "MT6899=Dimensity 8400,SM4635=4s Gen 2,SM6650=6 Gen 4,SM7435=7s Gen 2,SM7475=7+ Gen 2,SM7635=7s Gen 3,SM7750=7 Gen 4," +
    "SM8735=8s Gen 4,SM8850=8 Elite Gen 5,MSM8917=425,MSM8937=430,MSM8940=435,MSM8976=652,SDM429=429,SDM632=632," +
    "SUN=8 Elite,PINEAPPLE=8 Gen 3,KALAMA=8 Gen 2,CAPE=8+ Gen 1,TARO=8 Gen 1,LAHAINA=888,KONA=865,MSMNILE=855," +
    "LITO=765G,ATOLL=720G,TRINKET=665,BENGAL=600 Series,HOLI=600 Series," +
    "S5E8855=1580,S5E9955=2500,S5E9830=990,S5E9825=9825")
    .split(",").map { it.substringBefore('=') to it.substringAfter('=') }

private fun chipName(family: String, codes: List<String>): String {
    // 1) Nama persis dari daftar, sumber paling rinci lebih dulu.
    for (code in codes) CHIPS.firstOrNull { code.startsWith(it.first) }?.let { return "$family ${it.second}" }
    // 2) Nomor yang memang bagian dari nama pasaran, atau minimal serinya.
    for (code in codes) {
        if (code.startsWith("TENSOR")) return "Google $code".replace("TENSOR", "Tensor")
        Regex("(?:EXYNOS|UNIVERSAL) ?(\\d{3,4})").find(code)?.let { return "Exynos ${it.groupValues[1]}" }
        Regex("KIRIN ?(\\d{3,4})").find(code)?.let { return "Kirin ${it.groupValues[1]}" }
        if (Regex("^MT67\\d\\d").containsMatchIn(code)) return "MediaTek Helio Series"
        if (Regex("^MT6[89]\\d\\d").containsMatchIn(code)) return "MediaTek Dimensity Series"
        Regex("^SM([4678])\\d{3}").find(code)?.let { return "Snapdragon ${it.groupValues[1]} Series" }
        Regex("^SDM([4678])\\d\\d").find(code)?.let { return "Snapdragon ${it.groupValues[1]}00 Series" }
    }
    return if (family == "Chipset") "Chipset tidak dikenal" else family
}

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
    val cpu = runCatching { java.io.File("/proc/cpuinfo").readLines().firstOrNull { it.startsWith("Hardware") }?.substringAfter(':') }.getOrNull()
    val codes = (listOf(model) + listOf("ro.soc.model", "ro.vendor.soc.model.external_name", "ro.mediatek.platform",
        "ro.chipname", "ro.hardware.chipname", "ro.board.platform").map(::prop) + Build.HARDWARE + cpu.orEmpty())
        .map { it.trim().uppercase() }.filter { it.isNotEmpty() && it != "UNKNOWN" }
    return Device(brand, name, chipName(family, codes), logo)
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

/** Pintasan yang jarang dipakai, dibuka dari "Lainnya". */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MoreShortcuts(home: String, close: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = close) {
        listOf(
            Triple(ic("add"), "Add-ons") { Nav.go(Screen.Addons) },
            Triple(duo("analyze"), "Analisis penyimpanan") { openAnalyzer() },
            Triple(ic("reload"), "File terbaru") { BrowserState.enter(home, CATEGORIES.first()); Nav.go(Screen.Browser) },
            Triple(duo("trash"), "Tempat sampah") { Nav.go(Screen.Trash) },
            Triple(duo("ftp"), "Server FTP") { Nav.go(Screen.Ftp) },
        ).forEach { (icon, title, go) ->
            androidx.compose.material3.ListItem(headlineContent = { Text(tr(title)) },
                leadingContent = { Icon(icon, null, Modifier.size(28.dp)) },
                modifier = Modifier.clickable { close(); go() })
        }
        Spacer(Modifier.navigationBarsPadding().height(16.dp))
    }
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
                    IconButton({ Nav.go(Screen.Search) }) {
                        Icon(ic("search"), tr("Cari semua"), tint = Color.White)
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
                var more by remember { mutableStateOf(false) }
                if (more) MoreShortcuts(home) { more = false }
                listOf(
                    Triple("game", "SoftEngine") { Nav.go(Screen.SoftEngine) },
                    Triple("desktop", "Desktop") { openDesktop() },
                    Triple("terminal", "Terminal") { openTerminalAt(home) },
                    Triple("adb", "ADB dan root") { Nav.go(Screen.Adb) },
                    Triple("apps", "Aplikasi") { Nav.go(Screen.Apps) },
                    Triple("download", "Unduhan") { BrowserState.enter("$home/Download"); Nav.go(Screen.Browser) },
                    Triple("clean", "Pembersih") { Nav.go(Screen.Cleaner) },
                    Triple("grid4", "Lainnya") { more = true },
                ).chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        row.forEach { (icon, title, go) ->
                            Column(Modifier.weight(1f).elevatedCard(RoundedCornerShape(18.dp)).clickable(onClick = go)
                                .padding(4.dp, 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(if (icon in listOf("adb", "apps", "download")) duo(icon) else ic(icon), null, Modifier.size(28.dp))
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
                // Logo versi Android; versi tanpa logo tetap memakai tulisan merek.
                val version = when (Build.VERSION.SDK_INT) {
                    30 -> R.drawable.android_11; 31, 32 -> R.drawable.android_12; 33 -> R.drawable.android_13
                    34 -> R.drawable.android_14; 35 -> R.drawable.android_15; 36 -> R.drawable.android_16
                    37 -> R.drawable.android_17; 38 -> R.drawable.android_18; else -> null
                }
                if (version != null) Image(androidx.compose.ui.res.painterResource(version), "Android ${Build.VERSION.RELEASE}",
                    Modifier.padding(vertical = 8.dp).size(60.dp))
                else Text(dev?.brand?.uppercase() ?: "", color = ink, fontSize = 25.sp, fontWeight = FontWeight.Black,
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
