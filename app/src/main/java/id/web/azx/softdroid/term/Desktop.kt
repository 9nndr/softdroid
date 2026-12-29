package id.web.azx.softdroid.term

import id.web.azx.softdroid.core.tr
import android.net.LocalSocket
import android.net.LocalSocketAddress
import id.web.azx.softdroid.core.Engine
import id.web.azx.softdroid.core.KeepAlive
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Desktop sd-shell di atas Xvfb (server X11 tanpa layar fisik) di dalam proot. SoftDroid membaca
 * layarnya dari memori dan mengirim input lewat XTEST; tanpa VNC dan tanpa aplikasi lain.
 */
object Desktop {
    const val PACKAGES = "xvfb font-dejavu adwaita-icon-theme pcmanfm mousepad galculator xarchiver evince ristretto imagemagick imagemagick-svg xclip pulseaudio"
    private const val RELEASE = "https://github.com/NusantaraDroid/SoftDroid/releases/latest/download"
    /** Pasang X server. sd-shell dan sd-term ikut APK, lihat [installShell]. */
    const val INSTALL = "apk update && apk add $PACKAGES"
    /**
     * Browser (RustChrome, MIT) di atas WebKitGTK. Opsional: binary diambil dulu supaya paket WebKit
     * yang besar tidak ikut terpasang bila binary tidak tersedia.
     */
    const val BROWSER = "wget -O /tmp/sd-browser $RELEASE/sd-browser-$(apk --print-arch) && " +
        "apk add gtk+3.0 webkit2gtk-4.1 adwaita-icon-theme font-dejavu curl && " +
        "install -m755 /tmp/sd-browser /usr/local/bin/sd-browser && rm /tmp/sd-browser && " +
        "mkdir -p /usr/share/applications && " +
        "printf '[Desktop Entry]\\nType=Application\\nName=Browser\\nExec=/usr/local/bin/sd-browser\\n' " +
        "> /usr/share/applications/sd-browser.desktop"
    const val ALPINE = "3.23"
    val WIDTHS = listOf(800, 960, 1280)

    class Display(val x: X11, val screen: Framebuffer, val socket: LocalSocket)

    /** Terisi bila desktop sudah siap. */
    val display = MutableStateFlow<Display?>(null)
    val error = MutableStateFlow<String?>(null)
    @Volatile private var process: Process? = null
    private val shell = Executors.newSingleThreadExecutor()
    private val pointer = Executors.newSingleThreadExecutor()
    val running get() = process != null
    private val log get() = File(Engine.app.cacheDir, "desktop.log")
    private val root get() = Modules.dir(Modules.desktop)

    private val prefs get() = Engine.app.getSharedPreferences("softdroid", 0)
    var width: Int get() = prefs.getInt("deskWidth", 1280); set(v) = prefs.edit().putInt("deskWidth", v).apply()

    /** Tinggi layar X mengikuti perbandingan layar HP dalam posisi melebar, dikurangi bilah atas. */
    private fun height(): Int {
        val m = Engine.app.resources.displayMetrics
        val long = maxOf(m.widthPixels, m.heightPixels)
        val short = minOf(m.widthPixels, m.heightPixels) - (72 * m.density).toInt()
        return (width * short / long).coerceIn(360, 900) / 2 * 2
    }

    private fun clean() {
        File(root, "tmp/sdd").deleteRecursively()
        File(root, "tmp/.X7-lock").delete()
        File(root, "tmp/.X11-unix/X7").delete()
    }

    /** Salin sd-shell dan sd-term dari APK, selalu ditimpa supaya versinya sama dengan aplikasi. */
    private fun installShell() {
        val arch = when (android.os.Build.SUPPORTED_ABIS[0]) { "arm64-v8a" -> "aarch64"; "x86_64" -> "x86_64"; else -> "armv7" }
        val bin = File(root, "usr/local/bin").apply { mkdirs() }
        for (name in listOf("sd-shell", "sd-term")) {
            // APK tanpa aset (build lokal tanpa langkah CI): biarkan berkas yang sudah ada.
            runCatching {
                Engine.app.assets.open("bin/$name-$arch").use { input ->
                    val part = File(bin, "$name.part")
                    part.outputStream().use { input.copyTo(it) }
                    check(part.setExecutable(true, false) && part.renameTo(File(bin, name)))
                }
            }
        }
    }

