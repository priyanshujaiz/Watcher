package com.priyanshu.trivio.feature.opensource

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.FlowTopBar
import com.priyanshu.trivio.core.designsystem.components.OrgLogo
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.Pill
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.timeAgo
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.core.network.FeedDto
import com.priyanshu.trivio.core.network.FollowedOrgDto
import com.priyanshu.trivio.core.network.OrgIssueDto
import com.priyanshu.trivio.data.repository.OpenSourceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OpenSourceViewModel @Inject constructor(private val repo: OpenSourceRepository) : ViewModel() {
    val feed: StateFlow<FeedDto?> = repo.feed

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init { refresh() }

    /** Shows what's stored at once, then asks GitHub for anything newer. */
    fun refresh() {
        viewModelScope.launch {
            _error.value = repo.refreshFeed().exceptionOrNull()?.message
            if (repo.feed.value?.orgs.isNullOrEmpty()) return@launch
            _checking.value = true
            repo.check().onFailure { _error.value = it.message }
            _checking.value = false
        }
    }

    /** Leaving the screen: everything shown has been seen. */
    fun markSeen() {
        if ((repo.feed.value?.unseen ?: 0) > 0) viewModelScope.launch { repo.markSeen() }
    }
}

/** New issues from the Google Summer of Code organisations you follow. */
@Composable
fun OpenSourceScreen(
    onBack: () -> Unit,
    onBrowse: () -> Unit,
    onOpenIssue: (String) -> Unit,
    viewModel: OpenSourceViewModel = hiltViewModel(),
) {
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val checking by viewModel.checking.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var org by rememberSaveable { mutableStateOf<String?>(null) }        // filter: organisation name
    var beginnerOnly by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { viewModel.markSeen() } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        FlowTopBar(
            title = "Open source",
            subtitle = "Google Summer of Code",
            navIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            navLabel = "Back",
            onNav = onBack,
            trailing = {
                if (checking) {
                    CircularProgressIndicator(color = TrivioColors.Violet, strokeWidth = 2.dp,
                        modifier = Modifier.padding(12.dp).size(20.dp))
                } else {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Check for new issues", tint = TrivioColors.Ink)
                    }
                }
            },
        )
        val f = feed
        when {
            f == null && error != null -> Centered(error!!)
            f == null -> Unit
            f.orgs.isEmpty() -> EmptyFollow(onBrowse)
            else -> {
                val issues = f.issues.filter { (org == null || it.org == org) && (!beginnerOnly || it.beginner) }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item { FollowedRow(f.orgs, selected = org, onSelect = { org = if (org == it) null else it }, onBrowse = onBrowse) }
                    item {
                        Row(Modifier.padding(horizontal = PagePadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip("All issues", selected = !beginnerOnly) { beginnerOnly = false }
                            FilterChip("Good first issues", selected = beginnerOnly) { beginnerOnly = true }
                        }
                    }
                    error?.let { item { Text(it, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Weak,
                        modifier = Modifier.padding(horizontal = PagePadding)) } }
                    if (issues.isEmpty()) {
                        item {
                            Text(
                                if (beginnerOnly) "No beginner-labelled issues in the last week. Check back later."
                                else "No new issues in the last week. You'll get a notification when one opens.",
                                style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted,
                                modifier = Modifier.padding(horizontal = PagePadding, vertical = 16.dp),
                            )
                        }
                    }
                    items(issues, key = { it.id }) { IssueRow(it, onClick = { onOpenIssue(it.id) }) }
                }
            }
        }
    }
}

@Composable
private fun FollowedRow(orgs: List<FollowedOrgDto>, selected: String?, onSelect: (String) -> Unit, onBrowse: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PagePadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        orgs.forEach { o ->
            Column(
                Modifier.width(64.dp).clickable { onSelect(o.name) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    OrgLogo(o.logoUrl, o.name, size = 56.dp,
                        modifier = if (selected == o.name) Modifier.border(2.dp, TrivioColors.Violet, MaterialTheme.shapes.medium) else Modifier)
                    if (o.unseen > 0) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(2.dp).size(18.dp).background(TrivioColors.Violet, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (o.unseen > 9) "9+" else "${o.unseen}", style = MaterialTheme.typography.labelSmall,
                                color = TrivioColors.Surface)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(o.name, style = MaterialTheme.typography.labelSmall, color = TrivioColors.Ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        Column(Modifier.width(64.dp).clickable(onClick = onBrowse), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(56.dp).border(1.5.dp, TrivioColors.Line, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, contentDescription = null, tint = TrivioColors.Violet) }
            Spacer(Modifier.height(6.dp))
            Text("Follow", style = MaterialTheme.typography.labelSmall, color = TrivioColors.Violet)
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) TrivioColors.Surface else TrivioColors.Ink,
        modifier = Modifier
            .background(if (selected) TrivioColors.Ink else TrivioColors.Surface, CircleShape)
            .border(1.dp, if (selected) TrivioColors.Ink else TrivioColors.Line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun IssueRow(i: OrgIssueDto, onClick: () -> Unit) {
    SurfaceCard(modifier = Modifier.padding(horizontal = PagePadding), padding = PaddingValues(16.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OrgLogo(i.orgLogo, i.org, size = 22.dp)
            Spacer(Modifier.width(8.dp))
            Text("${i.repo.substringAfter('/')} #${i.number}", style = MaterialTheme.typography.labelMedium,
                color = TrivioColors.Muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(timeAgo(i.openedAt), style = MaterialTheme.typography.labelSmall, color = TrivioColors.Faint)
            if (!i.seen) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(8.dp).background(TrivioColors.Violet, CircleShape))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(i.title, style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink, maxLines = 3,
            overflow = TextOverflow.Ellipsis)
        val labels = buildList {
            if (i.beginner) add("Good first issue")
            addAll(i.labels.filterNot { i.beginner && it.contains("first", ignoreCase = true) }.take(2))
        }
        if (labels.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.forEachIndexed { n, l ->
                    if (n == 0 && i.beginner) Pill(l, container = TrivioColors.GoodTint, content = TrivioColors.Good, singleLine = true)
                    else Pill(l, container = TrivioColors.Canvas, content = TrivioColors.Muted, singleLine = true)
                }
            }
        }
    }
}

@Composable
private fun EmptyFollow(onBrowse: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(PagePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TrivioOrb(size = 130.dp, animated = false)
        Spacer(Modifier.height(18.dp))
        Text("Follow GSoC organisations", style = MaterialTheme.typography.titleLarge, color = TrivioColors.Ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "Pick the organisations you want to contribute to. New issues in any of their repositories show " +
                "up here, and your phone pings you when one opens.",
            style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        PrimaryButton("Browse organisations", onClick = onBrowse)
    }
}

@Composable
private fun Centered(text: String) {
    Box(Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = TrivioColors.Weak, textAlign = TextAlign.Center)
    }
}
