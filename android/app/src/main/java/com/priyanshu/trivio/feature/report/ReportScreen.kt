package com.priyanshu.trivio.feature.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.priyanshu.trivio.core.designsystem.components.FlowTopBar
import com.priyanshu.trivio.core.designsystem.components.IconBadge
import com.priyanshu.trivio.core.designsystem.components.ListRow
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.ScoreGauge
import com.priyanshu.trivio.core.designsystem.components.ScorePill
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.QuestionReview
import com.priyanshu.trivio.data.model.Report
import com.priyanshu.trivio.data.model.ReportState
import com.priyanshu.trivio.data.repository.SessionRepository
import com.priyanshu.trivio.navigation.ReportRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReportViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val sessions: SessionRepository,
) : ViewModel() {
    private val id = savedState.toRoute<ReportRoute>().id
    private val _state = MutableStateFlow<ReportState>(ReportState.Loading)
    val state: StateFlow<ReportState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // The report is written in the background (~30s); poll until it's ready.
            while (true) {
                val s = sessions.report(id)
                _state.value = s
                if (s !is ReportState.Generating) break
                delay(2_500)
            }
            sessions.refreshHistory()
        }
    }
}

private val axisIcons = listOf(Icons.Rounded.TaskAlt, Icons.Rounded.Layers, Icons.Rounded.Forum, Icons.Rounded.Psychology)

/** Report after an interview: overall score, score per area, strengths, what to improve, each question. */
@Composable
fun ReportScreen(
    onBack: () -> Unit,
    onPractice: () -> Unit,
    viewModel: ReportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        FlowTopBar(
            title = "Interview report",
            navIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            navLabel = "Back",
            onNav = onBack,
        )
        when (val s = state) {
            ReportState.Loading, ReportState.Generating -> Generating(s is ReportState.Generating)
            is ReportState.Failed -> Message(s.message, onBack)
            is ReportState.Ready -> ReportBody(s.report, onPractice, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Generating(writing: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(PagePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TrivioOrb(size = 180.dp)
        Spacer(Modifier.height(16.dp))
        Text(
            if (writing) "Writing your report…" else "Loading…",
            style = MaterialTheme.typography.titleLarge,
            color = TrivioColors.Ink,
        )
        if (writing) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Reviewing every answer against what a strong answer covers. Usually about 30 seconds.",
                style = MaterialTheme.typography.bodyMedium,
                color = TrivioColors.Muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Message(text: String, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(PagePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = TrivioColors.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onBack) { Text("Go back", color = TrivioColors.Violet) }
    }
}

@Composable
private fun ReportBody(report: Report, onPractice: () -> Unit, modifier: Modifier) {
    Column(modifier) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = PagePadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(report.title, style = MaterialTheme.typography.titleLarge, color = TrivioColors.Ink, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(2.dp))
                    Text(report.subtitle, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    ScoreGauge(score = report.overall, verdict = report.verdict)
                    Spacer(Modifier.height(12.dp))
                    Text(report.summary, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink, textAlign = TextAlign.Center)
                }
            }
            item { SectionHeader("Scores by area", Modifier.padding(top = 8.dp)) }
            items(report.axes.size) { i ->
                val axis = report.axes[i]
                ListRow(
                    title = axis.name,
                    subtitle = axis.description,
                    leading = { IconBadge(axisIcons[i % axisIcons.size]) },
                    trailing = { ScorePill(axis.score) },
                )
            }
            if (report.strengths.isNotEmpty()) {
                item { SectionHeader("What went well", Modifier.padding(top = 8.dp)) }
                item {
                    SurfaceCard(padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                        report.strengths.forEachIndexed { i, s ->
                            if (i > 0) HorizontalDivider(color = TrivioColors.Line)
                            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = TrivioColors.Good, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(s, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
                            }
                        }
                    }
                }
            }
            item { SectionHeader("Improve next time", Modifier.padding(top = 8.dp)) }
            items(report.improvements) { imp ->
                SurfaceCard {
                    Row {
                        Box(Modifier.padding(top = 2.dp)) {
                            IconBadge(Icons.Rounded.Lightbulb, size = 36.dp, container = TrivioColors.FairTint, tint = TrivioColors.Fair)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(imp.concept, style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
                            Spacer(Modifier.height(4.dp))
                            Text(imp.tip, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted)
                        }
                    }
                }
            }
            if (report.questions.isNotEmpty()) {
                item { SectionHeader("Question by question", Modifier.padding(top = 8.dp)) }
                items(report.questions.size) { i -> QuestionCard(i + 1, report.questions[i]) }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
        Box(Modifier.padding(horizontal = PagePadding, vertical = 12.dp)) {
            PrimaryButton(text = "Practise again", onClick = onPractice, trailingIcon = Icons.Rounded.TipsAndUpdates)
        }
    }
}

@Composable
private fun QuestionCard(number: Int, q: QuestionReview) {
    var open by remember { mutableStateOf(false) }
    SurfaceCard(onClick = { open = !open }) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("Question $number", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Violet)
                Spacer(Modifier.height(4.dp))
                Text(q.question, style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink)
            }
            Spacer(Modifier.width(10.dp))
            ScorePill(q.score)
        }
        Spacer(Modifier.height(8.dp))
        Text(q.answerSummary, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
        if (open) {
            q.wentWell?.let {
                Spacer(Modifier.height(10.dp))
                Text("Good", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Good)
                Text(it, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Ink)
            }
            if (q.missed.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Missed", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Weak)
                q.missed.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = TrivioColors.Ink) }
            }
            Spacer(Modifier.height(10.dp))
            Text("A strong answer", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Violet)
            Text(q.betterAnswer, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Ink)
        } else {
            Spacer(Modifier.height(6.dp))
            Text("Tap to see what you missed and a stronger answer", style = MaterialTheme.typography.labelSmall, color = TrivioColors.Violet)
        }
    }
}
