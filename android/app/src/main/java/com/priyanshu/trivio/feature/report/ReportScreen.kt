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
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.Report
import com.priyanshu.trivio.data.repository.InterviewRepository
import com.priyanshu.trivio.navigation.ReportRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ReportViewModel @Inject constructor(
    savedState: SavedStateHandle,
    repo: InterviewRepository,
) : ViewModel() {
    private val id = savedState.toRoute<ReportRoute>().id
    val report: StateFlow<Report?> =
        repo.report(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private val axisIcons = listOf(Icons.Rounded.TaskAlt, Icons.Rounded.Layers, Icons.Rounded.Forum, Icons.Rounded.Psychology)

/** Report after an interview: overall score, score per area, strengths, what to improve. */
@Composable
fun ReportScreen(
    onBack: () -> Unit,
    onPractice: () -> Unit,
    viewModel: ReportViewModel = hiltViewModel(),
) {
    val state by viewModel.report.collectAsStateWithLifecycle()
    val report = state ?: return

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        FlowTopBar(
            title = "Interview report",
            navIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            navLabel = "Back",
            onNav = onBack,
            trailing = {
                IconButton(onClick = { /* Share: later phase */ }) {
                    Icon(Icons.Outlined.IosShare, contentDescription = "Share report", tint = TrivioColors.Violet)
                }
            },
        )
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
            item { SectionHeader("What went well", Modifier.padding(top = 8.dp)) }
            item {
                SurfaceCard(padding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
                    report.strengths.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(color = TrivioColors.Line)
                        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = TrivioColors.Good, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(s, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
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
            item { Spacer(Modifier.height(4.dp)) }
        }
        Box(Modifier.padding(horizontal = PagePadding, vertical = 12.dp)) {
            PrimaryButton(text = "Practise these topics", onClick = onPractice, trailingIcon = Icons.Rounded.TipsAndUpdates)
        }
    }
}
