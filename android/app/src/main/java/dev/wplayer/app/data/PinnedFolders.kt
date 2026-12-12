package dev.wplayer.app.data

import dev.wplayer.app.data.model.PinnedFolder
import dev.wplayer.app.data.model.Source

/** A pinned folder the home screen shows, with the source it is in. */
data class ShownPin(val folder: PinnedFolder, val source: Source)

val PinnedFolder.name: String get() = path.trimEnd('/').substringAfterLast('/')

/**
 * The pins with [folder] added last. A folder already pinned stays where it is,
 * and a source's root is left out: its source card opens it.
 */
fun List<PinnedFolder>.pinned(folder: PinnedFolder): List<PinnedFolder> {
    val pin = folder.copy(path = folder.path.trimEnd('/'))
    return if (pin.path.isEmpty() || pin in this) this else this + pin
}

fun List<PinnedFolder>.unpinned(folder: PinnedFolder): List<PinnedFolder> = this - folder

fun List<PinnedFolder>.withoutSource(sourceKey: String): List<PinnedFolder> = filterNot { it.sourceKey == sourceKey }

/**
 * What the home screen shows of [pinned]: a pin whose source is gone is left
 * out, as is one in a locked folder until the session is unlocked, so its name stays out of sight.
 */
fun shownPins(pinned: List<PinnedFolder>, sources: List<Source>, locks: LockState): List<ShownPin> {
    val byKey = sources.associateBy { it.key }
    return pinned.mapNotNull { pin ->
        byKey[pin.sourceKey]
            ?.takeIf { !locks.isHidden(pin.sourceKey, pin.path) }
            ?.let { ShownPin(pin, it) }
    }
}
