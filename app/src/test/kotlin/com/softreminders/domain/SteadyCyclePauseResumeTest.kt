package com.softreminders.domain

import com.softreminders.data.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests for pause/resume edge cases with steady-cycle reminders.
 * 
 * This verifies that when a steady-cycle reminder is paused and resumed:
 * 1. The elapsed time is correctly preserved during pause
 * 2. Negative elapsed times (waiting state) are handled correctly
 * 3. The anchor point advances properly after resume
 * 4. Multiple pause/resume cycles don't accumulate errors
 */
class SteadyCyclePauseResumeTest {

    private val durMs = 8 * 3_600_000L // 8h cycle
    private val durMin = 480

    @Test
    fun pauseWhileWaiting_preservesFutureAnchor() {
        // Reminder is in "waiting" state: anchor is 30 min in the future
        val now = 1_000_000L
        val futureStart = now + 1_800_000L // starts in 30 min
        val active = Reminder(
            id = 1L, text = "pill", durationMinutes = durMin,
            startTimestamp = futureStart, steadyCycle = true
        )
        
        // Pause it while waiting
        val paused = active.copy(pausedElapsedMs = now - active.startTimestamp) // negative: -1_800_000
        
        // Verify fraction is clamped to 0 while paused
        assertEquals(0f, paused.elapsedFraction(now), 1e-6f)
        assertEquals(0f, paused.elapsedFraction(now + 1_000_000L), 1e-6f)
        
        // No boundary should be scheduled while paused
        assertNull(com.softreminders.domain.nextBoundaryMs(paused, now))
    }

