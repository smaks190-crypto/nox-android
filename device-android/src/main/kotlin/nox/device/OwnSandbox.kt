package nox.device

import android.os.SystemClock
import nox.core.GuardedStep
import nox.core.SandboxState
import nox.core.StartTicket

/** Main-thread adapter for the app's own visible counter only. */
class OwnSandbox {
    private var focused = false
    private var visible = false
    private var epoch = 0L
    private var revision = 0L
    var count: Int = 0
        private set

    private fun observe() = SandboxState(epoch, revision, count, SystemClock.elapsedRealtime(), focused && visible)

    private val step = GuardedStep(SystemClock::elapsedRealtime, ::observe) { expected ->
        if (observe().copy(observedAt = expected.observedAt) != expected || !focused || !visible) {
            false
        } else {
            count++
            revision++
            true
        }
    }

    fun setFocused(value: Boolean) {
        if (focused != value) {
            epoch++
            focused = value
        }
    }

    fun setVisible(value: Boolean) {
        if (visible != value) {
            epoch++
            visible = value
        }
    }

    fun prepare() = StartTicket(observe())
    fun execute(ticket: StartTicket, cancelled: () -> Boolean) = step.run(ticket, cancelled)
}
