package com.priyanshu.trivio.feature.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.priyanshu.trivio.core.designsystem.components.IconBadge
import com.priyanshu.trivio.core.designsystem.components.ListRow
import com.priyanshu.trivio.core.designsystem.components.PagePadding
import com.priyanshu.trivio.core.designsystem.components.Pill
import com.priyanshu.trivio.core.designsystem.components.PrimaryButton
import com.priyanshu.trivio.core.designsystem.components.SectionHeader
import com.priyanshu.trivio.core.designsystem.components.SurfaceCard
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.data.model.EducationItem
import com.priyanshu.trivio.data.model.ExperienceItem
import com.priyanshu.trivio.data.model.GitHubInfo
import com.priyanshu.trivio.data.model.RepoItem
import com.priyanshu.trivio.data.model.Profile
import com.priyanshu.trivio.data.model.ProjectItem
import com.priyanshu.trivio.data.model.ResumeInfo
import com.priyanshu.trivio.data.model.ResumeStatus
import com.priyanshu.trivio.data.repository.ProfileRepository
import com.priyanshu.trivio.data.repository.ServerStatus
import com.priyanshu.trivio.data.repository.SystemRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val system: SystemRepository,
) : ViewModel() {
    val profile: StateFlow<Profile?> = profiles.profile

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val _uploading = MutableStateFlow(false)
    val uploading: StateFlow<Boolean> = _uploading.asStateFlow()

    private val _uploadError = MutableStateFlow<String?>(null)
    val uploadError: StateFlow<String?> = _uploadError.asStateFlow()

    private val _server = MutableStateFlow<ServerStatus>(ServerStatus.Checking)
    val server: StateFlow<ServerStatus> = _server.asStateFlow()

    init {
        load()
        checkServer()
    }

    fun load() {
        viewModelScope.launch {
            _loadError.value = profiles.refresh()
            profiles.awaitParsing()
        }
    }

    fun upload(uri: Uri) {
        viewModelScope.launch {
            _uploading.value = true
            _uploadError.value = null
            _uploadError.value = profiles.uploadResume(uri)
            _uploading.value = false
            profiles.awaitParsing()
        }
    }

    private val _githubError = MutableStateFlow<String?>(null)
    val githubError: StateFlow<String?> = _githubError.asStateFlow()

    fun connectGitHub(username: String) {
        viewModelScope.launch {
            _githubError.value = profiles.connectGitHub(username)
            profiles.awaitParsing()
        }
    }

    fun disconnectGitHub() {
        viewModelScope.launch {
            _githubError.value = profiles.disconnectGitHub()
            profiles.awaitParsing()
        }
    }

    fun checkServer() {
        _server.value = ServerStatus.Checking
        viewModelScope.launch { _server.value = system.serverStatus() }
    }
}

/** Who you are (from your resume) + interview sources + settings. */
@Composable
fun ProfileScreen(viewModel: ProfileViewModel = hiltViewModel()) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val loadError by viewModel.loadError.collectAsStateWithLifecycle()
    val uploading by viewModel.uploading.collectAsStateWithLifecycle()
    val uploadError by viewModel.uploadError.collectAsStateWithLifecycle()
    val server by viewModel.server.collectAsStateWithLifecycle()
    val githubError by viewModel.githubError.collectAsStateWithLifecycle()
    var showGitHubDialog by remember { mutableStateOf(false) }

    if (showGitHubDialog) {
        GitHubDialog(
            current = profile?.github?.username,
            onConnect = { viewModel.connectGitHub(it); showGitHubDialog = false },
            onDisconnect = { viewModel.disconnectGitHub(); showGitHubDialog = false },
            onDismiss = { showGitHubDialog = false },
        )
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.upload(uri)
    }
    val pickPdf = { picker.launch(arrayOf("application/pdf")) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Header(profile) }

        if (loadError != null && profile == null) {
            item { ErrorCard(loadError!!, onRetry = viewModel::load) }
        }

        item { SectionHeader("Interview sources", Modifier.padding(top = 8.dp)) }
        item { ResumeCard(profile?.resume, uploading, uploadError, onPick = pickPdf) }
        item { GitHubCard(profile?.github, githubError, onManage = { showGitHubDialog = true }) }

        val p = profile
        if (p != null && p.hasParsedData) {
            item { SectionHeader("Skills found", Modifier.padding(top = 8.dp)) }
            item { SkillsBlock(p) }

            if (p.projects.isNotEmpty()) {
                item { SectionHeader("Projects", Modifier.padding(top = 8.dp)) }
                items(p.projects) { ProjectCard(it) }
            }
            val repos = p.github?.repos.orEmpty()
            if (repos.isNotEmpty()) {
                item { SectionHeader("From GitHub", Modifier.padding(top = 8.dp)) }
                items(repos) { RepoCard(it) }
            }
            if (p.experience.isNotEmpty()) {
                item { SectionHeader("Experience", Modifier.padding(top = 8.dp)) }
                items(p.experience) { ExperienceCard(it) }
            }
            if (p.education.isNotEmpty()) {
                item { SectionHeader("Education", Modifier.padding(top = 8.dp)) }
                item { EducationCard(p.education) }
            }
            if (p.achievements.isNotEmpty()) {
                item { SectionHeader("Achievements", Modifier.padding(top = 8.dp)) }
                item { BulletCard(p.achievements) }
            }
        } else if (p != null && p.resume == null) {
            item { EmptyResume(onPick = pickPdf) }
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

// ------------------------------------------------------------------ header

@Composable
private fun Header(profile: Profile?) {
    val name = profile?.name
    Column(Modifier.padding(bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp).background(TrivioColors.Violet, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name?.split(" ")?.filter { it.isNotBlank() }?.take(2)?.joinToString("") { it.take(1).uppercase() } ?: "?",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(name ?: "Your profile", style = MaterialTheme.typography.headlineSmall, color = TrivioColors.Ink)
                Text(
                    profile?.targetRole ?: "Upload your resume to get started",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TrivioColors.Muted,
                )
            }
        }
        profile?.headline?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.ErrorOutline, container = TrivioColors.WeakTint, tint = TrivioColors.Weak)
            Spacer(Modifier.width(14.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink, modifier = Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text("Retry", color = TrivioColors.Violet) }
        }
    }
}

