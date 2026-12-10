package com.priyanshu.trivio.core.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.priyanshu.trivio.MainActivity
import com.priyanshu.trivio.R
import com.priyanshu.trivio.core.network.OrgIssueDto

/** Phone notifications for new issues in followed open-source organisations. */
object IssueNotifier {
    private const val CHANNEL = "open_source_issues"
    private const val SUMMARY_ID = 4_000
    const val EXTRA_ISSUE = "open_issue_id"
    const val EXTRA_FEED = "open_issue_feed"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL, "New open-source issues", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "New issues in the GSoC organisations you follow" }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** One notification per issue (up to 3), or a single summary when there are more. */
    fun notify(context: Context, issues: List<OrgIssueDto>) {
        if (issues.isEmpty() || !canNotify(context)) return
        val nm = NotificationManagerCompat.from(context)
        if (issues.size <= 3) {
            issues.forEach { i ->
                val n = base(context, open(context, i.id, i.id.hashCode()))
                    .setContentTitle("New issue in ${i.org}" + if (i.beginner) " · good first issue" else "")
                    .setContentText(i.title)
                    .setStyle(NotificationCompat.BigTextStyle().bigText("${i.repo} #${i.number}\n${i.title}"))
                    .build()
                runCatching { nm.notify(i.id.hashCode(), n) }
            }
        } else {
            val orgs = issues.map { it.org }.distinct()
            val n = base(context, open(context, null, SUMMARY_ID))
                .setContentTitle("${issues.size} new issues in ${orgs.take(2).joinToString(" and ")}" +
                    if (orgs.size > 2) " and ${orgs.size - 2} more" else "")
                .setContentText(issues.first().title)
                .setStyle(NotificationCompat.InboxStyle().also { s -> issues.take(5).forEach { s.addLine("${it.org}: ${it.title}") } })
                .build()
            runCatching { nm.notify(SUMMARY_ID, n) }
        }
    }

    private fun base(context: Context, tap: PendingIntent) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setColor(0xFF6B4EF6.toInt())
        .setAutoCancel(true)
        .setContentIntent(tap)

    private fun open(context: Context, issueId: String?, request: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (issueId != null) putExtra(EXTRA_ISSUE, issueId) else putExtra(EXTRA_FEED, true)
        }
        return PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
