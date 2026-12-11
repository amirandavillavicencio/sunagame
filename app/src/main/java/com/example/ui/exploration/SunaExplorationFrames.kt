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
    const val COLUMNS = 8
    const val ORIGIN_X = 80
    const val ORIGIN_Y = 124
    const val PIXELS_PER_TILE = 96f

    data class Frame(val cell: Int, val lampX: Int, val lampY: Int) {
        val sourceX get() = cell % COLUMNS * CELL
        val sourceY get() = cell / COLUMNS * CELL
    }

    private val side = arrayOf(
        102 to 53, 102 to 54, 103 to 54, 111 to 55,
        108 to 57, 105 to 55, 97 to 55, 106 to 54,
        107 to 54, 108 to 54, 103 to 54, 104 to 54,
        102 to 54, 102 to 53, 99 to 52, 96 to 54
    )
    private val front = arrayOf(
        85 to 63, 85 to 63, 85 to 63, 85 to 63,
        85 to 78, 85 to 66, 85 to 56, 85 to 40,
        85 to 78, 85 to 65, 85 to 55, 85 to 39
    )
    private val back = arrayOf(
        85 to 64, 85 to 65, 85 to 65, 86 to 64,
        85 to 51, 86 to 63, 86 to 73, 86 to 89,
        86 to 52, 86 to 64, 86 to 74, 86 to 90
    )
    private val idle = intArrayOf(0, 1, 1, 0, 0, 0)
    private val start = intArrayOf(0, 2, 3, 4)
    private val stop = intArrayOf(12, 13, 1, 0)
    private val axialStart = intArrayOf(1, 2, 3, 4)
    private val axialStop = intArrayOf(3, 2, 1, 0)
    private val turnProgress = floatArrayOf(0.12f, 0.38f, 0.70f, 1f)

    fun frame(animation: CharacterAnimationState, facing: Direction8): Frame {
        val mode = animation.mode
        val index = animation.frameIndex
        if (mode == MovementAnimMode.TURN) {
            val angle = beamAngle(animation, facing)
            val direction = Direction8.fromVector(cos(angle), sin(angle)) ?: facing
            val frontward = animation.previousDirection.unitY >= 0f && facing.unitY >= 0f
            if (frontward && index == 1) return sideFrame(13, animation.previousDirection.unitX < 0f)
            if (frontward && index == 2 && animation.previousDirection.unitY == 0f && facing.unitY == 0f) {
                return sideFrame(15, facing.unitX < 0f)
            }
            if (frontward && index == 2 && direction.unitX != 0f) return sideFrame(14, direction.unitX < 0f)
            return idleFrame(direction)
        }

        if (facing.unitX == 0f) {
            val pose = when (mode) {
                MovementAnimMode.IDLE -> idle[index.coerceIn(idle.indices)]
                MovementAnimMode.START_WALK -> axialStart[index.coerceIn(axialStart.indices)]
                MovementAnimMode.WALK -> 4 + index.coerceIn(0, 7)
                MovementAnimMode.STOP_WALK -> axialStop[index.coerceIn(axialStop.indices)]
                MovementAnimMode.TURN -> 0
            }
            return axialFrame(pose, facing.unitY < 0f)
        }

        val pose = when (mode) {
            MovementAnimMode.IDLE -> idle[index.coerceIn(idle.indices)]
            MovementAnimMode.START_WALK -> start[index.coerceIn(start.indices)]
            MovementAnimMode.WALK -> 4 + index.coerceIn(0, 7)
            MovementAnimMode.STOP_WALK -> stop[index.coerceIn(stop.indices)]
            MovementAnimMode.TURN -> 0
        }
        return sideFrame(pose, facing.unitX < 0f)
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

    private fun idleFrame(direction: Direction8): Frame = when (direction) {
        Direction8.NORTH -> axialFrame(0, backView = true)
        Direction8.SOUTH -> axialFrame(0, backView = false)
        else -> sideFrame(0, direction.unitX < 0f)
    }

    private fun sideFrame(index: Int, mirrored: Boolean): Frame {
        val (x, y) = side[index]
        return if (mirrored) Frame(16 + index, CELL - x, y) else Frame(index, x, y)
    }

    private fun axialFrame(index: Int, backView: Boolean): Frame {
        val (x, y) = if (backView) back[index] else front[index]
        return Frame((if (backView) 44 else 32) + index, x, y)
    }
}
