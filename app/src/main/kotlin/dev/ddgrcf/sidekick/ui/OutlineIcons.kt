package dev.ddgrcf.sidekick.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** 24 单位网格，所有图形共用圆端和圆角描边，颜色由使用处提供。 */
private fun outline(name: String, path: String) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()

internal val TerminalIcon = outline("Terminal",
    "M5 4H19Q22 4 22 7V17Q22 20 19 20H5Q2 20 2 17V7Q2 4 5 4Z M6 9L9 12L6 15 M12 15H17")
internal val FolderIcon = outline("Folder",
    "M2 6Q2 4 4 4H10L13 7H20Q22 7 22 9V18Q22 20 20 20H4Q2 20 2 18Z")
internal val OpenFolderIcon = outline("OpenFolder",
    "M2 18V6Q2 4 4 4H10L13 7H18Q20 7 20 9V11 M2 18L5 11H22L19 19Q18.5 20 17 20H4Q2 20 2 18Z")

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
    val Document = outline("Document",
        "M14 2H7Q4 2 4 5V19Q4 22 7 22H17Q20 22 20 19V8L14 2Z M14 2V8H20 M8 12H16 M8 16H13")
    val Bookmark = outline("Bookmark",
        "M5 21V6Q5 3 8 3H16Q19 3 19 6V21L12 16Z")
    val Star = outline("Star",
        "M12 2L15.2 8.3L22 9.3L17 14.3L18.2 21.3L12 18L5.8 21.3L7 14.3L2 9.3L8.8 8.3Z")
    val Tools = outline("Tools",
        "M21 8A6 6 0 0 1 13 14L6 21A2.2 2.2 0 0 1 3 18L10 11A6 6 0 0 1 16 3L13 6L14 9L17 10Z")
    val Science = outline("Science",
        "M8 3H16 M10 3V10L4 18Q2 21 6 21H18Q22 21 20 18L14 10V3 M7 14H17")
}