    @Synchronized
    fun start() {
        if (process != null) return
        error.value = null
        try {
            log.delete() // supaya tombol Log tidak menampilkan sisa sesi lama
            installShell()
            check(File(root, "usr/bin/Xvfb").exists() && File(root, "usr/local/bin/sd-shell").exists() && File(root, "usr/local/bin/sd-term").exists()) {
                tr("Paket X11 belum ada. Pasang ulang modul Desktop.")
            }
            val release = runCatching { File(root, "etc/alpine-release").readText().trim() }.getOrDefault("")
            check(release.startsWith("$ALPINE.")) {
                tr("Desktop terpasang di Alpine {0}. ", release) +
                    tr("Pasang ulang modul Desktop.")
            }
            clean()
            val fb = File(root, "tmp/sdd/fb")
            check(fb.mkdirs()) { tr("Tidak bisa membuat folder kerja") }
            File(root, "tmp/.X11-unix").mkdirs()
            val (argv, env) = Modules.launch(Modules.desktop, TermOptions.sdcard)
            val pb = ProcessBuilder(*argv).redirectErrorStream(true).redirectOutput(log)
            pb.environment().putAll(env)
            val p = pb.start()
            process = p
            // -nolisten local/tcp: hanya soket di folder privat aplikasi yang tersisa.
            // Alpine tanpa tzdata memakai UTC; TZ POSIX tandanya terbalik (WIB = LCL-7:00).
            val offset = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000
            val tz = "LCL%s%d:%02d".format(java.util.Locale.ROOT, if (offset < 0) "+" else "-", Math.abs(offset) / 60, Math.abs(offset) % 60)
            val script = """
                export TZ=$tz
                export DISPLAY=:7 XDG_RUNTIME_DIR=/tmp/sdd SHELL=/bin/sh
                export MOZ_DISABLE_CONTENT_SANDBOX=1 CHROMIUM_FLAGS=--no-sandbox
                export WEBKIT_DISABLE_COMPOSITING_MODE=1 RUSTCHROME_HWACCEL=never RUSTCHROME_LEAN=1
                chmod 700 /tmp/sdd
                Xvfb :7 -screen 0 ${width}x${height()}x24 -fbdir /tmp/sdd/fb -nolisten tcp -nolisten local -ac &
                i=0; while [ ! -S /tmp/.X11-unix/X7 ] && [ ${'$'}i -lt 100 ]; do sleep 0.2; i=${'$'}((i+1)); done
                mkdir -p /root/.config/gtk-3.0
                [ -d /sdcard/Download ] && [ ! -f /root/.config/gtk-3.0/bookmarks ] && printf 'file:///sdcard/Download Unduhan\nfile:///sdcard/DCIM Kamera\nfile:///sdcard/Pictures Gambar\nfile:///sdcard/Documents Berkas HP\n' > /root/.config/gtk-3.0/bookmarks
                export PULSE_SERVER=unix:/tmp/sdd/pulse
                pulseaudio -n --exit-idle-time=-1 --disable-shm=true -L "module-null-sink sink_name=sd" -L "module-native-protocol-unix socket=/tmp/sdd/pulse auth-anonymous=1" -L "module-simple-protocol-tcp listen=127.0.0.1 port=4718 record=true source=sd.monitor format=s16le rate=44100 channels=2" &
                /usr/local/bin/sd-shell &
            """.trimIndent()
            shell.execute { runCatching { p.outputStream.apply { write("$script\n".toByteArray()); flush() } } }
            KeepAlive.update()
            thread { connect(p, File(fb, "Xvfb_screen0")) }
            thread { sound(p) }
            thread {
                val battery = Engine.app.getSystemService(android.os.BatteryManager::class.java)
                val conn = Engine.app.getSystemService(android.net.ConnectivityManager::class.java)
                while (process === p) {
                    runCatching {
                        val caps = conn.getNetworkCapabilities(conn.activeNetwork)
                        val net = when {
                            caps == null -> "Offline"
                            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Seluler"
                            else -> "Online"
                        }
                        val level = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                        File(root, "tmp/sd-status").writeText("$level ${if (battery.isCharging) 1 else 0} $net")
                    }
                    Thread.sleep(10_000)
                }
            }
            val power = File(root, "tmp/sd-power").apply { delete() }
            thread {
                while (process === p) {
                    val c = runCatching { power.readText().trim() }.getOrDefault("")
                    if (c.isNotEmpty()) {
                        power.delete()
                        stop()
                        if (c == "restart") start() else error.value = tr("Desktop dimatikan")
                        break
                    }
                    Thread.sleep(700)
                }
            }
            thread {
                p.waitFor()
                fail(p, tr("Desktop berhenti"))
            }
        } catch (e: Exception) {
            stop()
            error.value = e.message
        }
    }

