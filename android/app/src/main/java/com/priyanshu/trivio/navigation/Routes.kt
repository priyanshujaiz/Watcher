package com.priyanshu.trivio.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable

// Type-safe navigation routes.

@Serializable object LoginRoute

// Bottom bar tabs
@Serializable object HomeRoute
@Serializable object InterviewsRoute
@Serializable object MatchRoute
@Serializable object ProgressRoute
@Serializable object ProfileRoute

// Full-screen flow
/** [category] = Category.name to preselect (e.g. from "Practise weak topics"). */
@Serializable data class SetupRoute(val category: String? = null)
@Serializable data class InterviewRoute(val category: String, val personaId: String, val level: String = "medium")
@Serializable data class ReportRoute(val id: String)
@Serializable data class MatchDetailRoute(val id: String)
@Serializable object QuestRoute
@Serializable object OpenSourceRoute
@Serializable object OrgPickerRoute
@Serializable data class IssueRoute(val id: String)

enum class Tab(
    val label: String,
    val route: Any,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME("Home", HomeRoute, Icons.Outlined.Home, Icons.Rounded.Home),
    INTERVIEWS("Interviews", InterviewsRoute, Icons.Outlined.PlayCircle, Icons.Rounded.PlayCircle),
    MATCH("Job match", MatchRoute, Icons.Outlined.WorkOutline, Icons.Rounded.Work),
    PROGRESS("Progress", ProgressRoute, Icons.Outlined.Insights, Icons.Rounded.Insights),
    PROFILE("Profile", ProfileRoute, Icons.Outlined.Person, Icons.Rounded.Person),
}
