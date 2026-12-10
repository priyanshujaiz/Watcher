package com.priyanshu.trivio.feature.match

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.priyanshu.trivio.core.designsystem.components.FlowTopBar
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.Pill
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.scoreColors
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.MatchResult
import com.priyanshu.trivio.data.model.MatchState
import com.priyanshu.trivio.data.model.Suggestion
import com.priyanshu.trivio.data.repository.MatchRepository
import com.priyanshu.trivio.navigation.MatchDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MatchDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: MatchRepository,
) : ViewModel() {
    private val id = savedState.toRoute<MatchDetailRoute>().id
    private val _state = MutableStateFlow<MatchState>(MatchState.Working)
    val state: StateFlow<MatchState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // The analysis runs in the background (~30s); poll until it's done.
            while (true) {
                val s = repo.state(id)
                _state.value = s
                if (s !is MatchState.Working) break
                delay(2_500)
            }
            repo.refresh()
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch { repo.delete(id); onDone() }
    }
}

@Composable
fun MatchDetailScreen(onBack: () -> Unit, viewModel: MatchDetailViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        FlowTopBar(
            title = "Job match",
            navIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            navLabel = "Back",
            onNav = onBack,
            trailing = {
                IconButton(onClick = { viewModel.delete(onBack) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = TrivioColors.Muted)
                }
            },
        )
        when (val s = state) {
            MatchState.Working -> Working()
            is MatchState.Failed -> Message(s.message)
            is MatchState.Ready -> Result(s.result)
        }
    }
}

@Composable
private fun Working() {
    Column(
        Modifier.fillMaxSize().padding(PagePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TrivioOrb(size = 160.dp)
        Spacer(Modifier.height(20.dp))
        Text("Comparing your resume with the job", style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
        Spacer(Modifier.height(4.dp))
        Text("Takes about 30 seconds.", style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted)
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = TrivioColors.Weak, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Result(r: MatchResult) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Header(r) }
        if (r.matched.isNotEmpty() || r.missing.isNotEmpty()) {
            item { Keywords(r) }
        }
        if (r.suggestions.isNotEmpty()) {
            item { SectionHeader("Make these ${r.suggestions.size} edits", Modifier.padding(top = 8.dp)) }
            itemsIndexed(r.suggestions) { i, s -> SuggestionCard(i + 1, s) }
        }
        if (r.gaps.isNotEmpty()) {
            item { SectionHeader("Gaps to work on", Modifier.padding(top = 8.dp)) }
            item { Gaps(r.gaps) }
        }
    }
}

@Composable
private fun Header(r: MatchResult) {
    SurfaceCard(padding = PaddingValues(20.dp)) {
        Text(r.role, style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Ink)
        r.company?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted) }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            FitNumber("Fit now", r.scoreBefore)
            Text("→", style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Faint,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp))
            FitNumber("After edits", r.scoreAfter)
        }
        Spacer(Modifier.height(12.dp))
        Text(r.summary, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
    }
}

@Composable
private fun FitNumber(label: String, score: Int) {
    Column {
        Text("$score", style = MaterialTheme.typography.displaySmall, color = scoreColors(score).second)
        Text(label, style = MaterialTheme.typography.labelMedium, color = TrivioColors.Muted)
    }
}

@Composable
private fun Keywords(r: MatchResult) {
    SurfaceCard {
        if (r.matched.isNotEmpty()) {
            Text("Already shown", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Good)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.matched.forEach { Pill(it, container = TrivioColors.GoodTint, content = TrivioColors.Good) }
            }
        }
        if (r.missing.isNotEmpty()) {
            if (r.matched.isNotEmpty()) Spacer(Modifier.height(14.dp))
            Text("Not on your resume yet", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Muted)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.missing.forEach { Pill(it, container = TrivioColors.Canvas, content = TrivioColors.Muted) }
            }
        }
    }
}

@Composable
private fun SuggestionCard(number: Int, s: Suggestion) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).background(TrivioColors.Violet, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$number", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Surface)
            }
            Spacer(Modifier.width(10.dp))
            Text(s.section, style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink, modifier = Modifier.weight(1f))
        }
        if (s.current.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Label("Now")
            Quote(s.current, background = TrivioColors.Canvas, color = TrivioColors.Muted)
        }
        Spacer(Modifier.height(10.dp))
        Label(if (s.current.isBlank()) "Add" else "Change to")
        Quote(s.suggested, background = TrivioColors.VioletTint, color = TrivioColors.Ink)
        Spacer(Modifier.height(10.dp))
        Text(s.reason, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                s.keywords.take(4).forEach { Pill(it, singleLine = true) }
            }
            TextButton(onClick = { copy(context, s.suggested); copied = true }) {
                Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, null,
                    tint = TrivioColors.Violet, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "Copied" else "Copy", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Violet)
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = TrivioColors.Muted)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Quote(text: String, background: androidx.compose.ui.graphics.Color, color: androidx.compose.ui.graphics.Color) {
    Text(
        text.trimStart('•', ' '),
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .background(background, MaterialTheme.shapes.medium)
            .padding(12.dp),
    )
}

@Composable
private fun Gaps(gaps: List<String>) {
    SurfaceCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        gaps.forEach { g ->
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.Flag, null, tint = TrivioColors.Fair, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(g, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
            }
        }
    }
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Resume line", text))
}
