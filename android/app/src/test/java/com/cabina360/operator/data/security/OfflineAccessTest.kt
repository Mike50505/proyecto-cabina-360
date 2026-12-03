package com.cabina360.operator.data.security

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineAccessTest {
    private val sevenDays = 7L * 24 * 60 * 60
    private val grant = OfflineGrant(
        v = 1, operator = "operator", user = "user", installation = "phone", issued = 0,
        until = sevenDays, allowed = true, trial = false, slots = emptyList(),
        trialLimit = 0, trialUsed = 0,
    )

    @Test
    fun paidPlanEndsAtTheEarlierDeadline() {
        val threeDays = 3L * 24 * 60 * 60
        val shortPlan = grant.copy(until = threeDays, planEnd = threeDays)
        assertEquals(RecordingAccess.AVAILABLE, recordingAccess(shortPlan, threeDays * 1_000 - 1, 0, 0))
        assertEquals(RecordingAccess.PLAN_EXPIRED, recordingAccess(shortPlan, threeDays * 1_000, 0, 0))
        assertEquals(RecordingAccess.VERIFY_PLAN, recordingAccess(grant, sevenDays * 1_000, 0, 0))
        assertEquals(RecordingAccess.VERIFY_PLAN, recordingAccess(grant, null, 0, 0))
    }

    @Test
    fun trialUsageAndReservationsAreSeparateReasonsToBlockRecording() {
        val trial = grant.copy(trial = true, trialLimit = 3)
        assertEquals(RecordingAccess.AVAILABLE, recordingAccess(trial, 10, 1, 2))
        assertEquals(RecordingAccess.TRIAL_EXHAUSTED, recordingAccess(trial, 10, 0, 3))
        assertEquals(RecordingAccess.TRIAL_ON_ANOTHER_DEVICE, recordingAccess(trial, 10, 0, 1))
    }
}
