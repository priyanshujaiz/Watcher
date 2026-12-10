package com.priyanshu.trivio.feature.progress

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.FiberNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.IconBadge
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.ScoreBar
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.icon
import com.priyanshu.trivio.core.designsystem.components.scoreColors
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.CategoryProgress
import com.priyanshu.trivio.data.model.Progress
import com.priyanshu.trivio.data.model.TopicProgress
import com.priyanshu.trivio.data.model.Trend
import com.priyanshu.trivio.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProgressViewModel @Inject constructor(private val sessions: SessionRepository) : ViewModel() {
    val progress: StateFlow<Progress?> = sessions.progress

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        viewModelScope.launch { _error.value = sessions.refreshProgress().exceptionOrNull()?.message }
    }
}

/** Weakness tracker: topics to focus on first, then topics getting stronger. */
@Composable
fun ProgressScreen(onPractice: (Category?) -> Unit, viewModel: ProgressViewModel = hiltViewModel()) {
    val state by viewModel.progress.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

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
                    "Every topic you've been asked about, scored across all your interviews.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TrivioColors.Muted,
                )
            }
        }
        val p = state
        when {
            p == null && error != null -> item { Text(error!!, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Weak) }
            p == null -> Unit
            p.topics.isEmpty() -> item { Empty(onStart = { onPractice(null) }) }
            else -> {
                if (p.categories.isNotEmpty()) {
                    item { CategoryStrip(p.categories) }
                }
                if (p.weak.isNotEmpty()) {
                    item { SectionHeader("Focus next", Modifier.padding(top = 8.dp)) }
                    items(p.weak, key = { "w-" + it.topic }) { TopicCard(it) }
                    item {
                        PrimaryButton(
                            "Practise ${p.weak.first().category.label}",
                            onClick = { onPractice(p.weak.first().category) },
                            trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }
                if (p.strong.isNotEmpty()) {
                    item { SectionHeader("Getting stronger", Modifier.padding(top = 8.dp)) }
                    items(p.strong, key = { "s-" + it.topic }) { TopicCard(it) }
                }
            }
        }
    }
}

@Composable
private fun CategoryStrip(categories: List<CategoryProgress>) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        categories.forEach { c ->
            SurfaceCard(modifier = Modifier.width(150.dp), padding = PaddingValues(14.dp)) {
                IconBadge(c.category.icon, size = 36.dp)
                Spacer(Modifier.height(10.dp))
                Text(c.category.label, style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${c.average}", style = MaterialTheme.typography.headlineSmall, color = scoreColors(c.average).second)
                    Spacer(Modifier.width(4.dp))
                    Text("avg", style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted, modifier = Modifier.padding(bottom = 4.dp))
                }
                Text(
                    "${c.interviews} interview${if (c.interviews == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TrivioColors.Muted,
                )
            }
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
                    "${topic.category.label} · ${topic.sessions} time${if (topic.sessions == 1) "" else "s"}",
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
        Trend.NEW -> Triple(Icons.Rounded.FiberNew, TrivioColors.Violet, "First time")
    }
    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
}

@Composable
private fun Empty(onStart: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TrivioOrb(size = 140.dp, animated = false)
        Spacer(Modifier.height(12.dp))
        Text("No scores yet", style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Finish a mock interview and every topic you're asked about shows up here with a score.",
            style = MaterialTheme.typography.bodyMedium,
            color = TrivioColors.Muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Start mock interview", onClick = onStart, trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward)
    }
}