// ------------------------------------------------------------------ sources

@Composable
private fun ResumeCard(resume: ResumeInfo?, uploading: Boolean, uploadError: String?, onPick: () -> Unit) {
    SurfaceCard(padding = PaddingValues(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Description)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Resume", style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
                Spacer(Modifier.height(2.dp))
                val (detail, color) = when {
                    uploading -> "Uploading…" to TrivioColors.Muted
                    resume == null -> "No resume yet" to TrivioColors.Muted
                    resume.status == ResumeStatus.PROCESSING -> "Analysing your resume…" to TrivioColors.Violet
                    resume.status == ResumeStatus.FAILED -> (resume.error ?: "Couldn't read this resume") to TrivioColors.Weak
                    else -> "${resume.filename}\nAnalysed ${resume.uploadedLabel}" to TrivioColors.Muted
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (uploadError != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(uploadError, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Weak)
                }
            }
            val busy = uploading || resume?.status == ResumeStatus.PROCESSING
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 14.dp).size(22.dp),
                    color = TrivioColors.Violet,
                    trackColor = TrivioColors.VioletTint,
                    strokeWidth = 2.5.dp,
                )
            } else {
                TextButton(onClick = onPick) {
                    Text(
                        when {
                            resume == null -> "Upload"
                            resume.status == ResumeStatus.FAILED -> "Try again"
                            else -> "Replace"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TrivioColors.Violet,
                    )
                }
            }
        }
    }
}

@Composable
private fun GitHubCard(github: GitHubInfo?, error: String?, onManage: () -> Unit) {
    SurfaceCard(padding = PaddingValues(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Code, container = TrivioColors.Ink, tint = Color.White)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("GitHub", style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
                Spacer(Modifier.height(2.dp))
                val (detail, color) = when {
                    github == null -> "Add your username to include your repos" to TrivioColors.Muted
                    github.status == ResumeStatus.PROCESSING -> "Reading @${github.username}'s repositories…" to TrivioColors.Violet
                    github.status == ResumeStatus.FAILED -> (github.error ?: "Couldn't analyse this account") to TrivioColors.Weak
                    else -> "@${github.username} · ${github.repos.size} repos analysed" to TrivioColors.Muted
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(error, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Weak)
                }
            }
            if (github?.status == ResumeStatus.PROCESSING) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(horizontal = 14.dp).size(22.dp),
                    color = TrivioColors.Violet,
                    trackColor = TrivioColors.VioletTint,
                    strokeWidth = 2.5.dp,
                )
            } else {
                TextButton(onClick = onManage) {
                    Text(
                        when {
                            github == null -> "Connect"
                            github.status == ResumeStatus.FAILED -> "Try again"
                            else -> "Change"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TrivioColors.Violet,
                    )
                }
            }
        }
    }
}

