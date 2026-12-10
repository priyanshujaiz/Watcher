package com.priyanshu.trivio.feature.quest

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.FlowTopBar
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.Pill
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.SecondaryButton
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.codeText
import com.priyanshu.trivio.core.designsystem.components.scoreColors
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.core.network.QuestDto
import com.priyanshu.trivio.core.network.QuestTodayDto
import com.priyanshu.trivio.data.repository.QuestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MIN_ANSWER = 40

@HiltViewModel
class QuestViewModel @Inject constructor(private val repo: QuestRepository) : ViewModel() {
    val today: StateFlow<QuestTodayDto?> = repo.today

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init { load() }

    fun load() {
        _error.value = null
        viewModelScope.launch {
            repo.refreshToday().onFailure { _error.value = it.message }
            pollWhileWorking()
        }
    }

    /** Preparing and grading run on the server: check every 2.5s until they finish. */
    private suspend fun pollWhileWorking() {
        while (true) {
            val q = repo.today.value?.quest ?: return
            if (q.status != "generating" && q.status != "grading") return
            delay(2_500)
            repo.quest(q.id)
        }
    }

    fun submit(answer: String) {
        val q = repo.today.value?.quest ?: return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            repo.answer(q.id, answer).onFailure { _error.value = it.message }
            _busy.value = false
            pollWhileWorking()
            repo.refreshToday()      // streak + week strip after grading
        }
    }

    fun another() {
        _busy.value = true
        viewModelScope.launch {
            repo.another().onFailure { _error.value = it.message }
            _busy.value = false
            pollWhileWorking()
        }
    }
}

/** Today's codebase-exploration quest: explore your repo, explain the implementation, get graded. */
@Composable
fun QuestScreen(onBack: () -> Unit, viewModel: QuestViewModel = hiltViewModel()) {
    val today by viewModel.today.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val quest = today?.quest

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        FlowTopBar(
            title = "Today's quest",
            navIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            navLabel = "Back",
            onNav = onBack,
            trailing = { today?.let { StreakChip(it.streak) } },
        )
        when {
            quest == null && error != null -> Message(error!!, onRetry = viewModel::load)
            quest == null || quest.status == "generating" -> Working(
                "Picking today's quest from your repositories",
                "Reading the code takes about 30 seconds.",
            )
            quest.status == "failed" -> Message(quest.error ?: "Couldn't prepare a quest.", onRetry = viewModel::load)
            quest.status == "grading" -> Working("Checking your explanation against the code", "About 15 seconds.")
            quest.status == "done" -> Result(quest, today!!, busy, onAnother = viewModel::another)
            else -> Task(quest, busy, error, onSubmit = viewModel::submit)
        }
    }
}

@Composable
private fun StreakChip(streak: Int) {
    val active = streak > 0
    Row(
        Modifier
            .background(if (active) TrivioColors.FairTint else TrivioColors.Surface, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.LocalFireDepartment, null, tint = if (active) TrivioColors.Fair else TrivioColors.Faint,
            modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("$streak", style = MaterialTheme.typography.labelLarge, color = TrivioColors.Ink)
    }
}

@Composable
private fun Working(title: String, detail: String) {
    Column(
        Modifier.fillMaxSize().padding(PagePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TrivioOrb(size = 150.dp)
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Message(text: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(PagePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.ErrorOutline, null, tint = TrivioColors.Weak, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = TrivioColors.Ink, textAlign = TextAlign.Center)
        TextButton(onClick = onRetry) { Text("Try again", color = TrivioColors.Violet) }
    }
}

@Composable
private fun RepoLine(q: QuestDto) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Code, null, tint = TrivioColors.Ink, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            q.repo.orEmpty(),
            style = MaterialTheme.typography.labelMedium,
            color = TrivioColors.Violet,
            modifier = Modifier.weight(1f, fill = false).clickable(enabled = q.repoUrl != null) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(q.repoUrl)))
            },
        )
        q.difficulty?.let {
            Spacer(Modifier.width(8.dp))
            Pill(it.replaceFirstChar { c -> c.uppercase() }, container = TrivioColors.Surface, content = TrivioColors.Muted)
        }
    }
}

