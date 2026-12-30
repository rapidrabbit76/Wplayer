package dev.wplayer.app.data

import dev.wplayer.app.data.model.BrowserSettings
import dev.wplayer.app.data.model.FolderSort
import dev.wplayer.app.data.model.PinnedFolder
import dev.wplayer.app.data.model.SortField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderSortsTest {
    private val byName = BrowserSettings()
    private val newestFirst: (BrowserSettings) -> BrowserSettings = { it.copy(sortField = SortField.DATE, ascending = false) }

    /** `/news` on its own, newest first; everything else by name. */
    private val newsByDate = byName.withOwnSort("nas", "/news", own = true).changeSort("nas", "/news", newestFirst)

    @Test
    fun `without a sort of its own a folder follows and changes the shared one`() {
        val changed = byName.changeSort("nas", "/show", newestFirst)
        assertEquals(SortField.DATE, changed.sortField)
        assertEquals(SortField.DATE, changed.forFolder("nas", "/film").sortField)
        assertFalse(changed.hasOwnSort("nas", "/show"))
    }

    @Test
    fun `a folder's own sort applies to that folder only`() {
        assertEquals(SortField.DATE, newsByDate.forFolder("nas", "/news").sortField)
        assertFalse(newsByDate.forFolder("nas", "/news").ascending)
        for ((source, path) in listOf("nas" to "/", "nas" to "/news/2026", "nas" to "/news 2", "local" to "/news")) {
            assertEquals("$source $path", SortField.NAME, newsByDate.forFolder(source, path).sortField)
        }
    }

    @Test
    fun `a folder starts its own sort from the one it had`() {
        val bySize = byName.copy(sortField = SortField.SIZE, foldersFirst = false)
        val own = bySize.withOwnSort("nas", "/news", own = true)
        assertTrue(own.hasOwnSort("nas", "/news"))
        val later = own.changeSort("nas", "/show", newestFirst)
        assertEquals(SortField.SIZE, later.forFolder("nas", "/news").sortField)
        assertFalse(later.forFolder("nas", "/news").foldersFirst)
    }

    @Test
    fun `giving up its own sort returns a folder to the shared one`() {
        val shared = newsByDate.withOwnSort("nas", "/news", own = false)
        assertFalse(shared.hasOwnSort("nas", "/news"))
        assertEquals(byName, shared)
    }

    @Test
    fun `a source's root can have its own sort`() {
        val root = byName.withOwnSort("nas", "/", own = true).changeSort("nas", "/", newestFirst)
        assertEquals(SortField.DATE, root.forFolder("nas", "/").sortField)
        assertEquals(SortField.NAME, root.forFolder("nas", "/show").sortField)
    }

    @Test
    fun `deleting a folder or a source drops its sorts and pins`() {
        val sorts = listOf("/news", "/news/2026", "/news 2").map { FolderSort("nas", it) } + FolderSort("local", "/news")
        val settings = byName.copy(folderSorts = sorts, pinnedFolders = sorts.map { PinnedFolder(it.sourceKey, it.path) })

        val withoutFolder = settings.withoutFolder("nas", "/news")
        assertEquals(listOf("/news 2", "/news"), withoutFolder.folderSorts.map { it.path })
        assertEquals(listOf("/news 2", "/news"), withoutFolder.pinnedFolders.map { it.path })

        val withoutSource = settings.withoutSource("nas")
        assertEquals(listOf("local"), withoutSource.folderSorts.map { it.sourceKey })
        assertEquals(listOf("local"), withoutSource.pinnedFolders.map { it.sourceKey })
    }
}
