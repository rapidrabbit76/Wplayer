package dev.wplayer.app.data

import dev.wplayer.app.data.model.BrowserSettings
import dev.wplayer.app.data.model.FolderSort

private fun BrowserSettings.ownSort(sourceKey: String, path: String): FolderSort? =
    folderSorts.find { it.sourceKey == sourceKey && it.path == path }

/** Whether the folder [path] is sorted its own way instead of like the others. */
fun BrowserSettings.hasOwnSort(sourceKey: String, path: String): Boolean = ownSort(sourceKey, path) != null

/** The settings to list the folder [path] with: these, with its own sort if it has one. */
fun BrowserSettings.forFolder(sourceKey: String, path: String): BrowserSettings =
    ownSort(sourceKey, path)?.let { copy(sortField = it.sortField, ascending = it.ascending, foldersFirst = it.foldersFirst) } ?: this

/** Gives the folder [path] a sort of its own, starting from the one it has now, or returns it to the shared one. */
fun BrowserSettings.withOwnSort(sourceKey: String, path: String, own: Boolean): BrowserSettings {
    val others = folderSorts.filterNot { it.sourceKey == sourceKey && it.path == path }
    return copy(folderSorts = if (own) others + forFolder(sourceKey, path).toFolderSort(sourceKey, path) else others)
}

/** Applies [transform] to the sort the folder [path] uses: its own, or else the shared one. */
fun BrowserSettings.changeSort(sourceKey: String, path: String, transform: (BrowserSettings) -> BrowserSettings): BrowserSettings {
    val own = ownSort(sourceKey, path) ?: return transform(this)
    val changed = transform(forFolder(sourceKey, path)).toFolderSort(sourceKey, path)
    return copy(folderSorts = folderSorts.map { if (it == own) changed else it })
}

/** After the source [sourceKey] was deleted: its pins and sorts go too. */
fun BrowserSettings.withoutSource(sourceKey: String): BrowserSettings =
    copy(pinnedFolders = pinnedFolders.withoutSource(sourceKey), folderSorts = folderSorts.filterNot { it.sourceKey == sourceKey })

/** After the folder [path] was deleted: its pin and sort, and those of folders below it, go too. */
fun BrowserSettings.withoutFolder(sourceKey: String, path: String): BrowserSettings = copy(
    pinnedFolders = pinnedFolders.withoutFolder(sourceKey, path),
    folderSorts = folderSorts.filterNot { it.sourceKey == sourceKey && (it.path == path || it.path.startsWith("$path/")) },
)

private fun BrowserSettings.toFolderSort(sourceKey: String, path: String) = FolderSort(sourceKey, path, sortField, ascending, foldersFirst)