@Composable
private fun Task(q: QuestDto, busy: Boolean, error: String?, onSubmit: (String) -> Unit) {
    val context = LocalContext.current
    var answer by rememberSaveable(q.id) { mutableStateOf("") }
    var showHint by rememberSaveable(q.id) { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                RepoLine(q)
                Spacer(Modifier.height(10.dp))
                Text(q.title.orEmpty(), style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Ink)
            }
        }
        item {
            SurfaceCard(modifier = Modifier.animateContentSize()) {
                Text(q.task.orEmpty(), style = MaterialTheme.typography.bodyLarge, color = TrivioColors.Ink)
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.clickable { showHint = !showHint }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Lightbulb, null, tint = TrivioColors.Fair, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showHint) "Where to start" else "Show where to start",
                        style = MaterialTheme.typography.labelMedium, color = TrivioColors.Ink)
                }
                AnimatedVisibility(showHint && q.startHint != null) {
                    Text(q.startHint.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            SecondaryButton(
                "Open the repository",
                onClick = { q.repoUrl?.let { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } },
                leadingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
            )
        }
        item {
            Column {
                Text("Your explanation", style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = answer,
                    onValueChange = { answer = it },
                    placeholder = { Text("Walk through it: which files, functions and steps are involved, and why") },
                    minLines = 6,
                    maxLines = 12,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    error ?: if (answer.trim().length < MIN_ANSWER) "Name the files and functions you found. " +
                        "Tip: use your keyboard's mic to speak it." else "Ready when you are.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) TrivioColors.Weak else TrivioColors.Muted,
                )
            }
        }
        item {
            PrimaryButton(
                if (busy) "Sending…" else "Submit explanation",
                onClick = { onSubmit(answer.trim()) },
                enabled = !busy && answer.trim().length >= MIN_ANSWER,
                trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
            )
        }
    }
}

@Composable
private fun Result(q: QuestDto, today: QuestTodayDto, busy: Boolean, onAnother: () -> Unit) {
    val score = q.score ?: 0
    val (tint, color) = scoreColors(score)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                RepoLine(q)
                Spacer(Modifier.height(10.dp))
                Text(q.title.orEmpty(), style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Ink)
            }
        }
        item {
            SurfaceCard(padding = PaddingValues(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(76.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                        Text("$score", style = MaterialTheme.typography.headlineMedium, color = color)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(q.verdict.orEmpty(), style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
                        Spacer(Modifier.height(4.dp))
                        Text(q.feedback.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted)
                    }
                }
            }
        }
        item { StreakBanner(today) }
        if (q.gotRight.isNotEmpty() || q.missed.isNotEmpty()) {
            item {
                SurfaceCard {
                    q.gotRight.forEach { Point(it, good = true) }
                    q.missed.forEach { Point(it, good = false) }
                }
            }
        }
        if (q.steps.isNotEmpty()) {
            item { SectionHeader("How it actually works", Modifier.padding(top = 8.dp)) }
            item {
                SurfaceCard {
                    q.summary?.let {
                        Text(codeText(it), style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
                        Spacer(Modifier.height(12.dp))
                    }
                    q.steps.forEachIndexed { i, s -> FlowStepRow(i + 1, s.file, s.what, last = i == q.steps.lastIndex) }
                }
            }
        }
        item {
            SecondaryButton(if (busy) "Preparing…" else "Try another quest", onClick = onAnother)
        }
    }
}

@Composable
private fun StreakBanner(today: QuestTodayDto) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(TrivioColors.FairTint, MaterialTheme.shapes.large)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.LocalFireDepartment, null, tint = TrivioColors.Fair, modifier = Modifier.size(30.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${today.streak}-day streak",
                style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink,
            )
            Text(
                "Best ${today.bestStreak} · ${today.totalDone} quest${if (today.totalDone == 1) "" else "s"} done. " +
                    "A new one unlocks tomorrow.",
                style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted,
            )
        }
        WeekDots(today.week)
    }
}

/** The last 7 days, oldest first: filled when a quest was completed. */
@Composable
fun WeekDots(week: List<Boolean>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        week.forEachIndexed { i, done ->
            Box(
                Modifier
                    .size(if (i == week.lastIndex) 10.dp else 8.dp)
                    .background(if (done) TrivioColors.Fair else TrivioColors.Line, CircleShape),
            )
        }
    }
}

@Composable
private fun Point(text: String, good: Boolean) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Icon(
            if (good) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null,
            tint = if (good) TrivioColors.Good else TrivioColors.Fair, modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(codeText(text), style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
    }
}

/** One step of the real flow: a numbered rail with the file and what happens there. */
@Composable
private fun FlowStepRow(n: Int, file: String, what: String, last: Boolean) {
    // IntrinsicSize lets the rail line stretch to the full height of the step's text.
    Row(Modifier.height(IntrinsicSize.Min)) {
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(24.dp).background(TrivioColors.Violet, CircleShape), contentAlignment = Alignment.Center) {
                Text("$n", style = MaterialTheme.typography.labelSmall, color = TrivioColors.Surface)
            }
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(TrivioColors.VioletTint))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.padding(bottom = if (last) 0.dp else 12.dp)) {
            Text(file, style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = TrivioColors.VioletDeep)
            Spacer(Modifier.height(2.dp))
            Text(codeText(what), style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
        }
    }
}
