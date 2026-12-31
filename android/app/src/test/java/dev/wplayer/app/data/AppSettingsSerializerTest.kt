package dev.wplayer.app.data

import androidx.datastore.core.CorruptionException
import dev.wplayer.app.data.model.AppSettings
import dev.wplayer.app.data.model.FolderSort
import dev.wplayer.app.data.model.PictureColor
import dev.wplayer.app.data.model.PinnedFolder
import dev.wplayer.app.data.model.SortField
import dev.wplayer.app.data.model.ThemeMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AppSettingsSerializerTest {
    private suspend fun read(json: String) = AppSettingsSerializer.readFrom(ByteArrayInputStream(json.encodeToByteArray()))

    @Test
    fun `settings survive a round trip`() = runTest {
        val settings = AppSettings().let {
            it.copy(appearance = it.appearance.copy(themeMode = ThemeMode.DARK), browser = it.browser.copy(sortField = SortField.SIZE))
        }
        val out = ByteArrayOutputStream()
        AppSettingsSerializer.writeTo(settings, out)
        assertEquals(settings, read(out.toString(Charsets.UTF_8)))
    }

    @Test
    fun `global zoom and both framing choices survive a restart`() = runTest {
        val framing = """{"aspect":"RATIO_16_9","scale":"CROP","zoom":1.5}"""
        val settings = read("""{"screen":{"globalFraming":$framing}}""")
        val out = ByteArrayOutputStream()
        AppSettingsSerializer.writeTo(settings, out)
        val screen = Json.parseToJsonElement(out.toString(Charsets.UTF_8)).jsonObject.getValue("screen").jsonObject
        assertEquals(Json.parseToJsonElement(framing), screen["globalFraming"])
    }

    @Test
    fun `pinned folders survive a round trip in their order`() = runTest {
        val pins = listOf(PinnedFolder("source-2", "/movies"), PinnedFolder("local", "/Download/영상"))
        val settings = AppSettings().let { it.copy(browser = it.browser.copy(pinnedFolders = pins)) }
        val out = ByteArrayOutputStream()
        AppSettingsSerializer.writeTo(settings, out)
        assertEquals(pins, read(out.toString(Charsets.UTF_8)).browser.pinnedFolders)
    }

    @Test
    fun `folder sorts survive a round trip and older settings have none`() = runTest {
        val sorts = listOf(FolderSort("source-2", "/news", SortField.DATE, ascending = false, foldersFirst = false))
        val settings = AppSettings().let { it.copy(browser = it.browser.copy(folderSorts = sorts)) }
        val out = ByteArrayOutputStream()
        AppSettingsSerializer.writeTo(settings, out)
        assertEquals(sorts, read(out.toString(Charsets.UTF_8)).browser.folderSorts)
        assertEquals(emptyList<FolderSort>(), read("""{"browser":{"sortField":"SIZE"}}""").browser.folderSorts)
    }

    @Test
    fun `folders open at their top unless the user chose otherwise`() = runTest {
        assertEquals(false, read("""{"browser":{"viewMode":"LIST"}}""").browser.openAtLastPlayed)
        assertEquals(true, read("""{"browser":{"openAtLastPlayed":true}}""").browser.openAtLastPlayed)
    }

    @Test
    fun `settings saved before folders could be pinned have none`() = runTest {
        assertEquals(emptyList<PinnedFolder>(), read("""{"browser":{"viewMode":"LIST"}}""").browser.pinnedFolders)
    }

    @Test
    fun `missing fields take defaults and unknown ones are ignored`() = runTest {
        val settings = read("""{"appearance":{"themeMode":"LIGHT"},"fromTheFuture":1}""")
        assertEquals(ThemeMode.LIGHT, settings.appearance.themeMode)
        assertEquals(AppSettings().playback, settings.playback)
    }

    @Test
    fun `settings saved before picture color existed load with neutral color`() = runTest {
        assertEquals(PictureColor(), read("""{"screen":{"lowPowerRendering":true}}""").screen.color)
        assertEquals(PictureColor(saturation = 20), read("""{"screen":{"color":{"saturation":20}}}""").screen.color)
    }

    @Test
    fun `an unknown enum value falls back to its default`() = runTest {
        assertEquals(AppSettings().appearance.themeMode, read("""{"appearance":{"themeMode":"SEPIA"}}""").appearance.themeMode)
    }

    @Test(expected = CorruptionException::class)
    fun `garbage is reported as corruption`() = runTest {
        read("not json")
    }
}
