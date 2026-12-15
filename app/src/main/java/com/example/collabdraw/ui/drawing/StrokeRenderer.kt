package com.example.collabdraw.ui.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import com.example.collabdraw.data.model.Stroke

fun DrawScope.drawStroke(stroke: Stroke) {
    val firstPoint = stroke.points.firstOrNull() ?: return
    val color = Color(stroke.colorArgb)
    val width = stroke.width.coerceAtLeast(1f)

    if (stroke.points.size == 1) {
        drawCircle(
            color = color,
            radius = width / 2f,
            center = Offset(firstPoint.x, firstPoint.y)
        )
        return
    }

    val path =
        Path().apply {
            moveTo(firstPoint.x, firstPoint.y)

            stroke.points.drop(1).forEach { point ->
                lineTo(point.x, point.y)
            }
        }

    drawPath(
        path = path,
        color = color,
        style = DrawStroke(
            width = width,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}
