package id.web.azx.softdroid.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import id.web.azx.softdroid.core.*

private const val TELEGRAM = "https://t.me/k9_9i"

/** Buka tautan; Android mengarahkannya ke aplikasinya bila terpasang, kalau tidak ke browser. */
private fun openLink(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { Ops.say(tr("Tidak bisa membuka tautan")) }
}

@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }

    Page(tr("Tentang")) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("SoftDroid", style = MaterialTheme.typography.headlineMedium)
            version?.let { Text(tr("Versi {0}", it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text(tr("Aplikasi pribadi"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            DocsSection()
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cardColor(isDark()))
                .padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("Kontak"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("ANIR", style = MaterialTheme.typography.titleMedium)
                Text("Telegram @k9_9i", Modifier.clickable { openLink(context, TELEGRAM) }.padding(vertical = 8.dp),
                    fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
            }
        }
    }
}
