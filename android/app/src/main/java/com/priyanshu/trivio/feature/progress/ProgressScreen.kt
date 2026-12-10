package com.priyanshu.trivio.feature.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.ScoreBar
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.scoreColors
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.TopicProgress
import com.priyanshu.trivio.data.model.Trend
import com.priyanshu.trivio.data.repository.InterviewRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ProgressViewModel @Inject constructor(repo: InterviewRepository) : ViewModel() {
    val topics: StateFlow<List<TopicProgress>?> =
        repo.topics().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

private const val WEAK_BELOW = 60

/** Weakness tracker: topics to focus on first, then topics getting stronger. */
@Composable
fun ProgressScreen(onPractice: () -> Unit, viewModel: ProgressViewModel = hiltViewModel()) {
    val state by viewModel.topics.collectAsStateWithLifecycle()
    val topics = state ?: return
    val weak = topics.filter { it.score < WEAK_BELOW }.sortedBy { it.score }
    val strong = topics.filter { it.score >= WEAK_BELOW }.sortedByDescending { it.score }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text("Progress", style = MaterialTheme.typography.headlineLarge, color = TrivioColors.Ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Scores per topic across all your interviews.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TrivioColors.Muted,
                )
            }
        }
        if (weak.isNotEmpty()) {
            item { SectionHeader("Focus next", Modifier.padding(top = 4.dp)) }
            items(weak, key = { it.topic }) { TopicCard(it) }
            item {
                PrimaryButton(
                    "Practise weak topics",
                    onClick = onPractice,
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
        if (strong.isNotEmpty()) {
            item { SectionHeader("Getting stronger", Modifier.padding(top = 8.dp)) }
            items(strong, key = { it.topic }) { TopicCard(it) }
        }
    }
}

@Composable
private fun TopicCard(topic: TopicProgress) {
    val (_, scoreColor) = scoreColors(topic.score)
    SurfaceCard(padding = PaddingValues(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(topic.topic, style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${topic.sessions} interview${if (topic.sessions == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TrivioColors.Muted,
                )
            }
            TrendIcon(topic.trend)
            Spacer(Modifier.width(10.dp))
            Text("${topic.score}", style = MaterialTheme.typography.titleLarge, color = scoreColor)
        }
        Spacer(Modifier.height(12.dp))
        ScoreBar(topic.score, Modifier.fillMaxWidth())
    }
}

@Composable
private fun TrendIcon(trend: Trend) {
    val (icon, tint, label) = when (trend) {
        Trend.UP -> Triple(Icons.AutoMirrored.Rounded.TrendingUp, TrivioColors.Good, "Improving")
        Trend.FLAT -> Triple(Icons.AutoMirrored.Rounded.TrendingFlat, TrivioColors.Faint, "No change")
        Trend.DOWN -> Triple(Icons.AutoMirrored.Rounded.TrendingDown, TrivioColors.Weak, "Dropping")
    }
    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
}
