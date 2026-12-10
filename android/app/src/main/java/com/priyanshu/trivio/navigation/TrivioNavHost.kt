package com.priyanshu.trivio.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.priyanshu.trivio.core.designsystem.theme.TrivioColors
import com.priyanshu.trivio.feature.auth.LoginScreen
import com.priyanshu.trivio.feature.home.HomeScreen
import com.priyanshu.trivio.feature.interview.InterviewScreen
import com.priyanshu.trivio.feature.interviews.InterviewsScreen
import com.priyanshu.trivio.feature.match.MatchDetailScreen
import com.priyanshu.trivio.feature.match.MatchScreen
import com.priyanshu.trivio.feature.opensource.IssueScreen
import com.priyanshu.trivio.feature.opensource.OpenSourceScreen
import com.priyanshu.trivio.feature.opensource.OrgPickerScreen
import com.priyanshu.trivio.feature.quest.QuestScreen
import com.priyanshu.trivio.feature.profile.ProfileScreen
import com.priyanshu.trivio.feature.progress.ProgressScreen
import com.priyanshu.trivio.feature.report.ReportScreen
import com.priyanshu.trivio.feature.setup.SetupScreen

/** Where a notification asks the app to go. */
sealed interface DeepLink {
    data class Issue(val id: String) : DeepLink
    data object Feed : DeepLink
}

/**
 * @param startAtHome skip the welcome screen (it's shown until "Get started" is tapped once)
 * @param deepLink a destination from a notification tap, consumed with [onDeepLinkHandled]
 */
@Composable
fun TrivioNavHost(
    startAtHome: Boolean,
    onOnboarded: () -> Unit,
    deepLink: DeepLink?,
    onDeepLinkHandled: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val showTabs = Tab.entries.any { destination.isTab(it) }

    LaunchedEffect(deepLink, backStack != null) {
        val link = deepLink ?: return@LaunchedEffect
        if (backStack == null) return@LaunchedEffect
        if (destination?.hasRoute(LoginRoute::class) == true) {
            onOnboarded()
            navController.navigate(HomeRoute) { popUpTo(LoginRoute) { inclusive = true } }
        }
        when (link) {
            is DeepLink.Issue -> navController.navigate(IssueRoute(link.id))
            DeepLink.Feed -> navController.navigate(OpenSourceRoute)
        }
        onDeepLinkHandled()
    }

    Scaffold(
        containerColor = TrivioColors.Canvas,
        // Screens handle status/navigation bar insets themselves.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (showTabs) TrivioBottomBar(destination, navController) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            NavHost(navController = navController, startDestination = if (startAtHome) HomeRoute else LoginRoute) {
                composable<LoginRoute> {
                    LoginScreen(onContinue = {
                        onOnboarded()
                        navController.navigate(HomeRoute) { popUpTo(LoginRoute) { inclusive = true } }
                    })
                }
                composable<HomeRoute> {
                    HomeScreen(
                        onStartInterview = { navController.navigate(SetupRoute()) },
                        onOpenQuest = { navController.navigate(QuestRoute) },
                        onOpenSource = { navController.navigate(OpenSourceRoute) },
                        onOpenReport = { navController.navigate(ReportRoute(it)) },
                        onSeeAll = { navController.switchTab(Tab.INTERVIEWS) },
                        onSeeProgress = { navController.switchTab(Tab.PROGRESS) },
                    )
                }
                composable<InterviewsRoute> {
                    InterviewsScreen(
                        onStartInterview = { navController.navigate(SetupRoute()) },
                        onOpenReport = { navController.navigate(ReportRoute(it)) },
                    )
                }
                composable<MatchRoute> {
                    MatchScreen(onOpen = { navController.navigate(MatchDetailRoute(it)) })
                }
                composable<MatchDetailRoute> {
                    MatchDetailScreen(onBack = { navController.popBackStack() })
                }
                composable<QuestRoute> {
                    QuestScreen(onBack = { navController.popBackStack() })
                }
                composable<OpenSourceRoute> {
                    OpenSourceScreen(
                        onBack = { navController.popBackStack() },
                        onBrowse = { navController.navigate(OrgPickerRoute) },
                        onOpenIssue = { navController.navigate(IssueRoute(it)) },
                    )
                }
                composable<OrgPickerRoute> {
                    OrgPickerScreen(onBack = { navController.popBackStack() })
                }
                composable<IssueRoute> {
                    IssueScreen(onBack = { navController.popBackStack() })
                }
                composable<ProgressRoute> {
                    ProgressScreen(onPractice = { navController.navigate(SetupRoute(it?.name)) })
                }
                composable<ProfileRoute> { ProfileScreen() }
                composable<SetupRoute> {
                    SetupScreen(
                        onClose = { navController.popBackStack() },
                        onStart = { category, round ->
                            navController.navigate(InterviewRoute(category.name, round.personaId, round.level.apiKey)) {
                                popUpTo(SetupRoute::class) { inclusive = true }
                            }
                        },
                    )
                }
                composable<InterviewRoute> {
                    // InterviewViewModel reads category + persona from the route.
                    InterviewScreen(
                        onFinished = { id ->
                            navController.navigate(ReportRoute(id)) {
                                popUpTo(InterviewRoute::class) { inclusive = true }
                            }
                        },
                        onClose = { navController.popBackStack() },
                    )
                }
                composable<ReportRoute> {
                    // ReportViewModel reads the id from the route itself.
                    ReportScreen(
                        onBack = { navController.popBackStack() },
                        onPractice = { navController.navigate(SetupRoute()) },
                    )
                }
            }
        }
    }
}

private fun NavDestination?.isTab(tab: Tab): Boolean =
    this?.hierarchy?.any { it.hasRoute(tab.route::class) } == true

private fun NavHostController.switchTab(tab: Tab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun TrivioBottomBar(destination: NavDestination?, navController: NavHostController) {
    Column {
        HorizontalDivider(color = TrivioColors.Line)
        NavigationBar(containerColor = TrivioColors.Surface, tonalElevation = 0.dp) {
            Tab.entries.forEach { tab ->
                val selected = destination.isTab(tab)
                NavigationBarItem(
                    selected = selected,
                    onClick = { navController.switchTab(tab) },
                    icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = TrivioColors.Violet,
                        selectedTextColor = TrivioColors.Violet,
                        indicatorColor = TrivioColors.VioletTint,
                        unselectedIconColor = TrivioColors.Faint,
                        unselectedTextColor = TrivioColors.Muted,
                    ),
                )
            }
        }
    }
}
