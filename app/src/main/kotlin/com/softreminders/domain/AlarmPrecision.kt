package com.softreminders.domain

/**
 * Whether the boundary tick should schedule an EXACT alarm.
 *
 * Android 12 (API 31) turned exact alarms into a gated capability, and from
 * Android 13 the gate is denied by default for a new install unless the app is an
 * alarm clock or calendar. Below 31 there is no gate at all: the platform grants
 * exact alarms unconditionally, so not only is the permission unnecessary there,
 * `canScheduleExactAlarms()` does not exist to be called.
 *
 * That asymmetry is the whole rule, and it is why it lives here instead of inline
 * in the Android-side scheduler: getting it wrong is a crash on old devices, not
 * a degraded tick. `minSdk` is 26, so the old devices are real.
 */
fun useExactAlarms(sdkInt: Int, canScheduleExactAlarms: Boolean): Boolean =
    sdkInt < EXACT_ALARM_API || canScheduleExactAlarms

/** Build.VERSION_CODES.S. Spelled out because this package stays Android-free. */
private const val EXACT_ALARM_API = 31
