package nox.core

import java.util.concurrent.atomic.AtomicBoolean

enum class Mode { Chat, Agent }

sealed interface Submission {
    data class Chat(val text: String) : Submission
    data object SandboxStep : Submission
    data object Unsupported : Submission
}

const val SANDBOX_COMMAND = "тестовый шаг"

fun submission(text: String, mode: Mode = Mode.Chat): Submission = when (mode) {
    Mode.Chat -> Submission.Chat(text)
    Mode.Agent -> if (text.trim().equals(SANDBOX_COMMAND, ignoreCase = true))
        Submission.SandboxStep else Submission.Unsupported
}

data class SandboxState(
    val windowEpoch: Long,
    val revision: Long,
    val count: Int,
    val observedAt: Long,
    val focused: Boolean
)

class StartTicket(val state: SandboxState) {
    private val used = AtomicBoolean()
    internal fun consume() = used.compareAndSet(false, true)
}

enum class Outcome { Confirmed, Blocked, Unknown }

/** One execution per explicit start. All callbacks belong to the same foreground screen. */
class GuardedStep(
    private val now: () -> Long,
    private val observe: () -> SandboxState,
    private val dispatch: (SandboxState) -> Boolean
) {
    private var uncertain = false

    @Synchronized fun run(ticket: StartTicket, cancelled: () -> Boolean): Outcome {
        if (!ticket.consume() || uncertain || cancelled()) return Outcome.Blocked
        val before = ticket.state
        val current = observe()
        val timestamp = now()
        if (!before.focused || !current.focused || current.windowEpoch != before.windowEpoch ||
            current.revision != before.revision || current.count != before.count ||
            timestamp - before.observedAt !in 0L until 250L ||
            timestamp - current.observedAt !in 0L until 250L || cancelled()) return Outcome.Blocked

        uncertain = true
        val verified = try {
            if (!dispatch(current) || cancelled()) false else {
                val after = observe()
                after.focused && after.windowEpoch == before.windowEpoch &&
                    after.revision == before.revision + 1 && after.count == before.count + 1 &&
                    after.observedAt >= current.observedAt && now() - timestamp in 0L until 250L
            }
        } catch (_: Exception) {
            false
        }
        if (!verified) return Outcome.Unknown
        uncertain = false
        return Outcome.Confirmed
    }
}
