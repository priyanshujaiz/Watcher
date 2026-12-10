package com.priyanshu.trivio

import android.app.Application
import com.priyanshu.trivio.core.notify.IssueCheckWorker
import com.priyanshu.trivio.core.notify.IssueNotifier
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class TrivioApp : Application() {
    override fun onCreate() {
        super.onCreate()
        IssueNotifier.createChannel(this)
        IssueCheckWorker.schedule(this)   // no-op if nothing is followed: the server returns no issues
    }
}
