package id.web.azx.softdroid.ui

import id.web.azx.softdroid.core.tr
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.sin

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
                .setContentTitle(tr("SoftEngine aktif")).setContentText(tr("Ketuk untuk memunculkan lagi garis panel"))
                .setContentIntent(action("show", 1)).setOngoing(true)
                .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, tr("Matikan"), action("stop", 2)).build())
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
            sample()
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
        undo.values.forEach { adb(it) }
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
        wm.addView(v, place(false))
        panel = v
        handle?.visibility = View.GONE
    }

    private fun place(mini: Boolean) = params(-2, -2).apply {
        gravity = if (mini) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.START or Gravity.CENTER_VERTICAL
        flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    }

    private val undo = HashMap<String, String>()
    private val temps = ArrayDeque<Float>()
    private var limit = 42
    private var before = -1

    private fun sw(key: String, enable: String, disable: String) {
        toggle(key, enable, disable)
        if (key in on) undo[key] = disable else undo.remove(key)
    }

    private fun setMode(i: Int) {
        if (adb("cmd game mode ${MODES[i].second} $pkg")) { mode = i; SeSound.mode(i) }
    }

    private fun temp() = (registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f

    /** Dipanggil tiap 3 detik: riwayat suhu 1 menit dan pendingin otomatis. */
    private fun sample() {
        val now = temp()
        temps.addLast(now); if (temps.size > 20) temps.removeFirst()
        if ("cool" !in on || !Adb.isConnected()) return
        if (now >= limit && mode != 0) { before = mode; setMode(0) }
        else if (before >= 0 && now < limit - 2) { setMode(before); before = -1 }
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

    /** Pegas sederhana; di luar inner class karena Kotlin melarang nested class di dalamnya. */
    private class Spring(var v: Float) { var vel = 0f }

    /** Panel SoftEngine: sidebar + halaman, atau bar mini. Koordinat mengikuti mockup. */
    private inner class Panel : View(this@GamePanel) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val hits = mutableListOf<Pair<RectF, () -> Unit>>()
        private val logo = BitmapFactory.decodeResource(resources, R.drawable.logo_softengine)
        private val paths = HashMap<String, Path>()
        private val ease = HashMap<String, Float>()
        private var tab = 0
        private var mini = false
        private var drawer = true
        private var s = 0f
        private var k = 1f
        private var born = SystemClock.uptimeMillis()
        private var down: RectF? = null

        private val springs = HashMap<String, Spring>()
        private val reduce = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        private val blend = android.animation.ArgbEvaluator()
        private var dt = 0f
        private var last = 0L
        private var moving = false
        private var dir = 1
        private var seen = mode
        private var boostAt = 0L
        private var drag = false
        private var tall = true

        /** Pegas berbasis waktu: mulus di refresh rate berapa pun. */
        private fun spring(key: String, to: Float, from: Float = to, stiff: Float = 420f, damp: Float = .85f): Float {
            val a = springs.getOrPut(key) { Spring(from) }
            val friction = 2 * damp * sqrt(stiff)
            var left = dt
            while (left > 0) {
                val h = min(left, .008f)
                a.vel += (stiff * (to - a.v) - friction * a.vel) * h
                a.v += a.vel * h
                left -= h
            }
            if (reduce || abs(to - a.v) < .002f && abs(a.vel) < .02f) { a.v = to; a.vel = 0f } else moving = true
            return a.v
        }

        private fun mix(from: Int, to: Int, f: Float) = blend.evaluate(f.coerceIn(0f, 1f), from, to) as Int

        private fun go(i: Int) {
            if (i == tab) return
            dir = if (i > tab) 1 else -1
            tab = i; pageAt = SystemClock.uptimeMillis()
            springs.keys.removeAll { it.startsWith("#") }
        }

        private fun press(c: Canvas, l: Float, y: Float, r: Float, b: Float) {
            val v = spring("p${l.toInt()}_${y.toInt()}", if (down == RectF(l, y, r, b)) .96f else 1f, stiff = 900f, damp = .6f)
            c.save(); c.scale(v, v, (l + r) / 2, (y + b) / 2)
        }

        fun slideTo(to: Float, end: () -> Unit = {}) {
            android.animation.ValueAnimator.ofFloat(s, to).apply {
                duration = if (to > s) 420L else 200L
                interpolator = if (to > s) android.view.animation.PathInterpolator(.05f, .7f, .1f, 1f)
                    else android.view.animation.PathInterpolator(.3f, 0f, .8f, .15f)
                addUpdateListener { s = it.animatedValue as Float; invalidate() }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) = end()
                })
            }.start()
        }

        override fun onAttachedToWindow() { super.onAttachedToWindow(); slideTo(1f) }

        override fun onMeasure(w: Int, h: Int) {
            val m = resources.displayMetrics
            k = minOf(m.heightPixels * .94f / 524, m.widthPixels * .9f / 554)
            val dw = if (mini) 484 else 554
            val dh = if (mini) (if (tall) 172 else 72) else 524
            setMeasuredDimension((dw * k).toInt(), (dh * k).toInt())
        }

        private fun minimize(v: Boolean) = slideTo(0f) {
            mini = v; pageAt = SystemClock.uptimeMillis()
            wm.updateViewLayout(this, place(v)); requestLayout(); slideTo(1f)
        }

        private fun text(c: Canvas, t: String, x: Float, y: Float, size: Float, color: Int = WHITE, center: Boolean = false) {
            p.style = Paint.Style.FILL; p.color = color; p.textSize = size
            p.typeface = if (color == GREY) Typeface.DEFAULT else Typeface.create("sans-serif-medium", Typeface.NORMAL)
            p.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
            c.drawText(t, x, y, p)
        }

        private fun icon(c: Canvas, name: String, cx: Float, cy: Float, size: Float, color: Int = WHITE) {
            c.save(); c.translate(cx - size / 2, cy - size / 2); c.scale(size / 24, size / 24)
            p.style = Paint.Style.FILL; p.color = color
            c.drawPath(paths.getOrPut(name) { vectorPath(seIcon(name)) }, p); c.restore()
        }

        private fun line(c: Canvas, path: Path, color: Int, w: Float) {
            p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = color; c.drawPath(path, p)
        }

        private var pageAt = born
        private var activeUntil = born + 800

        private fun shade(y0: Float, y1: Float, a: Int, b: Int) {
            p.style = Paint.Style.FILL; p.color = WHITE
            p.shader = LinearGradient(0f, y0, 0f, y1, a, b, Shader.TileMode.CLAMP)
        }

        private fun shape(vararg v: Float) = Path().apply {
            moveTo(v[0], v[1]); for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1]); close()
        }

        private fun frame(c: Canvas, l: Float, y: Float, r: Float, b: Float) {
            val n = 20f
            val path = shape(l + n, y, r - n, y, r, y + n, r, b - n, r - n, b, l + n, b, l, b - n, l, y + n)
            line(c, path, 0x20FF0A2F, 7f)
            shade(y, b, 0xF5140A0E.toInt(), 0xF5080607.toInt()); c.drawPath(path, p); p.shader = null
            line(c, path, 0x8CFF1438.toInt(), 1.2f)
            val e = minOf(34f, (b - y) * .3f)
            p.style = Paint.Style.FILL; p.color = RED
            c.drawPath(shape(r - e - n, y, r - n, y, r, y + n, r, y + n + e, r - 4, y + n + e - 5, r - 4, y + n + 2, r - n - 2, y + 4, r - e - n + 5, y + 4), p)
            c.drawPath(shape(l + e + n, b, l + n, b, l, b - n, l, b - n - e, l + 4, b - n - e + 5, l + 4, b - n - 2, l + n + 2, b - 4, l + e + n - 5, b - 4), p)
        }

        private fun card(c: Canvas, l: Float, y: Float, r: Float, b: Float, active: Boolean, tap: (() -> Unit)? = null) {
            val box = RectF(l, y, r, b)
            val a = spring("#${l.toInt()}_${y.toInt()}", if (active) 1f else 0f)
            p.style = Paint.Style.FILL; p.color = mix(0xFF161216.toInt(), 0xFF2C0910.toInt(), a)
            c.drawRoundRect(box, 8f, 8f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = mix(0x22FFFFFF, 0xCCFF1438.toInt(), a)
            c.drawRoundRect(box, 8f, 8f, p); p.style = Paint.Style.FILL
            if (down == box) { p.color = 0x1FFFFFFF; c.drawRoundRect(box, 8f, 8f, p) }
            tap?.let { hits.add(box to it) }
        }

        private fun row(c: Canvas, y: Float, ic: String, title: String, sub: String, key: String, checked: Boolean, tap: () -> Unit) {
            press(c, 146f, y, 526f, y + 60)
            card(c, 146f, y, 526f, y + 60, checked, tap)
            icon(c, ic, 176f, y + 30, 27f, RED)
            text(c, title, 204f, y + 27, 16f); text(c, sub, 204f, y + 45, 12f, GREY)
            val a = spring(key, if (checked) 1f else 0f, stiff = 520f, damp = .72f)
            val stretch = min(abs(springs[key]!!.vel) * 1.1f, 9f)
            p.style = Paint.Style.FILL; p.color = mix(0xFF4A454D.toInt(), RED, a)
            c.drawRoundRect(457f, y + 18, 513f, y + 42, 12f, 12f, p)
            val x = 469 + 32 * a.coerceIn(0f, 1f)
            p.color = WHITE
            c.drawRoundRect((x - 10 - stretch / 2).coerceAtLeast(459f), y + 20, (x + 10 + stretch / 2).coerceAtMost(511f), y + 40, 10f, 10f, p)
            c.restore()
        }

        private fun ring(c: Canvas, key: String, x: Float, y: Float, r: Float, target: Float, max: Float, unit: String, label: String) {
            val box = RectF(x - r, y - r, x + r, y + r)
            val shown = spring(key, target, 0f, stiff = 90f, damp = 1f)
            p.style = Paint.Style.STROKE; p.strokeWidth = 6f; p.color = 0xFF2A2126.toInt(); c.drawOval(box, p)
            p.strokeCap = Paint.Cap.ROUND; p.color = RED; c.drawArc(box, -90f, 360 * (shown / max).coerceIn(0f, 1f), false, p)
            p.strokeCap = Paint.Cap.BUTT; p.style = Paint.Style.FILL
            text(c, "${shown.roundToInt()}$unit", x, y + 6, r * .54f, center = true); text(c, label, x, y + r * .5f, 13f, GREY, true)
        }

        private fun button(c: Canvas, l: Float, y: Float, w: Float, ic: String, a: String, b: String, active: Boolean, tap: () -> Unit) {
            press(c, l, y, l + w, y + 84)
            card(c, l, y, l + w, y + 84, active, tap)
            icon(c, ic, l + w / 2, y + 28, 28f)
            text(c, a, l + w / 2, y + 58, 12f, center = true); text(c, b, l + w / 2, y + 73, 12f, center = true)
            c.restore()
        }

        private fun wide(c: Canvas, y: Float, label: String, tap: () -> Unit) {
            card(c, 180f, y, 492f, y + 44, true, tap); text(c, label, 336f, y + 27, 14f, center = true)
        }

        private fun readRam(): Int {
            val m = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            return (100 - m.availMem * 100 / m.totalMem).toInt()
        }

        /** Kecepatan clock CPU terhadap maksimum (bukan beban CPU). */
        private fun readCpu(): Int {
            val max = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
                runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toFloat() / 1_000_000f }.getOrNull()
            }.maxOrNull() ?: return 0
            return ((cpuGhz() ?: 0f) / max * 100).toInt()
        }

        private var statAt = 0L
        private var heat = 0f
        private var ram = 0
        private var cpu = 0
        private fun temp() = heat
        private fun ramPct() = ram
        private fun cpuPct() = cpu

        private fun flip(key: String) { if (!on.add(key)) on.remove(key) }

        override fun onDraw(c: Canvas) {
            val t = (SystemClock.uptimeMillis() - born) / 1000f
            hits.clear()
            c.scale(k, k); c.translate(4f, 4f)
            val now = SystemClock.uptimeMillis()
            if (now - statAt >= 1000) { statAt = now; heat = this@GamePanel.temp(); ram = readRam(); cpu = readCpu() }
            dt = min((now - last) / 1000f, .032f); last = now; moving = false
            if (seen != mode) { seen = mode; springs["mt"] = Spring(0f); if (mode == 2) boostAt = now }
            val saved = c.save()
            if (mini) drawMini(c, t) else drawFull(c, t)
            c.restoreToCount(saved)
            if (isAttachedToWindow) if (moving || now < activeUntil) postInvalidateOnAnimation() else postInvalidateDelayed(1000L)
        }

        private fun drawMini(c: Canvas, t: Float) {
            c.translate(0f, -180 * (1 - s))
            frame(c, 0f, 0f, 476f, 62f)
            c.drawBitmap(logo, null, RectF(20f, 8f, 70f, 54f), p); hits.add(RectF(0f, 0f, 80f, 62f) to { close() })
            text(c, "${refresh()} Hz", 92f, 39f, 20f)
            text(c, "${cpuPct()}% CPU", 186f, 39f, 20f, RED)
            text(c, "${temp().toInt()}°C", 318f, 39f, 20f)
            val d = spring("dr", if (drawer) 1f else 0f)
            c.save(); c.rotate(180 * d, 440f, 31f); icon(c, "down", 440f, 31f, 34f, RED); c.restore()
            hits.add(RectF(400f, 0f, 476f, 62f) to { drawer = !drawer })
            icon(c, "square", 390f, 31f, 22f); hits.add(RectF(368f, 0f, 399f, 62f) to { minimize(false) })
            if (tall != d > .02f) { tall = d > .02f; post { requestLayout() } }
            if (d <= .02f) return
            c.clipRect(0f, 64f, 480f, 170f); c.translate(0f, -104 * (1 - d.coerceAtMost(1f)))
            frame(c, 24f, 68f, 452f, 164f)
            button(c, 34f, 74f, 98f, "rocket", "Mode", "Performa", mode == 2) { setMode(if (mode == 2) 1 else 2) }
            button(c, 137f, 74f, 98f, "snow", "Pendingin", "", "cool" in on) { flip("cool") }
            button(c, 240f, 74f, 98f, "dnd", "Jangan", "Ganggu", "DND" in on) { dnd() }
            button(c, 343f, 74f, 98f, "gear", "Pengaturan", "", false) { go(4); minimize(false) }
        }

        private fun dnd() {
            sw("DND", "cmd notification set_dnd priority", "cmd notification set_dnd off")
            if ("DND" !in on) { on.remove("Calls"); undo.remove("Calls") }
        }

        private fun drawFull(c: Canvas, t: Float) {
            c.translate(-130 * (1 - min(1f, s * 2.2f)), 0f)
            if (s < 1) c.clipRect(-10f, -10f, 124 + 440 * ((s - .25f) / .75f).coerceIn(0f, 1f), 530f)
            frame(c, 0f, 0f, 120f, 516f); frame(c, 126f, 4f, 546f, 512f)
            c.drawBitmap(logo, null, RectF(27f, 22f, 93f, 83f), p)
            val sel = spring("nav", 112f + tab * 78, stiff = 480f, damp = .8f)
            card(c, 6f, sel, 114f, sel + 72, true)
            p.style = Paint.Style.FILL; p.color = RED; c.drawRect(2f, sel + 12, 7f, sel + 60, p)
            listOf("game" to "Soft Engine", "gauge" to "Performa", "fan" to "Pendingin", "dnd" to "Jangan Ganggu", "gear" to "Pengaturan")
                .forEachIndexed { i, (ic, name) ->
                    val y = 112f + i * 78
                    val col = if (i == tab) WHITE else GREY
                    icon(c, ic, 60f, y + 26, 28f, col); text(c, name, 60f, y + 57, if (i == 3) 11f else 13f, col, true)
                    hits.add(RectF(0f, y, 120f, y + 72) to { go(i) })
                }
            c.drawBitmap(logo, null, RectF(146f, 18f, 186f, 55f), p)
            text(c, "Soft Engine", 194f, 43f, 20f)
            p.style = Paint.Style.FILL; p.color = 0x40FF0A2F; c.drawRect(146f, 61f, 526f, 62f, p)
            icon(c, "minus", 514f, 36f, 24f); hits.add(RectF(490f, 14f, 540f, 60f) to { minimize(true) })
            if (tab == 0) {
                val m = spring("mt", 1f)
                text(c, "Mode ${MODES[mode].first}", 418f, 41f + 10 * (1 - m), 14f, ((m.coerceIn(0f, 1f) * 255).toInt() shl 24) or 0xFFFFFF, true); icon(c, "down", 478f, 37f, 18f); hits.add(RectF(356f, 14f, 488f, 60f) to { setMode((mode + 1) % 3) })
            } else {
                icon(c, "home", 478f, 36f, 24f); hits.add(RectF(448f, 14f, 490f, 60f) to { go(0) })
            }
            c.clipRect(128f, 63f, 544f, 508f)
            val q = if (reduce) 1f else ((SystemClock.uptimeMillis() - pageAt) / 240f).coerceIn(0f, 1f)
            val shownPage = 1 - (1 - q) * (1 - q) * (1 - q)
            if (q < 1) { moving = true; c.saveLayerAlpha(128f, 63f, 544f, 508f, (255 * shownPage).toInt()); c.translate(0f, 18f * dir * (1 - shownPage)) }
            val now = temp()
            val heading = { a: String, b: String -> text(c, a, 146f, 88f, 18f); text(c, b, 146f, 110f, 13f, GREY) }
            when (tab) {
                0 -> {
                    ring(c, "#hz", 204f, 128f, 54f, refresh().toFloat(), 144f, "", "Hz")
                    val cpu = cpuPct()
                    ring(c, "#cpu", 340f, 128f, 54f, cpu.toFloat(), 100f, "%", "CPU")
                    val u = (SystemClock.uptimeMillis() - boostAt) / 650f
                    if (u < 1) {
                        moving = true; p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = (((1 - u) * 150).toInt() shl 24) or 0xFF0A2F
                        for (x in listOf(204f, 340f)) c.drawCircle(x, 128f, 54 + 12 * u, p)
                        p.style = Paint.Style.FILL
                    }
                    p.color = 0x22FFFFFF; c.drawRect(405f, 80f, 406f, 182f, p); c.drawRect(418f, 133f, 522f, 134f, p)
                    icon(c, "temp", 432f, 104f, 30f); text(c, "${now.toInt()}°C", 456f, 102f, 17f); text(c, "Suhu", 456f, 119f, 12f, GREY)
                    icon(c, "ram", 432f, 160f, 30f); text(c, "${ramPct()}%", 456f, 158f, 17f); text(c, "RAM", 456f, 175f, 12f, GREY)
                    row(c, 200f, "bolt", "Mode Performa", "Maksimalkan performa game", "m", mode == 2) { setMode(if (mode == 2) 1 else 2) }
                    row(c, 268f, "fan", "Pendingin Cerdas", "Jaga suhu perangkat", "c", "cool" in on) { flip("cool") }
                    row(c, 336f, "dnd", "Jangan Ganggu", "Blokir notifikasi selama game", "d", "DND" in on) { dnd() }
                    button(c, 146f, 410f, 90f, "shot", "Screenshot", "", false) { act("Screenshot") }
                    button(c, 243f, 410f, 90f, "video", "Rekam", "Layar", recording) { act("Screen Record") }
                    button(c, 340f, 410f, 90f, "vibrate", "Getar", "", "Getar" in on) {
                        sw("Getar", "cmd audio set-ringer-mode VIBRATE", "cmd audio set-ringer-mode NORMAL") }
                    button(c, 437f, 410f, 89f, "light", "Kecerahan", "Adaptif", "Auto" in on) {
                        toggle("Auto", "settings put system screen_brightness_mode 1", "settings put system screen_brightness_mode 0") }
                }
                1 -> {
                    heading("Mode Performa", "Pilih mode sesuai kebutuhan game kamu")
                    val modes = listOf(Triple("rocket", "Performa", 2), Triple("gauge", "Seimbang", 1), Triple("leaf", "Hemat Daya", 0))
                    modes.forEachIndexed { i, (_, _, m) -> card(c, 146f + i * 129, 126f, 268f + i * 129, 232f, false) { setMode(m) } }
                    val sx = spring("sel", 146f + (2 - mode) * 129, stiff = 380f, damp = .8f)
                    p.color = 0xFF2C0910.toInt(); c.drawRoundRect(sx, 126f, sx + 122, 232f, 8f, 8f, p)
                    p.style = Paint.Style.STROKE; p.color = RED; p.strokeWidth = 1.5f; c.drawRoundRect(sx, 126f, sx + 122, 232f, 8f, 8f, p); p.style = Paint.Style.FILL
                    modes.forEachIndexed { i, (ic, name, m) ->
                        val x = 207f + i * 129
                        icon(c, ic, x, 163f, 36f, if (mode == m) RED else GREY); text(c, name, x, 213f, 14f, center = true)
                    }
                    row(c, 260f, "target", "Frame Rate Stabilizer", "Kunci refresh rate ${refresh()} Hz", "f", "FRS" in on) {
                        sw("FRS", "settings put system min_refresh_rate ${refresh()}", "settings delete system min_refresh_rate") }
                    row(c, 328f, "cube", "Optimasi GPU", "Render 80% (Android 13+)", "g", "GPU" in on) {
                        sw("GPU", "cmd game set --downscale 0.8 $pkg", "cmd game reset $pkg") }
                    wide(c, 430f, "Reset Pengaturan") { reset() }
                }
                2 -> {
                    heading("Pendingin Cerdas", "Turun ke mode Hemat saat perangkat panas")
                    ring(c, "#t", 218f, 220f, 70f, now, 55f, "°C", "Suhu saat ini")
                    card(c, 306f, 132f, 526f, 306f, false)
                    text(c, "Grafik suhu, 1 menit", 318f, 154f, 13f)
                    for (v in listOf(50, 40, 30)) text(c, "$v°", 314f, 290 - (v - 25) * 4.2f, 10f, GREY)
                    val graph = Path()
                    temps.forEachIndexed { i, v ->
                        val x = 338f + i * 9.4f
                        val y = 290 - (v.coerceIn(25f, 55f) - 25) * 4.2f
                        if (i == 0) graph.moveTo(x, y) else graph.lineTo(x, y)
                    }
                    if (temps.isNotEmpty()) {
                        val area = Path(graph).apply { lineTo(338f + (temps.size - 1) * 9.4f, 290f); lineTo(338f, 290f); close() }
                        shade(170f, 290f, 0x77FF0A2F, 0); c.drawPath(area, p); p.shader = null
                    }
                    val pm = PathMeasure(graph, false)
                    val end = pm.length * spring("#g", 1f, 0f, stiff = 40f, damp = 1f).coerceIn(0f, 1f)
                    val part = Path().also { pm.getSegment(0f, end, it, true) }
                    line(c, part, 0x44FF0A2F, 8f); line(c, part, RED, 2f)
                    val dot = FloatArray(2)
                    if (pm.getPosTan(end, dot, null)) { p.style = Paint.Style.FILL; p.color = WHITE; c.drawCircle(dot[0], dot[1], 3f, p) }
                    row(c, 320f, "snow", "Mode Pendingin", if ("cool" in on) "Aktif" else "Nonaktif", "c", "cool" in on) { flip("cool") }
                    card(c, 146f, 390f, 526f, 450f, false)
                    text(c, "Batas suhu $limit°C", 160f, 425f, 14f)
                    val x = 320 + (limit - 38) * 23f
                    p.style = Paint.Style.FILL; p.color = 0xFF4A454D.toInt(); c.drawRoundRect(320f, 417f, 504f, 423f, 3f, 3f, p)
                    p.color = RED; c.drawRoundRect(320f, 417f, x, 423f, 3f, 3f, p)
                    val th = spring("th", if (drag) 13f else 9f, stiff = 600f, damp = .7f)
                    p.color = 0x40FF0A2F; c.drawCircle(x, 420f, th + 6, p); p.color = 0xFFFF8090.toInt(); c.drawCircle(x, 420f, th, p)
                    text(c, "Bekerja otomatis selama SoftEngine aktif", 336f, 482f, 12f, GREY, true)
                }
                3 -> {
                    heading("Jangan Ganggu", "Blokir notifikasi saat bermain game")
                    row(c, 132f, "dnd", "Aktifkan Jangan Ganggu", "Hanya notifikasi prioritas", "d", "DND" in on) { dnd() }
                    row(c, 222f, "mute", "Sembunyikan heads-up", "Tanpa pop-up di atas game", "h", "HeadsUp" in on) {
                        sw("HeadsUp", "settings put global heads_up_notifications_enabled 0", "settings put global heads_up_notifications_enabled 1") }
                    row(c, 290f, "nocall", "Blokir panggilan masuk", "Hanya alarm yang berbunyi", "n", "Calls" in on) {
                        sw("Calls", "cmd notification set_dnd alarms", "cmd notification set_dnd " + if ("DND" in on) "priority" else "off") }
                }
                else -> {
                    heading("Pengaturan", "Sesuaikan pengalaman game kamu")
                    row(c, 132f, "target", "Crosshair", "Titik bidik di tengah layar", "x", "Crosshair" in on) { act("Crosshair") }
                    row(c, 200f, "music", "Suara panel", "Efek suara SoftEngine", "s", SeSound.on) {
                        SeSound.on = !SeSound.on
                        getSharedPreferences("softengine", Context.MODE_PRIVATE).edit().putBoolean("snd", SeSound.on).apply() }
                    text(c, "${Build.MANUFACTURER} ${Build.MODEL}", 146f, 298f, 15f)
                    text(c, "Android ${Build.VERSION.RELEASE}, RAM terpakai ${ramPct()}%", 146f, 319f, 12f, GREY)
                    wide(c, 340f, "Buka SoftDroid") { act("Pengaturan") }
                    wide(c, 392f, "Kembalikan Default") { reset() }
                    wide(c, 444f, "Matikan SoftEngine") { act("Matikan") }
                }
            }
        }

        private fun reset() {
            undo.values.forEach { adb(it) }
            undo.clear(); on.removeAll(setOf("DND", "Calls", "HeadsUp", "FRS", "GPU", "Getar", "cool"))
            limit = 42; before = -1; setMode(1)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_OUTSIDE) { if (!mini) close(); return true }
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) drag = false
            val x = e.x / k - 4
            val y = e.y / k - 4
            if (!mini && tab == 2 && y in 392f..450f && x in 305f..520f) {
                limit = (38 + (x - 320) / 23f + .5f).toInt().coerceIn(38, 46)
                down = null; drag = e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE
                activeUntil = SystemClock.uptimeMillis() + 800; invalidate(); return true
            }
            activeUntil = SystemClock.uptimeMillis() + 800
            val hit = hits.lastOrNull { it.first.contains(x, y) }
            when (e.action) {
                MotionEvent.ACTION_DOWN -> down = hit?.first
                MotionEvent.ACTION_UP -> { down = null; hit?.let { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); SeSound.tap(); it.second() } }
                MotionEvent.ACTION_CANCEL -> down = null
            }
            invalidate()
            return true
        }
    }
}
