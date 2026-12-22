package io.github.sumirenokai.vesqen.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The app's own icons (DESIGN.md, Icons): 24 dp, round ends, 1.6 lines, 1.8 for playback and 2 for the small
 * status cues. The colour always comes from the tint of the place that shows them.
 */
internal object VesqenIcons {
    // Navigation
    val Library by icon("Library", stroke = "M5 4v16M10 4v16M14.5 4.8l4.8 14.7")
    val Now by icon(
        "Now",
        stroke = "M8 3.5h8a4.5 4.5 0 0 1 4.5 4.5v8a4.5 4.5 0 0 1 -4.5 4.5h-8a4.5 4.5 0 0 1 -4.5 -4.5v-8a4.5 4.5 0 0 1 4.5 -4.5z",
        fill = "M10 8.8v6.4l5.2-3.2z",
    )
    val Chain by icon(
        "Chain",
        stroke = "M2.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM9.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM16.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0zM7.2 12h2.6M14.2 12h2.6",
    )
    val Settings by icon(
        "Settings",
        stroke = "M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0zM7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0z",
    )

    // Playback
    val Play by icon("Play", fill = "M8 5.8v12.4c0 .8.9 1.3 1.6.9l10-6.2c.6-.4.6-1.4 0-1.8l-10-6.2C8.9 4.5 8 5 8 5.8z")
    val Pause by icon(
        "Pause",
        fill = "M7.7 5h1.6a1.2 1.2 0 0 1 1.2 1.2v11.6a1.2 1.2 0 0 1 -1.2 1.2h-1.6a1.2 1.2 0 0 1 -1.2 -1.2v-11.6a1.2 1.2 0 0 1 1.2 -1.2zM14.7 5h1.6a1.2 1.2 0 0 1 1.2 1.2v11.6a1.2 1.2 0 0 1 -1.2 1.2h-1.6a1.2 1.2 0 0 1 -1.2 -1.2v-11.6a1.2 1.2 0 0 1 1.2 -1.2z",
    )
    val Previous by icon(
        "Previous",
        fill = "M18 6.2v11.6c0 .8-.9 1.3-1.6.8L8.5 13c-.6-.4-.6-1.4 0-1.8l7.9-5.6c.7-.5 1.6 0 1.6.6zM6.1 5.5h0a1.1 1.1 0 0 1 1.1 1.1v10.8a1.1 1.1 0 0 1 -1.1 1.1h-0a1.1 1.1 0 0 1 -1.1 -1.1v-10.8a1.1 1.1 0 0 1 1.1 -1.1z",
    )
    val Next by icon(
        "Next",
        fill = "M6 6.2v11.6c0 .8.9 1.3 1.6.8l7.9-5.6c.6-.4.6-1.4 0-1.8L7.6 5.6C6.9 5.1 6 5.6 6 6.2zM17.9 5.5h0a1.1 1.1 0 0 1 1.1 1.1v10.8a1.1 1.1 0 0 1 -1.1 1.1h-0a1.1 1.1 0 0 1 -1.1 -1.1v-10.8a1.1 1.1 0 0 1 1.1 -1.1z",
    )
    val Shuffle by icon(
        "Shuffle",
        width = 1.8f,
        stroke = "M3 7h3.5c1.9 0 3 .9 4.1 2.6l2.8 4.8c1.1 1.7 2.2 2.6 4.1 2.6H21M18 14l3 3-3 3M3 17h3.5c1.4 0 2.4-.5 3.3-1.5M14.2 8.5C15 7.5 16 7 17.5 7H21M18 4l3 3-3 3",
    )
    val Repeat by icon(
        "Repeat",
        width = 1.8f,
        stroke = "M4 11V9.5A3.5 3.5 0 0 1 7.5 6H20M17 3l3 3-3 3M20 13v1.5a3.5 3.5 0 0 1-3.5 3.5H4M7 21l-3-3 3-3",
    )
    val RepeatOne by icon(
        "RepeatOne",
        width = 1.8f,
        stroke = "M4 11V9.5A3.5 3.5 0 0 1 7.5 6H20M17 3l3 3-3 3M20 13v1.5a3.5 3.5 0 0 1-3.5 3.5H4M7 21l-3-3 3-3M10.9 10.6l1.6-1.1v5",
    )
    val InOrder by icon("InOrder", width = 1.8f, stroke = "M4 7h9M4 12h9M4 17h6M18 6v12M15 15l3 3 3-3")
    val Queue by icon(
        "Queue",
        width = 1.8f,
        stroke = "M4 7h11M4 12h11M4 17h7",
        fill = "M17 14.5v5l4-2.5z",
        mirrored = true,
    )
    val Heart by icon(
        "Heart",
        width = 1.8f,
        stroke = "M12 20C9.2 18 4 14.2 4 9.4A4.4 4.4 0 0 1 8.4 5C10 5 11.3 5.9 12 7.2C12.7 5.9 14 5 15.6 5A4.4 4.4 0 0 1 20 9.4C20 14.2 14.8 18 12 20z",
    )
    val HeartFilled by icon(
        "HeartFilled",
        width = 1.8f,
        stroke = "M12 20C9.2 18 4 14.2 4 9.4A4.4 4.4 0 0 1 8.4 5C10 5 11.3 5.9 12 7.2C12.7 5.9 14 5 15.6 5A4.4 4.4 0 0 1 20 9.4C20 14.2 14.8 18 12 20z",
        fill = "M12 20C9.2 18 4 14.2 4 9.4A4.4 4.4 0 0 1 8.4 5C10 5 11.3 5.9 12 7.2C12.7 5.9 14 5 15.6 5A4.4 4.4 0 0 1 20 9.4C20 14.2 14.8 18 12 20z",
    )
    val Volume by icon(
        "Volume",
        width = 1.8f,
        stroke = "M4 9.7v4.6h3.2l4.8 4v-12.6l-4.8 4zM15.3 9.2a4 4 0 0 1 0 5.6M18 6.6a7.6 7.6 0 0 1 0 10.8",
        mirrored = true,
    )

