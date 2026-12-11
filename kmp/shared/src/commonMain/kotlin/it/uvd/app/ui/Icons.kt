package it.uvd.app.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Monochrome 24x24 stroke icons (path data from the approved mockup); tinted by the caller.
private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
    pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
).build()

object UvdIcons {
    val Download = icon("download", "M12 3v12M7 10l5 5 5-5M5 21h14")
    val Convert = icon("convert", "M4 7h13l-3-3M20 17H7l3 3")
    val History = icon("history", "M3 12a9 9 0 1 0 3-6.7M3 4v5h5M12 8v4l3 2")
    val Paste = icon("paste", "M9 4h6v3H9zM7 5H5v16h14V5h-2")
    val Folder = icon("folder", "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Open = icon("open", "M14 4h6v6M20 4L10 14M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5")
    val Retry = icon("retry", "M3 12a9 9 0 1 0 3-6.7M3 4v5h5")
    val Remove = icon("remove", "M5 12h14")
    val Add = icon("add", "M12 5v14M5 12h14")
    val Trash = icon("trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13")
    val Account = icon("account", "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8M4 21a8 8 0 0 1 16 0")
    val Search = icon("search", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14M21 21l-5-5")
    val Warning = icon("warning", "M12 8v5M12 17h.01M10.3 3.9L2.4 18a2 2 0 0 0 1.7 3h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z")
    val Check = icon("check", "M5 13l4 4L19 7")
    val More = icon("more", "M12 5h.01M12 12h.01M12 19h.01")
    val Close = icon("close", "M6 6l12 12M18 6L6 18")
    val Pause = icon("pause", "M8 5v14M16 5v14")
    val Block = icon("block", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM5.6 5.6l12.8 12.8")
    val ChevronDown = icon("chevron-down", "M6 9l6 6 6-6")
    val ChevronUp = icon("chevron-up", "M6 15l6-6 6 6")
}
