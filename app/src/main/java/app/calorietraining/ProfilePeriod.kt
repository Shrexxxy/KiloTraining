package app.calorietraining

import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class ProfilePeriod(val label: String) {
    WEEK("7 дней"),
    DAYS_30("30 дней"),
    YEAR("Год");

    internal fun window(today: LocalDate, offset: Int): ProfileWindow {
        val end = when (this) {
            WEEK -> CalendarWeek(today).monday.minusWeeks(offset.toLong()).plusDays(6)
            DAYS_30 -> today.minusDays(offset * 30L)
            YEAR -> LocalDate.of(today.year - offset, 12, 31)
        }
        val start = when (this) {
            WEEK -> end.minusDays(6)
            DAYS_30 -> end.minusDays(29)
            YEAR -> end.withDayOfYear(1)
        }
        return ProfileWindow(start, end)
    }
}

internal data class ProfileWindow(val start: LocalDate, val end: LocalDate) {
    fun caption(period: ProfilePeriod): String {
        if (period == ProfilePeriod.YEAR) return start.year.toString()
        val left = start.format(if (start.year == end.year) profileChartDate else periodDate)
        return "$left–${end.format(periodDate)}"
    }
}

private val periodDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

internal enum class ProfileSection(val title: String) {
    WEIGHT("Вес и замеры"),
    DEFICIT("Дефицит"),
    NUTRITION("Питание"),
    WORKOUTS("Тренировки"),
    PERSONAL("Мои данные"),
}

internal enum class ProfileAnchor(val section: ProfileSection) {
    DEFICIT(ProfileSection.DEFICIT),
    WORKOUTS(ProfileSection.WORKOUTS),
}