    // General actions
    val Back by icon("Back", stroke = "M19.5 12h-15M10.5 6l-6 6 6 6", mirrored = true)
    val ChevronRight by icon("ChevronRight", stroke = "M9 6l6 6-6 6", mirrored = true)
    val ChevronDown by icon("ChevronDown", width = 1.8f, stroke = "M6 9l6 6 6-6")
    val ChevronUp by icon("ChevronUp", width = 1.8f, stroke = "M6 15l6-6 6 6")
    val Close by icon("Close", stroke = "M6.5 6.5l11 11M17.5 6.5l-11 11")
    val More by icon(
        "More",
        fill = "M10.6 5.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0zM10.6 12a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0zM10.6 18.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z",
    )
    val Search by icon("Search", stroke = "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM20 20l-4.8-4.8")
    val Sort by icon("Sort", stroke = "M7 4v16M4 17l3 3 3-3M17 20V4M14 7l3-3 3 3")
    val Add by icon("Add", stroke = "M12 5v14M5 12h14")
    val Check by icon("Check", stroke = "M5 12.7l4.4 4.3L19 7.4")
    val Edit by icon(
        "Edit",
        stroke = "M4.5 19.5l.9-4L15.9 5a1.9 1.9 0 0 1 2.7 0l.4.4a1.9 1.9 0 0 1 0 2.7L8.5 18.6zM13.8 7.1l3.1 3.1",
    )
    val Delete by icon(
        "Delete",
        stroke = "M4.5 7h15M9 7V5.5A1.5 1.5 0 0 1 10.5 4h3A1.5 1.5 0 0 1 15 5.5V7M6.5 7l.7 11.6A1.5 1.5 0 0 0 8.7 20h6.6a1.5 1.5 0 0 0 1.5-1.4L17.5 7M10.2 11v5M13.8 11v5",
    )
    val Refresh by icon("Refresh", stroke = "M19.4 13.5A7.6 7.6 0 1 1 17.6 6.8L20 9.2M20 4.7v4.5h-4.5")
    val Drag by icon("Drag", stroke = "M5 9.5h14M5 14.5h14")
    val Pin by icon("Pin", stroke = "M9 4h6l-.7 6 3.2 3.5h-11L9.7 10zM12 13.5V20")
    val PinFilled by icon(
        "PinFilled",
        stroke = "M9 4h6l-.7 6 3.2 3.5h-11L9.7 10zM12 13.5V20",
        fill = "M9 4h6l-.7 6 3.2 3.5h-11L9.7 10z",
    )
    val Download by icon("Download", stroke = "M12 4v11M7.5 10.5l4.5 4.5 4.5-4.5M5 19.5h14")
    val Stop by icon(
        "Stop",
        stroke = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z",
        fill = "M10.2 9.2h3.6a1 1 0 0 1 1 1v3.6a1 1 0 0 1 -1 1h-3.6a1 1 0 0 1 -1 -1v-3.6a1 1 0 0 1 1 -1z",
    )

