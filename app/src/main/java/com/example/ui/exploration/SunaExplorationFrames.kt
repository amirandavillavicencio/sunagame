package com.example.ui.exploration

import com.example.exploration.model.CharacterAnimationState
import com.example.exploration.model.Direction8
import com.example.exploration.model.MovementAnimMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Raster atlas layout. All cells share a ground origin and have their own flashlight socket. */
internal object SunaExplorationFrames {
    const val CELL = 160
    private const val LATERAL_CELL = 400
    private const val DIRECTION_CELL = 448
    const val ORIGIN_X = 80
    const val ORIGIN_Y = 124
    const val PIXELS_PER_TILE = 96f

    enum class Atlas { LATERAL, DIRECTIONS, PIVOTS }

    data class Frame(
        val sourceX: Int,
        val sourceY: Int,
        val sourceSize: Int,
        val lampX: Float,
        val lampY: Float,
        val groundY: Float,
        val atlas: Atlas,
        val mirrored: Boolean
    )

    private data class DirectionView(
        val column: Int,
        val row: Int,
        val size: Int,
        val groundY: Float,
        val sockets: List<Pair<Float, Float>>
    )

    private val lateralSockets = arrayOf(
        102.20f to 53.00f, 102.00f to 54.00f, 103.00f to 54.00f, 110.80f to 55.00f,
        108.20f to 57.20f, 105.00f to 55.00f, 96.80f to 55.00f, 106.00f to 54.00f,
        106.80f to 54.00f, 108.00f to 54.00f, 102.80f to 54.00f, 104.00f to 54.00f,
        102.00f to 54.00f, 101.80f to 53.00f, 99.20f to 51.80f, 96.00f to 54.00f
    )

    private val north = DirectionView(0, 0, 394, 132.386f, listOf(
        99.07f to 61.17f, 99.07f to 61.17f, 97.85f to 61.17f, 100.09f to 63.21f,
        98.87f to 46.74f, 99.07f to 58.52f, 98.06f to 63.39f, 100.09f to 78.42f,
        97.04f to 37.62f, 96.84f to 50.40f, 96.84f to 61.36f, 97.04f to 78.42f,
        99.07f to 62.18f, 99.07f to 62.18f, 98.87f to 62.18f, 99.07f to 61.36f
    ))

    private val south = DirectionView(4, 0, 399, 123.910f, listOf(
        89.18f to 54.79f, 89.18f to 54.79f, 89.18f to 54.79f, 97.99f to 54.79f,
        88.97f to 81.66f, 88.17f to 66.82f, 91.18f to 56.80f, 88.97f to 39.96f,
        97.79f to 81.66f, 92.98f to 68.03f, 89.98f to 57.80f, 98.99f to 40.76f,
        90.98f to 54.79f, 90.98f to 54.79f, 85.98f to 55.79f, 89.18f to 54.79f
    ))

    private val northEast = DirectionView(0, 4, 386, 126.010f, listOf(
        98.01f to 52.97f, 98.84f to 52.97f, 99.87f to 53.97f, 112.03f to 53.97f,
        95.90f to 36.48f, 98.93f to 45.60f, 94.54f to 53.23f, 99.50f to 64.43f,
        104.77f to 45.77f, 108.64f to 51.82f, 109.88f to 59.70f, 108.82f to 71.72f,
        104.91f to 54.97f, 101.08f to 54.97f, 99.87f to 55.97f, 99.87f to 54.97f
    ))

    private val southEast = DirectionView(4, 4, 404, 123.960f, listOf(
        94.90f to 57.08f, 94.90f to 57.08f, 102.03f to 57.08f, 107.14f to 67.98f,
        106.78f to 69.15f, 113.69f to 61.04f, 101.05f to 53.51f, 103.99f to 54.31f,
        103.21f to 77.46f, 104.01f to 69.36f, 100.45f to 63.83f, 99.24f to 60.64f,
        98.88f to 56.08f, 94.89f to 55.08f, 89.05f to 54.08f, 96.06f to 55.08f
    ))

    private val idle = intArrayOf(0, 1, 1, 0, 0, 0)
    private val start = intArrayOf(0, 2, 3, 4)
    private val stop = intArrayOf(12, 13, 1, 0)
    private val turnProgress = floatArrayOf(0.12f, 0.38f, 0.70f, 1f)

