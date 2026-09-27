package com.softreminders.ui

/**
 * Human duration for a reminder's row: "15 min", "1 hour", "1.5 hours",
 * "3 days", "1.5 days", "1 week", "½ week".
 *
 * The unit is the largest one the duration lands on cleanly — a whole number OR
 * a whole-and-a-half. Half-steps matter because they are what let 90 minutes
 * read "1.5 hours" instead of "90 min", and 36 hours "1.5 days" instead of
 * "36 hours". Anything less round than a half stays in the smaller unit, which
 * is what keeps 8 days from becoming a much worse "1.1 weeks".
 */
fun formatDuration(minutes: Int): String {
    if (minutes == DurationUnit.WEEKS.minutes / 2) return "½ week"
    val unit = DurationUnit.entries.lastOrNull { minutes >= it.minutes && landsCleanlyIn(minutes, it) }
        ?: DurationUnit.MINUTES
    if (unit == DurationUnit.MINUTES) return "$minutes min"
    return plural(minutes.toFloat() / unit.minutes, unit.unitName)
}

/**
 * Two-unit duration for the edit screen's bar labels: the largest unit that
 * fits, plus the remainder in the next unit down — "2 days 12 h",
 * "1 h 30 min", "3 min 30 sec". A bar cursor can land anywhere in the cycle,
 * so unlike [formatDuration] this never shows a decimal: "2 days 12 h" is
 * exactly the reading "2.5 days" made the user compute in their head. Takes
 * SECONDS so that minute-scale cycles keep their precision — seconds are a
 * display unit only, [DurationUnit] deliberately does not offer them for
 * config. The remainder is ROUNDED to a whole count of the second unit
 * ("1 day 1 min" reads "1 day"); when it rounds all the way up, it carries.
 */
fun formatDurationSplit(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    if (s == 0L) return "0 min"
    if (s < 60) return "$s sec"
    val unit = DurationUnit.entries.last { s >= it.minutes * 60L }
    val unitSecs = unit.minutes * 60L
    var whole = s / unitSecs
    val nextSecs = if (unit == DurationUnit.MINUTES) 1L else DurationUnit.entries[unit.ordinal - 1].minutes * 60L
    var rem = Math.round((s % unitSecs).toFloat() / nextSecs).toLong()
    if (rem == unitSecs / nextSecs) {
        whole += 1
        rem = 0
    }
    val head = "$whole ${shortLabel(unit, whole)}"
    if (rem == 0L) return head
    val nextLabel =
        if (unit == DurationUnit.MINUTES) "sec"
        else shortLabel(DurationUnit.entries[unit.ordinal - 1], rem)
    return "$head $rem $nextLabel"
}

/** The chip-style short label, with the one plural that has a singular form. */
private fun shortLabel(unit: DurationUnit, n: Long): String =
    if (unit == DurationUnit.DAYS && n == 1L) "day" else unit.label

/** True when [minutes] is a whole number, or a whole and a half, of [unit]s. */
private fun landsCleanlyIn(minutes: Int, unit: DurationUnit): Boolean =
    (minutes.toLong() * 2) % unit.minutes == 0L

private fun plural(n: Float, unit: String): String {
    val text = if (n % 1f == 0f) n.toInt().toString() else n.toString()
    return if (n == 1f) "$text $unit" else "$text ${unit}s"
}
