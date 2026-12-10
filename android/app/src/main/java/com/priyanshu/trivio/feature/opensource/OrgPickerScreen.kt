package com.priyanshu.trivio.feature.opensource

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.core.network.GsocOrgDto
import com.priyanshu.trivio.core.notify.IssueNotifier
import com.priyanshu.trivio.data.repository.OpenSourceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class OrgPickerViewModel @Inject constructor(private val repo: OpenSourceRepository) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _orgs = MutableStateFlow<List<GsocOrgDto>?>(null)
    val orgs: StateFlow<List<GsocOrgDto>?> = _orgs.asStateFlow()

    private val _busy = MutableStateFlow<Set<String>>(emptySet())   // slugs being followed / unfollowed
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            _query.debounce(250).distinctUntilChanged().collect { q ->
                repo.orgs(q).onSuccess { _orgs.value = it; _error.value = null }.onFailure { _error.value = it.message }
            }
        }
    }

    fun onQuery(q: String) { _query.value = q }

    fun toggle(org: GsocOrgDto) {
        if (org.slug in _busy.value) return
        _busy.value += org.slug
        viewModelScope.launch {
            val r = if (org.followed) repo.unfollow(org.slug) else repo.follow(org.slug)
            r.onSuccess {
                _orgs.value = _orgs.value?.map { if (it.slug == org.slug) it.copy(followed = !org.followed) else it }
            }.onFailure { _error.value = it.message }
            _busy.value -= org.slug
        }
    }
}

/** Every organisation in the latest Google Summer of Code; follow the ones you want to contribute to. */
@Composable
fun OrgPickerScreen(onBack: () -> Unit, viewModel: OrgPickerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val query by viewModel.query.collectAsStateWithLifecycle()
    val orgs by viewModel.orgs.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun toggle(org: GsocOrgDto) {
        // Following the first organisation: ask once to allow issue notifications.
        if (!org.followed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !IssueNotifier.canNotify(context)) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.toggle(org)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        FlowTopBar(
            title = "Organisations",
            subtitle = orgs?.firstOrNull()?.let { "Google Summer of Code ${it.year}" },
            navIcon = Icons.AutoMirrored.Rounded.ArrowBack,
            navLabel = "Back",
            onNav = onBack,
        )
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQuery,
            placeholder = { Text("Search by name or tech, e.g. python, rust, ml") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TrivioColors.Muted) },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp),
        )
        error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Weak,
                modifier = Modifier.padding(horizontal = PagePadding))
        }
        val list = orgs
        if (list == null) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = TrivioColors.Violet)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 4.dp, bottom = 24.dp),
            ) {
                item {
                    Text(
                        "${list.size} organisation${if (list.size == 1) "" else "s"}" +
                            (if (query.isBlank()) "" else " match “${query.trim()}”"),
                        style = MaterialTheme.typography.labelMedium, color = TrivioColors.Muted,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(list, key = { it.slug }) { org -> OrgRow(org, busy = org.slug in busy, onToggle = { toggle(org) }) }
            }
        }
    }
}

@Composable
private fun OrgRow(org: GsocOrgDto, busy: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        OrgLogo(org.logoUrl, org.name, size = 48.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(org.name, style = MaterialTheme.typography.titleSmall, color = TrivioColors.Ink, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(org.tagline, style = MaterialTheme.typography.bodySmall, color = TrivioColors.Muted, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            if (org.techTags.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    org.techTags.take(2).forEach { Pill(it, container = TrivioColors.Surface, content = TrivioColors.Muted, singleLine = true) }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        FollowButton(org, busy, onToggle)
    }
}

@Composable
private fun FollowButton(org: GsocOrgDto, busy: Boolean, onClick: () -> Unit) {
    val enabled = org.onGithub && !busy
    val following = org.followed
    Row(
        Modifier
            .background(if (following) TrivioColors.Violet else TrivioColors.Surface, CircleShape)
            .border(1.dp, if (following) TrivioColors.Violet else TrivioColors.Line, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            busy -> CircularProgressIndicator(color = if (following) TrivioColors.Surface else TrivioColors.Violet,
                strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
            following -> Icon(Icons.Rounded.Check, null, tint = TrivioColors.Surface, modifier = Modifier.size(16.dp))
            else -> Unit
        }
        if (busy || following) Spacer(Modifier.width(6.dp))
        Text(
            when {
                !org.onGithub -> "Not on GitHub"
                following -> "Following"
                else -> "Follow"
            },
            style = MaterialTheme.typography.labelMedium,
            color = when {
                following -> TrivioColors.Surface
                org.onGithub -> TrivioColors.Violet
                else -> TrivioColors.Faint
            },
        )
    }
}