    fun frame(animation: CharacterAnimationState, facing: Direction8): Frame {
        val index = animation.frameIndex
        if (animation.mode == MovementAnimMode.TURN) {
            if (index <= 0) return pose(0, animation.previousDirection)
            if (index >= turnProgress.lastIndex) return pose(0, facing)
            val angle = beamAngle(animation, facing)
            val direction = Direction8.fromVector(cos(angle), sin(angle)) ?: facing
            return pivotFrame(direction, settling = index == 2)
        }
        val cell = when (animation.mode) {
            MovementAnimMode.IDLE -> idle[index.coerceIn(idle.indices)]
            MovementAnimMode.START_WALK -> start[index.coerceIn(start.indices)]
            MovementAnimMode.WALK -> 4 + index.coerceIn(0, 7)
            MovementAnimMode.STOP_WALK -> stop[index.coerceIn(stop.indices)]
            MovementAnimMode.TURN -> 0
        }
        return pose(cell, facing)
    }

    fun beamAngle(animation: CharacterAnimationState, facing: Direction8): Float {
        val target = atan2(facing.unitY, facing.unitX)
        if (animation.mode != MovementAnimMode.TURN) return target

        val previous = animation.previousDirection
        val origin = atan2(previous.unitY, previous.unitX)
        val pi = PI.toFloat()
        var delta = target - origin
        if (delta > pi) delta -= 2f * pi
        if (delta < -pi) delta += 2f * pi
        // For a reversal, both mirrored poses pivot through the front view.
        if (previous == Direction8.WEST && facing == Direction8.EAST) delta = -pi
        if (previous == Direction8.EAST && facing == Direction8.WEST) delta = pi
        return origin + delta * turnProgress[animation.frameIndex.coerceIn(turnProgress.indices)]
    }

    private data class PivotPose(
        val sourceX: Int,
        val sourceY: Int,
        val size: Int,
        val lampX: Float,
        val lampY: Float
    )

    private val northPivot =
        PivotPose(0, 0, 491, 97.76f, 51.81f) to PivotPose(0, 640, 489, 100.78f, 53.01f)

    private val southPivot =
        PivotPose(640, 0, 531, 84.97f, 51.53f) to PivotPose(640, 640, 537, 87.60f, 52.14f)

    private val northEastPivot =
        PivotPose(1280, 0, 530, 99.32f, 50.72f) to PivotPose(1280, 640, 526, 95.82f, 51.10f)

    private val southEastPivot =
        PivotPose(1920, 0, 537, 101.01f, 53.33f) to PivotPose(1920, 640, 533, 100.86f, 52.83f)

    private fun pivotFrame(direction: Direction8, settling: Boolean): Frame {
        if (isLateral(direction)) return pose(if (settling) 15 else 13, direction)
        val pair = when (direction) {
            Direction8.NORTH -> northPivot
            Direction8.SOUTH -> southPivot
            Direction8.NORTH_EAST, Direction8.NORTH_WEST -> northEastPivot
            else -> southEastPivot
        }
        val pivot = if (settling) pair.second else pair.first
        val mirrored = direction.unitX < 0f
        return Frame(
            pivot.sourceX, pivot.sourceY, pivot.size,
            if (mirrored) CELL - pivot.lampX else pivot.lampX, pivot.lampY,
            ORIGIN_Y.toFloat(), Atlas.PIVOTS, mirrored
        )
    }

    private fun isLateral(direction: Direction8): Boolean =
        direction == Direction8.EAST || direction == Direction8.WEST

    private fun pose(index: Int, direction: Direction8): Frame {
        val mirrored = direction.unitX < 0f
        if (isLateral(direction)) {
            val (x, y) = lateralSockets[index]
            return Frame(
                index % 4 * LATERAL_CELL, index / 4 * LATERAL_CELL, LATERAL_CELL,
                if (mirrored) CELL - x else x, y, ORIGIN_Y.toFloat(), atlas = Atlas.LATERAL, mirrored = mirrored
            )
        }
        val view = when (direction) {
            Direction8.NORTH -> north
            Direction8.SOUTH -> south
            Direction8.NORTH_EAST, Direction8.NORTH_WEST -> northEast
            else -> southEast
        }
        val (x, y) = view.sockets[index]
        return Frame(
            (view.column + index % 4) * DIRECTION_CELL,
            (view.row + index / 4) * DIRECTION_CELL,
            view.size, if (mirrored) CELL - x else x, y, view.groundY, atlas = Atlas.DIRECTIONS, mirrored = mirrored
        )
    }
}
