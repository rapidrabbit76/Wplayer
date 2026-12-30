package dev.wplayer.app.ui.browser

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.BrowserSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The sort menu can keep the sort to the folder it was opened in. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class SortMenuTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun thisFolderOnlyIsSwitchedOnAndOff() {
        var folderOnly by mutableStateOf(false)
        compose.setContent { SortMenu(BrowserSettings(), folderOnly, onFolderOnlyChange = { folderOnly = it }, onChange = {}) }

        compose.onNodeWithContentDescription("Sort").performClick()
        compose.onNodeWithText("This folder only").performClick()
        compose.runOnIdle { assertTrue(folderOnly) }
        compose.onNodeWithText("This folder only").performClick()
        compose.runOnIdle { assertFalse(folderOnly) }
    }
}
