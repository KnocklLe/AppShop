package fr.monbudgetcourses.core.time

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Intervalle [start, endExclusive[ en millisecondes epoch. */
data class TimeRange(val start: Long, val endExclusive: Long) {
    operator fun contains(t: Long): Boolean = t >= start && t < endExclusive
}

/** Périodes calendaires françaises : la semaine commence le lundi. */
object Periods {
    val zone: ZoneId get() = ZoneId.systemDefault()

    fun today(zone: ZoneId = this.zone): LocalDate = LocalDate.now(zone)

    fun startOfWeek(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun dayRange(date: LocalDate, zone: ZoneId = this.zone) =
        TimeRange(startMillis(date, zone), startMillis(date.plusDays(1), zone))

    fun weekRange(date: LocalDate, zone: ZoneId = this.zone): TimeRange {
        val start = startOfWeek(date)
        return TimeRange(startMillis(start, zone), startMillis(start.plusWeeks(1), zone))
    }

    fun monthRange(month: YearMonth, zone: ZoneId = this.zone) =
        TimeRange(startMillis(month.atDay(1), zone), startMillis(month.plusMonths(1).atDay(1), zone))

    fun yearRange(year: Int, zone: ZoneId = this.zone) =
        TimeRange(startMillis(LocalDate.of(year, 1, 1), zone), startMillis(LocalDate.of(year + 1, 1, 1), zone))

    fun range(from: LocalDate, toInclusive: LocalDate, zone: ZoneId = this.zone) =
        TimeRange(startMillis(from, zone), startMillis(toInclusive.plusDays(1), zone))

    fun startMillis(date: LocalDate, zone: ZoneId = this.zone): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun toLocalDate(millis: Long, zone: ZoneId = this.zone): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun toLocalDateTime(millis: Long, zone: ZoneId = this.zone): LocalDateTime =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

    fun toMillis(date: LocalDate, time: LocalTime, zone: ZoneId = this.zone): Long =
        date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    /** Pour une date choisie : l'heure courante si c'est aujourd'hui, sinon midi. */
    fun millisForPickedDate(date: LocalDate, zone: ZoneId = this.zone): Long {
        val now = LocalDateTime.now(zone)
        val time = if (date == now.toLocalDate()) now.toLocalTime() else LocalTime.NOON
        return toMillis(date, time, zone)
    }
}

object DateFormats {
    private val fr = Locale.FRANCE
    private val dayMonthYear = DateTimeFormatter.ofPattern("d MMMM yyyy", fr)
    private val dayMonth = DateTimeFormatter.ofPattern("d MMM", fr)
    private val shortDate = DateTimeFormatter.ofPattern("dd/MM/yyyy", fr)
    private val weekdayDayMonth = DateTimeFormatter.ofPattern("EEEE d MMMM", fr)
    private val time = DateTimeFormatter.ofPattern("HH'h'mm", fr)
    private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", fr)

    fun long(date: LocalDate): String = dayMonthYear.format(date)
    fun dayMonth(date: LocalDate): String = dayMonth.format(date).removeSuffix(".")
    fun short(date: LocalDate): String = shortDate.format(date)
    fun weekday(date: LocalDate): String = weekdayDayMonth.format(date).replaceFirstChar { it.titlecase(fr) }
    fun time(t: LocalTime): String = time.format(t)
    fun monthYear(month: YearMonth): String = monthYear.format(month).replaceFirstChar { it.titlecase(fr) }
    fun monthName(month: YearMonth): String =
        month.month.getDisplayName(TextStyle.FULL, fr).replaceFirstChar { it.titlecase(fr) }
    fun monthShort(month: YearMonth): String =
        month.month.getDisplayName(TextStyle.SHORT, fr).removeSuffix(".").replaceFirstChar { it.titlecase(fr) }

    /** "Aujourd'hui", "Hier" ou "lundi 24 novembre". */
    fun relativeDay(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
        today -> "Aujourd'hui"
        today.minusDays(1) -> "Hier"
        else -> if (date.year == today.year) weekday(date) else long(date)
    }
}
