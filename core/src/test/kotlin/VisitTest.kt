package io.github.abdelrahmanzaher74.karbona.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VisitTest {
    private val signed = Signature("سامح", "a".repeat(64))

    @Test
    fun aNormalDay() {
        val done = Work().leave(1).start(2).edit { copy(notes = "تمام") }.finish(signed, "", 3)
        assertEquals(Work(VisitState.DONE, leftAt = 1, startedAt = 2, endedAt = 3, notes = "تمام", signature = signed), done)
    }

    /** Every step from every state, against the table in the README. */
    @Test
    fun onlyTheseStepsAreAllowed() {
        val allowed = setOf(
            VisitState.NEW to Step.LEAVE, VisitState.NEW to Step.START, VisitState.NEW to Step.STOP,
            VisitState.ON_THE_WAY to Step.START, VisitState.ON_THE_WAY to Step.STOP,
            VisitState.WORKING to Step.STOP, VisitState.WORKING to Step.FINISH, VisitState.STOPPED to Step.START,
        )
        for (state in VisitState.entries) for (step in Step.entries) {
            val before = Work(state)
            val after = when (step) {
                Step.LEAVE -> before.leave(5)
                Step.START -> before.start(5)
                Step.STOP -> before.stop(StopReason.NOBODY, "", 5)
                Step.FINISH -> before.finish(signed, "", 5)
            }
            val expected = (state to step) in allowed
            assertEquals("$state $step", expected, before.can(step))
            assertEquals("$state $step", expected, after != before)
        }
    }

    @Test
    fun aSecondTapDoesNotMoveTheTime() {
        val left = Work().leave(1)
        assertSame(left, left.leave(9))
    }

    @Test
    fun aSignedReportNeverChanges() {
        val done = Work().start(1).finish(signed, "", 2)
        assertSame(done, done.edit { copy(labour = Money(1)) })
        assertSame(done, done.stop(StopReason.PRICE, "", 3))
    }

    @Test
    fun finishingNeedsASignatureOrAReason() {
        val working = Work().start(1)
        assertSame(working, working.finish(null, "  ", 2))
        assertEquals("العميل خرج", working.finish(null, " العميل خرج ", 2).unsigned)
        assertEquals("", working.finish(signed, "left over text", 2).unsigned)
    }

    @Test
    fun aStoppedVisitContinuesWithEverythingWrittenBefore() {
        val stopped = Work().start(1).edit { copy(notes = "محتاج كباستور") }.stop(StopReason.NEEDS_PART, "35 ميكرو", 2)
        assertEquals(StopReason.NEEDS_PART, stopped.reason)
        val again = stopped.start(50)
        assertEquals(Work(VisitState.WORKING, startedAt = 1, notes = "محتاج كباستور"), again)
        assertNull(again.reason)
    }

    @Test
    fun remindsWhatWasForgotten() {
        val job = JobType.AC_SERVICE
        assertEquals(Forgotten.entries, Work().forgotten(job))
        val full = Work(
            checks = job.checks.associate { it.id to CheckAnswer.OK },
            photos = PhotoKind.entries.map { Photo("f", it, 1) },
            labour = Money(100),
        )
        assertTrue(full.forgotten(job).isEmpty())
    }

    @Test
    fun checklistIdsAreUniqueInEachJob() {
        JobType.entries.forEach { job ->
            assertEquals(job.checks.size, job.checks.map { it.id }.toSet().size)
            assertEquals(job.readings.size, job.readings.map { it.id }.toSet().size)
        }
    }
}