@Composable
private fun GitHubDialog(
    current: String?,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    var username by remember { mutableStateOf(current.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TrivioColors.Surface,
        title = { Text("Connect GitHub", style = MaterialTheme.typography.titleLarge, color = TrivioColors.Ink) },
        text = {
            Column {
                Text(
                    "Trivio reads your public repositories to ask about your real code. No sign-in needed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TrivioColors.Muted,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.trim() },
                    label = { Text("GitHub username") },
                    placeholder = { Text("e.g. octocat") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (username.isNotBlank()) onConnect(username) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConnect(username) }, enabled = username.isNotBlank()) {
                Text("Analyse", color = if (username.isNotBlank()) TrivioColors.Violet else TrivioColors.Faint)
            }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = onDisconnect) { Text("Disconnect", color = TrivioColors.Weak) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = TrivioColors.Muted) }
            }
        },
    )
}

@Composable
private fun RepoCard(repo: RepoItem) {
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Code, null, tint = TrivioColors.Ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(repo.name, style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
        }
        Spacer(Modifier.height(6.dp))
        Text(repo.summary, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted, maxLines = 4, overflow = TextOverflow.Ellipsis)
        if (repo.stack.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                repo.stack.take(5).forEach { Pill(it) }
            }
        }
    }
}

@Composable
private fun EmptyResume(onPick: () -> Unit) {
    SurfaceCard(padding = PaddingValues(20.dp)) {
        Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = TrivioColors.Violet, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(10.dp))
        Text("Add your resume", style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Trivio reads your skills, projects and experience, then asks the questions a real interviewer would.",
            style = MaterialTheme.typography.bodyMedium,
            color = TrivioColors.Muted,
        )
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Upload resume (PDF)", onClick = onPick, trailingIcon = Icons.Rounded.UploadFile)
    }
}

// ------------------------------------------------------------------ parsed resume

private const val SKILLS_COLLAPSED = 14

@Composable
private fun SkillsBlock(profile: Profile) {
    var expanded by remember { mutableStateOf(false) }
    val shown = if (expanded) profile.skills else profile.skills.take(SKILLS_COLLAPSED)
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { Pill(it.name, container = TrivioColors.Surface, content = TrivioColors.Ink) }
        }
        if (profile.skills.size > SKILLS_COLLAPSED) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(
                    if (expanded) "Show fewer" else "Show all ${profile.skills.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TrivioColors.Violet,
                )
            }
        }
    }
}

@Composable
private fun ProjectCard(project: ProjectItem) {
    // Resume titles often read "Name -- tagline": show the tagline as a subtitle.
    val parts = project.name.split(" -- ", " — ", limit = 2)
    SurfaceCard {
        Text(parts[0], style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
        val sub = listOfNotNull(parts.getOrNull(1), project.period).joinToString(" · ")
        if (sub.isNotEmpty()) {
            Text(sub, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
        }
        Spacer(Modifier.height(8.dp))
        Text(project.summary, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
        Bullets(project.highlights.take(2))
        if (project.tech.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                project.tech.forEach { Pill(it) }
            }
        }
    }
}

@Composable
private fun ExperienceCard(item: ExperienceItem) {
    SurfaceCard {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(Icons.Rounded.WorkOutline, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(item.role, style = MaterialTheme.typography.titleMedium, color = TrivioColors.Ink)
                Text(
                    listOfNotNull(item.organization, item.period).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TrivioColors.Muted,
                )
                Bullets(item.highlights.take(2))
            }
        }
    }
}

@Composable
private fun EducationCard(items: List<EducationItem>) {
    SurfaceCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        items.forEachIndexed { i, e ->
            if (i > 0) HorizontalDivider(color = TrivioColors.Line)
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.School, null, tint = TrivioColors.Violet, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.degree, style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink)
                    Text(
                        listOfNotNull(e.institution, e.year).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = TrivioColors.Muted,
                    )
                }
                e.score?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink) }
            }
        }
    }
}

@Composable
private fun BulletCard(lines: List<String>) {
    SurfaceCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        lines.forEachIndexed { i, line ->
            if (i > 0) HorizontalDivider(color = TrivioColors.Line)
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = TrivioColors.Fair, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(line, style = MaterialTheme.typography.bodyMedium, color = TrivioColors.Ink)
            }
        }
    }
}

@Composable
private fun Bullets(lines: List<String>) {
    lines.forEach { line ->
        Spacer(Modifier.height(6.dp))
        Row {
            Text("•", style = MaterialTheme.typography.bodySmall, color = TrivioColors.Violet)
            Spacer(Modifier.width(8.dp))
            Text(line, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted)
        }
    }
}

// ------------------------------------------------------------------ settings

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
