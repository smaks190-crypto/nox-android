package nox.runtime

import android.content.Context
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nox.core.ChatModel
import nox.core.ChatTurn

class GemmaChat(context: Context) : ChatModel {
    private val app = context.applicationContext
    private val model = File(app.filesDir, "gemma-4-e2b.litertlm")
    private val mutex = Mutex()
    private var engine: Engine? = null

    fun isImported(): Boolean = model.isFile && model.length() == MODEL_SIZE

    suspend fun importModel(uri: Uri) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val pending = File.createTempFile("gemma-import-", ".part", app.filesDir)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                val stream = app.contentResolver.openInputStream(uri)
                    ?: error("Не удалось открыть выбранный файл.")
                stream.use { input ->
                    pending.outputStream().use { output ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val size = input.read(buffer)
                            if (size < 0) break
                            copied += size
                            require(copied <= MODEL_SIZE) { "Размер файла не совпадает с Gemma 4 E2B." }
                            digest.update(buffer, 0, size)
                            output.write(buffer, 0, size)
                        }
                    }
                }
                check(copied == MODEL_SIZE && digest.digest().toHexString() == MODEL_SHA256) {
                    "Проверка SHA-256 не пройдена. Нужен оригинальный файл Gemma 4 E2B."
                }
                coroutineContext.ensureActive()
                engine?.close()
                engine = null
                Files.move(pending.toPath(), model.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                pending.delete()
            }
        }
        Unit
    }

    override fun reply(history: List<ChatTurn>, prompt: String): Flow<String> = flow {
        mutex.withLock {
            check(isImported()) { "Импортируйте файл Gemma 4 E2B." }
            val active = engine ?: Engine(EngineConfig(
                modelPath = model.path, backend = Backend.CPU(), cacheDir = app.cacheDir.path,
                maxNumTokens = 4096
            )).also {
                try { it.initialize() } catch (error: Throwable) {
                    runCatching { it.close() }
                    throw error
                }
                engine = it
            }
            val config = ConversationConfig(
                tools = emptyList(),
                automaticToolCalling = false,
                systemInstruction = Contents.of(
                    "Отвечай текстом. У тебя нет доступа к приложениям или другим действиям на устройстве."
                ),
                initialMessages = history.takeLast(4).flatMap {
                    listOf(Message.user(it.user.take(1500)), Message.model(it.assistant.take(1500)))
                }
            )
            active.createConversation(config).use { conversation ->
                try {
                    conversation.sendMessageAsync(prompt, maxOutputToken = 512).collect { message ->
                        for (piece in message.contents.contents.filterIsInstance<Content.Text>()) emit(piece.text)
                    }
                } catch (cancelled: CancellationException) {
                    // LiteRT-LM 0.18.1 closes the Flow without cancelling native generation.
                    runCatching { conversation.cancelProcess() }
                    throw cancelled
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun close() = withContext(Dispatchers.IO) {
        mutex.withLock {
            engine?.close()
            engine = null
        }
    }

    companion object {
        const val MODEL_SIZE = 2_588_147_712L
        const val MODEL_SHA256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
    }
}
