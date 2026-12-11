package app.reved.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** reved's mark as a one-colour icon, tinted like any other: the guard's badge and buttons. */
val MarkIcon: ImageVector by lazy {
    // A square around the mark, centred on it, in the 108-unit grid the paths are drawn in.
    val (l, t, r, b) = Mark.bounds.toList()
    val side = maxOf(r - l, b - t) + 4f
    val x = (l + r) / 2 - side / 2
    val y = (t + b) / 2 - side / 2
    ImageVector.Builder("reved", 24.dp, 24.dp, side, side).apply {
        addGroup(translationX = -x, translationY = -y)
        listOf(Mark.LEFT, Mark.RIGHT, Mark.CENTRE).forEach {
            addPath(PathParser().parsePathString(it).toNodes(), pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black))
        }
        clearGroup()
    }.build()
}
