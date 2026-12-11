package com.example.ui.exploration

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.exploration.model.Direction8
import com.example.ui.theme.AuteurBoneDim
import com.example.ui.theme.AuteurHairline
import com.example.ui.theme.AuteurOchre
import com.example.ui.theme.AuteurOchreBright
import com.example.ui.theme.AuteurVoid
import kotlin.math.hypot

/**
 * Restrained, whisper-quiet tactile thumbstick for landscape touch controls.
 * Recedes gracefully into the scene when idle and illuminates subtly under thumb input,
 * preserving full normalized (-1f..1f) 8-way/analog drag tracking and instant release reset.
 */
@Composable
fun VirtualJoystick(
    onVectorChanged: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 124.dp,
    contentDesc: String = "Joystick virtual de movimiento"
) {
    var knobNormalized by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }

    Canvas(
        modifier = modifier
            .size(size)
            .testTag("virtual_joystick")
            .semantics { contentDescription = contentDesc }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
                    val maxRadius = (minOf(this.size.width, this.size.height) * 0.38f).coerceAtLeast(1f)

                    fun updateFromPosition(pos: Offset) {
                        val dx = pos.x - center.x
                        val dy = pos.y - center.y
                        val dist = hypot(dx, dy)
                        val clamped = if (dist > maxRadius) {
                            Offset(dx / dist, dy / dist)
                        } else {
                            Offset(dx / maxRadius, dy / maxRadius)
                        }
                        knobNormalized = clamped
                        onVectorChanged(clamped.x, clamped.y)
                    }

                    isPressed = true
                    down.consume()
                    updateFromPosition(down.position)

                    val pointerId = down.id
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            updateFromPosition(change.position)
                        }
                    } finally {
                        isPressed = false
                        knobNormalized = Offset.Zero
                        onVectorChanged(0f, 0f)
                    }
                }
            }
    ) {
        val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
        val outerRadius = minOf(this.size.width, this.size.height) * 0.44f
        val maxTravel = minOf(this.size.width, this.size.height) * 0.34f
        val knobRadius = minOf(this.size.width, this.size.height) * 0.16f
        val activeDir = Direction8.fromVector(knobNormalized.x, knobNormalized.y)

        // Whisper-quiet translucent well so dominant darkness stays undisturbed when idle
        drawCircle(
            color = AuteurVoid.copy(alpha = if (isPressed) 0.44f else 0.18f),
            radius = outerRadius,
            center = center
        )

        // Hairline perimeter ring
        drawCircle(
            color = if (isPressed) AuteurOchre.copy(alpha = 0.70f) else AuteurHairline.copy(alpha = 0.24f),
            radius = outerRadius,
            center = center,
            style = Stroke(width = if (isPressed) 1.6f else 1.0f)
        )

        // Minimal 4 cardinal hair-ticks (replaces busy 8-spoke industrial dial)
        val cardinalDirs = listOf(Direction8.NORTH, Direction8.EAST, Direction8.SOUTH, Direction8.WEST)
        cardinalDirs.forEach { dir ->
            val isHighlighted = isPressed && dir == activeDir
            val startR = outerRadius * 0.85f
            val endR = outerRadius * 0.98f
            drawLine(
                color = if (isHighlighted) AuteurOchreBright else AuteurHairline,
                start = Offset(center.x + dir.unitX * startR, center.y + dir.unitY * startR),
                end = Offset(center.x + dir.unitX * endR, center.y + dir.unitY * endR),
                strokeWidth = if (isHighlighted) 2.2f else 1.1f,
                cap = StrokeCap.Round
            )
        }

        // Subtle diagonal indicator tick ONLY when actively steering diagonally
        if (isPressed && activeDir != null && activeDir !in cardinalDirs) {
            val startR = outerRadius * 0.84f
            val endR = outerRadius * 0.99f
            drawLine(
                color = AuteurOchreBright,
                start = Offset(center.x + activeDir.unitX * startR, center.y + activeDir.unitY * startR),
                end = Offset(center.x + activeDir.unitX * endR, center.y + activeDir.unitY * endR),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round
            )
        }

        val knobPos = Offset(
            x = center.x + knobNormalized.x * maxTravel,
            y = center.y + knobNormalized.y * maxTravel
        )

        // Delicate tether hairline when thumb is displaced
        if (isPressed && hypot(knobNormalized.x, knobNormalized.y) > 0.12f) {
            drawLine(
                color = AuteurOchre.copy(alpha = 0.34f),
                start = center,
                end = knobPos,
                strokeWidth = 1.2f
            )
        }

        // Matte charcoal thumb reticle
        drawCircle(
            color = Color(0x55000000),
            radius = knobRadius,
            center = Offset(knobPos.x + 1.5f, knobPos.y + 2.5f)
        )
        drawCircle(
            color = if (isPressed) Color(0xC81C1915) else Color(0x88131618),
            radius = knobRadius,
            center = knobPos
        )
        drawCircle(
            color = if (isPressed) AuteurOchreBright else AuteurBoneDim.copy(alpha = 0.42f),
            radius = knobRadius,
            center = knobPos,
            style = Stroke(width = if (isPressed) 1.8f else 1.2f)
        )
        drawCircle(
            color = if (isPressed) AuteurOchreBright else AuteurBoneDim.copy(alpha = 0.55f),
            radius = knobRadius * 0.18f,
            center = knobPos
        )
    }
}
