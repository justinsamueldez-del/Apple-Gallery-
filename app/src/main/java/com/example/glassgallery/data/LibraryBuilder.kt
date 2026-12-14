package com.example.glassgallery.data

import com.example.glassgallery.model.LibraryItem
import com.example.glassgallery.model.Photo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Turns a list of photos into grid rows with iOS-style day headers. */
object LibraryBuilder {

    fun build(photos: List<Photo>, grouped: Boolean): List<LibraryItem> {
        if (!grouped) return photos.map { LibraryItem.PhotoItem(it) }

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val locale = Locale.getDefault()
        val weekdayFmt = DateTimeFormatter.ofPattern("EEEE", locale)
        val dayMonthFmt = DateTimeFormatter.ofPattern("d MMMM", locale)
        val fullFmt = DateTimeFormatter.ofPattern("d MMMM yyyy", locale)

        val out = ArrayList<LibraryItem>(photos.size + 64)
        var lastDay: LocalDate? = null
        for (p in photos) {
            val day = Instant.ofEpochMilli(p.dateMillis).atZone(zone).toLocalDate()
            if (day != lastDay) {
                val diff = ChronoUnit.DAYS.between(day, today)
                val label = when {
                    diff == 0L -> "Today"
                    diff == 1L -> "Yesterday"
                    diff in 2L..6L -> day.format(weekdayFmt)
                    day.year == today.year -> day.format(dayMonthFmt)
                    else -> day.format(fullFmt)
                }
                out.add(LibraryItem.Header(label, day.toEpochDay()))
                lastDay = day
            }
            out.add(LibraryItem.PhotoItem(p))
        }
        return out
    }
}
