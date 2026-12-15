package com.example.collabdraw.data.model

import kotlinx.serialization.Serializable

@Serializable
data class StrokePoint(
    val x: Float,
    val y: Float
)

@Serializable
data class StrokePayload(
    val colorArgb: Long,
    val width: Float,
    val points: List<StrokePoint>
)

@Serializable
data class PendingStrokePayload(
    val zIndex: Int,
    val stroke: StrokePayload
)

data class Stroke(
    val id: String,
    val colorArgb: Long,
    val width: Float,
    val points: List<StrokePoint>,
    val zIndex: Int = 0
)

fun Stroke.toPayload(): StrokePayload =
    StrokePayload(
        colorArgb = colorArgb,
        width = width,
        points = points
    )

fun StrokePayload.toStroke(id: String, zIndex: Int = 0): Stroke =
    Stroke(
        id = id,
        colorArgb = colorArgb,
        width = width,
        points = points,
        zIndex = zIndex
    )
