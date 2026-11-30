package com.example.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    // ThreadLocal.withInitial needs API 26; minSdk is 24
    private val dateFmt = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
    }
    private val dateTimeFmt = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
    }

    fun date(ms: Long): String = dateFmt.get()!!.format(Date(ms))
    fun dateTime(ms: Long): String = dateTimeFmt.get()!!.format(Date(ms))

    /** "just now", "5 min ago", "3 h ago", "2 days ago", else a date. */
    fun relative(ms: Long, now: Long = System.currentTimeMillis()): String {
        val diff = now - ms
        return when {
            diff < 60_000L -> "just now"
            diff < 3_600_000L -> "${diff / 60_000L} min ago"
            diff < 86_400_000L -> "${diff / 3_600_000L} h ago"
            diff < 7 * 86_400_000L -> "${diff / 86_400_000L} days ago"
            else -> date(ms)
        }
    }

    /** Converts an audit action code like ADMIN_PLAN_ASSIGNED into "Admin plan assigned". */
    fun actionLabel(code: String): String =
        code.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}