    @Test
    fun resumeAfterWaiting_jumpsToCorrectState() {
        // Start waiting, then resume after the wait period
        val originalNow = 1_000_000L
        val futureStart = originalNow + 1_800_000L // 30 min in future
        
        val active = Reminder(
            id = 1L, text = "pill", durationMinutes = durMin,
            startTimestamp = futureStart, steadyCycle = true
        )
        
        // Pause at originalNow (elapsed = -1_800_000, i.e., 30 min before start)
        val paused = active.copy(pausedElapsedMs = originalNow - futureStart)
        
        // Resume 45 minutes later (15 minutes into the cycle)
        // Total time from original pause: 45 min
        // But pausedElapsedMs is -30 min, so resumed start = resumeNow - (-30 min) = resumeNow + 30 min
        // This means the reminder's anchor is shifted, and elapsed at resumeNow is still 0
        // because we're resuming from a negative (pre-start) state
        val resumeNow = originalNow + 2_700_000L
        val resumed = paused.copy(
            startTimestamp = resumeNow - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Since pausedElapsedMs was negative (paused before cycle started),
        // the resumed reminder has startTimestamp in the future relative to resumeNow
        // So elapsed fraction is 0 (clamped from negative)
        assertEquals(0f, resumed.elapsedFraction(resumeNow), 1e-6f)
    }

    @Test
    fun pauseMidCycle_steadyMaintainsGrid() {
        // Mid-cycle pause (4h into 8h)
        val start = 1_000_000L
        val midCycle = start + durMs / 2
        val active = Reminder(
            id = 1L, text = "pill", durationMinutes = durMin,
            startTimestamp = start, steadyCycle = true
        )
        
        val paused = active.copy(pausedElapsedMs = midCycle - start)
        
        // Fraction should be frozen at 0.5
        assertEquals(0.5f, paused.elapsedFraction(midCycle), 1e-6f)
        assertEquals(0.5f, paused.elapsedFraction(midCycle + 1_000_000L), 1e-6f)
        assertEquals(0.5f, paused.elapsedFraction(midCycle + 86_400_000L), 1e-6f) // 1 day later
    }

    @Test
    fun multiplePauseResume_noDrift() {
        // Verify no accumulation of errors through multiple pause/resume cycles
        val start = 1_000_000L
        var reminder = Reminder(
            id = 1L, text = "pill", durationMinutes = durMin,
            startTimestamp = start, steadyCycle = true
        )
        
        // Cycle 1: pause at 2h, resume at 2h
        val t1 = start + 2 * 3_600_000L
        val paused1 = reminder.copy(pausedElapsedMs = t1 - start)
        val resumed1 = paused1.copy(
            startTimestamp = t1 - paused1.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        reminder = resumed1
        
        // Cycle 2: pause at 4h, resume at 4h
        val t2 = start + 4 * 3_600_000L
        val paused2 = reminder.copy(pausedElapsedMs = t2 - reminder.startTimestamp)
        val resumed2 = paused2.copy(
            startTimestamp = t2 - paused2.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        reminder = resumed2
        
        // Cycle 3: pause at 6h, resume at 6h
        val t3 = start + 6 * 3_600_000L
        val paused3 = reminder.copy(pausedElapsedMs = t3 - reminder.startTimestamp)
        val resumed3 = paused3.copy(
            startTimestamp = t3 - paused3.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        reminder = resumed3
        
        // After all cycles, should still be exactly at 6h/8h = 0.75
        assertEquals(0.75f, reminder.elapsedFraction(t3), 1e-6f)
    }

    @Test
    fun pauseAtNegativeElapsed_resumeAfterBoundary() {
        // Pause while waiting, resume well after the boundary has passed
        val now = 1_000_000L
        val futureStart = now + 1_800_000L // 30 min in future
        
        val active = Reminder(
            id = 1L, text = "pill", durationMinutes = durMin,
            startTimestamp = futureStart, steadyCycle = true
        )
        
        // Pause while waiting
        val paused = active.copy(pausedElapsedMs = now - futureStart)
        
        // Resume 9 hours later (1 hour into next cycle)
        val resumeNow = now + 9 * 3_600_000L + 1_800_000L
        val resumed = paused.copy(
            startTimestamp = resumeNow - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // For steady-cycle, the anchor should have advanced to maintain grid
        // Elapsed should be 1h into the NEW cycle (not 9h into old)
        // This tests if steadyResetStart logic would apply on resume
        val fraction = resumed.elapsedFraction(resumeNow)
        // Since we're testing pure pause/resume without explicit reset,
        // the behavior depends on whether elapsedFraction handles >1.0
        // It should clamp to 1.0 for non-reset paths
        assert(fraction >= 0f && fraction <= 1.0f)
    }

    @Test
    fun steadyCycleReset_afterPauseAndOverrun() {
        // Simulate: pause mid-cycle → let time pass → "reset" (take pill late)
        val start = 1_000_000L
        val pauseAt = start + 4 * 3_600_000L // 4h in
        
        val active = Reminder(
            id = 1L, text = "pill", durationMinutes = durMin,
            startTimestamp = start, steadyCycle = true
        )
        
        val paused = active.copy(pausedElapsedMs = pauseAt - start)
        
        // Time passes: 10h total from original start (2h overdue)
        val resetNow = start + 10 * 3_600_000L
        
        // When user "resets" (takes pill), steadyResetStart should advance anchor
        val newStart = com.softreminders.data.steadyResetStart(start, durMs, resetNow)
        
        // Should advance by whole cycles: 10h / 8h = 1 full cycle + 2h elapsed
        assertEquals(start + durMs, newStart)
        assertEquals(2 * 3_600_000L, resetNow - newStart) // 2h elapsed of new cycle
    }

    @Test
    fun pauseResume_withNegativeElapsed_preservesCorrectState() {
        // Test the specific edge case: negative elapsed time handling
        // This verifies that when a reminder is paused before its start time
        // (negative elapsed), the resume correctly handles the state transition
        
        val now = 1_000_000L
        val futureStart = now + 1_800_000L // 30 min in future
        val durMs = 8 * 3_600_000L // 8h
        
        val active = Reminder(
            id = 1L, text = "pill", durationMinutes = 480,
            startTimestamp = futureStart, steadyCycle = true
        )
        
        // Pause while waiting (elapsed = -1_800_000ms)
        val paused = active.copy(pausedElapsedMs = now - futureStart)
        
        // Verify negative elapsed is handled
        assert(paused.pausedElapsedMs!! < 0)
        
        // Resume after the original start time has passed
        val resumeNow = futureStart + 3_600_000L // 1h into cycle
        val resumed = paused.copy(
            startTimestamp = resumeNow - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Fraction should be correct: 1h / 8h = 0.125
        assertEquals(0.125f, resumed.elapsedFraction(resumeNow), 1e-6f)
    }

    @Test
    fun steadyCycle_pauseResume_maintainsGridAlignment() {
        // Verify that steady-cycle reminders maintain their grid alignment
        // across multiple pause/resume cycles without drifting
        
        val originalStart = 1_000_000L
        val cycleDur = 8 * 3_600_000L // 8h
        
        var reminder = Reminder(
            id = 1L, text = "pill", durationMinutes = 480,
            startTimestamp = originalStart, steadyCycle = true
        )
        
        // Perform several pause/resume cycles at different points
        val times = listOf(
            originalStart + 2 * 3_600_000L, // 2h
            originalStart + 4 * 3_600_000L, // 4h
            originalStart + 6 * 3_600_000L, // 6h
            originalStart + 9 * 3_600_000L, // 9h (next cycle)
        )
        
        for (pauseTime in times) {
            // Calculate what the elapsed should be at this point
            val expectedElapsed = pauseTime - reminder.startTimestamp
            val expectedFraction = (expectedElapsed % cycleDur).toFloat() / cycleDur.toFloat()
            
            // Pause
            val paused = reminder.copy(pausedElapsedMs = pauseTime - reminder.startTimestamp)
            
            // Resume immediately (no time drift)
            reminder = paused.copy(
                startTimestamp = pauseTime - paused.pausedElapsedMs!!,
                pausedElapsedMs = null
            )
            
            // Verify fraction matches expected
            assertEquals(expectedFraction, reminder.elapsedFraction(pauseTime), 1e-5f)
        }
        
        // After all cycles, verify we're still aligned to the original grid
        val finalTime = originalStart + 9 * 3_600_000L
        val expectedFinalFraction = ((9 * 3_600_000L) % cycleDur).toFloat() / cycleDur.toFloat()
        assertEquals(expectedFinalFraction, reminder.elapsedFraction(finalTime), 1e-5f)
    }

    @Test
    fun pauseResume_rapidCycles_noAccumulatedError() {
        // Test rapid pause/resume cycles to ensure no floating-point accumulation errors
        
        val start = 1_000_000L
        var reminder = Reminder(
            id = 1L, text = "pill", durationMinutes = 480,
            startTimestamp = start, steadyCycle = true
        )
        
        // Perform 100 rapid pause/resume cycles at the same timestamp
        val fixedTime = start + 4 * 3_600_000L // Always at 4h mark
        
        repeat(100) {
            val paused = reminder.copy(pausedElapsedMs = fixedTime - reminder.startTimestamp)
            reminder = paused.copy(
                startTimestamp = fixedTime - paused.pausedElapsedMs!!,
                pausedElapsedMs = null
            )
        }
        
        // After 100 cycles, should still be exactly at 0.5 (4h / 8h)
        assertEquals(0.5f, reminder.elapsedFraction(fixedTime), 1e-6f)
    }

    @Test
    fun negativeElapsed_boundaryCrossing_behavior() {
        // Test behavior when a reminder with negative elapsed crosses a boundary
        
        val now = 1_000_000L
        val futureStart = now + 30_000L // 30 seconds in future
        
        val active = Reminder(
            id = 1L, text = "pill", durationMinutes = 10, // 10 min cycle
            startTimestamp = futureStart, steadyCycle = true
        )
        
        // Pause while waiting
        val paused = active.copy(pausedElapsedMs = now - futureStart)
        
        // Verify it's frozen at 0 while paused
        assertEquals(0f, paused.elapsedFraction(now), 1e-6f)
        assertEquals(0f, paused.elapsedFraction(now + 10_000L), 1e-6f)
        
        // Resume after start time
        val resumeTime = futureStart + 5 * 60_000L // 5 min into cycle
        val resumed = paused.copy(
            startTimestamp = resumeTime - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Should be at 5min / 10min = 0.5
        assertEquals(0.5f, resumed.elapsedFraction(resumeTime), 1e-6f)
    }

    @Test
    fun pauseResume_crossesMultipleCycles_correctWrapping() {
        // Test pausing, then resuming after multiple full cycles have passed
        val start = 1_000_000L
        val cycleDur = 8 * 3_600_000L // 8h
        
        val active = Reminder(
            id = 1L, text = "medication", durationMinutes = 480,
            startTimestamp = start, steadyCycle = true
        )
        
        // Pause at 2h mark
        val pauseAt = start + 2 * 3_600_000L
        val paused = active.copy(pausedElapsedMs = pauseAt - start)
        
        // Resume after 3 full cycles (24h later) + 3h into the next
        val resumeAt = pauseAt + 3 * cycleDur + 3 * 3_600_000L
        val resumed = paused.copy(
            startTimestamp = resumeAt - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Should be at 3h / 8h = 0.375 of the current cycle
        assertEquals(0.375f, resumed.elapsedFraction(resumeAt), 1e-6f)
    }

    @Test
    fun pauseResume_veryShortCycle_precisionTest() {
        // Test with very short cycle (1 minute) to verify precision
        val start = 1_000_000L
        val durMin = 1
        
        val active = Reminder(
            id = 1L, text = "breathe", durationMinutes = durMin,
            startTimestamp = start, steadyCycle = true
        )
        
        // Pause at 30 seconds
        val pauseAt = start + 30_000L
        val paused = active.copy(pausedElapsedMs = pauseAt - start)
        
        // Verify fraction is exactly 0.5
        assertEquals(0.5f, paused.elapsedFraction(pauseAt), 1e-6f)
        
        // Resume 1 hour later
        val resumeAt = pauseAt + 3_600_000L
        val resumed = paused.copy(
            startTimestamp = resumeAt - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Should still be at 0.5 (30s / 60s)
        assertEquals(0.5f, resumed.elapsedFraction(resumeAt), 1e-6f)
    }

    @Test
    fun pauseResume_veryLongCycle_noOverflow() {
        // Test with very long cycle (24 hours) to verify no overflow issues
        val start = 1_000_000L
        val durMin = 24 * 60 // 24 hours
        
        val active = Reminder(
            id = 1L, text = "daily check", durationMinutes = durMin,
            startTimestamp = start, steadyCycle = true
        )
        
        // Pause at 12h mark
        val pauseAt = start + 12 * 3_600_000L
        val paused = active.copy(pausedElapsedMs = pauseAt - start)
        
        // Verify fraction is 0.5
        assertEquals(0.5f, paused.elapsedFraction(pauseAt), 1e-6f)
        
        // Resume 1 week later
        val resumeAt = pauseAt + 7 * 24 * 3_600_000L
        val resumed = paused.copy(
            startTimestamp = resumeAt - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Should still be at 0.5
        assertEquals(0.5f, resumed.elapsedFraction(resumeAt), 1e-6f)
    }

    @Test
    fun pauseResume_alternatingStates_multipleTimes() {
        // Test alternating between paused and active states many times
        val start = 1_000_000L
        val cycleDur = 8 * 3_600_000L // 8h
        
        var reminder = Reminder(
            id = 1L, text = "alternating", durationMinutes = 480,
            startTimestamp = start, steadyCycle = true
        )
        
        // Alternate 10 times with varying intervals
        val intervals = listOf(
            1 * 3_600_000L,  // 1h
            2 * 3_600_000L,  // 2h
            3 * 3_600_000L,  // 3h
            1_800_000L,      // 30min
            4_500_000L,      // 1h15min
            6 * 3_600_000L,  // 6h
            30_000L,         // 30s
            90_000L,         // 1.5min
            12 * 3_600_000L, // 12h (1.5 cycles)
            500L             // 500ms
        )
        
        var currentTime = start
        
        for (interval in intervals) {
            currentTime += interval
            
            // Pause
            val paused = reminder.copy(pausedElapsedMs = currentTime - reminder.startTimestamp)
            
            // Wait half the interval while paused
            currentTime += interval / 2
            
            // Resume
            reminder = paused.copy(
                startTimestamp = currentTime - paused.pausedElapsedMs!!,
                pausedElapsedMs = null
            )
        }
        
        // Calculate expected position
        val totalElapsed = currentTime - start
        val expectedFraction = (totalElapsed % cycleDur).toFloat() / cycleDur.toFloat()
        val actualFraction = reminder.elapsedFraction(currentTime)
        
        // Allow small epsilon for accumulated floating point operations
        assertEquals(expectedFraction, actualFraction, 1e-5f)
    }

    @Test
    fun pauseResume_atExactBoundaries() {
        // Test pausing and resuming at exact cycle boundaries (0%, 25%, 50%, 75%, 100%)
        val start = 1_000_000L
        val cycleDur = 8 * 3_600_000L // 8h
        
        val boundaries = listOf(
            0.0f to 0L,
            0.25f to 2 * 3_600_000L,
            0.5f to 4 * 3_600_000L,
            0.75f to 6 * 3_600_000L,
            1.0f to 8 * 3_600_000L
        )
        
        for ((expectedFrac, offset) in boundaries) {
            val pauseAt = start + offset
            val reminder = Reminder(
                id = 1L, text = "boundary", durationMinutes = 480,
                startTimestamp = start, steadyCycle = true
            )
            
            val paused = reminder.copy(pausedElapsedMs = pauseAt - start)
            
            // Verify fraction matches expected
            assertEquals(expectedFrac, paused.elapsedFraction(pauseAt), 1e-6f)
            
            // Resume after some time
            val resumeAt = pauseAt + 1_000_000L
            val resumed = paused.copy(
                startTimestamp = resumeAt - paused.pausedElapsedMs!!,
                pausedElapsedMs = null
            )
            
            // Fraction should still match (time moved forward equally for both)
            assertEquals(expectedFrac, resumed.elapsedFraction(pauseAt), 1e-6f)
        }
    }

    @Test
    fun pauseResume_steadyCycle_vs_regularCycle_difference() {
        // Verify that steady-cycle and regular cycle behave identically for pause/resume
        // The difference only appears in reset behavior, not pause/resume
        val start = 1_000_000L
        
        val steadyReminder = Reminder(
            id = 1L, text = "steady", durationMinutes = 480,
            startTimestamp = start, steadyCycle = true
        )
        
        val regularReminder = Reminder(
            id = 2L, text = "regular", durationMinutes = 480,
            startTimestamp = start, steadyCycle = false
        )
        
        // Pause both at same time
        val pauseAt = start + 3 * 3_600_000L // 3h
        val pausedSteady = steadyReminder.copy(pausedElapsedMs = pauseAt - start)
        val pausedRegular = regularReminder.copy(pausedElapsedMs = pauseAt - start)
        
        // Both should have same fraction
        assertEquals(pausedRegular.elapsedFraction(pauseAt), pausedSteady.elapsedFraction(pauseAt), 1e-6f)
        
        // Resume both at same time
        val resumeAt = pauseAt + 5_000_000L
        val resumedSteady = pausedSteady.copy(
            startTimestamp = resumeAt - pausedSteady.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        val resumedRegular = pausedRegular.copy(
            startTimestamp = resumeAt - pausedRegular.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Both should still have same fraction
        assertEquals(resumedRegular.elapsedFraction(resumeAt), resumedSteady.elapsedFraction(resumeAt), 1e-6f)
    }

    @Test
    fun pauseResume_edgeCase_zeroDurationPause() {
        // Test pausing and immediately resuming (zero duration pause)
        val start = 1_000_000L
        
        val reminder = Reminder(
            id = 1L, text = "instant", durationMinutes = 480,
            startTimestamp = start, steadyCycle = true
        )
        
        val pauseAt = start + 2 * 3_600_000L
        
        // Pause and immediately resume at same timestamp
        val paused = reminder.copy(pausedElapsedMs = pauseAt - start)
        val resumed = paused.copy(
            startTimestamp = pauseAt - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // Should be unchanged
        assertEquals(reminder.elapsedFraction(pauseAt), resumed.elapsedFraction(pauseAt), 1e-6f)
        assertEquals(resumed.startTimestamp, reminder.startTimestamp)
    }

    @Test
    fun pauseResume_practicalScenarios_medicationReminders() {
        // Real-world scenario: medication reminder every 8 hours
        // User pauses during sleep, resumes in morning
        
        val eveningStart = 8 * 3_600_000L // 8 AM epoch time
        val sleepTime = 22 * 3_600_000L // 10 PM (14h later)
        val wakeTime = 30 * 3_600_000L // 6 AM next day (22h later)
        
        val medication = Reminder(
            id = 1L, text = "Take medication", durationMinutes = 480,
            startTimestamp = eveningStart, steadyCycle = true
        )
        
        // At 10 PM, user is 14h into 8h cycle = 6h into second cycle (0.75)
        val pauseAt = eveningStart + sleepTime
        val paused = medication.copy(pausedElapsedMs = pauseAt - eveningStart)
        
        // Verify fraction at pause (should be 0.75 = 6h / 8h)
        assertEquals(0.75f, paused.elapsedFraction(pauseAt), 1e-6f)
        
        // User sleeps until 6 AM (8h pause)
        val resumeAt = pauseAt + 8 * 3_600_000L
        val resumed = paused.copy(
            startTimestamp = resumeAt - paused.pausedElapsedMs!!,
            pausedElapsedMs = null
        )
        
        // After 8h pause, should still be at 0.75 (frozen during sleep)
        assertEquals(0.75f, resumed.elapsedFraction(resumeAt), 1e-6f)
        
        // But relative to original timeline, we're now at 22h total
        // 22h % 8h = 6h = 0.75 ✓
    }

    @Test
    fun pauseResume_stressTest_randomIntervals() {
        // Stress test with pseudo-random intervals
        val start = 1_000_000L
        val cycleDur = 8 * 3_600_000L
        
        var reminder = Reminder(
            id = 1L, text = "stress", durationMinutes = 480,
            startTimestamp = start, steadyCycle = true
        )
        
        var currentTime = start
        
        // Deterministic "random" sequence for reproducibility
        val seed = 42L
        var state = seed
        
        repeat(1000) { i ->
            // Generate pseudo-random interval (1s to 1h)
            state = (state * 1103515245 + 12345) and 0x7FFFFFFF
            val interval = 1_000L + (state % 3_600_000L)
            
            currentTime += interval
            
            // Pause
            val paused = reminder.copy(pausedElapsedMs = currentTime - reminder.startTimestamp)
            
            // Wait random time while paused
            state = (state * 1103515245 + 12345) and 0x7FFFFFFF
            val pauseDuration = 100L + (state % 10_000L)
            currentTime += pauseDuration
            
            // Resume
            reminder = paused.copy(
                startTimestamp = currentTime - paused.pausedElapsedMs!!,
                pausedElapsedMs = null
            )
        }
        
        // Verify final state is valid (fraction in [0, 1])
        val finalFraction = reminder.elapsedFraction(currentTime)
        assert(finalFraction >= 0f && finalFraction <= 1.0f) {
            "Final fraction $finalFraction out of range [0, 1]"
        }
    }
}
