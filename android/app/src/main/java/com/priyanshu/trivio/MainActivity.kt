package com.priyanshu.trivio

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.priyanshu.trivio.core.designsystem.theme.TrivioTheme
import com.priyanshu.trivio.core.notify.IssueNotifier
import com.priyanshu.trivio.navigation.DeepLink
import com.priyanshu.trivio.navigation.TrivioNavHost
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val deepLink = MutableStateFlow<DeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light app: dark status/navigation bar icons on a transparent background.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        if (savedInstanceState == null) deepLink.value = intent.toDeepLink()
        val prefs = getSharedPreferences("trivio", MODE_PRIVATE)
        val onboarded = prefs.getBoolean(ONBOARDED, false)
        setContent {
            val link by deepLink.collectAsStateWithLifecycle()
            TrivioTheme {
                TrivioNavHost(
                    startAtHome = onboarded,
                    onOnboarded = { prefs.edit { putBoolean(ONBOARDED, true) } },
                    deepLink = link,
                    onDeepLinkHandled = { deepLink.value = null },
                )
            }
        }
    }

    /** A notification tapped while the app is already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.toDeepLink()?.let { deepLink.value = it }
    }

    private fun Intent.toDeepLink(): DeepLink? = when {
        getStringExtra(IssueNotifier.EXTRA_ISSUE) != null -> DeepLink.Issue(getStringExtra(IssueNotifier.EXTRA_ISSUE)!!)
        getBooleanExtra(IssueNotifier.EXTRA_FEED, false) -> DeepLink.Feed
        else -> null
    }

    private companion object {
        const val ONBOARDED = "onboarded"
    }
}
