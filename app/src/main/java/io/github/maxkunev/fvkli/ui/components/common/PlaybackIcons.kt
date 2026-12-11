package io.github.maxkunev.fvkli.ui.components.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object PlaybackIcons {

    val Shuffle: ImageVector by lazy {
        ImageVector.Builder(
            name = "FvkShuffle",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {

                moveTo(3f, 7f)
                lineTo(5.5f, 7f)
                curveTo(9.8f, 7f, 11.2f, 17f, 15.5f, 17f)
                lineTo(20.5f, 17f)


                moveTo(3f, 17f)
                lineTo(5.5f, 17f)
                curveTo(9.8f, 17f, 11.2f, 7f, 15.5f, 7f)
                lineTo(20.5f, 7f)


                moveTo(17.5f, 4f)
                lineTo(20.5f, 7f)
                lineTo(17.5f, 10f)

                moveTo(17.5f, 14f)
                lineTo(20.5f, 17f)
                lineTo(17.5f, 20f)
            }
        }.build()
    }

    val Repeat: ImageVector by lazy {
        ImageVector.Builder(
            name = "FvkRepeat",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {

                moveTo(4f, 11.5f)
                lineTo(4f, 10.5f)
                quadTo(4f, 7f, 7.5f, 7f)
                lineTo(20f, 7f)

                moveTo(17f, 4f)
                lineTo(20f, 7f)
                lineTo(17f, 10f)

                moveTo(20f, 12.5f)
                lineTo(20f, 13.5f)
                quadTo(20f, 17f, 16.5f, 17f)
                lineTo(4f, 17f)


                moveTo(7f, 14f)
                lineTo(4f, 17f)
                lineTo(7f, 20f)
            }
        }.build()
    }
}