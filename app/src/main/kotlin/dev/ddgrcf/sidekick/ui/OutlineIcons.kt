package dev.ddgrcf.sidekick.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** 路径以默认显示尺寸为网格，颜色由使用处提供。 */
private fun outline(name: String, path: String, size: Int = 24, strokeWidth: Float = 1.9f) =
    ImageVector.Builder(name, size.dp, size.dp, size.toFloat(), size.toFloat())
        .addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()

internal val TerminalIcon = outline("Terminal",
    "M5 4H19Q22 4 22 7V17Q22 20 19 20H5Q2 20 2 17V7Q2 4 5 4Z M6 9L9 12L6 15 M12 15H17")
internal val FolderIcon = outline("Folder",
    "M2 6Q2 4 4 4H10L13 7H20Q22 7 22 9V18Q22 20 20 20H4Q2 20 2 18Z")
internal val OpenFolderIcon = outline("OpenFolder",
    "M2 18V6Q2 4 4 4H10L13 7H18Q20 7 20 9V11 M2 18L5 11H22L19 19Q18.5 20 17 20H4Q2 20 2 18Z")
internal val DocumentIcon = outline("Document",
    "M14 2H7Q4 2 4 5V19Q4 22 7 22H17Q20 22 20 19V8L14 2Z M14 2V8H20 M8 12H16 M8 16H13")

internal object ProjectIcons {
    val Code = outline("Code", "M7 7L2 12L7 17 M17 7L22 12L17 17 M14 4L10 20")
    val Database = outline("Database",
        "M4 6C4 1.5 20 1.5 20 6C20 10.5 4 10.5 4 6Z M4 6V18C4 22.5 20 22.5 20 18V6 M4 12C4 16.5 20 16.5 20 12")
    val Server = outline("Server",
        "M5 3H19Q21 3 21 5V8Q21 10 19 10H5Q3 10 3 8V5Q3 3 5 3Z M7 6.5H7.5 " +
            "M5 14H19Q21 14 21 16V19Q21 21 19 21H5Q3 21 3 19V16Q3 14 5 14Z M7 17.5H7.5")
    val Phone = outline("Phone",
        "M8 2H16Q19 2 19 5V19Q19 22 16 22H8Q5 22 5 19V5Q5 2 8 2Z M11 18H13")
    val Desktop = outline("Desktop",
        "M5 3H19Q22 3 22 6V14Q22 17 19 17H5Q2 17 2 14V6Q2 3 5 3Z M12 17V21 M8 21H16")
    val Web = outline("Web",
        "M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12Z M2 12H22 M12 2C6 7 6 17 12 22C18 17 18 7 12 2Z")
    val Robot = outline("Robot",
        "M12 7V3H9 M7 7H17Q20 7 20 10V17Q20 20 17 20H7Q4 20 4 17V10Q4 7 7 7Z M9 13V15 M15 13V15 M2 13H4 M20 13H22")
    val Cloud = outline("Cloud",
        "M7 19C1 19 0 11 5 9.5C6 2 17 2 18.5 9.5C24 11 23 19 17 19Z")
    val Bookmark = outline("Bookmark",
        "M5 21V6Q5 3 8 3H16Q19 3 19 6V21L12 16Z")
    val Star = outline("Star",
        "M12 2L15.2 8.3L22 9.3L17 14.3L18.2 21.3L12 18L5.8 21.3L7 14.3L2 9.3L8.8 8.3Z")
    val Tools = outline("Tools",
        "M21 8A6 6 0 0 1 13 14L6 21A2.2 2.2 0 0 1 3 18L10 11A6 6 0 0 1 16 3L13 6L14 9L17 10Z")
    val Science = outline("Science",
        "M8 3H16 M10 3V10L4 18Q2 21 6 21H18Q22 21 20 18L14 10V3 M7 14H17")
}

