package com.priyanshu.trivio.feature.profile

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.IconBadge
import com.priyanshu.trivio.core.designsystem.components.ListRow
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.Pill
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.Profile
import com.priyanshu.trivio.data.repository.InterviewRepository
import com.priyanshu.trivio.data.repository.ServerStatus
import com.priyanshu.trivio.data.repository.SystemRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    repo: InterviewRepository,
    private val system: SystemRepository,
) : ViewModel() {
    val profile: StateFlow<Profile?> =
        repo.profile().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _server = MutableStateFlow<ServerStatus>(ServerStatus.Checking)
    val server: StateFlow<ServerStatus> = _server.asStateFlow()

    init { checkServer() }

    fun checkServer() {
        _server.value = ServerStatus.Checking
        viewModelScope.launch { _server.value = system.serverStatus() }
    }
}

/** Who you are + the sources Trivio learns from (resume, GitHub) + settings. */
@Composable
fun ProfileScreen(viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.profile.collectAsStateWithLifecycle()
    val server by viewModel.server.collectAsStateWithLifecycle()
    val profile = state ?: return

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Header(profile) }

        item { SectionHeader("Interview sources", Modifier.padding(top = 8.dp)) }
        item {
            SourceCard(
                title = "Resume",
                detail = profile.resumeFile?.let { "$it\n${profile.resumeUpdated}" } ?: "No resume yet",
                action = if (profile.resumeFile != null) "Replace" else "Upload",
                icon = { IconBadge(Icons.Rounded.Description) },
            )
        }
        item {
            SourceCard(
                title = "GitHub",
                detail = profile.githubUser?.let { "@$it · ${profile.reposAnalysed} repos analysed" } ?: "Not connected",
                action = if (profile.githubUser != null) "Manage" else "Connect",
                icon = { IconBadge(Icons.Rounded.Code, container = TrivioColors.Ink, tint = Color.White) },
            )
        }

        item { SectionHeader("Skills found", Modifier.padding(top = 8.dp)) }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                profile.skills.forEach { Pill(it, container = TrivioColors.Surface, content = TrivioColors.Ink) }
            }
        }

        item { SectionHeader("Settings", Modifier.padding(top = 8.dp)) }
        item { ListRow("Notifications", "Reminders and new job alerts", leading = { IconBadge(Icons.Rounded.Notifications) }) }
        item { ListRow("Privacy and data", "Download or delete your data", leading = { IconBadge(Icons.Rounded.Shield) }) }
        item { ServerRow(server, onRetry = viewModel::checkServer) }
        item {
            ListRow(
                "Sign out",
                subtitle = null,
                leading = { IconBadge(Icons.AutoMirrored.Rounded.Logout, container = TrivioColors.WeakTint, tint = TrivioColors.Weak) },
                trailing = null,
            )
        }
    }
}

@Composable
private fun Header(profile: Profile) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Box(
            Modifier.size(64.dp).background(TrivioColors.Violet, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                profile.name.split(" ").take(2).joinToString("") { it.take(1) },
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
            )
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(profile.name, style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Ink)
            Text(profile.targetRole, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Muted)
        }
    }
}

@Composable
private fun SourceCard(title: String, detail: String, action: String, icon: @Composable () -> Unit) {
    SurfaceCard(padding = PaddingValues(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            icon()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
                Spacer(Modifier.height(2.dp))
                Text(detail, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
            }
            TextButton(onClick = { /* Phase 4 / 5 */ }) {
                Text(action, style = MaterialTheme.typography.labelMedium, color = TrivioColors.Violet)
            }
        }
    }
}

/** Backend connection status. Tap to check again. */
@Composable
private fun ServerRow(status: ServerStatus, onRetry: () -> Unit) {
    val (subtitle, dot) = when (status) {
        ServerStatus.Checking -> "Checking…" to TrivioColors.Faint
        ServerStatus.Offline -> "Can't reach the server. Is the backend running?" to TrivioColors.Weak
        is ServerStatus.Online -> when {
            !status.servicesOk -> "Connected, but the database or queue is down" to TrivioColors.Fair
            !status.aiReady -> "Connected. AI API key not set yet" to TrivioColors.Fair
            else -> "Connected. AI ready (${status.aiModel})" to TrivioColors.Good
        }
    }
    ListRow(
        title = "Server",
        subtitle = subtitle,
        leading = { IconBadge(Icons.Rounded.Dns) },
        trailing = { Box(Modifier.size(12.dp).background(dot, CircleShape)) },
        onClick = onRetry,
    )
}
