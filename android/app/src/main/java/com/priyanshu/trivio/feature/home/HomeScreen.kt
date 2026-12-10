package com.priyanshu.trivio.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.IconBadge
import com.priyanshu.trivio.core.designsystem.components.ListRow
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.ProgressRing
import com.priyanshu.trivio.core.designsystem.components.ScorePill
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.icon
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.HomeSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.ResumeStatus
import com.priyanshu.trivio.data.repository.ProfileRepository
import com.priyanshu.trivio.data.repository.SessionRepository
import com.priyanshu.trivio.core.designsystem.components.Pill
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.ui.text.style.TextOverflow
import com.priyanshu.trivio.core.designsystem.components.OrgLogo
import com.priyanshu.trivio.core.network.FeedDto
import com.priyanshu.trivio.core.network.QuestTodayDto
import com.priyanshu.trivio.data.repository.OpenSourceRepository
import com.priyanshu.trivio.data.repository.QuestRepository
import com.priyanshu.trivio.feature.quest.WeekDots
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val sessions: SessionRepository,
    private val quests: QuestRepository,
    private val openSource: OpenSourceRepository,
) : ViewModel() {
    val quest: StateFlow<QuestTodayDto?> = quests.today
    val questError: StateFlow<String?> = quests.error
    val feed: StateFlow<FeedDto?> = openSource.feed

    /** Greeting from the profile; stats and recent interviews from real interview history. */
    val state: StateFlow<HomeSummary?> =
        combine(profiles.profile, sessions.history, sessions.progress) { profile, history, progress ->
            val scored = history.orEmpty().mapNotNull { it.score }   // newest first
            HomeSummary(
                firstName = profile?.firstName ?: "there",
                readiness = if (scored.isEmpty()) 0 else scored.take(5).average().toInt(),
                weeklyChange = if (scored.size >= 2) scored[0] - scored[1] else 0,
                interviewsDone = history.orEmpty().size,
                averageScore = if (scored.isEmpty()) 0 else scored.average().toInt(),
                weakTopics = progress?.weak?.size ?: 0,
                questionBankReady = profile?.bank?.total?.let { it > 0 } == true,
                recent = history.orEmpty().take(3),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** One line under the greeting telling the user what Trivio has prepared. */
    val statusLine: StateFlow<String> =
        profiles.profile.map { p ->
            val bank = p?.bank
            when {
                p?.resume?.status == ResumeStatus.PROCESSING -> "We're reading your resume…"
                bank != null && bank.generating ->
                    "Preparing your questions… ${bank.ready.size} of ${Category.entries.size} topics ready"
                bank != null && bank.total > 0 ->
                    "${bank.total} questions ready from your resume" +
                        (if (p.github?.repos?.isNotEmpty() == true) " and GitHub" else "") + ". Let's practise."
                p?.resume?.status == ResumeStatus.READY -> "Your resume is ready. Let's practise."
                else -> "Add your resume in Profile for personalised questions."
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    init {
        viewModelScope.launch { sessions.refreshHistory(); sessions.refreshProgress() }
        // Asking for today's quest starts preparing it, so it's usually ready by the time it's tapped.
        // While it's being prepared, check back every few seconds so the card shows the title.
        viewModelScope.launch {
            quests.refreshToday()
            repeat(30) {
                val q = quests.today.value?.quest ?: return@launch
                if (q.status != "generating") return@launch
                delay(3_000)
                quests.quest(q.id)
            }
        }
        viewModelScope.launch { openSource.refreshFeed() }
        viewModelScope.launch {
            profiles.refresh()
            profiles.awaitParsing()
        }
    }
}

@Composable
fun HomeScreen(
    onStartInterview: () -> Unit,
    onOpenQuest: () -> Unit,
    onOpenSource: () -> Unit,
    onOpenReport: (String) -> Unit,
    onSeeAll: () -> Unit,
    onSeeProgress: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val statusLine by viewModel.statusLine.collectAsStateWithLifecycle()
    val quest by viewModel.quest.collectAsStateWithLifecycle()
    val questError by viewModel.questError.collectAsStateWithLifecycle()
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val home = state ?: return

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { BrandBar() }
        item {
            Column(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
                Text("Hi, ${home.firstName}", style = MaterialTheme.typography.headlineLarge, color = TrivioColors.Ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    statusLine,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TrivioColors.Violet,
                )
            }
        }
        item { ReadinessCard(home, onSeeProgress) }
        item { StatsCard(home, onSeeProgress) }
        item {
            PrimaryButton(
                text = "Start mock interview",
                onClick = onStartInterview,
                trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        item { QuestCard(quest, questError, onOpenQuest) }
        item { OpenSourceCard(feed, onOpenSource) }
        item {
            SectionHeader("Recent interviews", Modifier.padding(top = 12.dp), action = "View all", onAction = onSeeAll)
        }
        if (home.recent.isEmpty()) {
            item {
                Text(
                    "Your interviews and their scores will show up here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TrivioColors.Muted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        items(home.recent, key = { it.id }) { interview ->
            ListRow(
                title = interview.title,
                subtitle = "${interview.category.label} · ${interview.dateLabel} · ${interview.durationMin} min",
                leading = { IconBadge(interview.category.icon) },
                trailing = { interview.score?.let { ScorePill(it) } ?: Pill("Writing…", container = TrivioColors.Canvas, content = TrivioColors.Muted) },
                onClick = { onOpenReport(interview.id) },
            )
        }
    }
}

@Composable
private fun BrandBar() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrivioOrb(size = 40.dp, animated = false)
        Spacer(Modifier.width(6.dp))
        Text("Trivio", style = MaterialTheme.typography.titleLarge, color = TrivioColors.Ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ReadinessCard(home: HomeSummary, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(TrivioColors.Violet, TrivioColors.VioletDeep)))
            .clickable(onClick = onClick)
            .padding(22.dp),
    ) {
        Column {
            Text("Interview readiness", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(progress = home.readiness / 100f, size = 124.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${home.readiness}%", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                        Text("ready", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    val change = home.weeklyChange
                    Text(
                        when {
                            home.interviewsDone == 0 -> "No interviews yet"
                            change > 0 -> "Up $change points since last time"
                            change < 0 -> "Down ${-change} points since last time"
                            else -> "Keep going"
                        },
                        style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (home.interviewsDone == 0) "Do your first mock interview to see how ready you are."
                        else "Based on your last ${minOf(home.interviewsDone, 5)} interview${if (home.interviewsDone == 1) "" else "s"}. Fix weak topics to climb faster.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsCard(home: HomeSummary, onClick: () -> Unit) {
    SurfaceCard(padding = PaddingValues(vertical = 16.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Stat("${home.interviewsDone}", "Interviews", Modifier.weight(1f))
            StatDivider()
            Stat("${home.averageScore}", "Average score", Modifier.weight(1f))
            StatDivider()
            Stat("${home.weakTopics}", "Weak topics", Modifier.weight(1f), valueColor = TrivioColors.Weak)
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, valueColor: Color = TrivioColors.Ink) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = valueColor)
        Text(label, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
    }
}

@Composable
private fun StatDivider() {
    Box(Modifier.width(1.dp).height(36.dp).background(TrivioColors.Line))
}

/** Today's codebase-exploration quest: streak, the last 7 days, and what today's task is. */
@Composable
private fun QuestCard(today: QuestTodayDto?, error: String?, onOpen: () -> Unit) {
    val q = today?.quest
    val streak = today?.streak ?: 0
    SurfaceCard(padding = PaddingValues(18.dp), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                Icons.Rounded.LocalFireDepartment,
                container = if (streak > 0) TrivioColors.FairTint else TrivioColors.VioletTint,
                tint = if (streak > 0) TrivioColors.Fair else TrivioColors.Violet,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Today's quest", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Muted)
                Text(
                    when {
                        today == null && error != null -> "Connect GitHub to unlock daily code quests"
                        q == null || q.status == "generating" -> "Preparing a quest from your code…"
                        q.status == "failed" -> "Tap to try again"
                        q.status == "grading" -> "Checking your explanation…"
                        q.status == "done" -> "${q.title} · ${q.score}/100"
                        else -> q.title.orEmpty()
                    },
                    style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$streak", style = MaterialTheme.typography.headlineSmall,
                    color = if (streak > 0) TrivioColors.Fair else TrivioColors.Faint)
                Text("day streak", style = MaterialTheme.typography.labelSmall, color = TrivioColors.Muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeekDots(today?.week ?: List(7) { false })
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    today?.doneToday == true -> "Done for today. Next quest tomorrow."
                    q?.repo != null -> q.repo.substringAfter('/')
                    else -> "Explore your own repos, one quest a day"
                },
                style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (today?.doneToday != true) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = TrivioColors.Violet, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Followed GSoC organisations at a glance, with the number of new issues. */
@Composable
private fun OpenSourceCard(feed: FeedDto?, onOpen: () -> Unit) {
    val orgs = feed?.orgs.orEmpty()
    val unseen = feed?.unseen ?: 0
    SurfaceCard(padding = PaddingValues(18.dp), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (orgs.isEmpty()) {
                IconBadge(Icons.Rounded.Code, container = TrivioColors.Ink, tint = Color.White)
            } else {
                Box(Modifier.width((40 + 22 * (minOf(orgs.size, 3) - 1)).dp)) {
                    orgs.take(3).forEachIndexed { i, o ->
                        OrgLogo(o.logoUrl, o.name, size = 40.dp, modifier = Modifier.padding(start = (22 * i).dp))
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Open source · GSoC", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Muted)
                Text(
                    when {
                        orgs.isEmpty() -> "Follow organisations, get pinged on new issues"
                        unseen > 0 -> "$unseen new issue${if (unseen == 1) "" else "s"} to look at"
                        else -> "Following ${orgs.size} organisation${if (orgs.size == 1) "" else "s"}"
                    },
                    style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (unseen > 0) {
                Box(
                    Modifier.size(28.dp).background(TrivioColors.Violet, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (unseen > 99) "99+" else "$unseen", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            } else {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = TrivioColors.Violet, modifier = Modifier.size(18.dp))
            }
        }
    }
}
