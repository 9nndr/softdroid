package id.web.azx.nsfile

import android.app.Application
import android.content.res.Configuration
import id.web.azx.nsfile.core.Language

/** Bahasa disiapkan di sini agar layanan dan notifikasi juga ikut, bukan hanya Activity. */
class NsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Language.init(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Language.refresh()
    }
}
