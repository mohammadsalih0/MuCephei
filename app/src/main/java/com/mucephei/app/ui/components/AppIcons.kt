package com.mucephei.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Hand-drawn line icons for the actions that have no good stock icon. They use a round 1.8dp
 * stroke, the same softness as the Rounded Material icons used everywhere else, and take their
 * colour from the `tint` of the Icon that shows them.
 */
object AppIcons {

    private fun strokeIcon(name: String, vararg paths: String): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        paths.forEach { d ->
            builder.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        return builder.build()
    }

    /** The "new note" quill. */
    val Feather: ImageVector by lazy {
        strokeIcon(
            "Feather",
            "M20.24 12.24a6 6 0 0 0-8.49-8.49L5 10.5V19h8.5z",
            "M16 8L2 22",
            "M17.5 15H9"
        )
    }

    /** "Ask AI" sparkles. */
    val Sparkles: ImageVector by lazy {
        strokeIcon(
            "Sparkles",
            "M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z",
            "M20 3v4",
            "M22 5h-4",
            "M4 17v2",
            "M5 18H3"
        )
    }

    /** Six-dot grip shown on notes you can drag. */
    val Grip: ImageVector by lazy {
        strokeIcon(
            "Grip",
            "M9 5.5h.01", "M9 12h.01", "M9 18.5h.01",
            "M15 5.5h.01", "M15 12h.01", "M15 18.5h.01"
        )
    }
}
