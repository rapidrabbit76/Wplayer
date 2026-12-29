package dev.wplayer.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.local.AppDatabase
import dev.wplayer.app.data.local.RecentMediaEntity
import dev.wplayer.app.data.model.MediaRef
import dev.wplayer.app.data.model.mediaKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The entry of a folder that was played last: a file in it, or the subfolder holding the file. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class LastPlayedTest {
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    @After
    fun close() = database.close()

    @Test
    fun theNewestFileInTheFolderIsTheOne() = runTest {
        val history = history(backgroundScope)
        played("/Show/e02.mkv", at = 2)
        played("/Show/e01.mkv", at = 3)
        played("/Show/e03.mkv", at = 1)
        played("/Other/film.mkv", at = 4)

        assertEquals("/Show/e01.mkv", history.lastPlayedIn(SOURCE, "/Show").first())
    }

    @Test
    fun foldersAboveTheFilePointAtTheSubfolderLeadingToIt() = runTest {
        val history = history(backgroundScope)
        played("/Show/Season 2/e05.mkv", at = 2)
        played("/Show/trailer.mkv", at = 1)

        assertEquals("/Show", history.lastPlayedIn(SOURCE, "/").first())
        assertEquals("/Show/Season 2", history.lastPlayedIn(SOURCE, "/Show").first())
        assertEquals("/Show/Season 2/e05.mkv", history.lastPlayedIn(SOURCE, "/Show/Season 2").first())
    }

    @Test
    fun namesakesAndOtherSourcesDoNotCount() = runTest {
        val history = history(backgroundScope)
        played("/Show 2/e01.mkv", at = 1)
        played("/Show/e01.mkv", at = 2, source = "source-2")

        assertNull(history.lastPlayedIn(SOURCE, "/Show").first())
    }

    @Test
    fun aFileWatchedToTheEndStillCountsUntilItsHistoryIsCleared() = runTest {
        val history = history(backgroundScope)
        played("/Show/e01.mkv", at = 1)
        history.save(mediaKey(SOURCE, "/Show/e01.mkv"), positionSeconds = 3_000.0, durationSeconds = 3_000.0)
        assertEquals("/Show/e01.mkv", history.lastPlayedIn(SOURCE, "/Show").first())

        history.forget(MediaRef(SOURCE, "/Show/e01.mkv", "e01.mkv", isDirectory = false))
        assertNull(history.lastPlayedIn(SOURCE, "/Show").first())
    }

    @Test
    fun aLockedFolderIsNotPointedAt() = runTest {
        val locks = LockedFolders(database.lockedFolderDao(), backgroundScope)
        val history = history(backgroundScope, locks)
        played("/Private/a.mkv", at = 2)
        played("/Show/e01.mkv", at = 1)
        locks.lock(SOURCE, "/Private")
        locks.state.first { it.folders.isNotEmpty() }

        assertEquals("/Show", history.lastPlayedIn(SOURCE, "/").first())
    }

    private fun history(scope: CoroutineScope, locks: LockedFolders = LockedFolders(database.lockedFolderDao(), scope)) =
        PlaybackHistoryRepository(
            database.playbackPositionDao(),
            database.readingPositionDao(),
            database.recentMediaDao(),
            database.subtitleChoiceDao(),
            database.videoFramingDao(),
            locks,
        )

    private suspend fun played(path: String, at: Long, source: String = SOURCE) =
        database.recentMediaDao().upsert(RecentMediaEntity(source, path, path.substringAfterLast('/'), at))

    private companion object {
        const val SOURCE = "source-1"
    }
}
