package com.priyanshu.trivio.feature.interview

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.priyanshu.trivio.core.designsystem.components.FlowTopBar
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.VoiceWave
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors

/** Live mock interview: the orb speaks each question, you answer by voice (or typing). */
@Composable
fun InterviewScreen(
    onFinished: (interviewId: String) -> Unit,
    onClose: () -> Unit,
    viewModel: InterviewViewModel = hiltViewModel(),
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val level by viewModel.level.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Microphone permission: asked when the interview opens; without it the interview continues by
    // typing, and "Speak" asks again (or opens Settings if Android won't show the prompt any more).
    fun micGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.onMicPermission(granted)
    }
    val askMicAgain = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.onMicAllowed()
        } else {
            val activity = context as? Activity
            val blocked = activity == null ||
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (blocked) {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
    LaunchedEffect(Unit) {
        if (micGranted()) viewModel.onMicPermission(true) else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }
    // Back from Settings with the microphone allowed: switch to voice.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (s.micOff && micGranted()) viewModel.onMicAllowed() }
    val onToggleTyping = {
        if (s.typing && s.micOff) askMicAgain.launch(Manifest.permission.RECORD_AUDIO) else viewModel.toggleTyping()
    }
    LaunchedEffect(s.finishedId) { s.finishedId?.let(onFinished) }
    LaunchedEffect(s.closed) { if (s.closed) onClose() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(TrivioColors.Canvas, Color(0xFFE6EAF8)))),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            FlowTopBar(
                title = "Interview",
                subtitle = s.personaTitle,
                navIcon = Icons.Rounded.Close,
                navLabel = "Leave interview",
                onNav = viewModel::endInterview,
                trailing = {
                    Text(
                        "%d:%02d".format(s.seconds / 60, s.seconds % 60),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = TrivioColors.Muted,
                    )
                },
            )
            Progress(s)

            // The interviewer
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val orbSize = if (s.typing && s.phase == Phase.LISTENING) 150.dp else 240.dp
                TrivioOrb(size = orbSize, level = if (s.phase == Phase.SPEAKING) level else 0f)
                Spacer(Modifier.height(8.dp))
                VoiceWave(
                    level = if (s.phase == Phase.SPEAKING || s.phase == Phase.LISTENING) level else 0f,
                    color = if (s.phase == Phase.LISTENING) TrivioColors.Violet else TrivioColors.Faint,
                    modifier = Modifier.padding(horizontal = 64.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(statusText(s), style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
            }

            if (s.error != null) {
                ErrorCard(s.error!!, onRetry = viewModel::retry)
            } else {
                Captions(s, onTyped = viewModel::onTyped, onHint = viewModel::requestHint)
            }
            Controls(
                s,
                onEnd = viewModel::endInterview,
                onMain = viewModel::onMainButton,
                onToggleTyping = onToggleTyping,
            )
        }
    }
}

private fun statusText(s: InterviewUiState): String = when (s.phase) {
    Phase.STARTING -> "Preparing your interview…"
    Phase.SPEAKING -> "${s.personaTitle} is speaking · tap skip to answer now"
    Phase.LISTENING -> if (s.typing) "Type your answer, then tap Done" else "Listening… take your time, tap Done when finished"
    Phase.THINKING -> "Thinking…"
    Phase.FINISHING -> "Wrapping up…"
}

