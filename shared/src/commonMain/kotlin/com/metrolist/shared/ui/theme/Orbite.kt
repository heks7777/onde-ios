package com.metrolist.shared.ui.theme

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.metrolist.shared.equalizer.AudioSpectrumMeter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.jetbrains.compose.resources.imageResource
import com.metrolist.shared.generated.resources.orbite_bubbles
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.orbite_gims
import org.jetbrains.compose.resources.painterResource

private val peach = Color(0xFFFFC1B5)
private val ink = Color(0xFF122059)
private val blue = Color(0xFF203BC2)
val orbitSky = Brush.verticalGradient(listOf(Color(0xFF677AF0), Color(0xFF3854E3), Color(0xFF1533C7), Color(0xFF3656EA)))
val orbitPalette = darkColorScheme(
    primary = peach, onPrimary = ink, primaryContainer = Color(0xFF536DEC), onPrimaryContainer = Color.White,
    secondary = Color(0xFFDFE5FF), onSecondary = ink, secondaryContainer = Color(0xFF5168DE),
    onSecondaryContainer = Color.White, tertiary = peach, onTertiary = ink,
    background = blue, onBackground = Color.White, surface = blue, onSurface = Color.White,
    surfaceVariant = Color(0xFF405AD9), onSurfaceVariant = Color(0xFFE6EBFF),
    surfaceContainerLowest = Color(0xFF142A9D), surfaceContainerLow = Color(0xFF2944C9),
    surfaceContainer = Color(0xFF374FD0), surfaceContainerHigh = Color(0xFF4862DB),
    surfaceContainerHighest = Color(0xFF536EE5), outline = Color(0xFFA9B8FF),
    outlineVariant = Color(0xFF7186EF), surfaceTint = Color(0xFF99ACFF),
)

@Composable
fun OrbitMark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(46.dp, 32.dp).rotate(-24f)) {
            repeat(3) { i ->
                val w = size.width * (0.92f - i * .2f)
                val h = w * .42f
                drawOval(Color.White, Offset(center.x-w/2, center.y-h/2), Size(w,h), style = Stroke(1.3.dp.toPx()))
            }
        }
        Text("onde", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = (-1).sp)
    }
}

@Composable
fun OrbitFeature(play: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        OrbitMark()
        Spacer(Modifier.height(18.dp))
        val shape = RoundedCornerShape(24.dp)
        Box(Modifier.fillMaxWidth().aspectRatio(1.65f).clip(shape).border(1.dp, Color.White.copy(.4f), shape).clickable(onClick = play)) {
            Image(painterResource(Res.drawable.orbite_gims), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xA811259F)))))
            Text("GIMS", Modifier.align(Alignment.BottomStart).padding(18.dp), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 39.sp)
            Box(Modifier.align(Alignment.BottomEnd).padding(18.dp).size(50.dp).background(Color.White.copy(.26f), CircleShape).border(1.dp, Color.White.copy(.75f), CircleShape), contentAlignment = Alignment.Center) {
                Text("▶", color = Color.White, fontSize = 21.sp)
            }
        }
    }
}

@Composable
private fun rememberSpectrum(playing: Boolean): State<FloatArray> {
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val enabled = playing && resumed
    val frame = remember(enabled) { mutableStateOf(FloatArray(8)) }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        val pulse = OrbitPulse()
        AudioSpectrumMeter.addConsumer()
        try {
            while (true) {
                val bands = withContext(Dispatchers.Default) { pulse.sample(AudioSpectrumMeter.levels()) }
                frame.value = bands
                delay(40)
            }
        } finally {
            AudioSpectrumMeter.removeConsumer()
        }
    }
    return frame
}

@Composable
fun OrbitStage(playing: Boolean, backdrop: Boolean = false, art: @Composable () -> Unit = {}) {
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val active = playing && resumed
    val spectrum = rememberSpectrum(active)
    val cloud = remember { BubbleCloud() }
    val clock = remember { mutableFloatStateOf(0f) }
    val texture = imageResource(Res.drawable.orbite_bubbles)
    val mask = remember { Path().apply { addOval(Rect(-100f, -100f, 100f, 100f)) } }
    val glint = remember {
        Brush.radialGradient(
            0f to Color.White, .38f to Color(0x90FFEC99), 1f to Color(0x00FF72C0),
            center = Offset(-55f, -81f), radius = 32f,
        )
    }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var previous = withFrameNanos { it }
        var consumed: FloatArray? = null
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - previous) / 1e9f).coerceIn(0f, .05f)
                previous = now
                val bands = spectrum.value
                cloud.step(dt, if (bands !== consumed) bands[7] else 0f, bands[0])
                consumed = bands
                clock.floatValue = cloud.time
            }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!backdrop) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension * .5f
                drawCircle(Brush.radialGradient(
                    listOf(Color(0xFF15194E), Color(0xCB4A41B7), Color(0x007785FF)),
                    radius = r,
                ), r)
            }
            Box(Modifier.fillMaxSize(.345f).graphicsLayer {
                scaleX = 1f + cloud.bass * .14f
                scaleY = scaleX
                rotationZ = 4f * sin(clock.floatValue)
            }.clip(CircleShape)) { art() }
        }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * .44f
            val now = clock.floatValue
            for (b in cloud.drops) {
                val pos = center + Offset(b.x * r, b.y * r)
                val tint = if (b.index % 2 == 0) peach else Color(0xFF9DFFFA)
                if (b.spray > 0f && b.spray < 1f) {
                    val fade = 1f - b.spray
                    val reach = r * (.045f + b.spray * .16f)
                    drawCircle(tint, reach, pos, alpha = fade * .78f, style = Stroke(r * .008f))
                    repeat(5) { j ->
                        val a = b.theta + j * 1.256637f
                        drawCircle(Color.White, r * .014f * fade,
                            pos + Offset(cos(a), sin(a)) * (reach * 1.13f), alpha = fade)
                    }
                }
                if (b.radius < .003f) continue
                val k = r * b.radius / 100f
                val large = b.index % 2 == 1
                withTransform({
                    translate(pos.x, pos.y)
                    rotate(7.5f * sin(now + b.theta), Offset.Zero)
                    scale(k, k, Offset.Zero)
                }) {
                    clipPath(mask) {
                        drawImage(
                            image = texture,
                            srcOffset = if (large) IntOffset(63, 384) else IntOffset(721, 67),
                            srcSize = if (large) IntSize(742, 728) else IntSize(487, 469),
                            dstOffset = IntOffset(-100, -100),
                            dstSize = IntSize(200, 200),
                            alpha = b.opacity,
                        )
                    }
                    drawCircle(Color(0xFFFFE0EB), 99.6f, Offset.Zero, alpha = b.opacity, style = Stroke(1.6f))
                    drawCircle(glint, 32f, Offset(-55f, -81f), alpha = b.opacity)
                }
            }
        }
    }
}

@Composable
fun OrbitBars(playing: Boolean, color: Color) {
    val spectrum = rememberSpectrum(playing)
    Canvas(Modifier.padding(horizontal = 6.dp).size(18.dp)) {
        repeat(5) { i ->
            val x = size.width * (i + .5f) / 5f
            val h = size.height * (.07f + .35f * spectrum.value[i])
            drawLine(color, Offset(x, center.y-h), Offset(x, center.y+h),
                2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
