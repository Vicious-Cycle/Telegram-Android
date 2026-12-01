package com.pyxelor.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object PyxelorIcons {

    fun zipDrop(stroke: Color, duotone: Color): ImageVector = icon("ZipDrop") {
        path(fill = SolidColor(duotone)) {
            moveTo(4f, 6f); curveTo(4f, 4.9f, 4.9f, 4f, 6f, 4f)
            lineTo(18f, 4f); curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f)
            lineTo(20f, 18f); curveTo(20f, 19.1f, 19.1f, 20f, 18f, 20f)
            lineTo(6f, 20f); curveTo(4.9f, 20f, 4f, 19.1f, 4f, 18f); close()
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(4f, 8.5f); lineTo(20f, 8.5f)
            moveTo(6f, 4f); lineTo(18f, 4f); curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f)
            lineTo(20f, 18f); curveTo(20f, 19.1f, 19.1f, 20f, 18f, 20f)
            lineTo(6f, 20f); curveTo(4.9f, 20f, 4f, 19.1f, 4f, 18f)
            lineTo(4f, 6f); curveTo(4f, 4.9f, 4.9f, 4f, 6f, 4f); close()
            moveTo(12f, 17f); lineTo(12f, 11.5f)
            moveTo(9.5f, 14f); lineTo(12f, 11.5f); lineTo(14.5f, 14f)
        }
    }

    fun download(stroke: Color, duotone: Color): ImageVector = icon("Download") {
        path(fill = SolidColor(duotone)) {
            moveTo(4f, 14f); lineTo(20f, 14f); lineTo(20f, 20f); lineTo(4f, 20f); close()
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 4f); lineTo(12f, 15f)
            moveTo(8f, 11.5f); lineTo(12f, 15.5f); lineTo(16f, 11.5f)
            moveTo(4.5f, 17f); lineTo(4.5f, 19.5f); lineTo(19.5f, 19.5f); lineTo(19.5f, 17f)
        }
    }

    fun tagRelease(stroke: Color, duotone: Color): ImageVector = icon("TagRelease") {
        path(fill = SolidColor(duotone)) {
            moveTo(3.5f, 3.5f); lineTo(11.5f, 3.5f); lineTo(20.5f, 12.5f)
            lineTo(12.5f, 20.5f); lineTo(3.5f, 11.5f); close()
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(3.5f, 3.5f); lineTo(11.5f, 3.5f); lineTo(20.5f, 12.5f)
            lineTo(12.5f, 20.5f); lineTo(3.5f, 11.5f); close()
            moveTo(8f, 8f); moveToRelative(-1f, 0f)
            arcToRelative(1f, 1f, 0f, true, true, 2f, 0f)
            arcToRelative(1f, 1f, 0f, true, true, -2f, 0f)
        }
    }

    fun publicRepo(stroke: Color, duotone: Color): ImageVector = icon("PublicRepo") {
        path(fill = SolidColor(duotone)) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
            moveTo(3.5f, 9.5f); lineTo(20.5f, 9.5f)
            moveTo(3.5f, 14.5f); lineTo(20.5f, 14.5f)
            moveTo(12f, 3f); curveTo(14.8f, 6f, 14.8f, 18f, 12f, 21f)
            moveTo(12f, 3f); curveTo(9.2f, 6f, 9.2f, 18f, 12f, 21f)
        }
    }

    fun privateRepo(stroke: Color, duotone: Color): ImageVector = icon("PrivateRepo") {
        path(fill = SolidColor(duotone)) {
            moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 11.5f)
            curveTo(19.5f, 16.2f, 16.3f, 19.8f, 12f, 21f)
            curveTo(7.7f, 19.8f, 4.5f, 16.2f, 4.5f, 11.5f)
            lineTo(4.5f, 6f); close()
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 11.5f)
            curveTo(19.5f, 16.2f, 16.3f, 19.8f, 12f, 21f)
            curveTo(7.7f, 19.8f, 4.5f, 16.2f, 4.5f, 11.5f)
            lineTo(4.5f, 6f); close()
            moveTo(9.5f, 11.5f); lineTo(14.5f, 11.5f); lineTo(14.5f, 15.5f); lineTo(9.5f, 15.5f); close()
            moveTo(10.5f, 11.5f); lineTo(10.5f, 9.8f)
            curveTo(10.5f, 8.9f, 11.1f, 8.2f, 12f, 8.2f)
            curveTo(12.9f, 8.2f, 13.5f, 8.9f, 13.5f, 9.8f)
            lineTo(13.5f, 11.5f)
        }
    }

    fun plus(stroke: Color): ImageVector = icon("Plus") {
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    fun folder(stroke: Color, duotone: Color): ImageVector = icon("Folder") {
        path(fill = SolidColor(duotone)) {
            moveTo(3f, 6f); lineTo(10f, 6f); lineTo(12f, 8f); lineTo(21f, 8f)
            lineTo(21f, 19f); lineTo(3f, 19f); close()
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(3f, 7f); curveTo(3f, 5.9f, 3.9f, 5f, 5f, 5f)
            lineTo(9.5f, 5f); lineTo(11.5f, 7.5f); lineTo(19f, 7.5f)
            curveTo(20.1f, 7.5f, 21f, 8.4f, 21f, 9.5f)
            lineTo(21f, 17f); curveTo(21f, 18.1f, 20.1f, 19f, 19f, 19f)
            lineTo(5f, 19f); curveTo(3.9f, 19f, 3f, 18.1f, 3f, 17f); close()
        }
    }

    fun codeFile(stroke: Color, duotone: Color): ImageVector = icon("CodeFile") {
        path(fill = SolidColor(duotone)) {
            moveTo(6f, 3f); lineTo(14f, 3f); lineTo(18f, 7f); lineTo(18f, 21f); lineTo(6f, 21f); close()
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(14f, 3f); lineTo(6f, 3f); lineTo(6f, 21f); lineTo(18f, 21f); lineTo(18f, 7f); close()
            moveTo(14f, 3f); lineTo(14f, 7f); lineTo(18f, 7f)
        }
    }

    fun branch(stroke: Color, duotone: Color): ImageVector = icon("Branch") {
        path(fill = SolidColor(duotone)) {
            moveTo(7f, 6f)
            moveToRelative(-2.5f, 0f)
            arcToRelative(2.5f, 2.5f, 0f, true, true, 5f, 0f)
            arcToRelative(2.5f, 2.5f, 0f, true, true, -5f, 0f)
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(7f, 8.5f); lineTo(7f, 18f)
            moveTo(17f, 8.5f); curveTo(17f, 12.5f, 12f, 13f, 7f, 13f)
        }
    }

    fun repo(stroke: Color, duotone: Color): ImageVector = publicRepo(stroke, duotone)

    fun lock(stroke: Color): ImageVector = privateRepo(stroke, stroke.copy(alpha = 0.16f))

    fun star(stroke: Color, filled: Boolean = false): ImageVector = icon("Star") {
        if (filled) {
            path(fill = SolidColor(stroke)) {
                moveTo(12f, 2.5f); lineTo(14.9f, 8.4f); lineTo(21.4f, 9.3f); lineTo(16.7f, 13.9f)
                lineTo(17.8f, 20.4f); lineTo(12f, 17.3f); lineTo(6.2f, 20.4f); lineTo(7.3f, 13.9f)
                lineTo(2.6f, 9.3f); lineTo(9.1f, 8.4f); close()
            }
        } else {
            path(
                stroke = SolidColor(stroke),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2.5f); lineTo(14.9f, 8.4f); lineTo(21.4f, 9.3f); lineTo(16.7f, 13.9f)
                lineTo(17.8f, 20.4f); lineTo(12f, 17.3f); lineTo(6.2f, 20.4f); lineTo(7.3f, 13.9f)
                lineTo(2.6f, 9.3f); lineTo(9.1f, 8.4f); close()
            }
        }
    }

    fun checkCircle(stroke: Color, bg: Color): ImageVector = icon("CheckCircle") {
        path(fill = SolidColor(bg)) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
            moveTo(8.5f, 12.2f); lineTo(11f, 14.7f); lineTo(15.8f, 9.5f)
        }
    }

    fun errorCircle(stroke: Color, bg: Color): ImageVector = icon("ErrorCircle") {
        path(fill = SolidColor(bg)) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
            moveTo(9f, 9f); lineTo(15f, 15f)
            moveTo(15f, 9f); lineTo(9f, 15f)
        }
    }

    fun clockCircle(stroke: Color, bg: Color): ImageVector = icon("ClockCircle") {
        path(fill = SolidColor(bg)) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 12f)
            moveToRelative(-9f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, 18f, 0f)
            arcToRelative(9f, 9f, 0f, true, true, -18f, 0f)
            moveTo(12f, 7.5f); lineTo(12f, 12f); lineTo(15f, 14f)
        }
    }

    fun sun(stroke: Color): ImageVector = icon("Sun") {
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 12f)
            moveToRelative(-4f, 0f)
            arcToRelative(4f, 4f, 0f, true, true, 8f, 0f)
            arcToRelative(4f, 4f, 0f, true, true, -8f, 0f)
            moveTo(12f, 2.5f); lineTo(12f, 4.5f)
            moveTo(12f, 19.5f); lineTo(12f, 21.5f)
            moveTo(4.9f, 4.9f); lineTo(6.3f, 6.3f)
            moveTo(17.7f, 17.7f); lineTo(19.1f, 19.1f)
            moveTo(2.5f, 12f); lineTo(4.5f, 12f)
            moveTo(19.5f, 12f); lineTo(21.5f, 12f)
            moveTo(4.9f, 19.1f); lineTo(6.3f, 17.7f)
            moveTo(17.7f, 6.3f); lineTo(19.1f, 4.9f)
        }
    }

    fun moon(stroke: Color): ImageVector = icon("Moon") {
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(20.5f, 14.5f)
            arcToRelative(8.5f, 8.5f, 0f, true, true, -11f, -11f)
            arcToRelative(7f, 7f, 0f, false, false, 11f, 11f)
            close()
        }
    }

    fun sync(stroke: Color): ImageVector = icon("Sync") {
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(20f, 11f); arcToRelative(8f, 8f, 0f, false, false, -14.8f, -3f)
            moveTo(4f, 4f); lineTo(4f, 8.5f); lineTo(8.5f, 8.5f)
            moveTo(4f, 13f); arcToRelative(8f, 8f, 0f, false, false, 14.8f, 3f)
            moveTo(20f, 20f); lineTo(20f, 15.5f); lineTo(15.5f, 15.5f)
        }
    }

    fun edit(stroke: Color): ImageVector = icon("Edit") {
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(15.5f, 4.5f); lineTo(19.5f, 8.5f); lineTo(8.5f, 19.5f)
            lineTo(4f, 20f); lineTo(4.5f, 15.5f); close()
            moveTo(13f, 7f); lineTo(17f, 11f)
        }
    }

    fun copy(stroke: Color): ImageVector = icon("Copy") {
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(9f, 9f); lineTo(19f, 9f); lineTo(19f, 20f); lineTo(9f, 20f); close()
            moveTo(5f, 15f); lineTo(5f, 5f); lineTo(15f, 5f)
        }
    }

    fun pushUp(stroke: Color, duotone: Color): ImageVector = icon("PushUp") {
        path(fill = SolidColor(duotone)) {
            moveTo(12f, 12f)
            moveToRelative(-8f, 0f)
            arcToRelative(8f, 8f, 0f, true, true, 16f, 0f)
            arcToRelative(8f, 8f, 0f, true, true, -16f, 0f)
        }
        path(
            stroke = SolidColor(stroke),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 16f); lineTo(12f, 8f)
            moveTo(8.5f, 11.5f); lineTo(12f, 8f); lineTo(15.5f, 11.5f)
        }
    }

    private inline fun icon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()
}