    // Library, lyrics and menus
    val Info by icon("Info", stroke = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 11.2v4.8M12 7.9v.1")
    val Folder by icon(
        "Folder",
        stroke = "M3.5 7.5A1.5 1.5 0 0 1 5 6h4.2l2 2.5H19a1.5 1.5 0 0 1 1.5 1.5v7.5A1.5 1.5 0 0 1 19 19H5a1.5 1.5 0 0 1-1.5-1.5z",
    )
    val FolderOpen by icon(
        "FolderOpen",
        stroke = "M3.5 17.5v-10A1.5 1.5 0 0 1 5 6h4.2l2 2.5H17A1.5 1.5 0 0 1 18.5 10v1M3.5 17.5L5.9 12a1.6 1.6 0 0 1 1.5-1h12.2a1.1 1.1 0 0 1 1 1.5l-2.3 5.5a1.6 1.6 0 0 1-1.5 1H5a1.5 1.5 0 0 1-1.5-1.5z",
    )
    val FolderAdd by icon(
        "FolderAdd",
        stroke = "M3.5 7.5A1.5 1.5 0 0 1 5 6h4.2l2 2.5H19a1.5 1.5 0 0 1 1.5 1.5v7.5A1.5 1.5 0 0 1 19 19H5a1.5 1.5 0 0 1-1.5-1.5zM12 11v5.4M9.3 13.7h5.4",
    )
    val Lyrics by icon(
        "Lyrics",
        stroke = "M4 6h16M4 11h9M4 16h6M14.2 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0zM18.2 18v-7.2l2.6 1.4",
    )
    val LyricsImport by icon(
        "LyricsImport",
        stroke = "M13.5 3.5H7A1.5 1.5 0 0 0 5.5 5v14A1.5 1.5 0 0 0 7 20.5h10a1.5 1.5 0 0 0 1.5-1.5V8.5zM13.5 3.5v5h5M12 17v-5.2M9.6 14l2.4-2.4 2.4 2.4",
    )
    val Rotate by icon(
        "Rotate",
        stroke = "M5.5 10.5h13a2 2 0 0 1 2 2v5.5a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2v-5.5a2 2 0 0 1 2 -2zM7.6 7.2a6.2 6.2 0 0 1 8.8-.6M16.9 3.6v3.2h-3.2",
    )
    val SleepTimer by icon("SleepTimer", stroke = "M19.8 14.3A8.1 8.1 0 1 1 9.7 4.2a6.5 6.5 0 0 0 10.1 10.1z")
    val LyricsTime by icon(
        "LyricsTime",
        stroke = "M4 6h16M4 11h5.5M4 16h4M11.3 15.5a4.7 4.7 0 1 0 9.4 0a4.7 4.7 0 1 0 -9.4 0zM16 13.1v2.6l1.7 1",
    )

    // Chain and output status
    val Clock by icon("Clock", stroke = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 7.3V12l3.2 1.9")
    val Warning by icon("Warning", stroke = "M12 4L2.8 19.5h18.4zM12 10v4.5M12 17.2v.1")
    val Error by icon("Error", stroke = "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0zM12 7.7v5M12 16.1v.1")
    val Dot by icon("Dot", fill = "M6.5 12a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0 -11 0z")
    val Measured by icon(
        "Measured",
        width = 2f,
        stroke = "M8.3 15.7a5.2 5.2 0 0 1 0-7.4M15.7 8.3a5.2 5.2 0 0 1 0 7.4M5.2 18.8a9.6 9.6 0 0 1 0-13.6M18.8 5.2a9.6 9.6 0 0 1 0 13.6",
        fill = "M9.8 12a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z",
    )
    val Derived by icon("Derived", width = 2f, stroke = "M17.5 7.5v-2.5H6.5l6 7-6 7h11v-2.5")
    val Estimated by icon("Estimated", width = 2f, stroke = "M5.3 18.5a9 9 0 1 1 13.4 0M12 13.5l3.8-4.3")
    val Unavailable by icon(
        "Unavailable",
        width = 2f,
        stroke = "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0zM9.5 9.6a2.6 2.6 0 1 1 3.7 2.3c-.8.4-1.2.9-1.2 1.8M12 17v.1",
    )
    val SystemMixer by icon("SystemMixer", width = 2.2f, stroke = "M6 4v5c0 3 2 4.5 6 6.5M18 4v5c0 3-2 4.5-6 6.5V20")
    val StrictAvailable by icon("StrictAvailable", width = 2f, stroke = "M5 12a7 7 0 1 0 14 0a7 7 0 1 0 -14 0z")
    val StrictActive by icon("StrictActive", fill = "M6 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0z")
    val Verified by icon(
        "Verified",
        width = 2f,
        stroke = "M12 3L5 6v5c0 4.5 3 8.3 7 10 4-1.7 7-5.5 7-10V6zM9 12l2 2 4-4",
    )
    val StrictStopped by icon("StrictStopped", width = 2f, stroke = "M12 4L2.8 19.5h18.4zM12 10v4.5M12 17.3v.2")
}

/** Built on first use: most icons belong to pages that a session may never open. */
private fun icon(
    name: String,
    width: Float = 1.6f,
    stroke: String = "",
    fill: String = "",
    mirrored: Boolean = false,
): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored).apply {
        val ink = SolidColor(Color.Black)
        if (fill.isNotEmpty()) addPath(addPathNodes(fill), fill = ink)
        if (stroke.isNotEmpty()) {
            addPath(
                addPathNodes(stroke),
                stroke = ink,
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}
