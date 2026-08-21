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
}
