package io.github.rmiles7721.bluemail.data

import android.content.Context

/** App-wide settings (the Settings screen). */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Days to keep read messages after download; 0 = forever. Each BBS can override it. */
    var keepDays: Int
        get() = prefs.getInt("keepDays", DEFAULT_KEEP_DAYS)
        set(v) = prefs.edit().putInt("keepDays", v).apply()

    fun keepDaysFor(p: BbsProfile) = p.keepDays ?: keepDays

    companion object {
        const val DEFAULT_KEEP_DAYS = 30
        /** Choices offered in the UI (0 = forever). */
        val KEEP_CHOICES = listOf(7, 14, 30, 60, 90, 180, 365, 0)
        fun label(days: Int) = when (days) {
            0 -> "Forever"
            7 -> "1 week"; 14 -> "2 weeks"; 30 -> "30 days"; 60 -> "60 days"; 90 -> "90 days"
            180 -> "6 months"; 365 -> "1 year"
            else -> "$days days"
        }
    }
}
