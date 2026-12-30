package dev.wplayer.app.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.wplayer.app.data.model.Source
import dev.wplayer.app.data.model.SourceProtocol
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** SD cards and other removable volumes Android has mounted, as sources. */
@Singleton
class RemovableStorage @Inject constructor(@ApplicationContext private val context: Context) {
    private val storage = context.getSystemService(StorageManager::class.java)

    /** The mounted volumes, again whenever one is inserted or removed. */
    val volumes: Flow<List<Source>> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(mounted())
            }
        }
        val changes = IntentFilter().apply {
            VOLUME_CHANGES.forEach(::addAction)
            addDataScheme("file")
        }
        // Only the system may send these broadcasts, so an exported receiver takes nothing from other apps.
        ContextCompat.registerReceiver(context, receiver, changes, ContextCompat.RECEIVER_EXPORTED)
        trySend(mounted())
        awaitClose { context.unregisterReceiver(receiver) }
    }.conflate().distinctUntilChanged()

    fun mounted(): List<Source> = storage.storageVolumes.mapNotNull { it.toSource() }

    /** Keyed by the file system's ID, so a card put back in keeps its history, pins and locks. */
    private fun StorageVolume.toSource(): Source? {
        if (isPrimary || state !in READABLE_STATES) return null
        val id = uuid ?: return null
        val root = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) directory?.path else "/storage/$id"
        return Source(
            key = KEY_PREFIX + id,
            name = getDescription(context),
            protocol = SourceProtocol.LOCAL,
            rootPath = root ?: return null,
        )
    }

    companion object {
        private const val KEY_PREFIX = "volume-"
        private val READABLE_STATES = setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)
        private val VOLUME_CHANGES = listOf(
            Intent.ACTION_MEDIA_MOUNTED,
            Intent.ACTION_MEDIA_EJECT,
            Intent.ACTION_MEDIA_UNMOUNTED,
            Intent.ACTION_MEDIA_REMOVED,
            Intent.ACTION_MEDIA_BAD_REMOVAL,
        )

        /** Whether [sourceKey] is a removable volume, mounted or not. */
        fun isVolume(sourceKey: String): Boolean = sourceKey.startsWith(KEY_PREFIX)
    }
}
