package com.example.mobile.util

import android.content.Context
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object FormatUtils {

    private val localeId = Locale.Builder().setLanguage("id").setRegion("ID").build()

    fun formatRupiah(amount: Long): String {
        val formatter = NumberFormat.getNumberInstance(localeId)
        return "Rp ${formatter.format(amount)}"
    }

    fun formatNumber(value: Int): String {
        val formatter = NumberFormat.getNumberInstance(localeId)
        return formatter.format(value)
    }

    fun todayHeaderDate(): String {
        val sdf = SimpleDateFormat("EEEE, d MMMM", localeId)
        return sdf.format(Date()).uppercase(localeId)
    }

    fun formatShortDate(timestampMillis: Long): String {
        return SimpleDateFormat("d MMM yyyy", localeId).format(Date(timestampMillis))
    }

    fun formatDateGroupHeader(timestampMillis: Long): String {
        val target = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val today = Calendar.getInstance()
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        return when {
            isSameLocalDay(target, today) -> "HARI INI"
            isSameLocalDay(target, yesterday) -> "KEMARIN"
            else -> SimpleDateFormat("EEEE, d MMM yyyy", localeId).format(Date(timestampMillis)).uppercase(localeId)
        }
    }

    fun localDayKey(timestampMillis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMillis))
    }

    fun localStartOfDay(daysOffset: Int = 0): Long {
        return Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun localEndOfDay(daysOffset: Int = 0): Long {
        return Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysOffset)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun utcPickerMillisToLocalDayRange(utcStartMs: Long, utcEndMs: Long): Pair<Long, Long> {
        val utcStart = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcStartMs }
        val utcEnd = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcEndMs }

        val localStart = Calendar.getInstance().apply {
            set(utcStart.get(Calendar.YEAR), utcStart.get(Calendar.MONTH), utcStart.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val localEnd = Calendar.getInstance().apply {
            set(utcEnd.get(Calendar.YEAR), utcEnd.get(Calendar.MONTH), utcEnd.get(Calendar.DAY_OF_MONTH), 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        return Pair(minOf(localStart, localEnd), maxOf(localStart, localEnd))
    }

    private fun isSameLocalDay(a: Calendar, b: Calendar): Boolean {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    fun formatTimeShort(timestampMillis: Long): String {
        val target = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val today = Calendar.getInstance()
        return if (isSameLocalDay(target, today)) {
            SimpleDateFormat("HH.mm", localeId).format(Date(timestampMillis))
        } else {
            SimpleDateFormat("d MMM · HH.mm", localeId).format(Date(timestampMillis))
        }
    }

    fun formatFullDateTime(timestampMillis: Long): String {
        val sdf = SimpleDateFormat("EEEE, d MMM yyyy · HH.mm", localeId)
        return sdf.format(Date(timestampMillis))
    }

    fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }
}
