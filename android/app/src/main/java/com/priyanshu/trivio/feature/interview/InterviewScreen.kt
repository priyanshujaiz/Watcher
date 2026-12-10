package com.priyanshu.trivio.feature.interview

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.priyanshu.trivio.core.designsystem.components.FlowTopBar
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.VoiceWave
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.repository.InterviewRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class InterviewViewModel @Inject constructor(private val repo: InterviewRepository) : ViewModel() {
    fun questions(category: Category, personaId: String) = repo.questions(category, personaId)
    fun personaTitle(personaId: String) = when (personaId) {
        "hr" -> "HR Interviewer"
        "intern" -> "Internship Interviewer"
        else -> "Senior Engineer"
    }
}

/** Who is talking right now. Drives the orb, the wave and the mic button. */
private enum class Turn { INTERVIEWER, CANDIDATE }

/**
 * Live interview. In Phase 1 the voice is simulated (the orb "speaks" each question for a few
 * seconds); Phase 6 adds the real engine and Phase 8 the real voice.
 */
@Composable
fun InterviewScreen(
    category: Category,
    personaId: String,
    onEnd: () -> Unit,
    onClose: () -> Unit,
    viewModel: InterviewViewModel = hiltViewModel(),
) {
    val questions = remember(category, personaId) { viewModel.questions(category, personaId) }
    val personaTitle = remember(personaId) { viewModel.personaTitle(personaId) }
    var index by remember { mutableIntStateOf(0) }
    var turn by remember { mutableStateOf(Turn.INTERVIEWER) }
    var micOn by remember { mutableStateOf(true) }
    var seconds by remember { mutableIntStateOf(0) }
    var level by remember { mutableFloatStateOf(0f) }

    // Session timer
    LaunchedEffect(Unit) {
        while (true) { delay(1_000); seconds++ }
    }
    // Simulated voice: interviewer speaks ~3.5 s per question, then it's the candidate's turn.
    LaunchedEffect(index, turn, micOn) {
        if (turn == Turn.INTERVIEWER) {
            repeat(28) { level = 0.35f + Random.nextFloat() * 0.65f; delay(125) }
            level = 0f
            turn = Turn.CANDIDATE
        } else {
            while (true) {
                level = if (micOn) 0.15f + Random.nextFloat() * 0.5f else 0f
                delay(160)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(TrivioColors.Canvas, Color(0xFFE6EAF8)))),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            FlowTopBar(
                title = "Interview",
                subtitle = personaTitle,
                navIcon = Icons.Rounded.Close,
                navLabel = "Leave interview",
                onNav = onClose,
                trailing = {
                    Text(
                        "%d:%02d".format(seconds / 60, seconds % 60),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = TrivioColors.Muted,
                    )
                },
            )

            // Progress through the questions
            Column(Modifier.padding(horizontal = PagePadding, vertical = 6.dp)) {
                Text(
                    "Question ${index + 1} of ${questions.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TrivioColors.Muted,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (index + 1f) / questions.size },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = TrivioColors.Violet,
                    trackColor = TrivioColors.Line,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }

            // The interviewer
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                TrivioOrb(size = 280.dp, level = if (turn == Turn.INTERVIEWER) level else 0f)
                Spacer(Modifier.height(8.dp))
                VoiceWave(
                    level = level,
                    color = if (turn == Turn.CANDIDATE) TrivioColors.Violet else TrivioColors.Faint,
                    modifier = Modifier.padding(horizontal = 64.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        turn == Turn.INTERVIEWER -> "$personaTitle is speaking"
                        micOn -> "Listening… answer in your own words"
                        else -> "Mic is off"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TrivioColors.Muted,
                )
            }

            // Caption of the current question
            AnimatedContent(
                targetState = index,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "question",
                modifier = Modifier.padding(horizontal = PagePadding),
            ) { i ->
                SurfaceCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = TrivioColors.Violet, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(personaTitle, style = MaterialTheme.typography.labelMedium, color = TrivioColors.Violet)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(questions[i], style = MaterialTheme.typography.bodyLarge, color = TrivioColors.Ink)
                }
            }

            // Controls: end · mic · next
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ControlButton(Icons.Rounded.Stop, "End interview", onClick = onEnd)
                FilledIconButton(
                    onClick = { micOn = !micOn },
                    modifier = Modifier.size(76.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (micOn) TrivioColors.Violet else TrivioColors.Ink,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        if (micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                        contentDescription = if (micOn) "Mute microphone" else "Unmute microphone",
                        modifier = Modifier.size(32.dp),
                    )
                }
                ControlButton(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    if (index == questions.lastIndex) "Finish interview" else "Next question",
                    onClick = {
                        if (index == questions.lastIndex) onEnd()
                        else { index++; turn = Turn.INTERVIEWER }
                    },
                )
            }
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(56.dp).background(TrivioColors.Surface, CircleShape),
        ) {
            Icon(icon, contentDescription = label, tint = TrivioColors.Ink)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = TrivioColors.Muted)
    }
}
