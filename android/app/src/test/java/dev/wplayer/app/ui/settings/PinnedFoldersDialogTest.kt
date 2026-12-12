package dev.wplayer.app.ui.settings

import android.app.Application
import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.FolderKey
import dev.wplayer.app.data.LockState
import dev.wplayer.app.data.model.MediaEntry
import dev.wplayer.app.data.model.MediaKind
import dev.wplayer.app.data.model.PinnedFolder
import dev.wplayer.app.data.model.Source
import dev.wplayer.app.data.model.SourceProtocol
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Settings' pinned folders: listing them, unpinning, and pinning a folder picked from a source. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class PinnedFoldersDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private val local = Source(key = "local", name = "", protocol = SourceProtocol.LOCAL)
    private val nas = Source(key = "source-1", name = "NAS", protocol = SourceProtocol.SMB, host = "192.168.0.10")
    private val anime = PinnedFolder("source-1", "/media/anime")
    private var pins by mutableStateOf(emptyList<PinnedFolder>())
    private var locks by mutableStateOf(LockState())

    private val tree = mapOf("/" to listOf("media"), "/media" to listOf("anime", "movies"), "/media/anime" to emptyList())
    private val listed = mutableListOf<Pair<String, String>>()
    private val actions = object : PinnedFolderActions {
        override suspend fun listFolders(sourceKey: String, path: String): List<MediaEntry> {
            listed += sourceKey to path
            // Like the app's listing, which leaves out the folders the locks hide.
            return tree.getValue(path)
                .map { MediaEntry(it, "${path.trimEnd('/')}/$it", MediaKind.DIRECTORY, size = 0, modifiedAtMillis = null) }
                .filterNot { locks.isHidden(sourceKey, it.path) }
        }
    }

    private fun show(initial: List<PinnedFolder>) {
        pins = initial
        compose.setContent {
            PinnedFoldersRow(pins, PinnedFoldersState(listOf(local, nas), locks), actions) { change -> pins = change(pins) }
        }
    }

    @Test
    fun theRowTellsHowManyFoldersArePinned() {
        show(emptyList())
        compose.onNodeWithText("None").assertIsDisplayed()
        pins = listOf(anime, PinnedFolder("local", "/Download"))
        compose.onNodeWithText("2").assertIsDisplayed()
    }

    @Test
    fun aPinIsListedWithWhereItIsAndCanBeUnpinned() {
        show(listOf(anime))
        compose.onNodeWithText("Folders pinned to the library").performClick()
        compose.onNodeWithText("anime").assertIsDisplayed()
        compose.onNodeWithText("NAS · /media/anime").assertIsDisplayed()
        compose.onNodeWithContentDescription("Unpin").performClick()
        compose.runOnIdle { assertEquals(emptyList<PinnedFolder>(), pins) }
    }

    @Test
    fun aFolderPickedFromASourceIsPinned() {
        show(emptyList())
        compose.onNodeWithText("Folders pinned to the library").performClick()
        compose.onNodeWithText("Add folder").performClick()
        compose.onNodeWithText("NAS").performClick()
        compose.onNodeWithText("media").performClick()
        compose.onNodeWithText("anime").performClick()
        compose.onNodeWithText("Pin this folder").performClick()
        compose.runOnIdle {
            assertEquals(listOf(anime), pins)
            assertEquals(listOf("source-1" to "/", "source-1" to "/media", "source-1" to "/media/anime"), listed)
        }
        compose.onNodeWithText("NAS · /media/anime").assertIsDisplayed()
    }

    @Test
    fun backGoesUpAFolderThenToTheSourcesThenClosesThePicker() {
        show(emptyList())
        openPickerAt("media", "anime")
        compose.onNodeWithText("NAS · /media/anime").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("NAS · /media").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("NAS · /").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Internal storage").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Pin this folder").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<PinnedFolder>(), pins) }
    }

    @Test
    fun aFolderLockedAgainWhileThePickerShowsItGoesOutOfSight() {
        show(emptyList())
        openPickerAt("media", "anime")
        compose.onNodeWithText("NAS · /media/anime").assertIsDisplayed()
        locks = LockState(folders = setOf(FolderKey("source-1", "/media/anime")))
        compose.onNodeWithText("NAS · /media").assertIsDisplayed()
        compose.onNodeWithText("movies").assertIsDisplayed()
        compose.onNodeWithText("anime").assertDoesNotExist()
    }

    /** Opens the picker on the NAS and walks down [folders]. */
    private fun openPickerAt(vararg folders: String) {
        compose.onNodeWithText("Folders pinned to the library").performClick()
        compose.onNodeWithText("Add folder").performClick()
        compose.onNodeWithText("NAS").performClick()
        folders.forEach { compose.onNodeWithText(it).performClick() }
    }

    /** The back key or gesture, as the dialog's window receives it. */
    private fun pressBack() {
        compose.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        compose.runOnUiThread { dialog.onBackPressedDispatcher.onBackPressed() }
    }

    @Test
    fun aSourcesRootCannotBePinned() {
        show(emptyList())
        compose.onNodeWithText("Folders pinned to the library").performClick()
        compose.onNodeWithText("Add folder").performClick()
        compose.onNodeWithText("NAS").performClick()
        compose.onNodeWithText("media").assertIsDisplayed()
        compose.onNodeWithText("Pin this folder").assertIsNotEnabled()
    }
}
