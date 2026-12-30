package id.web.azx.softdroid.ui

import id.web.azx.softdroid.core.tr
import id.web.azx.softdroid.core.Language
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DOCS = listOf(
    "Apa itu SoftDroid" to
        "SoftDroid adalah ekosistem Android: pengelola file, terminal dan distro Linux, Desktop, ADB nirkabel dan root, game booster SoftEngine, serta add-on dokumen dan media dalam satu aplikasi.",
    "Cara kerja aplikasi" to
        "" +
        "• Android/data, Android/obb, dan folder sistem diakses melalui ADB atau root.\n" +
        "" +
        "",
    "Mengelola file" to
        "• Tekan lama atau ketuk ⋮ untuk memilih, lalu salin, pindah, hapus, atau bagikan.\n" +
        "• Tombol Tambah membuat file atau folder baru.\n" +
        "• Saat mengunggah dari web atau aplikasi lain, pilih SoftDroid di pemilih file.\n" +
        "• Arsip: buat ZIP, ekstrak ZIP, 7z, TAR, GZ, BZ2, dan XZ.\n" +
        "• Bila \"Hapus ke tempat sampah dulu\" aktif, file di penyimpanan bisa dipulihkan dari Sampah.",
    "Editor dan pratinjau" to
        "Teks dan kode bisa diedit. Tersedia pratinjau HTML Markdown, SVG, JSON, " +
        "dan CSV, serta penampil gambar, audio, video, PDF, hex, dan info APK.",
    "Akses ADB dan root" to
        "Android 11 ke atas:\n" +
        "1. Buka ADB dan root, lalu Mulai penyambungan.\n" +
        "2. Buka Debugging nirkabel, pilih sambungkan perangkat dengan kode.\n" +
        "3. Ketik kodenya di notifikasi SoftDroid.\n\n" +
        "Setelah HP dinyalakan ulang, aktifkan lagi Debugging nirkabel. ADB hanya memberi hak shell; " +
        "data privat /data/data butuh root.\n\n" +
        "Android 8–10: jalankan adb tcpip 5555 dari PC, lalu tekan Sambungkan dan pilih Izinkan.",
    "Remount dan build.prop" to
        "Butuh root. Keduanya ada di menu samping halaman Files. " +
        "Saat file sistem disimpan, versi asli dicadangkan sebagai .softdroid.bak. Sebagian kernel " +
        "menolak remount. Salah mengubah build.prop bisa membuat HP gagal menyala.",
    "Terminal dan modul Linux" to
        "Tersedia shell biasa, ADB, dan root. Modul Termux, Ubuntu, Debian, Kali, Fedora, Alpine, " +
        "dan Arch tersedia sebagai modul.",
    "SoftEngine dan Desktop" to
        "SoftEngine mengatur mode game dan panel dalam game (sebagian fitur butuh ADB). Desktop menjalankan sd-shell setelah modul Desktop dipasang.",
    "Alat lain" to
        "• Analisis penyimpanan dan pencari file duplikat.\n" +
        "• Aplikasi: cadangkan APK dan copot; dengan ADB bisa paksa berhenti, nonaktifkan, hapus data.\n" +
        "• Server FTP untuk akses dari PC. FTP tidak terenkripsi, pakai hanya di jaringan tepercaya.",
)

private val DOCS_EN = listOf(
    "What is SoftDroid" to
        "SoftDroid is an Android ecosystem: file management, terminal and Linux distros, a desktop, wireless ADB and root tools, the SoftEngine game booster, and document and media add-ons in one app.",
    "How the app works" to
        "• Android/data, Android/obb and system folders are accessed through ADB or root.\n",
    "Managing files" to
        "• Long-press or tap ⋮ to select, then copy, move, delete or share.\n• The Add button creates a new file or folder.\n• When uploading from the web or another app, choose SoftDroid in the file picker.\n• Archives: create ZIP; extract ZIP, 7z, TAR, GZ, BZ2 and XZ.\n• When \"Move deleted files to trash\" is on, files in storage can be restored from Trash.",
    "Editor and preview" to
        "Text and code can be edited. Previews are available for HTML, Markdown, SVG, JSON and CSV, plus viewers for images, audio, video, PDF, hex and APK info.",
    "ADB and root access" to
        "Android 11 and up:\n1. Open ADB & root, then Start pairing.\n2. Open Wireless debugging and choose to pair the device with a code.\n3. Type the code in the SoftDroid notification.\n\nAfter a reboot, turn Wireless debugging on again. ADB only grants shell rights; private data in /data/data needs root.\n\nAndroid 8–10: run adb tcpip 5555 from a PC, then tap Connect and choose Allow.",
    "Remount and build.prop" to
        "Root required. Both are in the side menu of the Files page. When a system file is saved, the original is backed up as .softdroid.bak. Some kernels refuse to remount. A wrong change to build.prop can stop the phone from booting.",
    "Terminal and Linux modules" to
        "Regular, ADB and root shells are available. Termux, Ubuntu, Debian, Kali, Fedora, Alpine and Arch are available as modules.",
    "SoftEngine and Desktop" to
        "SoftEngine sets game modes and shows an in-game panel (some features need ADB). Desktop runs sd-shell once the Desktop module is installed.",
    "Other tools" to
        "• Storage analysis and duplicate file finder.\n• Apps: back up APKs and uninstall; with ADB you can force stop, disable and clear data.\n• FTP server for access from a PC. FTP is not encrypted, use it only on trusted networks.",
)

