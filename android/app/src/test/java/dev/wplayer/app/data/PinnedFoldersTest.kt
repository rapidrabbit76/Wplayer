package dev.wplayer.app.data

import dev.wplayer.app.data.model.PinnedFolder
import dev.wplayer.app.data.model.Source
import dev.wplayer.app.data.model.SourceProtocol
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedFoldersTest {
    private val anime = PinnedFolder("source-1", "/media/anime")
    private val movies = PinnedFolder("source-2", "/movies")
    private val nas = Source(key = "source-1", name = "NAS", protocol = SourceProtocol.SMB, host = "192.168.0.10")
    private val backup = Source(key = "source-2", name = "Backup", protocol = SourceProtocol.NFS, host = "192.168.0.11")

    @Test
    fun `a new pin goes last`() {
        assertEquals(listOf(anime, movies), listOf(anime).pinned(movies))
    }

    @Test
    fun `a folder is pinned once, with or without a trailing slash`() {
        assertEquals(listOf(anime), listOf(anime).pinned(anime))
        assertEquals(listOf(anime), listOf(anime).pinned(PinnedFolder("source-1", "/media/anime/")))
    }

    @Test
    fun `the same path on another source is another pin`() {
        val other = PinnedFolder("source-2", "/media/anime")
        assertEquals(listOf(anime, other), listOf(anime).pinned(other))
    }

    @Test
    fun `a source's root is not pinned`() {
        assertEquals(listOf(anime), listOf(anime).pinned(PinnedFolder("source-2", "/")))
        assertEquals(listOf(anime), listOf(anime).pinned(PinnedFolder("source-2", "")))
    }

    @Test
    fun `unpinning removes only that folder`() {
        assertEquals(listOf(movies), listOf(anime, movies).unpinned(anime))
    }

    @Test
    fun `a deleted source takes its pins with it`() {
        assertEquals(listOf(movies), listOf(anime, movies).withoutSource("source-1"))
    }

    @Test
    fun `a deleted folder takes its pin and those below it, not its neighbours`() {
        val season = PinnedFolder("source-1", "/media/anime/season 1")
        val sibling = PinnedFolder("source-1", "/media/anime 2")
        val elsewhere = PinnedFolder("source-2", "/media/anime")
        assertEquals(
            listOf(sibling, elsewhere, movies),
            listOf(anime, season, sibling, elsewhere, movies).withoutFolder("source-1", "/media/anime"),
        )
    }

    @Test
    fun `a folder listed twice in the settings shows once`() {
        assertEquals(listOf(ShownPin(anime, nas)), shownPins(listOf(anime, anime), listOf(nas), LockState()))
    }

    @Test
    fun `a pin is named after its folder`() {
        assertEquals("anime", anime.name)
        assertEquals("시즌 1", PinnedFolder("source-1", "/드라마/시즌 1").name)
    }

    @Test
    fun `pins show in the order they were pinned, each with its source`() {
        assertEquals(
            listOf(ShownPin(movies, backup), ShownPin(anime, nas)),
            shownPins(listOf(movies, anime), listOf(nas, backup), LockState()),
        )
    }

    @Test
    fun `a pin whose source is gone does not show`() {
        assertEquals(listOf(ShownPin(anime, nas)), shownPins(listOf(anime, movies), listOf(nas), LockState()))
    }

    @Test
    fun `a pin in a locked folder shows only while unlocked`() {
        val locks = LockState(folders = setOf(FolderKey("source-1", "/media")))
        assertEquals(listOf(ShownPin(movies, backup)), shownPins(listOf(anime, movies), listOf(nas, backup), locks))
        assertEquals(2, shownPins(listOf(anime, movies), listOf(nas, backup), locks.copy(unlocked = true)).size)
    }
}
