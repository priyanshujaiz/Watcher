package com.priyanshu.trivio.feature.setup

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.icon
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.Difficulty
import com.priyanshu.trivio.data.model.Round
import androidx.compose.runtime.key
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.priyanshu.trivio.data.model.BankInfo
import com.priyanshu.trivio.navigation.SetupRoute
import com.priyanshu.trivio.data.repository.InterviewRepository
import com.priyanshu.trivio.data.repository.ProfileRepository
import kotlinx.coroutines.flow.map
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SetupViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: InterviewRepository,
    profiles: ProfileRepository,
) : ViewModel() {
    /** Preselected category (e.g. from Progress → practise weak topics). */
    val initialCategory: Category =
        savedState.toRoute<SetupRoute>().category?.let { runCatching { Category.valueOf(it) }.getOrNull() } ?: Category.PROJECTS

    fun rounds(category: Category): List<Round> = repo.rounds(category)

    val bank: StateFlow<BankInfo?> = profiles.profile.map { it?.bank }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Pick a category, then one of its rounds (interviewer + level), then start. */
@Composable
fun SetupScreen(
    onClose: () -> Unit,
    onStart: (Category, Round) -> Unit,
    viewModel: SetupViewModel = hiltViewModel(),
) {
    val bank by viewModel.bank.collectAsStateWithLifecycle()
    var category by remember { mutableStateOf(viewModel.initialCategory) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        FlowTopBar(
            title = "New interview",
            navIcon = Icons.Rounded.Close,
            navLabel = "Close",
            onNav = onClose,
        )
        Column(Modifier.padding(horizontal = PagePadding)) {
            Spacer(Modifier.height(8.dp))
            Text("Choose your interview", style = MaterialTheme.typography.headlineLarge, color = TrivioColors.Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "Questions come from your resume and GitHub. Up to 10 questions per interview.",
                style = MaterialTheme.typography.bodyMedium,
                color = TrivioColors.Muted,
            )
        }
        Spacer(Modifier.height(18.dp))
        CategoryChips(selected = category, onSelect = { category = it })
        Column(Modifier.padding(horizontal = PagePadding, vertical = 10.dp)) {
            Text(category.blurb, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
            Spacer(Modifier.height(4.dp))
            val ready = bank?.ready?.get(category) ?: 0
            Text(
                when {
                    ready > 0 -> "$ready personalised questions ready"
                    bank?.pending?.contains(category) == true -> "Preparing personalised questions…"
                    else -> "Add your resume in Profile for personalised questions"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (ready > 0) TrivioColors.Good else TrivioColors.Violet,
            )
        }

        // A fresh pager per category, so switching modes shows that mode's rounds from the first.
        key(category) {
            RoundPager(viewModel.rounds(category), category, onStart, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CategoryChips(selected: Category, onSelect: (Category) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PagePadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Category.entries.forEach { c ->
            val isSelected = c == selected
            val bg by animateColorAsState(if (isSelected) TrivioColors.Ink else TrivioColors.Surface, label = "chipBg")
            val fg by animateColorAsState(if (isSelected) TrivioColors.Surface else TrivioColors.Ink, label = "chipFg")
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.dp, if (isSelected) bg else TrivioColors.Line, CircleShape)
                    .clickable { onSelect(c) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(c.icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(c.label, style = MaterialTheme.typography.labelMedium, color = fg)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoundPager(
    rounds: List<Round>,
    category: Category,
    onStart: (Category, Round) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pager = rememberPagerState { rounds.size }
    val current = rounds[pager.currentPage]

    Column(modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 36.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.weight(1f),
        ) { page ->
            RoundCard(rounds[page], isCurrent = page == pager.currentPage)
        }
        // Page dots
        Row(
            Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            rounds.indices.forEach { i ->
                val active = i == pager.currentPage
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(width = if (active) 18.dp else 6.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(if (active) TrivioColors.Violet else TrivioColors.Line),
                )
            }
        }
        Column(Modifier.padding(horizontal = PagePadding).padding(bottom = 12.dp)) {
            PrimaryButton(
                text = "Start ${current.title.lowercase().replaceFirstChar { it.uppercase() }}",
                onClick = { onStart(category, current) },
                trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "About 25 minutes · you can end anytime",
                style = MaterialTheme.typography.bodySmall,
                color = TrivioColors.Faint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RoundCard(round: Round, isCurrent: Boolean) {
    Column(
        Modifier
            .fillMaxSize()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(
                Brush.verticalGradient(listOf(TrivioColors.Surface, TrivioColors.VioletTint)),
            )
            .border(1.dp, TrivioColors.Line, MaterialTheme.shapes.extraLarge)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            DifficultyTag(round.level)
        }
        Spacer(Modifier.weight(0.3f))
        TrivioOrb(size = 150.dp, animated = isCurrent)
        Spacer(Modifier.weight(0.3f))
        Text(round.title, style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Ink,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(round.tagline, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Violet)
        Spacer(Modifier.height(10.dp))
        Text(
            round.style,
            style = MaterialTheme.typography.bodySmall,
            color = TrivioColors.Muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            round.focus.forEach { Pill(it, container = TrivioColors.Surface) }
        }
        Spacer(Modifier.weight(0.2f))
    }
}

/** Three small bars, filled by difficulty, plus the label. */
@Composable
private fun DifficultyTag(difficulty: Difficulty) {
    val filled = difficulty.ordinal + 1
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.Bottom) {
            repeat(3) { i ->
                Box(
                    Modifier
                        .padding(end = 2.dp)
                        .size(width = 4.dp, height = (8 + i * 3).dp)
                        .clip(CircleShape)
                        .background(if (i < filled) TrivioColors.Violet else TrivioColors.Line),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(difficulty.label, style = MaterialTheme.typography.labelSmall, color = TrivioColors.Muted)
    }
}
