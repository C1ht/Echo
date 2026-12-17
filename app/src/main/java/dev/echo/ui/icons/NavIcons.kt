package dev.echo.ui.icons

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector

// Navigation, settings categories and general actions.

private val homeFilled by lazy {
    glyph("Home") {
        blob(
            "M4.5,10.4 L12,4.3 L19.5,10.4 V18.5 A2,2 0 0,1 17.5,20.5 H14.6 V16.4 " +
                "A2.6,2.6 0 0,0 9.4,16.4 V20.5 H6.5 A2,2 0 0,1 4.5,18.5 Z"
        )
    }
}

private val homeOutlined by lazy {
    glyph("Home.Outlined") {
        line(
            "M4.5,10.4 L12,4.3 L19.5,10.4 V18.5 A2,2 0 0,1 17.5,20.5 H6.5 " +
                "A2,2 0 0,1 4.5,18.5 Z"
        )
        line("M10,20.5 V16.5 A2,2 0 0,1 14,16.5 V20.5")
    }
}

private val searchFilled by lazy {
    glyph("Search") {
        line(circle(10.5f, 10.5f, 6.5f), 2.4f)
        line("M15.6,15.6 L20,20", 2.8f)
        line(arc(10.5f, 10.5f, 3.6f, 195f, 265f), 1.8f)
    }
}

private val searchOutlined by lazy {
    glyph("Search.Outlined") {
        line(circle(10.5f, 10.5f, 6.5f))
        line("M15.4,15.4 L20,20")
    }
}

private val back by lazy {
    glyph("ArrowBack", mirror = true) {
        line("M19.5,12 H5")
        line("M11,6 L5,12 L11,18")
    }
}

private val right by lazy { glyph("KeyboardArrowRight", mirror = true) { line("M9.3,6.5 L14.8,12 L9.3,17.5") } }

private val left by lazy { glyph("KeyboardArrowLeft", mirror = true) { line("M14.7,6.5 L9.2,12 L14.7,17.5") } }

private val close by lazy {
    glyph("Close") {
        line("M6.5,6.5 L17.5,17.5")
        line("M17.5,6.5 L6.5,17.5")
    }
}

private val add by lazy {
    glyph("Add") {
        line("M12,5 V19")
        line("M5,12 H19")
    }
}

private val remove by lazy { glyph("Remove") { line("M5,12 H19") } }

private val check by lazy { glyph("Check") { line("M5,12.5 L9.6,17 L19,7.5") } }

private val more by lazy {
    glyph("MoreVert") { for (y in listOf(5.2f, 12f, 18.8f)) solid(circle(12f, y, 1.9f)) }
}

private val settings by lazy {
    glyph("Settings") {
        line(gear(12f, 12f, 9.2f, 6.8f, 8))
        line(circle(12f, 12f, 2.8f))
    }
}

private val palette by lazy {
    glyph("Palette") {
        line(
            "M12,3.5 A8.5,8.5 0 0,0 12,20.5 C13.2,20.5 13.8,19.7 13.8,18.8 " +
                "C13.8,17.7 12.9,17.3 12.9,16.3 C12.9,15.3 13.7,14.6 14.7,14.6 H16.5 " +
                "A4,4 0 0,0 20.5,10.6 C20.5,6.6 16.7,3.5 12,3.5 Z"
        )
        solid(circle(7.6f, 12f, 1.4f))
        solid(circle(9.4f, 7.9f, 1.4f))
        solid(circle(14.2f, 7.4f, 1.4f))
        solid(circle(17f, 10.6f, 1.2f))
    }
}

private val car by lazy {
    glyph("DirectionsCar") {
        line(
            "M5.2,11 L6.8,6.9 A2,2 0 0,1 8.7,5.6 H15.3 A2,2 0 0,1 17.2,6.9 L18.8,11"
        )
        line(rect(3.5f, 11f, 17f, 6.5f, 2.2f))
        line("M6.5,17.5 V19.5")
        line("M17.5,17.5 V19.5")
        solid(circle(7.6f, 14.2f, 1.2f))
        solid(circle(16.4f, 14.2f, 1.2f))
    }
}

private val sync by lazy {
    glyph("Sync") {
        arrowArc(12f, 12f, 7.5f, 160f, 300f).forEach { line(it) }
        arrowArc(12f, 12f, 7.5f, -20f, 120f).forEach { line(it) }
    }
}

private val refresh by lazy {
    glyph("Refresh") { arrowArc(12f, 12f, 7.5f, 25f, 320f).forEach { line(it) } }
}

private const val PAGE =
    "M13.5,3.5 H7 A2,2 0 0,0 5,5.5 V18.5 A2,2 0 0,0 7,20.5 H17 A2,2 0 0,0 19,18.5 V9 Z"

