package com.priyanshu.trivio.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import kotlin.math.cos
import kotlin.math.sin

/** Animates 0 → [target] once when first shown. Respects the system "remove animations" setting via Compose. */
@Composable
private fun rememberFill(target: Float): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(target) { a.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    return a.value
}

/** Full circle progress ring (home hero). [progress] is 0..1. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
    stroke: Dp = 12.dp,
    track: Color = Color.White.copy(alpha = 0.22f),
    fill: Color = Color.White,
    content: @Composable () -> Unit,
) {
    val p = rememberFill(progress.coerceIn(0f, 1f))
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val tl = Offset(s / 2, s / 2)
            drawArc(track, 0f, 360f, false, tl, arcSize, style = Stroke(s))
            drawArc(fill, -90f, 360f * p, false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

/** 270° score gauge with an end marker (report screen). [score] is 0..100. */
@Composable
fun ScoreGauge(
    score: Int,
    verdict: String,
    modifier: Modifier = Modifier,
    size: Dp = 240.dp,
) {
    val p = rememberFill(score.coerceIn(0, 100) / 100f)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = 16.dp.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val tl = Offset(s / 2, s / 2)
            val start = 135f
            val sweep = 270f
            drawArc(TrivioColors.VioletTint, start, sweep, false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            drawArc(TrivioColors.Violet, start, sweep * p, false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            // End marker: white dot with violet ring
            val angle = Math.toRadians((start + sweep * p).toDouble())
            val r = arcSize.width / 2
            val dot = Offset(center.x + (r * cos(angle)).toFloat(), center.y + (r * sin(angle)).toFloat())
            drawCircle(TrivioColors.Violet, radius = s * 0.62f, center = dot)
            drawCircle(Color.White, radius = s * 0.3f, center = dot)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${(p * 100).toInt()}",
                style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = TrivioColors.Ink,
            )
            Text("out of 100", style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted)
            Spacer(Modifier.height(10.dp))
            Pill(text = verdict, container = TrivioColors.VioletTint, content = TrivioColors.VioletDeep)
        }
    }
}

/** Colour band for a 0..100 score. */
fun scoreColors(score: Int): Pair<Color, Color> = when {
    score >= 75 -> TrivioColors.GoodTint to TrivioColors.Good
    score >= 50 -> TrivioColors.FairTint to TrivioColors.Fair
    else -> TrivioColors.WeakTint to TrivioColors.Weak
}

/** Small rounded score badge (e.g. "85"), coloured by band. */
@Composable
fun ScorePill(score: Int, modifier: Modifier = Modifier) {
    val (bg, fg) = scoreColors(score)
    Box(
        modifier
            .background(bg, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("$score", style = MaterialTheme.typography.titleMedium, color = fg)
    }
}

/** Thin horizontal score bar for topic lists. */
@Composable
fun ScoreBar(score: Int, modifier: Modifier = Modifier) {
    val p = rememberFill(score.coerceIn(0, 100) / 100f)
    val (_, fg) = scoreColors(score)
    Canvas(modifier.height(6.dp)) {
        val h = size.height
        drawRoundRect(TrivioColors.Line, cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2))
        drawRoundRect(
            fg,
            size = Size(size.width * p, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2),
        )
    }
}

/** Generic pill label. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = TrivioColors.VioletTint,
    content: Color = TrivioColors.VioletDeep,
    singleLine: Boolean = false,
) {
    Box(
        modifier
            .background(container, CircleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = content,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE, softWrap = !singleLine)
    }
}
