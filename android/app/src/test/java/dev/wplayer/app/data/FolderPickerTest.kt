package dev.wplayer.app.data

import dev.wplayer.app.data.model.MediaEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderPickerTest {
    private fun entry(name: String, isDirectory: Boolean = true) =
        MediaEntry(name, "/v/$name", MediaEntry.kindOf(name, isDirectory), size = 0, modifiedAtMillis = null)

    @Test
    fun `lists only folders, in natural order`() {
        val entries = listOf(entry("Season 10"), entry("Movie.mkv", isDirectory = false), entry("Season 2"), entry("Extras"))
        assertEquals(listOf("Extras", "Season 2", "Season 10"), folderPickerEntries(entries, showHidden = false).map { it.name })
    }

    @Test
    fun `hidden and server folders show only when hidden files do`() {
        val entries = listOf(entry(".cache"), entry("@eaDir"), entry("Anime"))
        assertEquals(listOf("Anime"), folderPickerEntries(entries, showHidden = false).map { it.name })
        assertEquals(listOf(".cache", "@eaDir", "Anime"), folderPickerEntries(entries, showHidden = true).map { it.name })
    }
}