private val fileOpen by lazy {
    glyph("FileOpen") {
        line(PAGE)
        line("M13.5,3.5 V7 A2,2 0 0,0 15.5,9 H19")
        line("M8.5,14.5 H14.5")
        line(head(15f, 14.5f, 0f, 3f))
    }
}

private fun Glyph.tray() = line("M4,15 V17.5 A2.5,2.5 0 0,0 6.5,20 H17.5 A2.5,2.5 0 0,0 20,17.5 V15")

private val upload by lazy {
    glyph("FileUpload") {
        tray()
        line("M12,15.5 V4.5")
        line(head(12f, 4.5f, 270f, 4.6f))
    }
}

private val download by lazy {
    glyph("FileDownload") {
        tray()
        line("M12,4 V15")
        line(head(12f, 15f, 90f, 4.6f))
    }
}

private const val BIN = "M6.4,7 L7.3,18.6 A2,2 0 0,0 9.3,20.5 H14.7 A2,2 0 0,0 16.7,18.6 L17.6,7"

private fun Glyph.lid() {
    line("M4.5,7 H19.5")
    line("M9.5,7 V5.2 A1.2,1.2 0 0,1 10.7,4 H13.3 A1.2,1.2 0 0,1 14.5,5.2 V7")
}

private val deleteOutline by lazy {
    glyph("DeleteOutline") {
        lid()
        line(BIN)
        line("M10.2,11 V16.2")
        line("M13.8,11 V16.2")
    }
}

private val delete by lazy {
    glyph("Delete") {
        lid()
        blob("$BIN Z")
    }
}

private val removeCircle by lazy {
    glyph("RemoveCircleOutline") {
        line(circle(12f, 12f, 8.5f))
        line("M8.2,12 H15.8")
    }
}

private val edit by lazy {
    glyph("Edit") {
        line(
            "M4.5,19.5 L5.3,15.6 L15.6,5.3 A2,2 0 0,1 18.4,5.3 L18.7,5.6 A2,2 0 0,1 18.7,8.4 " +
                "L8.4,18.7 Z"
        )
        line("M13.6,7.3 L16.7,10.4")
    }
}

private val share by lazy {
    glyph("Share") {
        line(circle(17.5f, 5.8f, 2.5f))
        line(circle(6.5f, 12f, 2.5f))
        line(circle(17.5f, 18.2f, 2.5f))
        line("M8.7,10.75 L15.3,7.05")
        line("M8.7,13.25 L15.3,16.95")
    }
}

private val drag by lazy {
    glyph("DragHandle") {
        line("M5,9.5 H19")
        line("M5,14.5 H19")
    }
}

val Icons.Rounded.Home: ImageVector get() = homeFilled
val Icons.Outlined.Home: ImageVector get() = homeOutlined
val Icons.Rounded.Search: ImageVector get() = searchFilled
val Icons.Outlined.Search: ImageVector get() = searchOutlined
val Icons.AutoMirrored.Rounded.ArrowBack: ImageVector get() = back
val Icons.AutoMirrored.Rounded.KeyboardArrowRight: ImageVector get() = right
val Icons.AutoMirrored.Rounded.KeyboardArrowLeft: ImageVector get() = left
val Icons.Rounded.Close: ImageVector get() = close
val Icons.Rounded.Add: ImageVector get() = add
val Icons.Rounded.Remove: ImageVector get() = remove
val Icons.Rounded.Check: ImageVector get() = check
val Icons.Rounded.MoreVert: ImageVector get() = more
val Icons.Rounded.Settings: ImageVector get() = settings
val Icons.Rounded.Palette: ImageVector get() = palette
val Icons.Rounded.DirectionsCar: ImageVector get() = car
val Icons.Rounded.Sync: ImageVector get() = sync
val Icons.Rounded.Refresh: ImageVector get() = refresh
val Icons.Rounded.FileOpen: ImageVector get() = fileOpen
val Icons.Rounded.FileUpload: ImageVector get() = upload
val Icons.Rounded.FileDownload: ImageVector get() = download
val Icons.Rounded.DeleteOutline: ImageVector get() = deleteOutline
val Icons.Rounded.Delete: ImageVector get() = delete
val Icons.Rounded.RemoveCircleOutline: ImageVector get() = removeCircle
val Icons.Rounded.Edit: ImageVector get() = edit
val Icons.Rounded.Share: ImageVector get() = share
val Icons.Rounded.DragHandle: ImageVector get() = drag

internal val appGlyphs: List<ImageVector>
    get() =
        listOf(
            homeOutlined, homeFilled, searchOutlined, searchFilled, back, left, right, close,
            add, remove, check, more, settings, palette, car, sync, refresh, fileOpen, upload,
            download, deleteOutline, delete, removeCircle, edit, share, drag,
        )
