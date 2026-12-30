package id.web.azx.softdroid

import android.app.Application
import id.web.azx.softdroid.core.Language

/** Bahasa disiapkan di sini agar layanan dan notifikasi juga ikut, bukan hanya Activity. */
class SdApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Language.init(this)
    }
}