/** Dokumentasi buka-tutup: hanya judul yang tampil sampai diketuk. */
private val DOCS_AR = listOf(
    "ما هو SoftDroid" to
        "SoftDroid بيئة أندرويد متكاملة: مدير ملفات، وطرفية وتوزيعات Linux، وسطح مكتب، وADB لاسلكي وصلاحيات root، ومعزّز ألعاب SoftEngine، ووحدات إضافية للمستندات والوسائط في تطبيق واحد.",
    "كيف يعمل التطبيق" to
        "• يُفتح Android/data وAndroid/obb ومجلدات النظام عبر ADB أو root.\n",
    "إدارة الملفات" to
        "• اضغط مطولًا أو اضغط ⋮ للتحديد، ثم انسخ أو انقل أو احذف أو شارك.\n" +
        "• زر «إضافة» ينشئ ملفًا أو مجلدًا جديدًا.\n" +
        "• عند الرفع من الويب أو من تطبيق آخر، اختر SoftDroid في منتقي الملفات.\n" +
        "• الأرشيفات: إنشاء ZIP، واستخراج ZIP و7z وTAR وGZ وBZ2 وXZ.\n" +
        "• عند تفعيل «نقل المحذوف إلى سلة المهملات» يمكن استعادة الملفات من المهملات.",
    "المحرر والمعاينة" to
        "يمكن تحرير النصوص والأكواد. تتوفر معاينة لـ HTML وMarkdown وSVG وJSON وCSV، " +
        "مع عارضات للصور والصوت والفيديو وPDF وhex ومعلومات APK.",
    "ADB وصلاحيات root" to
        "أندرويد 11 فأحدث:\n" +
        "1. افتح ADB وroot ثم اضغط «بدء الإقران».\n" +
        "2. افتح التصحيح اللاسلكي واختر إقران الجهاز بالرمز.\n" +
        "3. اكتب الرمز في إشعار SoftDroid.\n\n" +
        "بعد إعادة تشغيل الهاتف أعد تفعيل التصحيح اللاسلكي. ADB يمنح صلاحيات shell فقط؛ " +
        "بيانات /data/data الخاصة تحتاج root.\n\n" +
        "أندرويد 8–10: نفّذ adb tcpip 5555 من الكمبيوتر، ثم اضغط «اتصال» واختر «سماح».",
    "إعادة التحميل وbuild.prop" to
        "يحتاج root. كلاهما في القائمة الجانبية لصفحة الملفات. عند حفظ ملف نظام تُنسخ النسخة " +
        "الأصلية باسم .softdroid.bak. بعض الأنوية ترفض إعادة التحميل. تعديل خاطئ في build.prop " +
        "قد يمنع الهاتف من الإقلاع.",
    "الطرفية ووحدات Linux" to
        "تتوفر طرفية عادية وADB وroot. وحدات Termux وUbuntu وDebian وKali وFedora وAlpine " +
        "وArch متاحة كوحدات.",
    "SoftEngine وسطح المكتب" to
        "SoftEngine يضبط أوضاع الألعاب ويعرض لوحة داخل اللعبة (بعض الميزات تحتاج ADB). سطح المكتب يشغّل sd-shell بعد تثبيت وحدة سطح المكتب.",
    "أدوات أخرى" to
        "• تحليل التخزين والبحث عن الملفات المكرّرة.\n" +
        "• التطبيقات: نسخ APK احتياطيًا وإلغاء التثبيت؛ ومع ADB يمكن الإيقاف الإجباري والتعطيل ومسح البيانات.\n" +
        "• خادم FTP للوصول من الكمبيوتر. FTP غير مشفّر، استخدمه على شبكات موثوقة فقط.",
)

@Composable
fun DocsSection() {
    val open = remember { mutableStateListOf<Int>() }
    val docs = when {
        Language.arabic -> DOCS_AR
        Language.english -> DOCS_EN
        else -> DOCS
    }
    Column(Modifier.fillMaxWidth()) {
        Text(when {
                Language.arabic -> "الدليل"
                Language.english -> "Documentation"
                else -> "Dokumentasi"
            }, Modifier.padding(start = 4.dp, bottom = 8.dp), fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().elevatedCard(RoundedCornerShape(18.dp))) {
            docs.forEachIndexed { i, (title, body) ->
                val expanded = i in open
                Row(Modifier.fillMaxWidth().clickable { if (!open.remove(i)) open.add(i) }.padding(16.dp, 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Icon(ic(if (expanded) "up" else "down"), if (expanded) tr("Tutup") else tr("Buka"), Modifier.size(20.dp))
                }
                AnimatedVisibility(expanded) {
                    Text(body, Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp), fontSize = 13.sp, lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (i < docs.lastIndex) Separator()
            }
        }
    }
}
