package com.softreminders.ui

/**
 * The time units a cycle length can be entered/displayed in. [label] is the
 * short chip/slider form ("wk"), [unitName] the full singular for prose
 * ("week"). The single home of the minutes-per-unit table.
 */
enum class DurationUnit(val label: String, val unitName: String, val minutes: Int) {
    MINUTES("min", "min", 1),
    HOURS("h", "hour", 60),
    DAYS("days", "day", 1440),
    WEEKS("wk", "week", 10080);

    companion object {
        /** Largest unit that divides [minutes] evenly (MINUTES always does). */
        fun largestFor(minutes: Int): DurationUnit = entries.last { minutes % it.minutes == 0 }
    }
}
