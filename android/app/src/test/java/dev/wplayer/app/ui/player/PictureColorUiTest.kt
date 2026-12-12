package dev.wplayer.app.ui.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.AppSettings
import dev.wplayer.app.data.model.PictureColor
import dev.wplayer.app.data.model.ScreenSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Picture color is adjusted and reset in the player's Screen settings. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
class PictureColorUiTest {
    // Keyboard mode, as with a remote: buttons take focus only then.
    @get:Rule val compose = createComposeRule(ComposeUiTestConfig(inputMode = InputMode.Keyboard))

    private var saved = AppSettings()

    private fun showScreenSettings(color: PictureColor) {
        saved = AppSettings(screen = ScreenSettings(color = color))
        compose.setContent {
            var settings by remember { mutableStateOf(saved) }
            PlayerSettingsSheet(
                settings,
                onUpdate = { change ->
                    settings = change(settings)
                    saved = settings
                },
                onDismiss = {},
            )
        }
        compose.onNodeWithText("Screen").performClick()
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    @Test
    fun `an adjusted color shows its value and Reset puts every control back to zero`() {
        showScreenSettings(PictureColor(saturation = 20, hue = -15))
        scrollTo("Saturation")
        compose.onNodeWithText("+20").assertExists()
        scrollTo("Hue")
        compose.onNodeWithText("-15").assertExists()

        scrollTo("Picture color")
        compose.onNodeWithText("Reset").performClick()

        assertEquals(PictureColor(), saved.screen.color)
        compose.onNodeWithText("Reset").assertDoesNotExist()
    }

    @Test
    fun `resetting with a remote leaves the focus on the first control`() {
        showScreenSettings(PictureColor(saturation = 20))
        scrollTo("Picture color")
        scrollTo("Brightness")
        compose.onNodeWithText("Reset").requestFocus()
        compose.onNodeWithText("Reset").assertIsFocused()

        compose.onNodeWithText("Reset").performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(PictureColor(), saved.screen.color)
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress) and isFocused()).assertExists()
    }

    @Test
    fun `neutral color offers nothing to reset`() {
        showScreenSettings(PictureColor())
        scrollTo("Picture color")
        compose.onNodeWithText("Reset").assertDoesNotExist()
    }

    @Test
    fun `moving the saturation slider saves the new saturation only`() {
        showScreenSettings(PictureColor(contrast = 5))
        scrollTo("Saturation")
        val label = compose.onNodeWithText("Saturation").fetchSemanticsNode().boundsInRoot
        val sliders = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        // The slider of a row sits right under the row's title.
        val index = sliders.fetchSemanticsNodes().withIndex()
            .filter { it.value.boundsInRoot.top >= label.top }
            .minBy { it.value.boundsInRoot.top }.index
        sliders[index].performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }

        assertEquals(PictureColor(contrast = 5, saturation = 30), saved.screen.color)
    }
}
