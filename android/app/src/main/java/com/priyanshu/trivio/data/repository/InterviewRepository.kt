package com.priyanshu.trivio.data.repository

import com.priyanshu.trivio.data.model.Category
import com.priyanshu.trivio.data.model.Round

/**
 * The interview rounds offered for each category in Setup (fixed content; persona ids match the
 * backend). Live interviews, history, reports and progress are in [SessionRepository].
 */
interface InterviewRepository {
    fun rounds(category: Category): List<Round>
}
