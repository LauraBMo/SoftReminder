package com.softreminders.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exact-alarm decision is a function of the platform version AND a per-user
 * grant, and the two interact in the direction that bites: below API 31 the grant
 * is meaningless because the permission does not exist, and calling
 * `canScheduleExactAlarms()` there is a NoSuchMethodError rather than a false.
 *
 * Pinned rather than trusted. The Android-side half of this (reading the grant,
 * choosing the right AlarmManager call) can only be verified on a device.
 */
class AlarmPrecisionTest {

    @Test
    fun belowApi31_exactAlarmsAreAvailableWithoutAsking() {
        // API 26 is minSdk, so this is the oldest device the app will run on: no
        // permission exists and the platform simply allows exact alarms. A check
        // that consulted the grant first would crash here.
        assertTrue(useExactAlarms(sdkInt = 26, canScheduleExactAlarms = false))
        assertTrue(useExactAlarms(sdkInt = 30, canScheduleExactAlarms = false))
        // And a stray `true` from an unguarded call must not change anything.
        assertTrue(useExactAlarms(sdkInt = 30, canScheduleExactAlarms = true))
    }

    @Test
    fun atApi31AndAbove_theGrantDecides() {
        // false is the NORMAL state: Android 13 denies this to a new install until
        // the user allows it, which is why the fallback has to be the well-trodden
        // path rather than an error case.
        assertFalse(useExactAlarms(sdkInt = 31, canScheduleExactAlarms = false))
        assertFalse(useExactAlarms(sdkInt = 36, canScheduleExactAlarms = false))
        assertTrue(useExactAlarms(sdkInt = 31, canScheduleExactAlarms = true))
        assertTrue(useExactAlarms(sdkInt = 36, canScheduleExactAlarms = true))
    }
}