internal object WorkspaceIcons {
    val Branch = outline("Branch",
        "M6 3V15.5 M18 8.5C18 15 6 10 6 15.5 M6 15.5A2.5 2.5 0 1 0 6 20.5A2.5 2.5 0 1 0 6 15.5Z " +
            "M18 3.5A2.5 2.5 0 1 0 18 8.5A2.5 2.5 0 1 0 18 3.5Z")
    val Tasks = outline("Tasks",
        "M4 3V16Q4 18 6 18H12 M4 6H12 M12 3H21V9H12Z M12 15H21V21H12Z")
    val Projects = outline("Projects", "M3 3H10V10H3Z M14 3H21V10H14Z M3 14H10V21H3Z M14 14H21V21H14Z")
    val Archive = outline("Archive", "M3 4H21V9H3Z M5 9V20H19V9 M10 13H14")
    val Unarchive = outline("Unarchive", "M3 3H21V8H3Z M5 8V21H19V8 M12 18V11 M9 14L12 11L15 14")
}

internal object ActionIcons {
    val Search = outline("Search",
        "M2.7 9.5A6.8 6.8 0 1 0 16.3 9.5A6.8 6.8 0 1 0 2.7 9.5Z M14.3 14.3L19.3 19.3",
        size = 22, strokeWidth = 1.8f)
    val Refresh = outline("Refresh",
        "M18.75 13.5A8.15 8.15 0 1 1 18.4 7.5 M13.5 7.5H18.4V2.6",
        size = 22, strokeWidth = 1.8f)
    val ModelSettings = outline("ModelSettings",
        "M3 7H7 M12 7H21 M3 17H12 M17 17H21 M7 7A2.5 2.5 0 1 0 12 7A2.5 2.5 0 1 0 7 7Z " +
            "M12 17A2.5 2.5 0 1 0 17 17A2.5 2.5 0 1 0 12 17Z")
    val Copy = outline("Copy",
        "M15 4Q15 3 13 3H5Q3 3 3 5V13Q3 15 4 15 M10 8H19Q21 8 21 10V19Q21 21 19 21H10Q8 21 8 19V10Q8 8 10 8Z")
    val Quote = outline("Quote", "M4 6H9V12H4Z M9 12Q9 16 4 18 M14 6H19V12H14Z M19 12Q19 16 14 18")
    val Share = outline("Share",
        "M18 2A3 3 0 1 0 18 8A3 3 0 1 0 18 2Z M18 16A3 3 0 1 0 18 22A3 3 0 1 0 18 16Z " +
            "M5 9A3 3 0 1 0 5 15A3 3 0 1 0 5 9Z M7.6 10.6L15.4 6.4 M7.6 13.4L15.4 17.6")
    val Aside = outline("Aside",
        "M4 4H20Q22 4 22 6V15Q22 17 20 17H9L3 21V17Q2 17 2 15V6Q2 4 4 4Z M7 9H17 M7 13H13")
}

internal object AttachmentIcons {
    val Attach = outline("Attach",
        "M20 11L11 20A5.7 5.7 0 0 1 3 12L12 3A4 4 0 0 1 18 9L9 18A2.1 2.1 0 0 1 6 15L15 6")
    val Image = outline("Image",
        "M6 3H18Q21 3 21 6V18Q21 21 18 21H6Q3 21 3 18V6Q3 3 6 3Z M3 17L9 11L13 15L16 12L21 17 " +
            "M15 6A1.5 1.5 0 1 0 15 9A1.5 1.5 0 1 0 15 6Z")
    val Video = outline("Video",
        "M5 5H13Q16 5 16 8V16Q16 19 13 19H5Q2 19 2 16V8Q2 5 5 5Z M16 10L22 6V18L16 14")
    val Audio = outline("Audio", "M3 10V14 M7.5 6V18 M12 3V21 M16.5 8V16 M21 10V14")
    val Clipboard = outline("Clipboard",
        "M8 5H6Q4 5 4 7V19Q4 21 6 21H18Q20 21 20 19V7Q20 5 18 5H16 M8 3H16V7H8Z M8 12H16 M8 16H13")
}
