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
    private var cross: View? = null
    private var hud: android.widget.TextView? = null
    private var since = 0L
    private val on = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") { stopSelf(); return START_NOT_STICKY }
        // Setelah dimatikan sistem, layanan dibuat ulang tanpa intent: baca pilihan terakhir.
        val prefs = getSharedPreferences("softengine", Context.MODE_PRIVATE)
        pkg = intent?.getStringExtra("pkg") ?: prefs.getString("last", "") ?: ""
        SeSound.on = prefs.getBoolean("snd", true)
        mode = intent?.getIntExtra("mode", prefs.getInt("mode", 1)) ?: prefs.getInt("mode", 1)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("se", "SoftEngine", NotificationManager.IMPORTANCE_LOW))
        fun action(name: String, code: Int) = PendingIntent.getService(this, code,
            Intent(this, GamePanel::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            startForeground(77, Notification.Builder(this, "se").setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("SoftEngine aktif").setContentText("Ketuk untuk memunculkan lagi garis panel")
                .setContentIntent(action("show", 1)).setOngoing(true)
                .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Matikan", action("stop", 2)).build())
                .build())
        }
        if (intent?.action == "show") {
            close()
            handle?.let { runCatching { wm.removeViewImmediate(it) } }
            handle = null
        }
        if (handle == null) runCatching { showHandle() }
        ui.removeCallbacks(guard)
        ui.postDelayed(guard, 3000)
        return START_STICKY
    }

    /** Penjaga: pasang lagi garis panel bila jendelanya dilepas sistem. */
    private val guard = object : Runnable {
        override fun run() {
            if (panel == null && handle?.isAttachedToWindow != true) {
                handle?.let { runCatching { wm.removeViewImmediate(it) } }
                handle = null
                runCatching { showHandle() }
            }
            ui.postDelayed(this, 3000)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Setelah rotasi, kembalikan garis ke tengah supaya tidak keluar layar.
        handle?.let { v ->
            val lp = v.layoutParams as WindowManager.LayoutParams
            lp.y = 0
            runCatching { wm.updateViewLayout(v, lp) }
        }
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        if (recording) adb("pkill -2 screenrecord")
        if ("Senter" in on) torch(false)
        listOfNotNull(handle, panel, cross, hud).forEach { runCatching { wm.removeView(it) } }
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if ("Layar On" in on) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0), PixelFormat.TRANSLUCENT)

    private fun showHandle() {
        val d = resources.displayMetrics.density
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val v = object : View(this) {
            override fun onDraw(c: Canvas) {
                paint.color = 0x33FF0A2F; c.drawRoundRect(-6 * d, 0f, 12 * d, height.toFloat(), 8 * d, 8 * d, paint)
                paint.color = 0xCCFF0A2F.toInt(); c.drawRoundRect(2 * d, 10 * d, 6 * d, height - 10 * d, 3 * d, 3 * d, paint)
            }
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                // Agar geser dari tepi tidak dianggap gestur Kembali.
                if (Build.VERSION.SDK_INT >= 29) systemGestureExclusionRects = listOf(Rect(0, 0, r - l, b - t))
            }
        }
        v.alpha = .7f
        val lp = params((24 * d).toInt(), (120 * d).toInt()).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }
        var x0 = 0f
        var y0 = 0f
        var start = 0
        var moved = false
        v.setOnTouchListener { _, e ->
            val dx = e.rawX - x0
            val dy = e.rawY - y0
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; start = lp.y; moved = false; v.alpha = 1f }
                MotionEvent.ACTION_MOVE ->
                    if (!moved && dx > 24 * d) open()
                    else if (moved || kotlin.math.abs(dy) > 14 * d) {
                        moved = true
                        val limit = ((resources.displayMetrics.heightPixels - lp.height) / 2).coerceAtLeast(0)
                        lp.y = (start + dy.toInt()).coerceIn(-limit, limit)
                        wm.updateViewLayout(v, lp)
                    }
                MotionEvent.ACTION_UP -> { v.alpha = .7f; if (!moved && kotlin.math.abs(dx) < 12 * d) open() }
                MotionEvent.ACTION_CANCEL -> v.alpha = .7f
            }
            true
        }
        wm.addView(v, lp)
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
                if (adb("cmd game mode ${MODES[next].second} $pkg")) { mode = next; SeSound.mode(next) }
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
            "Layar On" -> {
                if (!on.add(name)) on.remove(name)
                toast(if (name in on) "Layar tetap menyala" else "Layar mengikuti sistem")
                handle?.let { wm.updateViewLayout(it, (it.layoutParams as WindowManager.LayoutParams).apply { flags = flags xor WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON }) }
            }
            "Musik" -> getSystemService(AudioManager::class.java).let {
                it.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                it.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            }
            "Senter" -> if (!torch(name !in on)) toast("Senter tidak tersedia") else if (!on.add(name)) on.remove(name)
            "Crosshair" -> {
                if (!on.add(name)) on.remove(name)
                cross?.let { wm.removeView(it) }
                cross = if (name in on) crosshair() else null
            }
            "Monitor", "Timer" -> {
                if (!on.add(name)) on.remove(name)
                if (name == "Timer") since = SystemClock.elapsedRealtime()
                syncHud()
            }
            "Matikan" -> { SeSound.back(); stopSelf() }
        }
        panel?.invalidate()
    }

    @Suppress("DEPRECATION")
    private fun torch(enable: Boolean) = runCatching {
        val camera = getSystemService(android.hardware.camera2.CameraManager::class.java)
        val id = camera.cameraIdList.first {
            camera.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        camera.setTorchMode(id, enable)
    }.isSuccess

    /** Jendela tembus sentuh; alpha 0,8 agar sentuhan tetap sampai ke game di Android 12+. */
    private fun passive(v: View, w: Int, h: Int, place: Int) {
        wm.addView(v, params(w, h).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            gravity = place; alpha = .8f
        })
    }

    private fun crosshair(): View {
        val size = (28 * resources.displayMetrics.density).toInt()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF39FF88.toInt(); strokeWidth = size / 14f }
        val v = object : View(this) {
            override fun onDraw(c: Canvas) {
                val m = size / 2f
                c.drawCircle(m, m, size / 14f, paint)
                for ((x, y) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1))
                    c.drawLine(m + x * size * .18f, m + y * size * .18f, m + x * size * .48f, m + y * size * .48f, paint)
            }
        }
        passive(v, size, size, Gravity.CENTER)
        return v
    }

    private val hudRun = object : Runnable {
        override fun run() {
            val v = hud ?: return
            val parts = mutableListOf<String>()
            if ("Monitor" in on) {
                val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                parts += java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
                parts += "%.1f°C".format((battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f)
                parts += "Baterai ${battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0}%"
                cpuGhz()?.let { parts += "%.2f GHz".format(it) }
            }
            if ("Timer" in on) {
                val s = (SystemClock.elapsedRealtime() - since) / 1000
                parts += "Main %02d:%02d".format(s / 60, s % 60)
                if (s > 0 && s % 2700 == 0L) toast("Sudah 45 menit, istirahat sebentar")
            }
            v.text = parts.joinToString("  ·  ")
            ui.postDelayed(this, 1000)
        }
    }

    private fun syncHud() {
        ui.removeCallbacks(hudRun)
        if ("Monitor" !in on && "Timer" !in on) {
            hud?.let { wm.removeView(it) }
            hud = null
            return
        }
        if (hud == null) hud = android.widget.TextView(this).apply {
            setTextColor(-1); textSize = 11f; setBackgroundColor(0x99000000.toInt()); setPadding(20, 6, 20, 6)
            passive(this, -2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        }
        hudRun.run()
    }

    private fun refresh() = wm.defaultDisplay.refreshRate.toInt()

    private inner class Panel : View(this@GamePanel) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val hits = mutableListOf<Pair<RectF, () -> Unit>>()
        private val audio = getSystemService(AudioManager::class.java)
        private var light = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        private var k = 1f
        private var ox = 0f
        private var oy = 0f
        private var extra = 0f
        private var anchor = 0f
        private val logo = BitmapFactory.decodeResource(resources, R.drawable.logo_softengine)
        private val apps = listOf("com.whatsapp", "com.discord", "org.telegram.messenger")
            .mapNotNull { id -> runCatching { id to packageManager.getApplicationIcon(id) }.getOrNull() }

        private fun poly(c: Canvas, vararg v: Int) {
            val path = Path().apply {
                moveTo(v[0].toFloat(), v[1].toFloat())
                for (i in 2 until v.size step 2) lineTo(v[i].toFloat(), v[i + 1].toFloat())
                close()
            }
            p.style = Paint.Style.FILL; p.color = 0xB30D080C.toInt(); c.drawPath(path, p)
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
                interpolator = if (to > t) android.view.animation.OvershootInterpolator(.8f)
                    else android.view.animation.DecelerateInterpolator(2f)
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

        private fun shift(c: Canvas, dx: Int, dy: Int, at: Float = 0f) { anchor = at; c.save(); c.translate(at + dx * (1 - t), dy * (1 - t)) }

        private fun icon(c: Canvas, name: String, cx: Int, cy: Int, size: Int) {
            c.save(); c.translate(cx - size / 2f, cy - size / 2f); c.scale(size / 24f, size / 24f)
            p.color = 0xFFD5D3DA.toInt(); c.drawPath(paths.getOrPut(name) { vectorPath(seIcon(name)) }, p); c.restore()
        }

        private fun button(c: Canvas, name: String, l: Int, t: Int, r: Int, b: Int, active: Boolean) {
            val box = RectF(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())
            p.color = if (active) 0xD97A0A1E.toInt() else 0xC01B161C.toInt(); c.drawRoundRect(box, 20f, 20f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f
            p.color = if (active) RED else 0x26FFFFFF; c.drawRoundRect(box, 20f, 20f, p); p.style = Paint.Style.FILL
            hits.add(RectF(box).apply { offset(anchor, 0f) } to { act(name) })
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
            extra = width / k - 1672
            ox = 0f; oy = (height - 941 * k) / 2
            c.drawColor(0x33000000)
            c.translate(ox, oy); c.scale(k, k)
            hits.clear()
            shift(c, -470, 0); poly(c, 0,0, 330,0, 362,150, 342,172, 376,265, 414,330, 412,520, 460,602, 442,700, 345,852, 52,860, 0,800); c.restore()
            shift(c, 470, 0, extra); poly(c, 1672,0, 1672,800, 1622,850, 1330,850, 1215,650, 1220,560, 1290,380, 1292,180, 1370,150, 1400,0); c.restore()
            shift(c, 0, -150, extra / 2); poly(c, 345,0, 1360,0, 1272,130, 420,130); c.restore()

            shift(c, 0, -150, extra / 2)
            c.save(); c.translate(-extra / 2, 0f); c.drawBitmap(logo, null, RectF(40f, 30f, 136f, 118f), p); c.restore()
            c.drawBitmap(logo, null, RectF(420f, 42f, 500f, 116f), p)
            c.save(); c.translate(-extra / 2, 0f); text(c, "SoftEngine", 150, 84, 30); c.restore()
            val mem = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            val temp = (registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            listOf(Triple(cpuGhz()?.let { "%.2f GHz".format(it) } ?: "–", "CPU", 528),
                Triple("${100 - mem.availMem * 100 / mem.totalMem}%", "RAM", 750),
                Triple("%.1f°C".format(temp), "Suhu", 940), Triple("${refresh()} Hz", "Layar", 1150)).forEach { (v, l, x) ->
                text(c, v, x, 72, 30); text(c, l, x, 108, 20, GREY)
            }
            c.restore(); shift(c, 470, 0, extra)
            button(c, "tutup", 1532, 46, 1636, 100, false); hits.removeAt(hits.lastIndex)
            icon(c, "down", 1584, 73, 48)
            hits.add(RectF(1532f + extra, 46f, 1636f + extra, 100f) to { close() })

            c.restore(); shift(c, -470, 0)
            listOf("Gaming Tools" to "cube", "Mode Performa" to "gauge", "Pembersih RAM" to "clean", "Screenshot" to "shot",
                "Screen Record" to "video", "Musik" to "music", "Pengaturan" to "gear").forEachIndexed { i, (name, ic) ->
                val t = listOf(179, 290, 408, 501, 581, 661, 741)[i]
                val h = if (i == 1) 97 else if (i < 3) 88 else 72
                button(c, name, 23, t, 350, t + h, i == 1 || (name == "Screen Record" && recording))
                icon(c, ic, 78, t + h / 2, 48)
                if (i == 1) { text(c, name, 148, t + 45, 26); text(c, MODES[mode].first, 148, t + 76, 22, GREY) }
                else text(c, name, 148, t + h / 2 + 9, 26)
            }

            c.restore(); shift(c, 470, 0, extra)
            apps.forEachIndexed { i, (id, drawable) ->
                val x = 1313 + i * 88
                drawable.setBounds(x, 183, x + 70, 253); drawable.draw(c)
                hits.add(RectF(x + extra, 183f, x + 70f + extra, 253f) to {
                    packageManager.getLaunchIntentForPackage(id)?.let { startActivity(it) }
                    close()
                })
            }

            val grid = listOf("Monitor" to "pie", "Crosshair" to "target", "Senter" to "light", "90Hz" to "", "Rotate" to "rotate", "Screenshot" to "shot",
                "Timer" to "timer", "Layar On" to "eye", "Matikan" to "close", "No Calls" to "nocall")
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
            c.translate(extra, 0f)
            bars(c, 1248, audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            icon(c, "light", 390, 748, 30); icon(c, "music", 1278, 748, 30)
            c.translate(-extra, 0f)
            pressed?.let { p.color = 0x33FFFFFF; c.drawRoundRect(it, 20f, 20f, p) }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val x = (e.x - ox) / k
            val y = (e.y - oy) / k
            val up = e.action == MotionEvent.ACTION_UP
            val hit = hits.firstOrNull { it.first.contains(x, y) }
            pressed = if (up || e.action == MotionEvent.ACTION_CANCEL) null else hit?.first
            val level = ((720 - y) / 160).coerceIn(0f, 1f)
            val slider = y in 555f..735f && (x in 355f..440f || x in 1225f + extra..1294f + extra)
            if (slider && x > 800f) audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).toInt(), 0)
            else if (slider) {
                light = level
                if (up) adb("settings put system screen_brightness ${(level * 255).toInt().coerceAtLeast(5)}")
            } else if (up) {
                if (hit != null) { SeSound.tap(); hit.second() } else if (x in 470f..1200f + extra && y > 140) close()
            }
            invalidate()
            return true
        }
    }
}
