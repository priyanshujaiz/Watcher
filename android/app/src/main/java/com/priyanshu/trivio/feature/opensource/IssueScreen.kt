package com.priyanshu.trivio.feature.opensource

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import com.priyanshu.trivio.core.designsystem.components.codeText
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderOpen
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.priyanshu.trivio.core.designsystem.components.FlowTopBar
import com.priyanshu.trivio.core.designsystem.components.OrgLogo
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.Pill
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.components.TrivioOrb
import com.priyanshu.trivio.core.designsystem.components.timeAgo
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.core.network.BriefDto
import com.priyanshu.trivio.core.network.OrgIssueDto
import com.priyanshu.trivio.data.repository.OpenSourceRepository
import com.priyanshu.trivio.navigation.IssueRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class IssueViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: OpenSourceRepository,
) : ViewModel() {
    private val id = savedState.toRoute<IssueRoute>().id

    private val _issue = MutableStateFlow(repo.issue(id))
    val issue: StateFlow<OrgIssueDto?> = _issue.asStateFlow()

    private val _brief = MutableStateFlow<BriefDto?>(null)
    val brief: StateFlow<BriefDto?> = _brief.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            if (_issue.value == null) {            // opened from a notification: load the feed first
                repo.refreshFeed()
                _issue.value = repo.issue(id)
            }
            loadBrief()
        }
    }

    fun loadBrief() {
        _error.value = null
        viewModelScope.launch {
            repo.brief(id).onSuccess { _brief.value = it }.onFailure { _error.value = it.message }
        }
    }
}

/** One issue from a followed organisation, with an AI brief on how to get started on it. */
@Composable
fun IssueScreen(onBack: () -> Unit, viewModel: IssueViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val issue by viewModel.issue.collectAsStateWithLifecycle()
    val brief by viewModel.brief.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val open = { issue?.url?.let { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        FlowTopBar(
            title = "Issue",
            subtitle = issue?.org,
            navIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            navLabel = "Back",
            onNav = onBack,
            trailing = {
                IconButton(onClick = { open() }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open on GitHub", tint = TrivioColors.Ink)
                }
            },
        )
        val i = issue ?: return@Column
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(i) }
            val b = brief
            when {
                b != null -> {
                    item { Summary(b) }
                    if (b.whereToLook.isNotEmpty()) {
                        item { SectionHeader("Where to look", Modifier.padding(top = 4.dp)) }
                        item { Paths(b.whereToLook) }
                    }
                    if (b.steps.isNotEmpty()) {
                        item { SectionHeader("First steps", Modifier.padding(top = 4.dp)) }
                        item { Steps(b.steps) }
                    }
                    item { SectionHeader("Comment to post", Modifier.padding(top = 4.dp)) }
                    item { CommentCard(b.comment) }
                }
                error != null -> item {
                    SurfaceCard {
                        Text(error!!, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Weak)
                        TextButton(onClick = viewModel::loadBrief) { Text("Try again", color = TrivioColors.Violet) }
                    }
                }
                else -> item { BriefLoading() }
            }
            item { PrimaryButton("Open issue on GitHub", onClick = { open() }, trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew) }
        }
    }
}

@Composable
private fun Header(i: OrgIssueDto) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OrgLogo(i.orgLogo, i.org, size = 28.dp)
            Spacer(Modifier.width(8.dp))
            Text("${i.repo} #${i.number} · ${timeAgo(i.openedAt)}", style = MaterialTheme.typography.labelMedium,
                color = TrivioColors.Muted)
        }
        Spacer(Modifier.height(10.dp))
        Text(i.title, style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Ink)
        if (i.labels.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                i.labels.take(5).forEach { Pill(it, container = TrivioColors.Surface, content = TrivioColors.Muted, singleLine = true) }
            }
        }
    }
}

@Composable
private fun BriefLoading() {
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrivioOrb(size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Reading the issue and the repository", style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink)
                Text("Your brief is ready in a few seconds.", style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
            }
        }
    }
}

@Composable
private fun Summary(b: BriefDto) {
    SurfaceCard {
        val beginner = b.difficulty.contains("beginner", ignoreCase = true)
        Pill(b.difficulty, container = if (beginner) TrivioColors.GoodTint else TrivioColors.FairTint,
            content = if (beginner) TrivioColors.Good else TrivioColors.Fair, singleLine = true)
        Spacer(Modifier.height(10.dp))
        Text(codeText(b.summary), style = MaterialTheme.typography.bodyLarge, color = TrivioColors.Ink)
        if (b.skills.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                b.skills.forEach { Pill(it, singleLine = true) }
            }
        }
    }
}

@Composable
private fun Paths(paths: List<String>) {
    SurfaceCard(padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        paths.forEach { p ->
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                // A path whose last part has an extension is a file; otherwise a folder.
                val isFile = p.trimEnd('/').substringAfterLast('/').contains('.')
                Icon(if (isFile) Icons.AutoMirrored.Rounded.InsertDriveFile else Icons.Rounded.FolderOpen, null,
                    tint = TrivioColors.Violet, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(p, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = TrivioColors.Ink)
            }
        }
    }
}

@Composable
private fun Steps(steps: List<String>) {
    SurfaceCard {
        steps.forEachIndexed { n, s ->
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(22.dp).background(TrivioColors.VioletTint, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${n + 1}", style = MaterialTheme.typography.labelSmall, color = TrivioColors.VioletDeep)
                }
                Spacer(Modifier.width(10.dp))
                Text(codeText(s), style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
            }
        }
    }
}

@Composable
private fun CommentCard(comment: String) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    SurfaceCard {
        Text(comment, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink,
            modifier = Modifier.fillMaxWidth().background(TrivioColors.VioletTint, MaterialTheme.shapes.medium).padding(12.dp))
        TextButton(onClick = { copy(context, comment); copied = true }) {
            Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, null, tint = TrivioColors.Violet,
                modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (copied) "Copied" else "Copy comment", style = MaterialTheme.typography.labelMedium, color = TrivioColors.Violet)
        }
    }
}

private fun copy(context: Context, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .setPrimaryClip(ClipData.newPlainText("Issue comment", text))
}
