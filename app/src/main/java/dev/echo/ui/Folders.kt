package dev.echo.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.runtime.Composable
import dev.echo.domain.usecase.Shelf

/** The folder being browsed as a live playlist: its tracks and every subfolder's tracks. */
fun folderShelf(path: String, rows: List<Shelf>) =
    Shelf(
        path.substringAfterLast('/'),
        rows.flatMap { it.items }.distinctBy { it.id },
        "Folders",
        path,
        path,
    )

/** Play next, add to queue or add to playlist for the folder that is open in Library. */
@Composable
fun FolderOptions(path: String, rows: List<Shelf>) {
    val nav = Nav.current
    Btn(Icons.Rounded.MoreVert, "Folder options") { nav.options(folderShelf(path, rows)) }
}