@Composable
private fun Progress(s: InterviewUiState) {
    Column(Modifier.padding(horizontal = PagePadding, vertical = 6.dp)) {
        Text(
            if (s.totalQuestions == 0) "Getting ready" else
                "Question ${s.questionNumber} of ${s.totalQuestions}" + if (s.isFollowUp) " · follow-up" else "",
            style = MaterialTheme.typography.labelMedium,
            color = TrivioColors.Muted,
        )
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { if (s.totalQuestions == 0) 0f else s.questionNumber.toFloat() / s.totalQuestions },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
            color = TrivioColors.Violet,
            trackColor = TrivioColors.Line,
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun Captions(s: InterviewUiState, onTyped: (String) -> Unit, onHint: () -> Unit) {
    Column(Modifier.padding(horizontal = PagePadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (s.caption.isNotBlank()) {
            AnimatedContent(
                targetState = s.caption,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "caption",
            ) { caption ->
                // The current turn grows with the voice; a turn fading out stays whole.
                val shown = if (caption == s.caption) s.captionShown else caption.length
                SurfaceCard(modifier = Modifier.animateContentSize()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = TrivioColors.Violet, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.personaTitle, style = MaterialTheme.typography.labelMedium, color = TrivioColors.Violet,
                            modifier = Modifier.weight(1f))
                        if (s.phase == Phase.LISTENING && s.nudge == null) HintButton(s.nudgeLoading, onHint)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (shown <= 0) "…" else caption.take(shown),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (shown <= 0) TrivioColors.Muted else TrivioColors.Ink,
                        modifier = Modifier.heightIn(max = 170.dp).verticalScroll(rememberAutoScroll()),
                    )
                    s.nudge?.let { NudgeBox(it) }
                }
            }
        }
        if (s.phase == Phase.LISTENING || s.phase == Phase.THINKING) {
            if (s.typing && s.phase == Phase.LISTENING) {
                OutlinedTextField(
                    value = s.answer,
                    onValueChange = onTyped,
                    placeholder = { Text("Type your answer…") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 160.dp),
                    shape = MaterialTheme.shapes.large,
                )
            } else {
                // Your words: a compact two-line strip that keeps the newest words in view.
                val style = MaterialTheme.typography.bodyMedium
                val twoLines = with(LocalDensity.current) { (style.lineHeight * 2).toDp() }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(TrivioColors.VioletTint)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Mic, null, tint = TrivioColors.Violet, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        s.answer.ifBlank { "Start speaking…" },
                        style = style,
                        color = if (s.answer.isBlank()) TrivioColors.Muted else TrivioColors.Ink,
                        modifier = Modifier.weight(1f).height(twoLines).verticalScroll(rememberAutoScroll()),
                    )
                }
            }
            val note = s.hint ?: if (s.typing && s.micOff && s.voiceAvailable) {
                "Microphone is off, so you're typing. Tap Speak to answer out loud."
            } else null
            if (note != null && s.phase == Phase.LISTENING) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.MicOff, null, tint = TrivioColors.Fair, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(note, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
                }
            }
        }
    }
}

/** "Hint" pill on the question card: one nudge per question, never the answer. */
@Composable
private fun HintButton(loading: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(TrivioColors.FairTint)
            .clickable(enabled = !loading, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(color = TrivioColors.Fair, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        } else {
            Icon(Icons.Rounded.Lightbulb, null, tint = TrivioColors.Fair, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(if (loading) "Thinking…" else "Hint", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Ink)
    }
}

@Composable
private fun NudgeBox(text: String) {
    Spacer(Modifier.height(10.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(TrivioColors.FairTint)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Rounded.Lightbulb, null, tint = TrivioColors.Fair, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
    }
}

/** A scroll state that follows new text to the bottom as it arrives. */
@Composable
private fun rememberAutoScroll(): ScrollState {
    val scroll = rememberScrollState()
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.maxValue }.collect { if (it > 0) scroll.animateScrollTo(it) }
    }
    return scroll
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    SurfaceCard(modifier = Modifier.padding(horizontal = PagePadding)) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Weak)
        TextButton(onClick = onRetry) { Text("Try again", color = TrivioColors.Violet) }
    }
}

@Composable
private fun Controls(s: InterviewUiState, onEnd: () -> Unit, onMain: () -> Unit, onToggleTyping: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ControlButton(Icons.Rounded.Stop, "End", onClick = onEnd)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val busy = s.phase == Phase.STARTING || s.phase == Phase.THINKING || s.phase == Phase.FINISHING
            FilledIconButton(
                onClick = onMain,
                enabled = !busy,
                modifier = Modifier.size(76.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = TrivioColors.Violet,
                    contentColor = Color.White,
                    disabledContainerColor = TrivioColors.VioletTint,
                ),
            ) {
                when {
                    busy -> CircularProgressIndicator(color = TrivioColors.Violet, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    s.phase == Phase.SPEAKING -> Icon(Icons.Rounded.SkipNext, "Skip to answering", Modifier.size(32.dp))
                    else -> Icon(Icons.Rounded.Check, "Done answering", Modifier.size(34.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    s.phase == Phase.SPEAKING -> "Skip"
                    s.phase == Phase.LISTENING -> "Done"
                    else -> " "
                },
                style = MaterialTheme.typography.labelSmall,
                color = TrivioColors.Muted,
            )
        }
        ControlButton(
            if (s.typing) Icons.Rounded.Mic else Icons.Rounded.Keyboard,
            if (s.typing) "Speak" else "Type",
            enabled = s.voiceAvailable,
            onClick = onToggleTyping,
        )
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(56.dp).background(TrivioColors.Surface, CircleShape),
        ) {
            Icon(icon, contentDescription = label, tint = if (enabled) TrivioColors.Ink else TrivioColors.Faint)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = TrivioColors.Muted)
    }
}
