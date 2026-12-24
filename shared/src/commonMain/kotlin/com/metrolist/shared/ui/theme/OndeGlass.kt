package com.metrolist.shared.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.metrolist.shared.settings.Settings
import kotlin.math.*

private enum class Sky(val title: String, val base: Color, val glow: Color, val light: Color) {
    Orbit("Orbite", Color(0xff102988), Color(0xff6851db), Color(0xfffbc3ed)),
    Eclipse("Éclipse", Color.Black, Color(0xff272931), Color(0xffeef3ff)),
    Dusk("Crépuscule", Color(0xff220d24), Color(0xff93404c), Color(0xffffc591)),
    Ocean("Océan", Color(0xff001935), Color(0xff005c89), Color(0xff82ffff))
}

internal val ondeThemes = Sky.entries.map { it.title }
private val sky get() = Sky.entries.firstOrNull { it.title == Settings.shared.ondeTheme } ?: Sky.Orbit
val orbitPalette get() = palettes.getValue(sky)
private val palettes = Sky.entries.associateWith { s ->
    fun tone(f: Float) = lerp(s.base, s.light, f)
    darkColorScheme(
        primary = s.light, onPrimary = s.base, primaryContainer = tone(.31f), onPrimaryContainer = Color.White,
        secondary = tone(.88f), onSecondary = s.base, secondaryContainer = tone(.24f),
        onSecondaryContainer = Color.White, tertiary = s.light, onTertiary = s.base,
        background = s.base, onBackground = Color.White, surface = s.base, onSurface = Color.White,
        surfaceVariant = tone(.21f), onSurfaceVariant = Color(0xffeeeef8),
        surfaceContainerLowest = s.base, surfaceContainerLow = tone(.06f),
        surfaceContainer = tone(.13f), surfaceContainerHigh = tone(.19f),
        surfaceContainerHighest = tone(.27f), outline = tone(.68f),
        outlineVariant = tone(.38f), surfaceTint = s.light,
    )
}
val orbitSky get() = sky.let { Brush.verticalGradient(listOf(it.base, it.glow, it.base)) }

@Composable
internal fun SkyPicker() {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(sky.title + " ⌄", Modifier.glass(CircleShape).clickable { open = true }
            .padding(horizontal = 16.dp, vertical = 10.dp), color = Color.White)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (OndeAccess.enabled) DropdownMenuItem(text = { Text("Mon compte · " + if (OndeAccess.premium) "Premium" else "Free") },
                onClick = { open = false; OndeAccess.offer = true })
            Sky.entries.forEach { s ->
                DropdownMenuItem(text = { Text(s.title + if (s == sky) " ✓" else "") },
                    leadingIcon = { Box(Modifier.size(24.dp).background(Brush.linearGradient(listOf(s.glow,s.light)),CircleShape)) },
                    onClick = { Settings.shared.ondeTheme = s.title; open = false })
            }
        }
    }
}

fun Modifier.glass(shape: Shape): Modifier = background(
    Brush.linearGradient(listOf(Color.White.copy(.31f),Color.White.copy(.06f),sky.light.copy(.21f))),shape
).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.68f),Color.White.copy(.12f),sky.light.copy(.46f))),shape)

fun Modifier.skyMotion(): Modifier = composed {
    val s = sky
    if (rememberReducedMotion() || !Settings.shared.animatedGradient) return@composed this
    val phase = rememberInfiniteTransition(label = "sky").animateFloat(
        0f, 1f, infiniteRepeatable(tween(11000, easing = FastOutSlowInEasing), RepeatMode.Reverse),label = "glow")
    drawWithContent {
        val p = phase.value
        val origin = Offset(size.width*p, size.height*(.23f+.45f*p))
        val radius = size.maxDimension*.65f
        drawCircle(Brush.radialGradient(listOf(s.light.copy(.16f),s.light.copy(0f)),origin,radius),radius,origin)
        drawContent()
    }
}

fun Modifier.favoritePop(liked: Boolean): Modifier = composed {
    if (rememberReducedMotion()) return@composed this
    var previous by remember { mutableStateOf(liked) }
    val wave = remember { Animatable(1f) }
    LaunchedEffect(liked) {
        val fire = !previous && liked
        previous = liked
        wave.snapTo(if (fire) 0f else 1f)
        if (fire) wave.animateTo(1f,tween(580,easing = LinearOutSlowInEasing))
    }
    val tint = sky.light
    drawWithContent {
        drawContent()
        val p = wave.value
        if (p < 1f) {
            val r = size.minDimension*.48f*p
            drawCircle(tint,r,alpha=1f-p,style=Stroke(2.dp.toPx()))
            repeat(12) {
                val angle = it*PI.toFloat()/6f
                drawCircle(Color.White, (1f-p)*5.dp.toPx(), center + Offset(cos(angle),sin(angle))*r)
            }
        }
    }
}
