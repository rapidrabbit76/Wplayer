package dev.wplayer.app.data

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.wplayer.app.data.model.Source
import dev.wplayer.app.data.model.SourceProtocol
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.StorageVolumeBuilder

/** SD cards become sources while they are mounted. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [29, 36], application = Application::class)
class RemovableStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = shadowOf(context.getSystemService(StorageManager::class.java))
    private val storage = RemovableStorage(context)

    @Before
    fun removeVolumes() = manager.resetStorageVolumeList()

    @Test
    fun aMountedCardIsASourceNamedAndKeyedByItsVolume() {
        addVolume("emulated", "Internal shared storage", uuid = null, primary = true)
        addVolume("1A2B-3C4D", "SanDisk SD card")

        assertEquals(
            listOf(Source(key = "volume-1A2B-3C4D", name = "SanDisk SD card", protocol = SourceProtocol.LOCAL, rootPath = "/storage/1A2B-3C4D")),
            storage.mounted(),
        )
    }

    @Test
    fun aReadOnlyCardIsListedButOneThatIsNotMountedIsNot() {
        addVolume("AAAA-0001", "Locked card", state = Environment.MEDIA_MOUNTED_READ_ONLY)
        addVolume("AAAA-0002", "Ejected card", state = Environment.MEDIA_UNMOUNTED)

        assertEquals(listOf("Locked card"), storage.mounted().map { it.name })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun insertingAndRemovingACardUpdatesTheList() = runTest {
        val seen = mutableListOf<List<Source>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { storage.volumes.toList(seen) }

        addVolume("1A2B-3C4D", "SD card")
        announce(Intent.ACTION_MEDIA_MOUNTED)
        manager.resetStorageVolumeList()
        announce(Intent.ACTION_MEDIA_UNMOUNTED)

        assertEquals(listOf(emptyList(), listOf("SD card"), emptyList()), seen.map { list -> list.map { it.name } })
    }

    private fun announce(action: String) {
        context.sendBroadcast(Intent(action, Uri.parse("file:///storage/1A2B-3C4D")))
        ShadowLooper.idleMainLooper()
    }

    private fun addVolume(
        id: String,
        description: String,
        uuid: String? = id,
        primary: Boolean = false,
        state: String = Environment.MEDIA_MOUNTED,
    ) = manager.addStorageVolume(
        StorageVolumeBuilder(id, File("/storage/$id"), description, Process.myUserHandle(), state)
            .setIsPrimary(primary)
            .setIsRemovable(!primary)
            .setFsUuid(uuid)
            .build(),
    )
}
