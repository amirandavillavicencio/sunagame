package com.example.exploration

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import com.example.R

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.exploration.config.ExplorationWorldLoader
import com.example.exploration.engine.ExplorationEngine
import com.example.exploration.model.Direction8
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.MovementAnimMode
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldRect
import com.example.investigation.model.InvestigationState
import com.example.ui.exploration.ExplorationRenderer.renderExplorationWorld
import com.example.ui.exploration.ExplorationViewport
import com.example.ui.exploration.SunaRotoscopeSpriteBank
import com.example.ui.exploration.SunaExplorationFrames
import com.example.exploration.model.CharacterAnimationState
import com.example.ui.theme.SunaDetectiveTheme
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w640dp-h360dp-land-mdpi")
class SunaMotionComparisonCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val artifactDir = File("/app/applet/.aistudio/artifacts/brain/b5cf8413-ba5a-48ed-9848-ccf431194205").let { primary ->
        if (primary.parentFile?.exists() == true) {
            primary.apply { mkdirs() }
        } else {
            File("build/art_screenshots").apply { mkdirs() }
        }
    }

    private fun stickChoreographyAt(tSec: Float): Pair<Float, Float> = when {
        tSec < 0.53f -> 0f to 0f                  // Idle facing EAST
        tSec < 1.73f -> 0.95f to 0.25f            // Start walk -> cautious walk EAST/SE across hall
        tSec < 2.60f -> -0.92f to -0.35f          // Sharp ~180 pivot turn -> cautious walk NW
        tSec < 3.20f -> 0f to 0f                  // Stop walk -> settle into Idle
        tSec < 4.20f -> 0.52f to -0.84f           // Stealth walk NE with flashlight OFF near north hall
        else -> 0f to 0f                          // Flashlight back ON + stop walk -> Idle
    }

    @Test
    fun captureMotionSequence() {
        val phaseTag = System.getenv("SUNA_MOTION_PHASE") ?: return
        when (phaseTag) {
            "before_clean" -> captureLegacyBeforeSequence()
            "after_clean" -> captureNewAfterSequence()
            else -> return
        }
    }

    @Test
    fun pivotUsesRegisteredDirectionalPosesAndKeepsLateralEndpoints() {
        val turn = CharacterAnimationState(
            mode = MovementAnimMode.TURN,
            direction = Direction8.WEST,
            previousDirection = Direction8.EAST
        )
        val first = SunaExplorationFrames.frame(turn, Direction8.WEST)
        val middle = SunaExplorationFrames.frame(turn.copy(frameIndex = 1), Direction8.WEST)
        val last = SunaExplorationFrames.frame(turn.copy(frameIndex = 3), Direction8.WEST)
        assertTrue(first.atlas == SunaExplorationFrames.Atlas.LATERAL && !first.mirrored)
        assertTrue(middle.atlas == SunaExplorationFrames.Atlas.PIVOTS)
        assertTrue(last.atlas == SunaExplorationFrames.Atlas.LATERAL && last.mirrored)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-mdpi")
    fun captureNativeDirectionalSequence() {
        val turnPath = System.getenv("SUNA_TURN_CAPTURE")
        val outputPath = turnPath ?: System.getenv("SUNA_DIRECTION_CAPTURE") ?: return
        val turnSequence = turnPath != null
        val out = File(outputPath).apply { mkdirs() }
        val app = ApplicationProvider.getApplicationContext<Application>()
        val world = ExplorationWorldLoader.loadWorldFromAssets(app.assets)
        val scene = world.scenes.getValue(world.startSceneId).copy(
            cameraVisibleTilesY = 6f,
            enemies = emptyList()
        )
        val engine = ExplorationEngine(scene)
        assertTrue(engine.restorePosition(4.45f, 8.65f, Direction8.EAST, viewportAspectRatio = 16f / 9f))
        val state = mutableStateOf(engine.state)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                val atlas = ImageBitmap.imageResource(R.drawable.suna_exploration_directions)
                val lateralAtlas = ImageBitmap.imageResource(R.drawable.suna_exploration_lateral)
                val pivotAtlas = ImageBitmap.imageResource(R.drawable.suna_exploration_pivots)
                ComposeCanvas(Modifier.fillMaxSize()) {
                    renderExplorationWorld(state.value, atlas, lateralAtlas, pivotAtlas)
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(64L)

        val track = File(out, "track.csv")
        track.bufferedWriter().use { positions ->
            val directions = if (turnSequence) {
                listOf(Direction8.EAST, Direction8.NORTH_WEST, Direction8.SOUTH, Direction8.NORTH_EAST,
                    Direction8.WEST, Direction8.SOUTH_EAST, Direction8.NORTH, Direction8.SOUTH_WEST)
            } else {
                Direction8.entries
            }
            val framesPerDirection = if (turnSequence) 24 else 44
            directions.forEachIndexed { segment, direction ->
                if (!turnSequence) {
                    assertTrue(engine.restorePosition(4.45f, 8.65f, direction, viewportAspectRatio = 16f / 9f))
                }
                repeat(framesPerDirection) { frame ->
                    val moving = if (turnSequence) segment != directions.lastIndex || frame < 14 else frame in 6..30
                    val input = if (moving) direction.unitVector else Vec2(0f, 0f)
                    repeat(3) { engine.step(input.x, input.y, 1f / 60f, viewportAspectRatio = 16f / 9f) }
                    state.value = engine.state
                    composeRule.mainClock.advanceTimeBy(32L)
                    Shadows.shadowOf(composeRule.activity.mainLooper).idle()
                    saveDecorViewFrame(File(out, "frame_%03d.png".format(segment * framesPerDirection + frame)))
                    val rendered = state.value
                    val footX = rendered.playerPosition.x - rendered.animation.frameTravel.x
                    val footY = rendered.playerPosition.y - rendered.animation.frameTravel.y
                    positions.appendLine(
                        "$footX,$footY,${rendered.cameraCenter.x},${rendered.cameraCenter.y}," +
                            "${rendered.animation.mode},${rendered.isFlashlightOn},${direction.name}"
                    )
                }
            }
        }
    }

    private fun captureNewAfterSequence() {
        val outDir = File("/tmp/suna_motion_after_clean").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val world = ExplorationWorldLoader.loadWorldFromAssets(app.assets)
        val scene = world.scenes.getValue(world.startSceneId)
        val engine = ExplorationEngine(scene)
        // Wide unobstructed west hall with door_west_corridor closed; enemy_west_nurse patrols north
        assertTrue(engine.restorePosition(2.4f, 8.6f, Direction8.EAST, viewportAspectRatio = 16f / 9f))

        val baseCombat = CombatEngine(DefaultCombatConfigs.create(), kotlin.random.Random(7L)).state
        val combatState = baseCombat.copy(
            phase = CombatPhase.OUT_OF_COMBAT,
            playerHp = 82,
            playerMaxHp = 100
        )
        val invState = InvestigationState(discoveredEvidenceIds = setOf("doc_test_01"))

        val stateHolder = mutableStateOf(engine.state)
        val resetEpoch = mutableStateOf(1L)

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                ExplorationViewport(
                    initialExplorationState = stateHolder.value,
                    explorationResetEpoch = resetEpoch.value,
                    combat = combatState,
                    investigationState = invState,
                    saveStatusMessage = null,
                    interactionMessage = null,
                    isPaused = true,
                    onStepFrame = { _, _, _, _ -> stateHolder.value },
                    onInteractNearby = { stateHolder.value },
                    onToggleFlashlight = { engine.toggleFlashlight() },
                    onEnemyContact = {},
                    onManualSave = {},
                    onOpenNotebook = {},
                    onOpenAttributes = {},
                    onOpenInventory = {},
                    onReturnToMenu = {}
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(64L)

        val captureFps = 15
        val simStepsPerCapture = 4 // 60 FPS simulation
        val dt = 1f / 60f
        val totalCaptureFrames = 72 // 4.80 seconds continuous motion
        var toggledOff = false
        var toggledBackOn = false

        for (frameIdx in 0 until totalCaptureFrames) {
            val tSec = frameIdx.toFloat() / captureFps.toFloat()
            val (inX, inY) = stickChoreographyAt(tSec)

            if (tSec >= 3.20f && !toggledOff) {
                engine.toggleFlashlight()
                toggledOff = true
            }
            if (tSec >= 4.20f && !toggledBackOn) {
                engine.toggleFlashlight()
                toggledBackOn = true
            }

            repeat(simStepsPerCapture) {
                engine.step(inX, inY, dt, viewportAspectRatio = 16f / 9f)
            }
            assertNull(
                "Capture path must stay clear of combat contact at frame=$frameIdx pos=${engine.state.playerPosition}",
                engine.state.pendingEncounterEnemy
            )
            stateHolder.value = engine.state
            resetEpoch.value = resetEpoch.value + 1L
            composeRule.mainClock.advanceTimeBy(32L)
            Shadows.shadowOf(composeRule.activity.mainLooper).idle()

            saveDecorViewFrame(File(outDir, "frame_%03d.png".format(frameIdx)))
        }

        exportRotoscopeSpriteSheetAndCloseupFrames()
        println("CAPTURED_AFTER_CLEAN=$totalCaptureFrames dir=${outDir.absolutePath}")
    }

    /**
     * Exact pre-redesign baseline on the identical corridor & joystick choreography:
     * uniform 4.8 u/s constant linear glide, instant start/stop/turn snaps,
     * fixed non-lookahead camera, always-on flashlight, and legacy 3-circle geometric figure.
     */
    private fun captureLegacyBeforeSequence() {
        val outDir = File("/tmp/suna_motion_before_clean").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val world = ExplorationWorldLoader.loadWorldFromAssets(app.assets)
        val scene = world.scenes.getValue(world.startSceneId)
        val engine = ExplorationEngine(scene)
        assertTrue(engine.restorePosition(2.4f, 8.6f, Direction8.EAST, viewportAspectRatio = 16f / 9f))

        val blockers = buildList {
            scene.obstacles.forEach { add(it.rect) }
            scene.interactables.filter { it.blocksWhenClosed && !it.startsOpen }.forEach { add(it.rect) }
        }

        var legacyPos = Vec2(2.4f, 8.6f)
        var legacyFacing = Direction8.EAST
        var legacyCam = engine.state.cameraCenter
        var legacyWalkPhase = 0f
        var legacyWalking = false

        val stateHolder = mutableStateOf(
            LegacyFrameState(
                baseState = engine.state,
                pos = legacyPos,
                facing = legacyFacing,
                camera = legacyCam,
                walkPhase = legacyWalkPhase,
                isWalking = false
            )
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                LegacyExplorationCanvas(stateHolder.value)
            }
        }
        composeRule.mainClock.advanceTimeBy(64L)

        val captureFps = 15
        val simStepsPerCapture = 4
        val dt = 1f / 60f
        val totalCaptureFrames = 72
        val aspect = 16f / 9f

        for (frameIdx in 0 until totalCaptureFrames) {
            val tSec = frameIdx.toFloat() / captureFps.toFloat()
            val (inX, inY) = stickChoreographyAt(tSec)

            repeat(simStepsPerCapture) {
                val inputDir = Direction8.fromVector(inX, inY, 0.15f)
                if (inputDir != null) {
                    legacyFacing = inputDir
                    legacyWalking = true
                    val speed = scene.playerSpeedUnitsPerSec // old unmodulated 4.8 u/s glide
                    legacyPos = moveLegacyAabb(
                        scene = scene,
                        blockers = blockers,
                        pos = legacyPos,
                        vx = inputDir.unitX * speed,
                        vy = inputDir.unitY * speed,
                        dt = dt
                    )
                    legacyWalkPhase += dt * 7.5f
                } else {
                    legacyWalking = false
                    legacyWalkPhase = 0f
                }
                // Old instant center-follow camera without look-ahead
                val alpha = (1f - exp(-scene.cameraFollowSpeed * dt)).coerceIn(0f, 1f)
                legacyCam = clampLegacyCam(
                    scene,
                    Vec2(
                        legacyCam.x + (legacyPos.x - legacyCam.x) * alpha,
                        legacyCam.y + (legacyPos.y - legacyCam.y) * alpha
                    ),
                    aspect
                )
            }

            // Use ExplorationState with player hidden off-screen for shared corridor/walls/lighting,
            // then draw the exact legacy 3-circle figure at legacyPos with constant beam
            val sharedState = engine.state.copy(
                playerPosition = legacyPos,
                facing = legacyFacing,
                cameraCenter = legacyCam,
                isFlashlightOn = true,
                flashlightIntensity = 1f
            )
            stateHolder.value = LegacyFrameState(
                baseState = sharedState,
                pos = legacyPos,
                facing = legacyFacing,
                camera = legacyCam,
                walkPhase = legacyWalkPhase,
                isWalking = legacyWalking
            )
            composeRule.mainClock.advanceTimeBy(32L)
            Shadows.shadowOf(composeRule.activity.mainLooper).idle()

            saveDecorViewFrame(File(outDir, "frame_%03d.png".format(frameIdx)))
        }

        println("CAPTURED_BEFORE_CLEAN=$totalCaptureFrames dir=${outDir.absolutePath}")
    }

    private fun saveDecorViewFrame(file: File) {
        val rootView = composeRule.activity.window.decorView.findViewById<android.view.View>(android.R.id.content)
        val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        composeRule.runOnUiThread {
            rootView.draw(canvas)
        }
        FileOutputStream(file).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
        }
        bitmap.recycle()
    }

    private data class LegacyFrameState(
        val baseState: com.example.exploration.model.ExplorationState,
        val pos: Vec2,
        val facing: Direction8,
        val camera: Vec2,
        val walkPhase: Float,
        val isWalking: Boolean
    )

    @Composable
    private fun LegacyExplorationCanvas(frame: LegacyFrameState) {
        val atlas = ImageBitmap.imageResource(R.drawable.suna_exploration_directions)
        val lateralAtlas = ImageBitmap.imageResource(R.drawable.suna_exploration_lateral)
        val pivotAtlas = ImageBitmap.imageResource(R.drawable.suna_exploration_pivots)
        Box(modifier = Modifier.fillMaxSize()) {
            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                // Render identical floor/walls/interactables/lighting but temporarily park the new sprite off-view
                val scene = frame.baseState.scene
                val offscreenPlayerState = frame.baseState.copy(
                    playerPosition = Vec2(-10f, -10f),
                    isFlashlightOn = false,
                    flashlightIntensity = 0f
                )
                renderExplorationWorld(
                    state = offscreenPlayerState, sunaAtlas = atlas,
                    sunaLateralAtlas = lateralAtlas, sunaPivotAtlas = pivotAtlas
                )

                val pixelsPerTile = size.height / scene.cameraVisibleTilesY.coerceAtLeast(4f)
                val sx = size.width * 0.5f + (frame.pos.x - frame.camera.x) * pixelsPerTile
                val sy = size.height * 0.5f + (frame.pos.y - frame.camera.y) * pixelsPerTile

                // Soft legacy always-on flashlight glow cone
                val beamAngle = kotlin.math.atan2(frame.facing.unitY, frame.facing.unitX)
                val beamEndX = sx + cos(beamAngle) * pixelsPerTile * 4.4f
                val beamEndY = sy + sin(beamAngle) * pixelsPerTile * 4.4f
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to ComposeColor(0x55FFF0C8),
                        0.65f to ComposeColor(0x22E8C472),
                        1f to ComposeColor.Transparent,
                        center = Offset((sx + beamEndX) * 0.5f, (sy + beamEndY) * 0.5f),
                        radius = pixelsPerTile * 3.1f
                    ),
                    radius = pixelsPerTile * 3.1f,
                    center = Offset((sx + beamEndX) * 0.5f, (sy + beamEndY) * 0.5f)
                )

                // Exact legacy provisional 3-circle geometric character
                drawLegacyProvisionalSuna(
                    centerX = sx,
                    centerY = sy,
                    facing = frame.facing,
                    walkPhase = frame.walkPhase,
                    isWalking = frame.isWalking,
                    pixelsPerTile = pixelsPerTile
                )
            }
        }
    }

    private fun DrawScope.drawLegacyProvisionalSuna(
        centerX: Float,
        centerY: Float,
        facing: Direction8,
        walkPhase: Float,
        isWalking: Boolean,
        pixelsPerTile: Float
    ) {
        val r = pixelsPerTile * 0.34f
        val stride = if (isWalking) sin(walkPhase) * r * 0.34f else 0f
        val bobY = if (isWalking) kotlin.math.abs(cos(walkPhase)) * r * 0.08f else 0f
        val fx = facing.unitX
        val fy = facing.unitY
        val rx = -fy
        val ry = fx

        // Flat oval shadow
        drawOval(
            color = ComposeColor(0x88000000),
            topLeft = Offset(centerX - r * 0.92f, centerY + r * 0.25f),
            size = Size(r * 1.84f, r * 0.85f)
        )
        // Two simple oscillating circle boots
        drawCircle(
            color = ComposeColor(0xFF100F0F),
            radius = r * 0.24f,
            center = Offset(centerX + rx * r * 0.32f + fx * stride, centerY + r * 0.42f + fy * stride)
        )
        drawCircle(
            color = ComposeColor(0xFF100F0F),
            radius = r * 0.24f,
            center = Offset(centerX - rx * r * 0.32f - fx * stride, centerY + r * 0.42f - fy * stride)
        )
        // Geometric trenchcoat torso circle
        drawCircle(
            color = ComposeColor(0xFF4D3E32),
            radius = r * 0.86f,
            center = Offset(centerX, centerY - bobY)
        )
        drawCircle(
            color = ComposeColor(0xFF8A7662),
            radius = r * 0.86f,
            center = Offset(centerX, centerY - bobY),
            style = Stroke(width = 1.6f)
        )
        // Geometric head circle + tiny face dot
        drawCircle(
            color = ComposeColor(0xFF1A1614),
            radius = r * 0.56f,
            center = Offset(centerX + fx * r * 0.14f, centerY - r * 0.28f - bobY)
        )
        drawCircle(
            color = ComposeColor(0xFFE0C5A7),
            radius = r * 0.26f,
            center = Offset(centerX + fx * r * 0.38f, centerY - r * 0.24f + fy * r * 0.18f - bobY)
        )
        // Static flashlight dot
        drawCircle(
            color = ComposeColor(0xFFFFF2C6),
            radius = r * 0.17f,
            center = Offset(centerX + fx * r * 0.86f + rx * r * 0.34f, centerY + fy * r * 0.86f + ry * r * 0.34f - bobY)
        )
    }

    private fun moveLegacyAabb(
        scene: ExplorationSceneConfig,
        blockers: List<WorldRect>,
        pos: Vec2,
        vx: Float,
        vy: Float,
        dt: Float
    ): Vec2 {
        val hw = scene.playerColliderHalfWidth
        val hh = scene.playerColliderHalfHeight
        var nx = (pos.x + vx * dt).coerceIn(hw, scene.worldWidth - hw)
        if (vx != 0f) {
            var box = WorldRect.fromCenter(nx, pos.y, hw, hh)
            for (b in blockers) {
                if (box.overlaps(b)) {
                    nx = if (vx > 0f) min(nx, b.left - hw - 0.001f) else max(nx, b.right + hw + 0.001f)
                    box = WorldRect.fromCenter(nx, pos.y, hw, hh)
                }
            }
        }
        var ny = (pos.y + vy * dt).coerceIn(hh, scene.worldHeight - hh)
        if (vy != 0f) {
            var box = WorldRect.fromCenter(nx, ny, hw, hh)
            for (b in blockers) {
                if (box.overlaps(b)) {
                    ny = if (vy > 0f) min(ny, b.top - hh - 0.001f) else max(ny, b.bottom + hh + 0.001f)
                    box = WorldRect.fromCenter(nx, ny, hw, hh)
                }
            }
        }
        return Vec2(nx, ny)
    }

    private fun clampLegacyCam(scene: ExplorationSceneConfig, desired: Vec2, aspect: Float): Vec2 {
        val halfH = scene.cameraVisibleTilesY * 0.5f
        val halfW = halfH * aspect
        return Vec2(
            x = desired.x.coerceIn(halfW, scene.worldWidth - halfW),
            y = desired.y.coerceIn(halfH, scene.worldHeight - halfH)
        )
    }

    private fun exportRotoscopeSpriteSheetAndCloseupFrames() {
        val scale = 4
        val cell = SunaRotoscopeSpriteBank.SPRITE_PX * scale // 176px per cell
        val pad = 12
        val labelH = 26

        val rows: List<Triple<String, MovementAnimMode, Pair<Direction8, Boolean>>> = listOf(
            Triple("IDLE (6f · E · LINTERNA ON)", MovementAnimMode.IDLE, Direction8.EAST to true),
            Triple("START_WALK (4f · E)", MovementAnimMode.START_WALK, Direction8.EAST to true),
            Triple("WALK CAUTELOSO (8f · SE)", MovementAnimMode.WALK, Direction8.SOUTH_EAST to true),
            Triple("TURN PIVOTE (4f · SE -> NO)", MovementAnimMode.TURN, Direction8.NORTH_WEST to true),
            Triple("STOP_WALK (4f · E) + SIGILO LINTERNA OFF (S / E / N / O)", MovementAnimMode.STOP_WALK, Direction8.EAST to true)
        )

        val maxCols = 8
        val sheetW = pad + maxCols * (cell + pad)
        val sheetH = pad + rows.size * (cell + labelH + pad)
        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#0B0D0E"))

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D9C5A0")
            textSize = 18f
            isFakeBoldText = true
        }
        val cellBg = Paint().apply {
            color = Color.parseColor("#171C19")
        }
        val floorLine = Paint().apply {
            color = Color.parseColor("#334039")
            strokeWidth = 2f
        }
        val nearestPaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }

        rows.forEachIndexed { rowIdx, (title, mode, dirAndLamp) ->
            val yTop = pad + rowIdx * (cell + labelH + pad)
            canvas.drawText(title, pad.toFloat(), (yTop + 18).toFloat(), labelPaint)
            val frameCount = SunaRotoscopeSpriteBank.frameCountFor(mode)
            val prevDir = if (mode == MovementAnimMode.TURN) Direction8.SOUTH_EAST else dirAndLamp.first
            for (f in 0 until frameCount) {
                val xLeft = pad + f * (cell + pad)
                val yCell = yTop + labelH
                canvas.drawRect(xLeft.toFloat(), yCell.toFloat(), (xLeft + cell).toFloat(), (yCell + cell).toFloat(), cellBg)
                val groundY = yCell + (34f / 44f) * cell
                canvas.drawLine(xLeft.toFloat(), groundY, (xLeft + cell).toFloat(), groundY, floorLine)
                val sprite = SunaRotoscopeSpriteBank.getSprite(mode, dirAndLamp.first, f, dirAndLamp.second, prevDir).asAndroidBitmap()
                canvas.drawBitmap(sprite, Rect(0, 0, sprite.width, sprite.height), Rect(xLeft, yCell, xLeft + cell, yCell + cell), nearestPaint)
            }
            if (rowIdx == 4) {
                val sneakDirs = listOf(Direction8.SOUTH, Direction8.EAST, Direction8.NORTH, Direction8.WEST)
                sneakDirs.forEachIndexed { idx, sDir ->
                    val col = 4 + idx
                    val xLeft = pad + col * (cell + pad)
                    val yCell = yTop + labelH
                    canvas.drawRect(xLeft.toFloat(), yCell.toFloat(), (xLeft + cell).toFloat(), (yCell + cell).toFloat(), cellBg)
                    val groundY = yCell + (34f / 44f) * cell
                    canvas.drawLine(xLeft.toFloat(), groundY, (xLeft + cell).toFloat(), groundY, floorLine)
                    val sprite = SunaRotoscopeSpriteBank.getSprite(MovementAnimMode.WALK, sDir, idx * 2, flashlightOn = false).asAndroidBitmap()
                    canvas.drawBitmap(sprite, Rect(0, 0, sprite.width, sprite.height), Rect(xLeft, yCell, xLeft + cell, yCell + cell), nearestPaint)
                }
            }
        }

        val sheetFile = File(artifactDir, "suna_rotoscope_sprite_sheet.png")
        FileOutputStream(sheetFile).use { fos ->
            sheet.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        sheet.recycle()

        // Export crisp 6x zoomed animated closeup frames showing full rotoscoped anatomy in motion
        val closeDir = File("/tmp/suna_motion_closeup").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val closeScale = 6
        val closeW = 380
        val closeH = 340
        val spriteDrawSize = SunaRotoscopeSpriteBank.SPRITE_PX * closeScale // 264px

        data class CloseStep(val label: String, val mode: MovementAnimMode, val dir: Direction8, val frame: Int, val lampOn: Boolean, val prevDir: Direction8 = dir)
        val seq = buildList {
            for (f in 0 until 6) add(CloseStep("IDLE · RESPIRACIÓN CAUTELOSA (${f + 1}/6)", MovementAnimMode.IDLE, Direction8.SOUTH_EAST, f, true))
            for (f in 0 until 4) add(CloseStep("START_WALK · ANTICIPACIÓN (${f + 1}/4)", MovementAnimMode.START_WALK, Direction8.EAST, f, true))
            repeat(2) {
                for (f in 0 until 8) add(CloseStep("WALK · PASO ROTOSCOPIADO (${f + 1}/8)", MovementAnimMode.WALK, Direction8.EAST, f, true))
            }
            for (f in 0 until 4) add(CloseStep("TURN · PIVOTE CABEZA/TORSO (${f + 1}/4)", MovementAnimMode.TURN, Direction8.WEST, f, true, Direction8.EAST))
            for (f in 0 until 8) add(CloseStep("WALK · MARCHA OESTE (${f + 1}/8)", MovementAnimMode.WALK, Direction8.WEST, f, true))
            for (f in 0 until 4) add(CloseStep("STOP_WALK · FRENADO CON PESO (${f + 1}/4)", MovementAnimMode.STOP_WALK, Direction8.WEST, f, true))
            for (f in 0 until 8) add(CloseStep("SIGILO · LINTERNA APAGADA (${f + 1}/8)", MovementAnimMode.WALK, Direction8.SOUTH_EAST, f, false))
        }

        val closeTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8C472")
            textSize = 15f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val floorGridPaint = Paint().apply {
            color = Color.parseColor("#222B26")
            strokeWidth = 2f
        }
        var scrollOffsetX = 0f
        seq.forEachIndexed { idx, step ->
            val bmp = Bitmap.createBitmap(closeW, closeH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(if (step.lampOn) Color.parseColor("#111614") else Color.parseColor("#07090B"))

            val stepShift = when (step.mode) {
                MovementAnimMode.WALK -> if (step.frame % 4 == 1) 10f else if (step.frame % 4 == 0) 13f else 18f
                MovementAnimMode.START_WALK -> step.frame * 5f
                MovementAnimMode.STOP_WALK -> (3 - step.frame) * 4f
                else -> 0f
            }
            scrollOffsetX += if (step.dir == Direction8.WEST) stepShift else -stepShift
            val tileW = 64f
            val baseX = ((scrollOffsetX % tileW) + tileW) % tileW
            val groundY = 266f
            c.drawLine(0f, groundY, closeW.toFloat(), groundY, floorLine)
            var gx = baseX - tileW
            while (gx < closeW + tileW) {
                c.drawLine(gx, groundY, gx - 24f, closeH.toFloat(), floorGridPaint)
                gx += tileW
            }

            val sprite = SunaRotoscopeSpriteBank.getSprite(step.mode, step.dir, step.frame, step.lampOn, step.prevDir).asAndroidBitmap()
            val left = (closeW - spriteDrawSize) / 2
            val top = (groundY - (34f / 44f) * spriteDrawSize).toInt()
            c.drawBitmap(sprite, Rect(0, 0, sprite.width, sprite.height), Rect(left, top, left + spriteDrawSize, top + spriteDrawSize), nearestPaint)
            c.drawText(step.label, closeW / 2f, 28f, closeTitlePaint)

            FileOutputStream(File(closeDir, "frame_%03d.png".format(idx))).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 92, fos)
            }
            bmp.recycle()
        }
    }
}
