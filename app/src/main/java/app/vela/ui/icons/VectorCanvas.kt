package app.vela.ui.icons

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath

/** Draws the icon [side] pixels wide and high in one [color] with its top left corner at [x], [y]:
 *  Compose has no way to paint an [ImageVector] on a plain canvas. The app's own icons move a group
 *  and never turn or scale one, so only the move is followed. */
internal fun ImageVector.drawOn(c: Canvas, x: Float, y: Float, side: Float, color: Int) {
    c.save()
    c.translate(x, y)
    c.scale(side / viewportWidth, side / viewportHeight)
    draw(c, root, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    c.restore()
}

private fun draw(c: Canvas, group: VectorGroup, paint: Paint) {
    c.save()
    c.translate(group.translationX, group.translationY)
    for (node in group) when (node) {
        is VectorGroup -> draw(c, node, paint)
        is VectorPath -> {
            val path = node.pathData.toPath().asAndroidPath()
            if (node.fill != null) c.drawPath(path, paint)
            if (node.stroke != null) c.drawPath(
                path,
                Paint(paint).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = node.strokeLineWidth
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                },
            )
        }
    }
    c.restore()
}
