package com.priyanshu.trivio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import java.time.Duration
import java.time.OffsetDateTime

/** An organisation's logo on a white tile; its initials if there's no logo or it fails to load. */
@Composable
fun OrgLogo(url: String?, name: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    var failed by remember(url) { mutableStateOf(url == null) }
    val shape = RoundedCornerShape(size / 4)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if (failed) TrivioColors.VioletTint else TrivioColors.Surface)
            .border(1.dp, TrivioColors.Line, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Text(
                name.split(" ", "-").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() },
                style = if (size >= 40.dp) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
                color = TrivioColors.VioletDeep,
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.padding(size / 8),
            )
        }
    }
}

/** Text from the AI with `inline code` spans shown in a code font (instead of raw backticks). */
fun codeText(text: String): AnnotatedString = buildAnnotatedString {
    text.split('`').forEachIndexed { i, part ->
        if (i % 2 == 1) {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = TrivioColors.VioletDeep)) { append(part) }
        } else {
            append(part)
        }
    }
}

/** "just now", "5m ago", "3h ago", "2d ago" from an ISO-8601 timestamp. */
fun timeAgo(iso: String): String = runCatching {
    val d = Duration.between(OffsetDateTime.parse(iso), OffsetDateTime.now())
    when {
        d.toMinutes() < 1 -> "just now"
        d.toHours() < 1 -> "${d.toMinutes()}m ago"
        d.toDays() < 1 -> "${d.toHours()}h ago"
        else -> "${d.toDays()}d ago"
    }
}.getOrDefault("")
