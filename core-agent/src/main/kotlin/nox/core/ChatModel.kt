package nox.core

import kotlinx.coroutines.flow.Flow

data class ChatTurn(val user: String, val assistant: String)

/** Text-only. No action, Android state, tool registry or screen inputs. */
fun interface ChatModel {
    fun reply(history: List<ChatTurn>, prompt: String): Flow<String>
}