    /** Putar suara desktop: PulseAudio mengirim PCM lewat soket lokal. */
    private fun sound(p: Process) {
        val stereo = android.media.AudioFormat.CHANNEL_OUT_STEREO
        val pcm = android.media.AudioFormat.ENCODING_PCM_16BIT
        val size = android.media.AudioTrack.getMinBufferSize(44100, stereo, pcm)
        while (process === p) {
            runCatching {
                java.net.Socket("127.0.0.1", 4718).use { s ->
                    val track = android.media.AudioTrack(android.media.AudioManager.STREAM_MUSIC, 44100, stereo, pcm, size * 2, android.media.AudioTrack.MODE_STREAM)
                    try {
                        track.play()
                        val buf = ByteArray(size)
                        while (process === p) {
                            val n = s.getInputStream().read(buf)
                            if (n < 0) break
                            track.write(buf, 0, n)
                        }
                    } finally { track.release() }
                }
            }
            Thread.sleep(1000)
        }
    }

    /** Isi clipboard desktop. */
    suspend fun copied(): String {
        val out = File(root, "tmp/clip-out").apply { delete() }
        shell.execute { runCatching { process?.outputStream?.apply { write("timeout 3 xclip -selection clipboard -o > /tmp/clip-out 2>/dev/null\n".toByteArray()); flush() } } }
        kotlinx.coroutines.delay(800)
        return runCatching { out.readText() }.getOrDefault("")
    }

    private fun connect(p: Process, screenFile: File) {
        val sock = File(root, "tmp/.X11-unix/X7")
        var last = ""
        var tries = 0
        while (process === p && tries++ < 150) {
            if (sock.exists() && screenFile.length() > 4096) {
                val s = LocalSocket()
                try {
                    s.connect(LocalSocketAddress(sock.path, LocalSocketAddress.Namespace.FILESYSTEM))
                    s.soTimeout = 5000
                    val d = Display(X11(s.inputStream, s.outputStream), Framebuffer(screenFile), s)
                    synchronized(this) { if (process === p) display.value = d else s.close() }
                    return
                } catch (e: Exception) {
                    s.close()
                    last = e.message.orEmpty()
                }
            }
            Thread.sleep(200)
        }
        fail(p, tr("Desktop tidak mau jalan. {0}", last))
    }

    @Synchronized
    private fun fail(p: Process, reason: String) {
        if (process !== p) return
        val tail = runCatching { log.readLines().takeLast(6).joinToString("\n") }.getOrDefault("")
        stop()
        error.value = "$reason\n$tail"
    }

    @Synchronized
    fun stop() {
        val p = process ?: return
        process = null
        runCatching { display.value?.socket?.close() }
        display.value = null
        clean()
        shell.execute {
            runCatching { p.outputStream.apply { write("exit\n".toByteArray()); flush() } }
            if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
        }
        KeepAlive.update()
    }

    fun logText(): String = runCatching { log.readText().takeLast(6000) }.getOrDefault("").ifBlank { tr("Log masih kosong") }

    /** Semua perintah X dikirim dari satu thread. */
    fun input(action: X11.() -> Unit) {
        val d = display.value ?: return
        pointer.execute { runCatching { d.x.action() } }
    }
}
