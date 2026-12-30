package id.web.azx.softdroid.ui

import id.web.azx.softdroid.core.tr
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.shape.CutCornerShape
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val Glow = Color(0xFFFF0A2F)

internal fun seIcon(name: String): ImageVector = Icons.Rounded.run {
    when (name) {
        "back" -> ChevronLeft; "home" -> Home; "vibrate" -> Vibration; "snow" -> AcUnit; "temp" -> Thermostat; "bolt" -> Bolt; "info" -> Info; "leaf" -> Eco
        "gauge" -> Speed; "rocket" -> RocketLaunch; "ram" -> Memory; "game" -> SportsEsports
        "dnd" -> DoNotDisturbOn; "reload" -> Autorenew; "add" -> Add; "play" -> PlayArrow
        "minus" -> Remove; "square" -> Fullscreen; "gear" -> Settings; "down" -> KeyboardArrowDown
        "cube" -> Widgets; "clean" -> CleaningServices; "shot" -> Screenshot; "video" -> Videocam
        "touch" -> TouchApp; "pie" -> BarChart; "fan" -> WindPower; "bypass" -> ElectricBolt
        "rotate" -> ScreenRotation; "target" -> GpsFixed; "eye" -> Visibility; "nocall" -> PhoneDisabled
        "music" -> VolumeUp; "light" -> LightMode; "mute" -> VolumeOff; "timer" -> Timer; else -> Close
    }
}

/** Ikon Compose sebagai Path Android, untuk panel melayang. */
internal fun vectorPath(v: ImageVector) = android.graphics.Path().apply {
    v.root.forEach { n -> if (n is VectorPath) addPath(PathParser().addPathNodes(n.pathData).toPath().asAndroidPath()) }
}

@Composable
internal fun Modifier.press(enabled: Boolean = true, sound: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) .93f else 1f, spring(.45f, 600f), label = "tekan")
    val ring = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    return graphicsLayer { scaleX = s; scaleY = s }.drawWithContent {
        drawContent()
        val u = ring.value
        if (u < 1f) drawCircle(Color.White.copy((1 - u) * .5f), 1f + size.maxDimension * .6f * u, style = Stroke(1f + 5f * (1 - u)))
    }.clickable(source, null, enabled) {
        if (sound) SeSound.tap()
        scope.launch { ring.snapTo(0f); ring.animateTo(1f, tween(450)) }
        onClick()
    }
}

internal fun Modifier.slideIn(t: Float, dx: Float, dy: Float) = graphicsLayer {
    translationX = dx.dp.toPx() * (1 - t); translationY = dy.dp.toPx() * (1 - t); alpha = t.coerceIn(0f, 1f)
}

/** Sekuens peluncuran: gelombang kejut, garis kecepatan, dan progres. */
@Composable
internal fun LaunchOverlay(icon: ImageBitmap?, name: String, steps: List<String>, cancel: () -> Unit, progress: () -> Float) {
    val t = progress()
    Box(Modifier.fillMaxSize().background(Color(0xF508050A))
        .clickable(remember { MutableInteractionSource() }, null) {}, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 1672f
            val c = Offset(center.x, center.y - 90 * u)
            for (i in 0 until 40) rotate(i * 9f, c) {
                val d = (t * 4 + i * .37f) % 1f
                drawLine(Glow.copy(d * .7f), Offset(c.x + (200 + d * 600) * u, c.y), Offset(c.x + (240 + d * 800) * u, c.y), 3 * u)
            }
            for (k in 0..2) {
                val r = (t * 2 + k / 3f) % 1f
                drawCircle(Glow.copy((1 - r) * .6f), (130 + r * 420) * u, c, style = Stroke(4 * u))
            }
            drawArc(Glow, -90f, 360 * t, false, Offset(c.x - 130 * u, c.y - 130 * u), Size(260 * u, 260 * u),
                style = Stroke(12 * u, cap = StrokeCap.Round))
        }
        val zoom = .5f + .5f * FastOutSlowInEasing.transform((t * 3).coerceAtMost(1f))
        icon?.let { Image(it, null, Modifier.offset(y = (-90).dp).size(170.dp).graphicsLayer { scaleX = zoom; scaleY = zoom }) }
        Column(Modifier.offset(y = 160.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, color = Color.White, fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Black)
            Text(steps[(t * steps.size).toInt().coerceIn(0, steps.lastIndex)] + "  ${(t * 100).toInt()}%",
                color = Color(0xFF9A969F), fontSize = 26.sp, lineHeight = 36.sp)
        }
        Text(tr("Batal"), Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).press { cancel() }
            .border(2.dp, Glow, CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)).padding(horizontal = 64.dp, vertical = 12.dp),
            color = Color.White, fontSize = 28.sp)
    }
}
