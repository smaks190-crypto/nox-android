package nox.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

class NoxModesTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test fun imperativeTextInDefaultChatDoesNotRunAgent() {
        app.onNodeWithText("Чат").assertIsSelected().assertIsDisplayed()
        app.onNode(hasSetTextAction()).performTextInput("Открой Magic Chess")
        app.onNodeWithText("Отправить").performClick()
        app.onNodeWithText("Сначала импортируйте Gemma 4 E2B").assertExists()
        app.onNodeWithText("Агент").performClick()
        app.onNodeWithText("Счётчик: 0").assertExists()
    }

    @Test fun ownCounterChangesOnlyAfterExplicitStart() {
        app.onNodeWithText("Агент").performClick()
        app.onNode(hasSetTextAction()).performTextInput("тестовый шаг")
        app.onNodeWithText("Счётчик: 0").assertExists()
        app.onNodeWithText("Запустить").performClick()
        app.onNodeWithText("Счётчик: 1").assertExists()
        app.onNodeWithText("Тестовый шаг подтверждён").assertIsDisplayed()
    }
}
