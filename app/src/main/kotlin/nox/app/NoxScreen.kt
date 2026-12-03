package nox.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nox.core.Mode

private val Background = Color(0xFF18191C)
private val Panel = Color(0xFF222428)
private val Field = Color(0xFF191B1E)
private val Ink = Color(0xFFF0F0EE)
private val Muted = Color(0xFFB4B6BB)
private val Accent = Color(0xFFBAD3C7)
private val Colors = darkColorScheme(
    background = Background, surface = Panel, onBackground = Ink, onSurface = Ink,
    onSurfaceVariant = Muted, primary = Accent, onPrimary = Background
)

@Composable
fun NoxScreen(
    state: ScreenState,
    select: (Mode) -> Unit,
    edit: (String) -> Unit,
    send: () -> Unit,
    stop: () -> Unit,
    chooseFile: () -> Unit
) = MaterialTheme(colorScheme = Colors) {
    Column(
        Modifier.fillMaxSize().background(Background).windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding().padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("N.O.X.", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            Text("Локально", color = Accent, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = chooseFile, enabled = !state.busy) { Text("Импорт модели") }
        }
        if (state.mode == Mode.Chat) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp)
            ) {
                items(state.history) { turn ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(turn.user, color = Muted)
                        Text(turn.assistant, color = Ink)
                    }
                }
                if (state.pendingPrompt.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.pendingPrompt, color = Muted)
                        if (state.partial.isNotEmpty()) Text(state.partial, color = Ink)
                    }
                }
            }
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center
            ) {
                Text("Тестовый экран", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Счётчик: ${state.count}", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))
                Text("Введите «тестовый шаг» и нажмите «Запустить».", color = Muted)
            }
        }
        val shape = RoundedCornerShape(18.dp)
        val frame = if (state.busy) Modifier.border(1.dp, Accent, shape) else Modifier
        Column(
            Modifier.fillMaxWidth().then(frame).clip(shape).background(Panel).padding(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeTab("Чат", state.mode == Mode.Chat) { select(Mode.Chat) }
                ModeTab("Агент", state.mode == Mode.Agent) { select(Mode.Agent) }
            }
            TextField(
                value = state.draft, onValueChange = edit,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                shape = RoundedCornerShape(12.dp), maxLines = 4,
                placeholder = { Text(if (state.mode == Mode.Chat) "Сообщение" else "тестовый шаг") },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Field, unfocusedContainerColor = Field,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                )
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(state.status, Modifier.weight(1f), color = Muted,
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = stop, enabled = state.busy) { Text("Стоп") }
                Button(onClick = send, enabled = !state.busy && state.draft.isNotBlank()) {
                    Text(if (state.mode == Mode.Chat) "Отправить" else "Запустить")
                }
            }
        }
    }
}

@Composable
private fun ModeTab(label: String, selected: Boolean, click: () -> Unit) {
    Box(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF353B3A) else Panel)
            .selectable(selected, role = Role.Tab, onClick = click)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) Accent else Muted, style = MaterialTheme.typography.labelLarge)
    }
}
