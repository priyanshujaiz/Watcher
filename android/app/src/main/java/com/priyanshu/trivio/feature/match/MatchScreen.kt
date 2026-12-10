package com.priyanshu.trivio.feature.match

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.IconBadge
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.scoreColors
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.MatchSummary
import com.priyanshu.trivio.data.model.ResumeStatus
import com.priyanshu.trivio.data.repository.MatchRepository
import com.priyanshu.trivio.data.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MIN_CHARS = 200

@HiltViewModel
class MatchViewModel @Inject constructor(
    private val repo: MatchRepository,
    profiles: ProfileRepository,
) : ViewModel() {
    val matches: StateFlow<List<MatchSummary>?> = repo.matches

    /** null while unknown; false = no analysed resume yet. */
    val hasResume: StateFlow<Boolean?> = profiles.profile
        .map { p -> p?.let { it.resume?.status == ResumeStatus.READY } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { profiles.refresh() }
    }

    fun refresh() {
        viewModelScope.launch { repo.refresh() }
    }

    fun onText(value: String) {
        _text.value = value
        _error.value = null
    }

    fun submit(onCreated: (String) -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            repo.create(_text.value.trim())
                .onSuccess { id -> _text.value = ""; onCreated(id); repo.refresh() }
                .onFailure { _error.value = it.message }
            _busy.value = false
        }
    }
}

/** Paste a job description; Trivio suggests a few honest edits that make the resume fit it. */
@Composable
fun MatchScreen(onOpen: (String) -> Unit, viewModel: MatchViewModel = hiltViewModel()) {
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    val hasResume by viewModel.hasResume.collectAsStateWithLifecycle()
    val text by viewModel.text.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 4.dp)) {
                Text("Job match", style = MaterialTheme.typography.headlineLarge, color = TrivioColors.Ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Paste a job description. You get up to 5 edits that make your resume fit it, " +
                        "using only what you've really done.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TrivioColors.Muted,
                )
            }
        }
        item {
            SurfaceCard {
                OutlinedTextField(
                    value = text,
                    onValueChange = viewModel::onText,
                    placeholder = { Text("Paste the job description: the role, responsibilities and requirements") },
                    minLines = 6,
                    maxLines = 10,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                val short = text.isNotBlank() && text.trim().length < MIN_CHARS
                Text(
                    when {
                        hasResume == false -> "Upload your resume in Profile first."
                        error != null -> error!!
                        short -> "Paste the full description: ${MIN_CHARS - text.trim().length} more characters needed."
                        else -> "Takes about 30 seconds."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasResume == false || error != null) TrivioColors.Weak else TrivioColors.Muted,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    if (busy) "Starting…" else "Check my resume",
                    onClick = { viewModel.submit(onOpen) },
                    enabled = !busy && hasResume != false && text.trim().length >= MIN_CHARS,
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                )
            }
        }
        val past = matches.orEmpty()
        if (past.isNotEmpty()) {
            item { SectionHeader("Your checks", Modifier.padding(top = 8.dp)) }
            items(past, key = { it.id }) { MatchRow(it, onClick = { onOpen(it.id) }) }
        }
    }
}

@Composable
private fun MatchRow(m: MatchSummary, onClick: () -> Unit) {
    SurfaceCard(padding = PaddingValues(14.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Work, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    m.role ?: if (m.failed) "Couldn't analyse" else "Analysing…",
                    style = MaterialTheme.typography.titleSmall,
                    color = TrivioColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(m.company, m.dateLabel.ifEmpty { null }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TrivioColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                m.ready && m.scoreBefore != null && m.scoreAfter != null -> FitChange(m.scoreBefore, m.scoreAfter)
                !m.ready && !m.failed -> CircularProgressIndicator(
                    color = TrivioColors.Violet, strokeWidth = 2.dp, modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** "62 → 78": fit now and after the edits. */
@Composable
internal fun FitChange(before: Int, after: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$before", style = MaterialTheme.typography.titleSmall, color = scoreColors(before).second)
        Text("  →  ", style = MaterialTheme.typography.bodySmall, color = TrivioColors.Faint)
        Text("$after", style = MaterialTheme.typography.titleMedium, color = scoreColors(after).second)
    }
}
