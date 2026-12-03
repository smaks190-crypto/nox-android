package nox.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import nox.core.ChatModel
import nox.core.ChatTurn
import nox.core.Mode
import nox.core.Outcome
import nox.core.Submission
import nox.core.submission
import nox.device.OwnSandbox
import nox.runtime.GemmaChat

data class ScreenState(
    val mode: Mode = Mode.Chat,
    val draft: String = "",
    val status: String = "",
    val busy: Boolean = false,
    val modelReady: Boolean = false,
    val count: Int = 0,
    val history: List<ChatTurn> = emptyList(),
    val pendingPrompt: String = "",
    val partial: String = ""
)

class NoxViewModel(app: Application) : AndroidViewModel(app) {
    private val runtime = GemmaChat(app)
    private val chat: ChatModel = runtime
    private val sandbox = OwnSandbox()
    private var running: Job? = null

    var state by mutableStateOf(ScreenState(
        modelReady = runtime.isImported(),
        status = if (runtime.isImported()) "Готово" else "Нужен файл модели"
    ))
        private set

    fun focus(value: Boolean) = sandbox.setFocused(value)
    fun select(mode: Mode) {
        sandbox.setVisible(mode == Mode.Agent)
        state = state.copy(mode = mode)
    }
    fun edit(text: String) { state = state.copy(draft = text.take(1500)) }

    fun send() {
        if (state.busy || state.draft.isBlank()) return
        val request = submission(state.draft.trim(), state.mode)
        when (request) {
            is Submission.Chat -> sendChat(request.text)
            Submission.SandboxStep -> runSandbox()
            Submission.Unsupported -> state = state.copy(status = "Доступен только «тестовый шаг»")
        }
    }

    private fun sendChat(prompt: String) {
        if (!state.modelReady) {
            state = state.copy(status = "Сначала импортируйте Gemma 4 E2B")
            return
        }
        val context = state.history
        state = state.copy(draft = "", pendingPrompt = prompt, partial = "")
        start("Локальная модель отвечает…") {
            val answer = StringBuilder()
            withTimeout(120_000L) {
                chat.reply(context, prompt).collect { chunk ->
                    answer.append(chunk)
                    state = state.copy(partial = answer.toString())
                }
            }
            check(answer.isNotBlank()) { "Модель не вернула текст." }
            state = state.copy(history = (context + ChatTurn(prompt, answer.toString())).takeLast(40),
                pendingPrompt = "", partial = "", status = "Готово")
        }
    }

    private fun runSandbox() {
        val ticket = sandbox.prepare()
        state = state.copy(draft = "")
        start("Проверяю тестовый экран…") {
            yield()
            val outcome = sandbox.execute(ticket) { running?.isCancelled != false }
            state = state.copy(count = sandbox.count, status = when (outcome) {
                Outcome.Confirmed -> "Тестовый шаг подтверждён"
                Outcome.Blocked -> "Шаг остановлен. Фокус или состояние изменились"
                Outcome.Unknown -> "Эффект неизвестен. Повтор заблокирован"
            })
        }
    }

    fun importModel(uri: Uri) {
        if (state.busy) return
        start("Проверяю файл модели…") {
            runtime.importModel(uri)
            state = state.copy(modelReady = true, status = "Gemma 4 E2B готова")
        }
    }

    fun stop() {
        if (!state.busy) return
        state = state.copy(status = "Останавливаю…")
        running?.cancel()
    }

    private fun start(status: String, work: suspend () -> Unit) {
        state = state.copy(busy = true, status = status)
        // Launch after storing the job so the synchronous sandbox can check cancellation.
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                work()
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                state = state.copy(status = "Локальный ответ не успел завершиться")
            } catch (_: CancellationException) {
                state = state.copy(status = "Остановлено")
            } catch (_: Exception) {
                state = state.copy(status = if (status.startsWith("Проверяю файл"))
                    "Не удалось импортировать Gemma 4 E2B. Проверьте файл и свободное место"
                else "Локальная операция завершилась ошибкой")
            } finally {
                state = state.copy(busy = false, pendingPrompt = "", partial = "")
            }
        }
        running = job
        job.start()
    }

    override fun onCleared() {
        CoroutineScope(Dispatchers.IO).launch { runtime.close() }
    }
}
