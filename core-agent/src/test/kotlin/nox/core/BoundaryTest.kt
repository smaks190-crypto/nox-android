package nox.core

import org.junit.Assert.*
import org.junit.Test

class BoundaryTest {
    private val focused = SandboxState(7, 0, 0, 100, true)

    @Test fun defaultChatCannotRouteAnActionEvenForImperativeText() {
        assertEquals(Submission.Chat("Открой Magic Chess"), submission("Открой Magic Chess"))
        assertEquals(Submission.Chat("тестовый шаг"), submission("тестовый шаг"))
        assertEquals(Submission.Unsupported, submission("Открой Magic Chess", Mode.Agent))
        assertEquals(Submission.SandboxStep, submission("тестовый шаг", Mode.Agent))
    }

    @Test fun changesOwnStateAndConfirmsItOnce() {
        var state = focused
        var sent = 0
        val step = GuardedStep({ 110 }, { state }) {
            ++sent
            state = state.copy(revision = 1, count = 1, observedAt = 110)
            true
        }
        val ticket = StartTicket(focused)
        assertEquals(Outcome.Confirmed, step.run(ticket) { false })
        assertEquals(Outcome.Blocked, step.run(ticket) { false })
        assertEquals(1, sent)
    }

    @Test fun staleChangedOrCancelledNeverDispatches() {
        for ((state, now, cancelled) in listOf(
            Triple(focused, 400L, false),
            Triple(focused.copy(windowEpoch = 8), 110L, false),
            Triple(focused.copy(focused = false), 110L, false),
            Triple(focused.copy(revision = 1), 110L, false),
            Triple(focused, 110L, true)
        )) {
            val step = GuardedStep({ now }, { state }) { fail("unexpected dispatch"); true }
            assertEquals(Outcome.Blocked, step.run(StartTicket(focused)) { cancelled })
        }
    }

    @Test fun noEffectOrWindowChangeAfterDispatchCannotConfirmAndBlocksReplay() {
        for (post in listOf(focused, focused.copy(windowEpoch = 9, revision = 1, count = 1))) {
            var state = focused
            var sent = 0
            val step = GuardedStep({ 110 }, { state }) { sent++; state = post; true }
            assertEquals(Outcome.Unknown, step.run(StartTicket(focused)) { false })
            assertEquals(Outcome.Blocked, step.run(StartTicket(post)) { false })
            assertEquals(1, sent)
        }
    }
}
