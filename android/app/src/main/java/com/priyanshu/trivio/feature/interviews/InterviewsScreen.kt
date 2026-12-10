package com.priyanshu.trivio.feature.interviews

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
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
import com.priyanshu.trivio.core.designsystem.components.ListRow
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.ScorePill
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.icon
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.InterviewSummary
import com.priyanshu.trivio.data.repository.SessionRepository
import com.priyanshu.trivio.core.designsystem.components.Pill
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class InterviewsViewModel @Inject constructor(private val sessions: SessionRepository) : ViewModel() {
    val history: StateFlow<List<InterviewSummary>?> = sessions.history

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init { refresh() }

    fun refresh() {
        viewModelScope.launch { _error.value = sessions.refreshHistory().exceptionOrNull()?.message }
    }
}

/** All past interviews, newest first. */
@Composable
fun InterviewsScreen(
    onStartInterview: () -> Unit,
    onOpenReport: (String) -> Unit,
    viewModel: InterviewsViewModel = hiltViewModel(),
) {
    val state by viewModel.history.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val history = state.orEmpty()

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text("Interviews", style = MaterialTheme.typography.headlineLarge, color = TrivioColors.Ink)
                Spacer(Modifier.height(4.dp))
                Text("Open any interview to see its report.", style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted)
            }
        }
        item { PrimaryButton("New interview", onClick = onStartInterview, trailingIcon = Icons.Rounded.Add) }
        if (error != null && state == null) {
            item {
                Text(error!!, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Weak)
            }
        } else if (history.isEmpty()) {
            item { EmptyHistory() }
        } else {
            items(history, key = { it.id }) { interview ->
                ListRow(
                    title = interview.title,
                    subtitle = "${interview.category.label} with ${interview.personaTitle}\n${interview.dateLabel} · ${interview.durationMin} min",
                    leading = { IconBadge(interview.category.icon) },
                    trailing = { interview.score?.let { ScorePill(it) } ?: Pill("Writing…") },
                    onClick = { onOpenReport(interview.id) },
                )
            }
        }
    }
}

@Composable
private fun EmptyHistory() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TrivioOrb(size = 120.dp, animated = false)
        Spacer(Modifier.height(12.dp))
        Text("No interviews yet", style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Start your first interview. Your report will appear here.",
            style = MaterialTheme.typography.bodyMedium,
            color = TrivioColors.Muted,
            textAlign = TextAlign.Center,
        )
    }
}
