package com.priyanshu.trivio.core.designsystem.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * The interviewer. A soft glowing sphere that breathes when idle and swells with [level]
 * (0..1, the interviewer's voice loudness) while speaking.
 * Pass [animated] = false for static places (lists, small avatars).
 */
@Composable
fun TrivioOrb(
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    level: Float = 0f,
    animated: Boolean = true,
) {
    val breathe = if (animated) {
        val t = rememberInfiniteTransition(label = "orb")
        t.animateFloat(
            initialValue = 0.975f,
            targetValue = 1.025f,
            animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
            label = "breathe",
        ).value
    } else 1f
    val voice by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "voice",
    )

    Canvas(modifier.size(size)) {
        val c = center
        // The sphere takes ~58% of the box; the rest is room for the glow.
        val r = min(this.size.width, this.size.height) * 0.29f * breathe * (1f + voice * 0.08f)

        // Glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    TrivioColors.OrbGlow.copy(alpha = 0.85f),
                    TrivioColors.OrbGlow.copy(alpha = 0.35f),
                    Color.Transparent,
                ),
                center = c,
                radius = r * (1.7f + voice * 0.35f),
            ),
            radius = r * (1.7f + voice * 0.35f),
            center = c,
        )
        // Sphere body, lit from the top-left
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(TrivioColors.OrbLight, TrivioColors.OrbCore, TrivioColors.OrbDeep),
                center = Offset(c.x - r * 0.35f, c.y - r * 0.4f),
                radius = r * 1.55f,
            ),
            radius = r,
            center = c,
        )
        // Soft highlight
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.38f), Color.Transparent),
                center = Offset(c.x - r * 0.38f, c.y - r * 0.42f),
                radius = r * 0.55f,
            ),
            radius = r * 0.55f,
            center = Offset(c.x - r * 0.38f, c.y - r * 0.42f),
        )
    }
}

/**
 * Row of rounded bars under the orb. Flat dots when quiet, a moving wave while someone speaks.
 */
@Composable
fun VoiceWave(
    level: Float,
    modifier: Modifier = Modifier,
    bars: Int = 32,
    color: Color = TrivioColors.Faint,
) {
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "phase",
    )
    val amp by animateFloatAsState(level.coerceIn(0f, 1f), label = "amp")

    Canvas(modifier.fillMaxWidth().height(28.dp)) {
        val gap = size.width / bars
        val w = gap * 0.42f
        val minH = w
        for (i in 0 until bars) {
            // Taller in the middle, fading towards the edges.
            val edge = 1f - abs(i - bars / 2f) / (bars / 2f)
            val wave = abs(sin(i * 0.55f + phase))
            val h = minH + (size.height - minH) * amp * wave * (0.35f + 0.65f * edge)
            drawRoundRect(
                color = color.copy(alpha = 0.45f + 0.55f * edge),
                topLeft = Offset(i * gap + (gap - w) / 2f, (size.height - h) / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f),
            )
        }
    }
}
