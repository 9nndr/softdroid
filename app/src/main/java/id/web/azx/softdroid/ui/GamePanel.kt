package id.web.azx.softdroid.ui

import android.app.*
import android.content.*
import android.graphics.*
import android.media.AudioManager
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.Toast
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import id.web.azx.softdroid.R
import id.web.azx.softdroid.adb.Adb
import java.io.File
import kotlin.concurrent.thread

private const val RED = 0xFFFF0A2F.toInt()
private const val WHITE = -1
private const val GREY = 0xFF9A969F.toInt()

/** Panel dalam game: pegangan kecil di tepi kiri, ketuk untuk membuka. */
class GamePanel : Service() {
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val ui = Handler(Looper.getMainLooper())
    private var handle: View? = null
    private var panel: Panel? = null
    private var pkg = ""
    private var mode = 1
    private var recording = false
    private val on = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        pkg = intent?.getStringExtra("pkg") ?: ""
        mode = intent?.getIntExtra("mode", 1) ?: 1
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("se", "SoftEngine", NotificationManager.IMPORTANCE_LOW))
        startForeground(77, Notification.Builder(this, "se").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("SoftEngine aktif").build())
        if (handle == null) showHandle()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        if (recording) adb("pkill -2 screenrecord")
        listOfNotNull(handle, panel).forEach { runCatching { wm.removeView(it) } }
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if ("Screen Hint" in on) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0), PixelFormat.TRANSLUCENT)

    private fun showHandle() {
        val d = resources.displayMetrics.density
        val v = View(this).apply {
            setBackgroundColor(0xB3FF0A2F.toInt())
            setOnClickListener { open() }
        }
        wm.addView(v, params((10 * d).toInt(), (64 * d).toInt()).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        handle = v
    }

    private fun open() {
        if (panel != null) return
        val v = Panel()
        wm.addView(v, params(-1, -1))
        panel = v
        handle?.visibility = View.GONE
        fun tick() { if (panel === v) { v.invalidate(); ui.postDelayed({ tick() }, 1500) } }
        tick()
    }

    private fun close() {
        panel?.let { v -> v.slideTo(0f) { runCatching { wm.removeView(v) } } }
        panel = null
        handle?.visibility = View.VISIBLE
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun adb(command: String): Boolean {
        if (!Adb.isConnected()) { toast("Butuh ADB tersambung"); return false }
        thread { runCatching { Adb.exec(command) } }
        return true
    }

    private fun toggle(key: String, enable: String, disable: String) {
        val turnOn = key !in on
        if (adb(if (turnOn) enable else disable)) { if (turnOn) on.add(key) else on.remove(key) }
    }

    private fun act(name: String) {
        when (name) {
            "Gaming Tools", "Pengaturan" -> {
                packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
                close()
            }
            "Mode Performa" -> {
                val next = (mode + 1) % MODES.size
                if (adb("cmd game mode ${MODES[next].second} $pkg")) mode = next
            }
            "Pembersih RAM" -> if (adb("am kill-all")) toast("RAM dibersihkan")
            "Screenshot" -> {
                close()
                ui.postDelayed({ adb("screencap -p /sdcard/Pictures/SoftEngine_${System.currentTimeMillis()}.png") }, 400)
            }
            "Screen Record" -> {
                val start = !recording
                if (adb(if (start) "nohup screenrecord /sdcard/Movies/SoftEngine_${System.currentTimeMillis()}.mp4 >/dev/null 2>&1 &"
                        else "pkill -2 screenrecord")) {
                    recording = start
                    toast(if (start) "Merekam (maks 3 menit, tanpa suara)" else "Rekaman disimpan di Movies")
                    close()
                }
            }
            "90Hz" -> toggle(name, "settings put system peak_refresh_rate 90; settings put system min_refresh_rate 90",
                "settings delete system min_refresh_rate; settings delete system peak_refresh_rate")
            "Rotate" -> toggle(name, "settings put system accelerometer_rotation 0", "settings put system accelerometer_rotation 1")
            "No Calls" -> toggle(name, "cmd notification set_dnd alarms", "cmd notification set_dnd off")
            "Screen Hint" -> {
                if (!on.add(name)) on.remove(name)
                toast(if (name in on) "Layar tetap menyala" else "Layar mengikuti sistem")
                handle?.let { wm.updateViewLayout(it, (it.layoutParams as WindowManager.LayoutParams).apply { flags = flags xor WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON }) }
            }
            "FPS" -> toast("Refresh layar: ${refresh()} Hz")
            "Info" -> toast("SoftEngine powered by NusantaraDroid and SoftDroid")
            else -> toast("$name tergantung hardware, belum didukung di HP ini")
        }
        panel?.invalidate()
    }

    @Suppress("DEPRECATION")
    private fun refresh() = wm.defaultDisplay.refreshRate.toInt()

    private inner class Panel : View(this@GamePanel) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val hits = mutableListOf<Pair<RectF, () -> Unit>>()
        private val audio = getSystemService(AudioManager::class.java)
        private var light = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        private var k = 1f
        private var ox = 0f
        private var oy = 0f
        private val logo = BitmapFactory.decodeResource(resources, R.drawable.logo_softengine)
        private val apps = listOf("com.whatsapp", "com.discord", "org.telegram.messenger")
            .mapNotNull { id -> runCatching { id to packageManager.getApplicationIcon(id) }.getOrNull() }

        private fun poly(c: Canvas, vararg v: Int) {
            val path = Path().apply {
                moveTo(v[0].toFloat(), v[1].toFloat())
                for (i in 2 until v.size step 2) lineTo(v[i].toFloat(), v[i + 1].toFloat())
                close()
            }
            p.style = Paint.Style.FILL; p.color = 0xE60D080C.toInt(); c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.color = 0x40FF0A2F; p.strokeWidth = 12f; c.drawPath(path, p)
            p.color = RED; p.strokeWidth = 3f; c.drawPath(path, p)
            p.style = Paint.Style.FILL
        }

        private fun text(c: Canvas, s: String, x: Int, y: Int, size: Int, color: Int = WHITE, center: Boolean = false) {
            p.color = color; p.textSize = size.toFloat(); p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
            c.drawText(s, x.toFloat(), y.toFloat(), p)
        }

        private val paths = HashMap<String, Path>()
        private var t = 0f
        private var pressed: RectF? = null

        fun slideTo(to: Float, end: () -> Unit = {}) {
            android.animation.ValueAnimator.ofFloat(t, to).apply {
                duration = 300
                interpolator = android.view.animation.DecelerateInterpolator(2f)
                addUpdateListener { t = it.animatedValue as Float; invalidate() }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) = end()
                })
            }.start()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            slideTo(1f)
        }

        private fun shift(c: Canvas, dx: Int, dy: Int) { c.save(); c.translate(dx * (1 - t), dy * (1 - t)) }

        private fun icon(c: Canvas, name: String, cx: Int, cy: Int, size: Int) {
            c.save(); c.translate(cx - size / 2f, cy - size / 2f); c.scale(size / 24f, size / 24f)
            p.color = 0xFFD5D3DA.toInt(); c.drawPath(paths.getOrPut(name) { vectorPath(seIcon(name)) }, p); c.restore()
        }

        private fun button(c: Canvas, name: String, l: Int, t: Int, r: Int, b: Int, active: Boolean) {
            val box = RectF(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())
            p.color = if (active) 0xFF7A0A1E.toInt() else 0xFF1B161C.toInt(); c.drawRoundRect(box, 20f, 20f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f
            p.color = if (active) RED else 0x26FFFFFF; c.drawRoundRect(box, 20f, 20f, p); p.style = Paint.Style.FILL
            hits.add(box to { act(name) })
        }

        /** Batang geser: bagian terang sesuai level. */
        private fun bars(c: Canvas, x: Int, level: Float) {
            for (i in 0 until 16) {
                p.color = if (i < level * 16) WHITE else 0x40FFFFFF
                val y = 715f - i * 10
                c.drawRect(x.toFloat(), y, x + 22f + i * 1.6f, y + 5f, p)
            }
        }

        override fun onDraw(c: Canvas) {
            k = minOf(width / 1672f, height / 941f)
            ox = (width - 1672 * k) / 2; oy = (height - 941 * k) / 2
            c.drawColor(0x33000000)
            c.translate(ox, oy); c.scale(k, k)
            hits.clear()
            shift(c, -470, 0); poly(c, 0,0, 330,0, 362,150, 342,172, 376,265, 414,330, 412,520, 460,602, 442,700, 345,852, 52,860, 0,800); c.restore()
            shift(c, 470, 0); poly(c, 1672,0, 1672,800, 1622,850, 1330,850, 1215,650, 1220,560, 1290,380, 1292,180, 1370,150, 1400,0); c.restore()
            shift(c, 0, -150); poly(c, 345,0, 1360,0, 1272,130, 420,130); c.restore()

            shift(c, 0, -150)
            c.drawBitmap(logo, null, RectF(40f, 30f, 136f, 118f), p)
            c.drawBitmap(logo, null, RectF(420f, 42f, 500f, 116f), p)
            text(c, "SoftEngine", 150, 84, 30)
            val mem = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            val temp = (registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            listOf(Triple(cpuGhz()?.let { "%.2f GHz".format(it) } ?: "–", "CPU", 528),
                Triple("${100 - mem.availMem * 100 / mem.totalMem}%", "RAM", 750),
                Triple("%.1f°C".format(temp), "Suhu", 940), Triple("${refresh()} Hz", "Layar", 1150)).forEach { (v, l, x) ->
                text(c, v, x, 72, 30); text(c, l, x, 108, 20, GREY)
            }
            button(c, "tutup", 1532, 46, 1636, 100, false); hits.removeAt(hits.lastIndex)
            icon(c, "down", 1584, 73, 48)
            hits.add(RectF(1532f, 46f, 1636f, 100f) to { close() })

            c.restore(); shift(c, -470, 0)
            listOf("Gaming Tools" to "cube", "Mode Performa" to "gauge", "Pembersih RAM" to "clean", "Screenshot" to "shot",
                "Screen Record" to "video", "Touch Boost" to "touch", "Pengaturan" to "gear").forEachIndexed { i, (name, ic) ->
                val t = listOf(179, 290, 408, 501, 581, 661, 741)[i]
                val h = if (i == 1) 97 else if (i < 3) 88 else 72
                button(c, name, 23, t, 350, t + h, i == 1 || (name == "Screen Record" && recording))
                icon(c, ic, 78, t + h / 2, 48)
                if (i == 1) { text(c, name, 148, t + 45, 26); text(c, MODES[mode].first, 148, t + 76, 22, GREY) }
                else text(c, name, 148, t + h / 2 + 9, 26)
            }

            c.restore(); shift(c, 470, 0)
            apps.forEachIndexed { i, (id, drawable) ->
                val x = 1313 + i * 88
                drawable.setBounds(x, 183, x + 70, 253); drawable.draw(c)
                hits.add(RectF(x.toFloat(), 183f, x + 70f, 253f) to {
                    packageManager.getLaunchIntentForPackage(id)?.let { startActivity(it) }
                    close()
                })
            }

            val grid = listOf("FPS" to "pie", "Fan" to "fan", "Bypass" to "bypass", "90Hz" to "", "Rotate" to "rotate", "Screenshot" to "shot",
                "Touch Acc." to "target", "Screen Hint" to "eye", "Info" to "info", "No Calls" to "nocall")
            grid.forEachIndexed { i, (name, ic) ->
                val wide = i >= 6
                val l = if (wide) 1322 + (i - 6) % 2 * 169 else 1295 + i % 3 * 123
                val t = if (wide) 557 + (i - 6) / 2 * 135 else 291 + i / 3 * 134
                val w = if (wide) 153 else 107
                button(c, name, l, t, l + w, t + 117, name in on)
                if (ic.isEmpty()) text(c, "90Hz", l + w / 2, t + 62, 38, center = true) else icon(c, ic, l + w / 2, t + 45, 48)
                text(c, name, l + w / 2, t + 99, 19, center = true)
            }
            c.restore()
            bars(c, 372, light)
            bars(c, 1248, audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            icon(c, "light", 390, 748, 30); icon(c, "music", 1278, 748, 30)
            pressed?.let { p.color = 0x33FFFFFF; c.drawRoundRect(it, 20f, 20f, p) }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val x = (e.x - ox) / k
            val y = (e.y - oy) / k
            val up = e.action == MotionEvent.ACTION_UP
            val hit = hits.firstOrNull { it.first.contains(x, y) }
            pressed = if (up || e.action == MotionEvent.ACTION_CANCEL) null else hit?.first
            val level = ((720 - y) / 160).coerceIn(0f, 1f)
            val slider = y in 555f..735f && (x in 355f..440f || x in 1225f..1294f)
            if (slider && x > 800f) audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).toInt(), 0)
            else if (slider) {
                light = level
                if (up) adb("settings put system screen_brightness ${(level * 255).toInt().coerceAtLeast(5)}")
            } else if (up) {
                if (hit != null) hit.second() else if (x in 470f..1200f && y > 140) close()
            }
            invalidate()
            return true
        }
    }
}
