package id.web.azx.softdroid.adb

import id.web.azx.softdroid.core.tr
import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Dialog kode pairing di Pengaturan tertutup kalau pindah aplikasi, jadi kodenya diketik
 * langsung di notifikasi (sama seperti Shizuku).
 */
object PairingNotice {
    private const val ID = 2
    const val KEY = "code"

    fun show(context: Context, text: String, askCode: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)!!
        manager.createNotificationChannel(NotificationChannel("pair", tr("Sambungkan ADB"), NotificationManager.IMPORTANCE_HIGH))
        val builder = Notification.Builder(context, "pair")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(tr("ADB nirkabel"))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
        if (askCode) {
            val reply = PendingIntent.getBroadcast(context, 0, Intent(context, PairingReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            val input = RemoteInput.Builder(KEY).setLabel(tr("Kode 6 angka")).build()
            builder.addAction(Notification.Action.Builder(null, tr("Masukkan kode"), reply).addRemoteInput(input).build())
        }
        manager.notify(ID, builder.build())
    }
}

class PairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(PairingNotice.KEY)
            ?.toString()?.filter { it.isDigit() } ?: return
        val app = context.applicationContext
        PairingNotice.show(app, tr("Memasangkan…"), false)
        val pending = goAsync()
        Thread {
            try {
                Adb.pair(app, code)
                val connect = runCatching { Adb.connect(app) }
                PairingNotice.show(app, if (connect.isSuccess) tr("Berhasil tersambung. Kembali ke SoftDroid.")
                    else tr("Berhasil. Buka SoftDroid lalu tekan Sambungkan."), false)
            } catch (e: Exception) {
                PairingNotice.show(app, tr("Gagal: {0}. Coba kode yang baru.", e.message), true)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
