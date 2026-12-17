package dev.echo.ui.icons

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector

// Library: collections, smart playlists, mixes, stats and list controls.

private const val FOLDER =
    "M3.5,7 A2,2 0 0,1 5.5,5 H9.2 L11.2,7.2 H18.5 A2,2 0 0,1 20.5,9.2 V17 A2,2 0 0,1 18.5,19 " +
        "H5.5 A2,2 0 0,1 3.5,17 Z"

private val folder by lazy { glyph("Folder") { line(FOLDER) } }

private val newFolder by lazy {
    glyph("CreateNewFolder") {
        line(FOLDER)
        line("M12,10.5 V15.5")
        line("M9.5,13 H14.5")
    }
}

private val album by lazy {
    glyph("Album") {
        line(circle(12f, 12f, 8.8f))
        solid(circle(12f, 12f, 2.2f))
        line(arc(12f, 12f, 5.2f, -80f, 10f), 1.8f)
    }
}

private val note by lazy {
    glyph("MusicNote") {
        line(circle(9f, 17f, 3f))
        line("M12,17 V4.2 L18,6.2 V9.2 L12,7.2")
    }
}

private val equalizer by lazy {
    glyph("GraphicEq") {
        line("M4,10 V14")
        line("M8,6.5 V17.5")
        line("M12,3.5 V20.5")
        line("M16,8 V16")
        line("M20,10.5 V13.5")
    }
}

private val headphones by lazy {
    glyph("Headphones") {
        line("M4,15 V12 A8,8 0 0,1 20,12 V15")
        line(rect(4f, 14f, 3.6f, 6.5f, 1.6f))
        line(rect(16.4f, 14f, 3.6f, 6.5f, 1.6f))
    }
}

private val person by lazy {
    glyph("Person") {
        line(circle(12f, 8f, 3.8f))
        line("M4.8,20.2 C4.8,16.6 8,14.4 12,14.4 C16,14.4 19.2,16.6 19.2,20.2")
    }
}

private val podcast by lazy {
    glyph("Podcasts") {
        solid(circle(12f, 10.6f, 2.2f))
        line("M12,15.2 V20.6", 2.6f)
        line(arc(12f, 10.6f, 5.2f, 130f, 410f))
        line(arc(12f, 10.6f, 8.6f, 134f, 406f))
    }
}

private const val STACK = "M7,3.5 H18 A2.5,2.5 0 0,1 20.5,6 V17"

private val libraryFilled by lazy {
    glyph("LibraryMusic") {
        line(STACK)
        solid(
            rect(2.5f, 6.5f, 15.5f, 15f, 3.2f) + " " + circle(8.3f, 16.2f, 1.9f) + " " +
                "M9.2,9.6 H13.8 A1,1 0 0,1 13.8,11.6 H11.4 V16.4 H9.2 Z",
            holes = true,
        )
    }
}

private val libraryOutlined by lazy {
    glyph("LibraryMusic.Outlined") {
        line(STACK)
        line(rect(3.5f, 7.5f, 13.5f, 13f, 2.5f))
        solid(circle(8.6f, 16.2f, 1.8f))
        line("M10.3,16.2 V10.8 L13,11.6", 1.6f)
    }
}

private val radar by lazy {
    glyph("Radar") {
        line(circle(12f, 12f, 8.8f))
        line(arc(12f, 12f, 4.6f, 140f, 250f), 1.8f)
        line("M12,12 L17.5,6.5")
        solid(circle(12f, 12f, 1.7f))
        solid(circle(8.2f, 15.6f, 1.4f))
    }
}

private val insights by lazy {
    glyph("Insights") {
        line("M3.5,18 L8.8,12.2 L12.5,15.5 L19.5,8")
        solid(circle(19.5f, 8f, 1.9f))
        blob(sparkle(7f, 5.5f, 2.6f), 1f)
    }
}

private val sparkles by lazy {
    glyph("AutoAwesome") {
        blob(sparkle(10f, 13.5f, 7f), 1.2f)
        blob(sparkle(18.2f, 5.6f, 3f), 1f)
    }
}

