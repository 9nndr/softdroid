package id.web.azx.softdroid.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Isi satu baris; kalau tidak muat, bergeser maju mundur supaya terbaca semua. */
@Composable
fun PingPong(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var over by remember { mutableIntStateOf(0) }
    val x = remember { Animatable(0f) }
    LaunchedEffect(over) {
        x.snapTo(0f)
        if (over > 0) while (true) {
            val spec = tween<Float>(over * 20 + 600, easing = LinearEasing)
            delay(1200); x.animateTo(-over.toFloat(), spec)
            delay(1200); x.animateTo(0f, spec)
        }
    }
    Box(modifier.clipToBounds().layout { measurable, c ->
        val p = measurable.measure(c.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val w = p.width.coerceIn(c.minWidth, c.maxWidth)
        over = maxOf(0, p.width - w)
        layout(w, p.height) { p.place(x.value.roundToInt(), 0) }
    }) { content() }
}
