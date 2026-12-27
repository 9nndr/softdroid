package id.web.azx.softdroid.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import id.web.azx.softdroid.core.*
import id.web.azx.softdroid.term.*

/** Progres pemasangan, atau pesan hasil terakhir. */
@Composable
private fun InstallStatus() {
    val busy by Modules.busy.collectAsState()
    val status by Modules.status.collectAsState()
    status?.let { Text(it, fontSize = 13.sp, maxLines = 3) }
    if (busy) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
        TextButton({ Modules.cancel() }) { Text(tr("Batal")) }
    }
}

@Composable
fun AddonsScreen() {
    LaunchedEffect(Unit) { Addons.refresh() }
    val installed by Addons.installed.collectAsState()
    val busy by Modules.busy.collectAsState()
    val job by Ops.job.collectAsState()
    var doomed by remember { mutableStateOf<Addon?>(null) }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
        .navigationBarsPadding().padding(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IconBtn("back", tr("Kembali")) { Nav.back() }
        Text(tr("Modul tambahan"), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(tr("Unduh hanya yang dipakai. Butuh internet, sebaiknya Wi-Fi. Ukuran adalah perkiraan."), fontSize = 13.sp)
        InstallStatus()
        Addons.all.forEach { a ->
            val has = a.id in installed
            Column(Modifier.fillMaxWidth().elevatedCard(RoundedCornerShape(18.dp)).padding(16.dp, 12.dp)) {
                Text(tr(a.title), fontWeight = FontWeight.Medium)
                Text(tr(a.summary), fontSize = 13.sp)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) {
                    Text(if (has) tr("Terpasang") else a.size, Modifier.padding(top = 10.dp), fontSize = 13.sp)
                    if (has) TextButton({ doomed = a }, enabled = !busy && job == null) { Text(tr("Hapus")) }
                    else Button({ Addons.install(a) }, enabled = !busy) { Text(tr("Pasang")) }
                }
            }
        }
    }
    doomed?.let { a -> Confirm(tr("Hapus {0}?", tr(a.title)), tr("Bisa dipasang lagi kapan saja."), { doomed = null }) {
        Addons.remove(a)
    } }
}

/** Ditampilkan saat sebuah fitur butuh modul: pasang di tempat, lalu [run]. */
@Composable
fun AddonDialog(a: Addon, onDismiss: () -> Unit, run: () -> Unit) {
    LaunchedEffect(Unit) { Addons.refresh() }
    val installed by Addons.installed.collectAsState()
    val busy by Modules.busy.collectAsState()
    val has = a.id in installed
    AlertDialog(onDismissRequest = onDismiss, title = { Text(tr(a.title)) },
        text = {
            Column {
                Text(if (has) tr("Modul siap dipakai.") else tr("Fitur ini perlu modul tambahan ({0}). {1}", a.size, tr(a.summary)))
                InstallStatus()
            }
        },
        confirmButton = {
            TextButton({ if (has) { onDismiss(); run() } else Addons.install(a) }, enabled = !busy) {
                Text(if (has) tr("Jalankan") else tr("Pasang"))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Tutup")) } })
}