private val flame by lazy {
    glyph("LocalFireDepartment") {
        line(
            "M12,21 C8.1,21 5,18.3 5,14.6 C5,11.4 7.2,9.6 8.6,7.2 C9,8.9 9.9,10 11,10.6 " +
                "C10.8,7.4 11.8,4.8 14.2,3 C14.7,6 16.4,7.6 17.6,9.3 C18.5,10.6 19,12.2 19,14 " +
                "C19,18 15.9,21 12,21 Z"
        )
        blob("M12,18.8 C10.6,18.8 9.6,17.9 9.6,16.6 C9.6,15.2 10.8,14.5 11.8,13 " +
            "C12.9,14 14.4,15.2 14.4,16.6 C14.4,17.9 13.4,18.8 12,18.8 Z", 1.2f)
    }
}

private fun Glyph.rows(last: Float) {
    line("M4,6 H16")
    line("M4,11 H16")
    line("M4,16 H$last")
}

private val playlistAdd by lazy {
    glyph("PlaylistAdd", mirror = true) {
        rows(10.5f)
        line("M18,12.5 V20")
        line("M14.25,16.25 H21.75")
    }
}

private val playlistPlay by lazy {
    glyph("PlaylistPlay", mirror = true) {
        rows(10.5f)
        blob("M15,13.2 V19.8 L20.2,16.5 Z", 1.6f)
    }
}

private val sort by lazy {
    glyph("Sort", mirror = true) {
        line("M4,7 H20")
        line("M4,12 H15")
        line("M4,17 H10")
    }
}

private val grid by lazy {
    glyph("GridView") {
        line(rect(4f, 4f, 6.5f, 6.5f, 2f))
        line(rect(13.5f, 4f, 6.5f, 6.5f, 2f))
        line(rect(4f, 13.5f, 6.5f, 6.5f, 2f))
        line(rect(13.5f, 13.5f, 6.5f, 6.5f, 2f))
    }
}

private val viewList by lazy {
    glyph("ViewList", mirror = true) {
        for (y in listOf(4.5f, 10f, 15.5f)) {
            solid(rect(3.5f, y + .2f, 3.6f, 3.6f, 1.2f))
            line("M10.5,${y + 2} H20.5")
        }
    }
}

private val dashboard by lazy {
    glyph("Dashboard") {
        line(rect(3.5f, 3.5f, 7f, 9.5f, 2f))
        line(rect(13.5f, 3.5f, 7f, 5.5f, 2f))
        line(rect(13.5f, 12f, 7f, 8.5f, 2f))
        line(rect(3.5f, 16f, 7f, 4.5f, 2f))
    }
}

val Icons.Rounded.Folder: ImageVector get() = folder
val Icons.Rounded.CreateNewFolder: ImageVector get() = newFolder
val Icons.Rounded.Album: ImageVector get() = album
val Icons.Rounded.MusicNote: ImageVector get() = note
val Icons.Rounded.GraphicEq: ImageVector get() = equalizer
val Icons.Rounded.Headphones: ImageVector get() = headphones
val Icons.Rounded.Person: ImageVector get() = person
val Icons.Rounded.Podcasts: ImageVector get() = podcast
val Icons.Rounded.LibraryMusic: ImageVector get() = libraryFilled
val Icons.Outlined.LibraryMusic: ImageVector get() = libraryOutlined
val Icons.Rounded.Radar: ImageVector get() = radar
val Icons.Rounded.Insights: ImageVector get() = insights
val Icons.Rounded.AutoAwesome: ImageVector get() = sparkles
val Icons.Rounded.LocalFireDepartment: ImageVector get() = flame
val Icons.AutoMirrored.Rounded.PlaylistAdd: ImageVector get() = playlistAdd
val Icons.AutoMirrored.Rounded.PlaylistPlay: ImageVector get() = playlistPlay
val Icons.AutoMirrored.Rounded.Sort: ImageVector get() = sort
val Icons.Rounded.GridView: ImageVector get() = grid
val Icons.AutoMirrored.Rounded.ViewList: ImageVector get() = viewList
val Icons.Rounded.Dashboard: ImageVector get() = dashboard

internal val libraryGlyphs: List<ImageVector>
    get() =
        listOf(
            folder, newFolder, album, note, equalizer, headphones, person, podcast,
            libraryOutlined, libraryFilled, radar, insights, sparkles, flame, playlistAdd,
            playlistPlay, sort, grid, viewList, dashboard,
        )
