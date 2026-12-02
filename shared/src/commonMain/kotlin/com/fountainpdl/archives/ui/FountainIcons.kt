package com.fountainpdl.archives.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** The app's own outline icon set: 24 units square with a 1.8 unit rounded stroke. */
internal object FountainIcons {
    val Home = icon("Home") {
        line(3f, 11f, 12f, 3.5f, 21f, 11f)
        line(5.5f, 9.5f, 5.5f, 20f, 18.5f, 20f, 18.5f, 9.5f)
        line(10f, 20f, 10f, 14f, 14f, 14f, 14f, 20f)
    }
    val Folder = icon("Folder") {
        line(3f, 6f, 9f, 6f, 11f, 8.5f, 21f, 8.5f, 21f, 19f, 3f, 19f)
        close()
    }
    val File = icon("File") { page() }
    val Document = icon("Document") {
        page()
        line(9f, 12f, 15f, 12f)
        line(9f, 16f, 15f, 16f)
    }
    val Image = icon("Image") {
        box(3f, 5f, 21f, 19f)
        line(3f, 17f, 9f, 11f, 14f, 16f, 17f, 13f, 21f, 17f)
        circle(15.5f, 9f, 1.3f)
    }
    val Video = icon("Video") {
        box(3f, 5f, 21f, 19f)
        line(10f, 9f, 15.5f, 12f, 10f, 15f)
        close()
    }
    val Audio = icon("Audio") {
        line(9f, 17f, 9f, 6f, 19f, 4f, 19f, 15f)
        circle(6.5f, 17f, 2.5f)
        circle(16.5f, 15f, 2.5f)
    }
    val Archive = icon("Archive") {
        box(3f, 4f, 21f, 8f)
        line(5f, 8f, 5f, 20f, 19f, 20f, 19f, 8f)
        line(9.5f, 12f, 14.5f, 12f)
    }
    val AppPackage = icon("AppPackage") {
        line(12f, 3f, 20f, 7.5f, 20f, 16.5f, 12f, 21f, 4f, 16.5f, 4f, 7.5f)
        close()
        line(4f, 7.5f, 12f, 12f, 20f, 7.5f)
        line(12f, 12f, 12f, 21f)
    }
    val Drive = icon("Drive") {
        box(3f, 13f, 21f, 20f)
        line(3f, 13f, 6f, 4f, 18f, 4f, 21f, 13f)
        line(7f, 16.5f, 8f, 16.5f)
    }
    val Add = icon("Add") {
        line(12f, 5f, 12f, 19f)
        line(5f, 12f, 19f, 12f)
    }
    val Copy = icon("Copy") {
        box(9f, 9f, 20f, 20f)
        line(5f, 15f, 4f, 15f, 4f, 4f, 15f, 4f, 15f, 5f)
    }
    val Cut = icon("Cut") {
        circle(6f, 6f, 2.5f)
        circle(6f, 18f, 2.5f)
        line(8f, 7.5f, 20f, 18f)
        line(8f, 16.5f, 20f, 6f)
    }
    val Paste = icon("Paste") {
        box(5f, 5f, 19f, 21f)
        line(9f, 5f, 9f, 3f, 15f, 3f, 15f, 5f)
        line(9f, 11f, 15f, 11f)
        line(9f, 15f, 13f, 15f)
    }
    val Trash = icon("Trash") {
        line(4f, 7f, 20f, 7f)
        line(9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f)
        line(6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f)
        line(10f, 11f, 10f, 16f)
        line(14f, 11f, 14f, 16f)
    }
    val SelectAll = icon("SelectAll") {
        box(4f, 4f, 20f, 20f)
        line(8f, 12f, 11f, 15f, 16f, 9f)
    }
    val Share = icon("Share") {
        circle(6f, 12f, 2.5f)
        circle(18f, 6f, 2.5f)
        circle(18f, 18f, 2.5f)
        line(8.2f, 10.8f, 15.8f, 7.2f)
        line(8.2f, 13.2f, 15.8f, 16.8f)
    }
    val Settings = icon("Settings") {
        line(4f, 7f, 13f, 7f)
        line(18f, 7f, 20f, 7f)
        circle(15.5f, 7f, 2.5f)
        line(4f, 17f, 6f, 17f)
        line(11f, 17f, 20f, 17f)
        circle(8.5f, 17f, 2.5f)
    }
    val Back = icon("Back") {
        line(20f, 12f, 4f, 12f)
        line(10f, 6f, 4f, 12f, 10f, 18f)
    }
    val Refresh = icon("Refresh") {
        moveTo(19f, 12f)
        arcTo(7f, 7f, 0f, true, true, 16.5f, 6.6f)
        line(17f, 3f, 17f, 7f, 13f, 7f)
    }
    val Sort = icon("Sort") {
        line(4f, 7f, 20f, 7f)
        line(4f, 12f, 15f, 12f)
        line(4f, 17f, 10f, 17f)
    }
    val View = icon("View") {
        box(4f, 4f, 10f, 10f)
        box(14f, 4f, 20f, 10f)
        box(4f, 14f, 10f, 20f)
        box(14f, 14f, 20f, 20f)
    }
    val Info = icon("Info") {
        circle(12f, 12f, 8.5f)
        line(12f, 11f, 12f, 16f)
        line(12f, 8f, 12f, 8.1f)
    }
    val Add = icon("Add") {
        line(12f, 5f, 12f, 19f)
        line(5f, 12f, 19f, 12f)
    }
    val Remove = icon("Remove") {
        line(6f, 6f, 18f, 18f)
        line(18f, 6f, 6f, 18f)
    }
    val Up = icon("Up") { line(6f, 14f, 12f, 8f, 18f, 14f) }
    val Down = icon("Down") { line(6f, 10f, 12f, 16f, 18f, 10f) }

    val Search = icon("Search") {
        circle(10.5f, 10.5f, 6f)
        line(15f, 15f, 20f, 20f)
    }
    val Star = icon("Star") {
        line(12f, 3.5f, 14.6f, 9f, 20.5f, 9.8f, 16.2f, 14f, 17.3f, 20f)
        line(17.3f, 20f, 12f, 17f, 6.7f, 20f, 7.8f, 14f, 3.5f, 9.8f, 9.4f, 9f, 12f, 3.5f)
    }
    val Clock = icon("Clock") {
        circle(12f, 12f, 8.5f)
        line(12f, 7f, 12f, 12f, 16f, 14f)
    }
    val More = icon("More") {
        circle(12f, 5.5f, 0.8f)
        circle(12f, 12f, 0.8f)
        circle(12f, 18.5f, 0.8f)
    }

    private fun PathBuilder.line(vararg points: Float) {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
    }

    private fun PathBuilder.box(left: Float, top: Float, right: Float, bottom: Float) {
        line(left, top, right, top, right, bottom, left, bottom)
        close()
    }

    private fun PathBuilder.circle(x: Float, y: Float, radius: Float) {
        moveTo(x - radius, y)
        arcTo(radius, radius, 0f, true, true, x + radius, y)
        arcTo(radius, radius, 0f, true, true, x - radius, y)
    }

    private fun PathBuilder.page() {
        line(6f, 3f, 14f, 3f, 19f, 8f, 19f, 21f, 6f, 21f)
        close()
        line(14f, 3f, 14f, 8f, 19f, 8f)
    }

    private fun icon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                // Replaced by the tint wherever the icon is drawn.
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = draw,
            )
        }.build()
}
