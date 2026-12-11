package com.example.ui.exploration

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.combat.model.EnemyArchetype
import com.example.combat.model.WeaponId
import com.example.exploration.model.Direction8
import com.example.exploration.model.EnemyAiBehaviorState
import com.example.exploration.model.ExplorationEnemyRuntime
import com.example.exploration.model.ExplorationState
import com.example.exploration.model.InteractableType
import com.example.exploration.model.MovementAnimMode
import com.example.exploration.model.ObstacleKind
import com.example.exploration.model.SceneInteractable
import com.example.exploration.model.WorldRect
import com.example.ui.theme.ChiaroscuroAbyss
import com.example.ui.theme.ChiaroscuroTungstenCore
import com.example.ui.theme.ChiaroscuroTungstenSpill
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Separated graphical representation layer for the 2D top-down exploration engine.
 * Implements Suna Detective's global chiaroscuro lighting direction:
 * - Dominant oppressive darkness across unexplored/unlit spaces.
 * - Real-time 2D wall/door-occluded tungsten flashlight raycasting from Suna.
 * - Soft localized personal awareness halo and eerie penumbra threat emergence.
 * Zero simulation logic; reads immutable ExplorationState exclusively.
 */
object ExplorationRenderer {

    // Damp institutional slate-olive floor slabs (designed to come alive under Suna's tungsten cone)
    private val VoidColor = ChiaroscuroAbyss
    private val FloorSlabs = arrayOf(
        Color(0xFF1A201D),
        Color(0xFF1D2420),
        Color(0xFF181D1A),
        Color(0xFF1F2622)
    )
    private val FloorMortarSeam = Color(0x28323D37)

    // Architectural walls & grounded hospital cabinetry
    private val CastShadowColor = Color(0xB3020304)
    private val WallBodyColor = Color(0xFF202623)
    private val WallTopCapColor = Color(0xFF2C342F)
    private val WallLowerSkirtColor = Color(0xFF101412)
    private val WallEdgeLine = Color(0xFF39433D)
    private val WallDarkCapHint = Color(0x343B4640)

    private val FixtureBodyColor = Color(0xFF2B2723)
    private val FixtureTopColor = Color(0xFF39332D)
    private val FixtureSeamColor = Color(0xFF4A423A)
    private val FixtureRimColor = Color(0xFF564D43)

    // Suna Detective palette (warm focal anchor under her own lamp bounce)
    private val CoatDark = Color(0xFF2F2620)
    private val CoatMid = Color(0xFF594A3D)
    private val CoatCollar = Color(0xFF8A7662)
    private val SkinTone = Color(0xFFE0C5A7)
    private val HairDark = Color(0xFF141110)
    private val BootDark = Color(0xFF100F0F)
    private val LampCore = ChiaroscuroTungstenCore

    // Muted forensic interactable palette (calibrated for chiaroscuro beam reveal)
    private val DoorTimberFill = Color(0xFF423429)
    private val DoorTimberInset = Color(0xFF30251D)
    private val DoorBrassTrim = Color(0xFFA3824F)
    private val DoorOpenThreshold = Color(0xFF2E3833)
    private val AmmoTinBody = Color(0xFF222725)
    private val AmmoTinRim = Color(0xFF5E6560)
    private val AmmoPistolBand = Color(0xFFC29246)
    private val AmmoShotgunBand = Color(0xFFA63438)
    private val JokerCaseFill = Color(0xFF241D2A)
    private val JokerCaseGold = Color(0xFFD9AA58)
    private val MedEnamelFill = Color(0xFFC2BDB0)
    private val MedEnamelRim = Color(0xFF505652)
    private val MedCrossOlive = Color(0xFF4F875D)
    private val WeaponCaseFill = Color(0xFF23282A)
    private val WeaponCaseRim = Color(0xFF7B8587)
    private val WeaponStockWood = Color(0xFF7D5F43)
    private val TargetOchre = Color(0xFFE8BC6A)

    private val InspectBaseFill = Color(0xFF1B2322)
    private val InspectAccentMuted = Color(0xFF8FB0A8)
    private val EvidencePaperFill = Color(0xFFD6CDB8)
    private val EvidencePaperBorder = Color(0xFF5A5043)
    private val EvidenceInk = Color(0xFF3A332A)
    private val KeyBrass = Color(0xFFD4A04E)
    private val KeyBrassHighlight = Color(0xFFF0C878)
    private val PuzzleFill = Color(0xFF1C2225)
    private val PuzzleAccentMuted = Color(0xFF72A69A)
    private val PuzzleSolvedMuted = Color(0xFF63A875)
    private val LockVermilion = Color(0xFFB82A32)
    private val BonePip = Color(0xFFD8D1C2)

    // Muted unsettling hospital enemy tones
    private val NurseScrubs = Color(0xFF9EA8A1)
    private val NurseScrubsDark = Color(0xFF55605A)
    private val PatientCanvas = Color(0xFFB0A692)
    private val PatientStraps = Color(0xFF43342B)
    private val SurgeonApron = Color(0xFF241C1F)
    private val SurgeonMask = Color(0xFFD9D2C4)
    private val BladeSteel = Color(0xFFE0E7EB)
    private val SilhouetteRim = Color(0xFF121514)
    private val AlertOchre = Color(0xFFDCA44B)
    private val ChaseVermilion = Color(0xFFC43038)

    private const val BEAM_RAY_COUNT = 44
    private const val BEAM_MAX_TILES = 6.0f
    private const val HOT_CORE_HALF_ANGLE_RAD = 0.34f // ~19.5 degrees tight tungsten hot-spot
    private const val MID_BEAM_HALF_ANGLE_RAD = 0.58f // ~33.2 degrees natural mid feather
    private const val MID_BEAM_MAX_TILES = 5.1f
    private const val WIDE_SPILL_HALF_ANGLE_RAD = 0.88f // ~50.4 degrees soft outer penumbra spill
    private const val WIDE_SPILL_MAX_TILES = 3.8f

    fun DrawScope.renderExplorationWorld(
        state: ExplorationState,
        unlockedDoorIds: Set<String> = emptySet(),
        solvedPuzzleIds: Set<String> = emptySet()
    ) {
        val scene = state.scene
        if (size.width <= 0f || size.height <= 0f) return

        val pixelsPerTile = size.height / scene.cameraVisibleTilesY.coerceAtLeast(4f)
        val halfScreenW = size.width * 0.5f
        val halfScreenH = size.height * 0.5f
        val camX = state.cameraCenter.x
        val camY = state.cameraCenter.y

        fun toScreenX(worldX: Float): Float = halfScreenW + (worldX - camX) * pixelsPerTile
        fun toScreenY(worldY: Float): Float = halfScreenH + (worldY - camY) * pixelsPerTile

        // 1. Deep obsidian void outside room architecture
        drawRect(color = VoidColor, size = size)

        // 2. Damp hospital terrazzo slabs (culled to viewport)
        val visibleHalfWorldW = halfScreenW / pixelsPerTile
        val visibleHalfWorldH = halfScreenH / pixelsPerTile
        val tileStep = scene.tileSizeWorld.coerceAtLeast(0.5f)
        val minTileX = max(0, floor((camX - visibleHalfWorldW) / tileStep).toInt())
        val maxTileX = min(ceil(scene.worldWidth / tileStep).toInt() - 1, ceil((camX + visibleHalfWorldW) / tileStep).toInt())
        val minTileY = max(0, floor((camY - visibleHalfWorldH) / tileStep).toInt())
        val maxTileY = min(ceil(scene.worldHeight / tileStep).toInt() - 1, ceil((camY + visibleHalfWorldH) / tileStep).toInt())

        val tilePx = tileStep * pixelsPerTile
        for (ty in minTileY..maxTileY) {
            val wy = ty * tileStep
            val sy = toScreenY(wy)
            for (tx in minTileX..maxTileX) {
                val wx = tx * tileStep
                val sx = toScreenX(wx)
                var h = tx * 374761393 + ty * 668265263
                h = (h xor (h ushr 13)) * 1274126177
                val slabHash = (h xor (h ushr 16)) and 3
                drawRect(
                    color = FloorSlabs[slabHash],
                    topLeft = Offset(sx, sy),
                    size = Size(tilePx + 0.6f, tilePx + 0.6f)
                )
            }
        }

        // Ultra-faint architectural mortar seams
        val gridTop = toScreenY(minTileY * tileStep)
        val gridBottom = toScreenY((maxTileY + 1) * tileStep)
        val gridLeft = toScreenX(minTileX * tileStep)
        val gridRight = toScreenX((maxTileX + 1) * tileStep)
        for (tx in minTileX..(maxTileX + 1)) {
            val sx = toScreenX(tx * tileStep)
            drawLine(
                color = FloorMortarSeam,
                start = Offset(sx, gridTop),
                end = Offset(sx, gridBottom),
                strokeWidth = 0.85f
            )
        }
        for (ty in minTileY..(maxTileY + 1)) {
            val sy = toScreenY(ty * tileStep)
            drawLine(
                color = FloorMortarSeam,
                start = Offset(gridLeft, sy),
                end = Offset(gridRight, sy),
                strokeWidth = 0.85f
            )
        }

        // 3. Collect viewport bounds + opaque light blockers (walls & closed doors)
        val viewLeft = camX - visibleHalfWorldW - 1f
        val viewRight = camX + visibleHalfWorldW + 1f
        val viewTop = camY - visibleHalfWorldH - 1f
        val viewBottom = camY + visibleHalfWorldH + 1f

        val playerWx = state.playerPosition.x
        val playerWy = state.playerPosition.y
        val playerSx = toScreenX(playerWx)
        val playerSy = toScreenY(playerWy)

        val lightBlockers = ArrayList<WorldRect>(24)
        for (obstacle in scene.obstacles) {
            if (obstacle.kind == ObstacleKind.WALL) {
                val r = obstacle.rect
                if (r.right >= playerWx - BEAM_MAX_TILES - 1f &&
                    r.left <= playerWx + BEAM_MAX_TILES + 1f &&
                    r.bottom >= playerWy - BEAM_MAX_TILES - 1f &&
                    r.top <= playerWy + BEAM_MAX_TILES + 1f
                ) {
                    lightBlockers.add(r)
                }
            }
        }
        for (item in scene.interactables) {
            if (item.type == InteractableType.DOOR && item.blocksWhenClosed && !state.isDoorOpen(item.id)) {
                val r = item.rect
                if (r.right >= playerWx - BEAM_MAX_TILES - 1f &&
                    r.left <= playerWx + BEAM_MAX_TILES + 1f &&
                    r.bottom >= playerWy - BEAM_MAX_TILES - 1f &&
                    r.top <= playerWy + BEAM_MAX_TILES + 1f
                ) {
                    lightBlockers.add(r)
                }
            }
        }

        // 4. Walls and Interior Hospital Fixtures (culled to viewport)
        val shadowOffsetX = pixelsPerTile * 0.11f
        val shadowOffsetY = pixelsPerTile * 0.14f
        val capThickness = pixelsPerTile * 0.14f
        val skirtThickness = pixelsPerTile * 0.12f

        for (obstacle in scene.obstacles) {
            val r = obstacle.rect
            if (r.right < viewLeft || r.left > viewRight || r.bottom < viewTop || r.top > viewBottom) {
                continue
            }
            val sx = toScreenX(r.left)
            val sy = toScreenY(r.top)
            val w = r.width * pixelsPerTile
            val h = r.height * pixelsPerTile

            drawRect(
                color = CastShadowColor,
                topLeft = Offset(sx + shadowOffsetX, sy + shadowOffsetY),
                size = Size(w, h)
            )

            if (obstacle.kind == ObstacleKind.WALL) {
                drawRect(color = WallBodyColor, topLeft = Offset(sx, sy), size = Size(w, h))
                drawRect(
                    color = WallTopCapColor,
                    topLeft = Offset(sx, sy),
                    size = Size(w, min(capThickness, h * 0.35f))
                )
                val skirtH = min(skirtThickness, h * 0.25f)
                drawRect(
                    color = WallLowerSkirtColor,
                    topLeft = Offset(sx, sy + h - skirtH),
                    size = Size(w, skirtH)
                )
                drawRect(
                    color = WallEdgeLine,
                    topLeft = Offset(sx, sy),
                    size = Size(w, h),
                    style = Stroke(width = 1.0f)
                )
            } else {
                drawRoundRect(
                    color = FixtureBodyColor,
                    topLeft = Offset(sx, sy),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(3f, 3f)
                )
                val inset = min(w, h) * 0.10f
                val innerW = (w - inset * 2f).coerceAtLeast(2f)
                val innerH = (h - inset * 2f).coerceAtLeast(2f)
                drawRoundRect(
                    color = FixtureTopColor,
                    topLeft = Offset(sx + inset, sy + inset * 0.75f),
                    size = Size(innerW, innerH),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                if (w >= h) {
                    val midX = sx + w * 0.5f
                    drawLine(
                        color = FixtureSeamColor,
                        start = Offset(midX, sy + inset),
                        end = Offset(midX, sy + h - inset),
                        strokeWidth = 1.0f
                    )
                } else {
                    val midY = sy + h * 0.5f
                    drawLine(
                        color = FixtureSeamColor,
                        start = Offset(sx + inset, midY),
                        end = Offset(sx + w - inset, midY),
                        strokeWidth = 1.0f
                    )
                }
                drawRoundRect(
                    color = FixtureRimColor,
                    topLeft = Offset(sx, sy),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = Stroke(width = 1.0f)
                )
            }
        }

        // 4B. Interactive World Objects
        val nearbyId = state.nearbyInteractable?.interactable?.id
        var targetedScreenBounds: Rect? = null
        for (item in scene.interactables) {
            val isReusable = item.type == InteractableType.DOOR ||
                item.type == InteractableType.INSPECT_POINT ||
                item.type == InteractableType.PUZZLE_TERMINAL ||
                item.type == InteractableType.SCENE_TRANSITION
            if (!isReusable && state.isInteractableCollected(item.id)) continue
            val r = item.rect
            if (r.right < viewLeft || r.left > viewRight || r.bottom < viewTop || r.top > viewBottom) {
                continue
            }
            val sx = toScreenX(r.left)
            val sy = toScreenY(r.top)
            val w = r.width * pixelsPerTile
            val h = r.height * pixelsPerTile
            val isTargeted = item.id == nearbyId
            if (isTargeted) {
                targetedScreenBounds = Rect(sx, sy, sx + w, sy + h)
            }
            val isDoorLocked = (item.type == InteractableType.DOOR || item.type == InteractableType.SCENE_TRANSITION) &&
                (item.requiredKeyId != null || item.unlockCondition != null) &&
                item.id !in unlockedDoorIds
            val isPuzzleSolved = item.puzzleId != null && item.puzzleId in solvedPuzzleIds

            drawInteractable(
                item = item,
                sx = sx,
                sy = sy,
                w = w,
                h = h,
                isDoorOpen = state.isDoorOpen(item.id),
                isDoorLocked = isDoorLocked,
                isPuzzleSolved = isPuzzleSolved
            )
        }

        // 4C. Roaming Enemies (emerge terrifyingly when caught by Suna's beam or lurking in penumbra)
        for (enemy in state.activeEnemies) {
            val ex = enemy.position.x
            val ey = enemy.position.y
            val pad = enemy.config.detectionRadius.coerceAtLeast(1.2f)
            if (ex + pad < viewLeft || ex - pad > viewRight || ey + pad < viewTop || ey - pad > viewBottom) {
                continue
            }
            drawProvisionalEnemy(
                enemy = enemy,
                center = Offset(toScreenX(ex), toScreenY(ey)),
                pixelsPerTile = pixelsPerTile
            )
        }

        // 5. Top-Down Suna Detective Character — Frame-by-frame rotoscoped 44x44 feline detective sprite
        val sunaSprite = SunaRotoscopeSpriteBank.getSprite(
            mode = state.animation.mode,
            direction = state.facing,
            frameIndex = state.animation.frameIndex,
            flashlightOn = state.isFlashlightOn,
            previousDirection = state.animation.previousDirection
        )
        val spriteSizePx = (pixelsPerTile * 1.54f).roundToInt().coerceAtLeast(44)
        // Feet ground anchor inside 44x44 pixel canvas sits at (22, 34) -> (0.50, 0.773)
        val spriteLeft = (playerSx - spriteSizePx * 0.50f).roundToInt()
        val spriteTop = (playerSy - spriteSizePx * 0.773f).roundToInt()
        drawImage(
            image = sunaSprite,
            dstOffset = IntOffset(spriteLeft, spriteTop),
            dstSize = IntSize(spriteSizePx, spriteSizePx),
            filterQuality = FilterQuality.None
        )

        // 6. CHIAROSCURO LIGHTING LAYER — Dominant darkness carved by Suna's manual ray-occluded flashlight
        val lampPower = state.flashlightIntensity.coerceIn(0f, 1f)
        val beamAngle = computeSweptBeamAngle(
            mode = state.animation.mode,
            frameIndex = state.animation.frameIndex,
            previousFacing = state.animation.previousDirection,
            facing = state.facing
        )
        val beamDirX = cos(beamAngle)
        val beamDirY = sin(beamAngle)
        val beamRightX = -beamDirY
        val beamRightY = beamDirX

        // Origin aligns with Suna's right-hand flashlight tip
        val lampWorldX = playerWx + beamDirX * 0.24f + beamRightX * 0.12f
        val lampWorldY = playerWy + beamDirY * 0.24f + beamRightY * 0.12f
        val lampScreen = Offset(toScreenX(lampWorldX), toScreenY(lampWorldY))

        val hotCorePath = if (lampPower > 0.02f) {
            buildOccludedBeamPath(
                originWx = lampWorldX,
                originWy = lampWorldY,
                centerAngleRad = beamAngle,
                halfSpreadRad = HOT_CORE_HALF_ANGLE_RAD,
                maxTiles = BEAM_MAX_TILES,
                rayCount = 34,
                blockers = lightBlockers,
                toScreenX = ::toScreenX,
                toScreenY = ::toScreenY
            )
        } else {
            null
        }

        val midBeamPath = if (lampPower > 0.02f) {
            buildOccludedBeamPath(
                originWx = lampWorldX,
                originWy = lampWorldY,
                centerAngleRad = beamAngle,
                halfSpreadRad = MID_BEAM_HALF_ANGLE_RAD,
                maxTiles = MID_BEAM_MAX_TILES,
                rayCount = BEAM_RAY_COUNT,
                blockers = lightBlockers,
                toScreenX = ::toScreenX,
                toScreenY = ::toScreenY
            )
        } else {
            null
        }

        val wideSpillPath = if (lampPower > 0.02f) {
            buildOccludedBeamPath(
                originWx = lampWorldX,
                originWy = lampWorldY,
                centerAngleRad = beamAngle,
                halfSpreadRad = WIDE_SPILL_HALF_ANGLE_RAD,
                maxTiles = WIDE_SPILL_MAX_TILES,
                rayCount = 36,
                blockers = lightBlockers,
                toScreenX = ::toScreenX,
                toScreenY = ::toScreenY
            )
        } else {
            null
        }

        val layerBounds = Rect(0f, 0f, size.width, size.height)
        drawIntoCanvas { canvas ->
            val layerPaint = Paint()
            canvas.saveLayer(layerBounds, layerPaint)

            // Dominant oppressive darkness blanket: ~86% when lamp ON, deepens to ~93.5% claustrophobic dark when OFF
            val ambientDarkAlpha = (0.935f - 0.073f * lampPower).coerceIn(0.84f, 0.95f)
            drawRect(color = Color(0xFF020304).copy(alpha = ambientDarkAlpha), size = size)

            if (lampPower > 0.02f && wideSpillPath != null && midBeamPath != null && hotCorePath != null) {
                // 1) Wide outer penumbra feather (soft lateral transition, still cleanly wall/door occluded)
                val wideRadiusPx = WIDE_SPILL_MAX_TILES * pixelsPerTile
                drawPath(
                    path = wideSpillPath,
                    brush = Brush.radialGradient(
                        0.0f to Color.White.copy(alpha = 0.30f * lampPower),
                        0.50f to Color.White.copy(alpha = 0.15f * lampPower),
                        1.0f to Color.Transparent,
                        center = lampScreen,
                        radius = wideRadiusPx
                    ),
                    blendMode = BlendMode.DstOut
                )

                // 2) Mid tungsten cone (feathers the lateral gradient smoothly between core and penumbra)
                val midRadiusPx = MID_BEAM_MAX_TILES * pixelsPerTile
                drawPath(
                    path = midBeamPath,
                    brush = Brush.radialGradient(
                        0.0f to Color.White.copy(alpha = 0.59f * lampPower),
                        0.52f to Color.White.copy(alpha = 0.36f * lampPower),
                        0.85f to Color.White.copy(alpha = 0.11f * lampPower),
                        1.0f to Color.Transparent,
                        center = lampScreen,
                        radius = midRadiusPx
                    ),
                    blendMode = BlendMode.DstOut
                )

                // 3) Hot focused survival tungsten core (sharp wall/door contact, organic distance fade)
                val coreRadiusPx = BEAM_MAX_TILES * pixelsPerTile
                drawPath(
                    path = hotCorePath,
                    brush = Brush.radialGradient(
                        0.0f to Color.White.copy(alpha = 0.98f * lampPower),
                        0.46f to Color.White.copy(alpha = 0.86f * lampPower),
                        0.78f to Color.White.copy(alpha = 0.28f * lampPower),
                        1.0f to Color.Transparent,
                        center = lampScreen,
                        radius = coreRadiusPx
                    ),
                    blendMode = BlendMode.DstOut
                )
            }

            // Personal close-range awareness pool around Suna:
            // Warm grounded bounce when lamp ON; shrinks to a tense dim dark-adapted silhouette when lamp OFF
            val personalRadiusPx = (1.52f + 0.78f * lampPower) * pixelsPerTile
            val personalCoreAlpha = 0.62f + 0.31f * lampPower
            val personalMidAlpha = 0.26f + 0.30f * lampPower
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to Color.White.copy(alpha = personalCoreAlpha),
                    0.38f to Color.White.copy(alpha = personalMidAlpha),
                    0.74f to Color.White.copy(alpha = 0.08f + 0.08f * lampPower),
                    1.0f to Color.Transparent,
                    center = Offset(playerSx, playerSy - pixelsPerTile * 0.14f),
                    radius = personalRadiusPx
                ),
                radius = personalRadiusPx,
                center = Offset(playerSx, playerSy - pixelsPerTile * 0.14f),
                blendMode = BlendMode.DstOut
            )

            // Subtle reach light on immediately targeted interactable (dimmer in darkness so stealth remains tense)
            targetedScreenBounds?.let { tb ->
                val targetCenter = tb.center
                val reachR = max(tb.width, tb.height) * 0.92f + pixelsPerTile * (0.24f + 0.16f * lampPower)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.White.copy(alpha = 0.42f + 0.34f * lampPower),
                        0.58f to Color.White.copy(alpha = 0.14f + 0.12f * lampPower),
                        1.0f to Color.Transparent,
                        center = targetCenter,
                        radius = reachR
                    ),
                    radius = reachR,
                    center = targetCenter,
                    blendMode = BlendMode.DstOut
                )
            }

            // Eerie smoky threat-in-penumbra emergence for actively chasing/alerted creatures
            for (enemy in state.activeEnemies) {
                if (enemy.aiState == EnemyAiBehaviorState.CHASE || enemy.aiState == EnemyAiBehaviorState.ALERT) {
                    val ec = Offset(toScreenX(enemy.position.x), toScreenY(enemy.position.y))
                    val threatR = pixelsPerTile * if (enemy.aiState == EnemyAiBehaviorState.CHASE) 1.30f else 0.95f
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to Color(0x6EFFFFFF),
                            0.48f to Color(0x26FFFFFF),
                            1.0f to Color.Transparent,
                            center = ec,
                            radius = threatR
                        ),
                        radius = threatR,
                        center = ec,
                        blendMode = BlendMode.DstOut
                    )
                }
            }

            canvas.restore()
        }

        // 7. Nested soft volumetric tungsten light bloom (only active while flashlight emits light)
        if (lampPower > 0.02f && midBeamPath != null && hotCorePath != null) {
            drawPath(
                path = midBeamPath,
                brush = Brush.radialGradient(
                    0.0f to ChiaroscuroTungstenSpill.copy(alpha = 0.075f * lampPower),
                    0.50f to ChiaroscuroTungstenSpill.copy(alpha = 0.03f * lampPower),
                    0.82f to Color.Transparent,
                    center = lampScreen,
                    radius = MID_BEAM_MAX_TILES * pixelsPerTile
                )
            )
            drawPath(
                path = hotCorePath,
                brush = Brush.radialGradient(
                    0.0f to ChiaroscuroTungstenCore.copy(alpha = 0.14f * lampPower),
                    0.42f to ChiaroscuroTungstenSpill.copy(alpha = 0.055f * lampPower),
                    0.78f to Color.Transparent,
                    center = lampScreen,
                    radius = BEAM_MAX_TILES * pixelsPerTile
                )
            )
        }

        // Whisper-quiet architectural wall silhouettes so nearby walls feel solid even in darkness
        for (obstacle in scene.obstacles) {
            if (obstacle.kind != ObstacleKind.WALL) continue
            val r = obstacle.rect
            if (r.right < viewLeft || r.left > viewRight || r.bottom < viewTop || r.top > viewBottom) {
                continue
            }
            val sx = toScreenX(r.left)
            val sy = toScreenY(r.top)
            val w = r.width * pixelsPerTile
            val h = r.height * pixelsPerTile
            drawRect(
                color = WallDarkCapHint,
                topLeft = Offset(sx, sy),
                size = Size(w, h),
                style = Stroke(width = 0.9f)
            )
        }

        // 8. Crisp surgical targeting brackets drawn ABOVE darkness for tactile responsiveness
        targetedScreenBounds?.let { tb ->
            val pad = 4.5f
            val corner = min(tb.width, tb.height).coerceAtLeast(14f) * 0.28f
            val l = tb.left - pad
            val t = tb.top - pad
            val r = tb.right + pad
            val b = tb.bottom + pad
            val sw = 1.5f
            drawLine(TargetOchre, Offset(l, t), Offset(l + corner, t), sw)
            drawLine(TargetOchre, Offset(l, t), Offset(l, t + corner), sw)
            drawLine(TargetOchre, Offset(r, t), Offset(r - corner, t), sw)
            drawLine(TargetOchre, Offset(r, t), Offset(r, t + corner), sw)
            drawLine(TargetOchre, Offset(l, b), Offset(l + corner, b), sw)
            drawLine(TargetOchre, Offset(l, b), Offset(l, b - corner), sw)
            drawLine(TargetOchre, Offset(r, b), Offset(r - corner, b), sw)
            drawLine(TargetOchre, Offset(r, b), Offset(r, b - corner), sw)
        }

        // Minimalist crimson/ochre alert diamond above actively chasing enemies even in penumbra
        for (enemy in state.activeEnemies) {
            if (enemy.aiState == EnemyAiBehaviorState.ALERT || enemy.aiState == EnemyAiBehaviorState.CHASE) {
                val ex = toScreenX(enemy.position.x)
                val ey = toScreenY(enemy.position.y)
                val halfW = enemy.config.colliderHalfWidth * pixelsPerTile
                val badgeColor = if (enemy.aiState == EnemyAiBehaviorState.CHASE) ChaseVermilion else AlertOchre
                val badgeY = ey - halfW * 1.48f
                val r = (halfW * 0.28f).coerceAtLeast(5f)
                val marker = Path().apply {
                    moveTo(ex, badgeY - r)
                    lineTo(ex + r * 0.78f, badgeY)
                    lineTo(ex, badgeY + r)
                    lineTo(ex - r * 0.78f, badgeY)
                    close()
                }
                drawPath(path = marker, color = badgeColor)
                drawPath(path = marker, color = Color(0xCC030405), style = Stroke(1.0f))
            }
        }
    }

    /**
     * Fast scalar 2D ray-AABB beam polygon builder.
     * Casts rays across Suna's directional cone and clips each ray cleanly against opaque walls & closed doors.
     */
    private fun buildOccludedBeamPath(
        originWx: Float,
        originWy: Float,
        centerAngleRad: Float,
        halfSpreadRad: Float,
        maxTiles: Float,
        rayCount: Int,
        blockers: List<WorldRect>,
        toScreenX: (Float) -> Float,
        toScreenY: (Float) -> Float
    ): Path {
        val path = Path()
        path.moveTo(toScreenX(originWx), toScreenY(originWy))
        val step = (halfSpreadRad * 2f) / (rayCount - 1).coerceAtLeast(1)
        for (i in 0 until rayCount) {
            val angle = centerAngleRad - halfSpreadRad + i * step
            val dx = cos(angle)
            val dy = sin(angle)
            var bestT = maxTiles
            for (b in blockers) {
                val hitT = rayIntersectAabb(originWx, originWy, dx, dy, b, bestT)
                if (hitT < bestT) {
                    // Extend tiny sliver (0.14 tiles) into the struck wall face so the wall surface itself catches light!
                    bestT = min(maxTiles, hitT + 0.14f)
                }
            }
            val hitWx = originWx + dx * bestT
            val hitWy = originWy + dy * bestT
            path.lineTo(toScreenX(hitWx), toScreenY(hitWy))
        }
        path.close()
        return path
    }

    /**
     * Branchless slab-method ray vs AABB intersection returning entry distance in [0, maxDist], or maxDist if missed.
     */
    private fun rayIntersectAabb(
        ox: Float,
        oy: Float,
        dx: Float,
        dy: Float,
        rect: WorldRect,
        maxDist: Float
    ): Float {
        var tMin = 0f
        var tMax = maxDist

        if (kotlin.math.abs(dx) < 1e-6f) {
            if (ox < rect.left || ox > rect.right) return maxDist
        } else {
            val invD = 1f / dx
            var t1 = (rect.left - ox) * invD
            var t2 = (rect.right - ox) * invD
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return maxDist
        }

        if (kotlin.math.abs(dy) < 1e-6f) {
            if (oy < rect.top || oy > rect.bottom) return maxDist
        } else {
            val invD = 1f / dy
            var t1 = (rect.top - oy) * invD
            var t2 = (rect.bottom - oy) * invD
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return maxDist
        }

        return if (tMin >= 0f && tMin < maxDist) tMin else maxDist
    }

    private fun DrawScope.drawInteractable(
        item: SceneInteractable,
        sx: Float,
        sy: Float,
        w: Float,
        h: Float,
        isDoorOpen: Boolean,
        isDoorLocked: Boolean,
        isPuzzleSolved: Boolean
    ) {
        when (item.type) {
            InteractableType.DOOR -> {
                if (isDoorOpen) {
                    drawRect(color = DoorOpenThreshold.copy(alpha = 0.34f), topLeft = Offset(sx, sy), size = Size(w, h))
                    drawRect(color = DoorOpenThreshold, topLeft = Offset(sx, sy), size = Size(w, h), style = Stroke(1.1f))
                    val leafThickness = min(w, h) * 0.34f
                    drawRect(color = DoorTimberFill, topLeft = Offset(sx, sy), size = Size(w, leafThickness))
                    drawRect(color = DoorBrassTrim, topLeft = Offset(sx, sy), size = Size(w, leafThickness), style = Stroke(1.1f))
                } else {
                    drawRect(color = CastShadowColor, topLeft = Offset(sx + 3.5f, sy + 4f), size = Size(w, h))
                    drawRect(color = DoorTimberFill, topLeft = Offset(sx, sy), size = Size(w, h))
                    val inset = min(w, h) * 0.16f
                    drawRect(
                        color = DoorTimberInset,
                        topLeft = Offset(sx + inset, sy + inset),
                        size = Size((w - inset * 2f).coerceAtLeast(2f), (h - inset * 2f).coerceAtLeast(2f))
                    )
                    drawRect(
                        color = if (isDoorLocked) LockVermilion.copy(alpha = 0.90f) else DoorBrassTrim,
                        topLeft = Offset(sx, sy),
                        size = Size(w, h),
                        style = Stroke(width = 1.3f)
                    )
                    drawLine(
                        color = if (isDoorLocked) LockVermilion else DoorBrassTrim,
                        start = Offset(sx + w * 0.28f, sy + h * 0.5f),
                        end = Offset(sx + w * 0.72f, sy + h * 0.5f),
                        strokeWidth = 1.8f,
                        cap = StrokeCap.Round
                    )
                    if (isDoorLocked) {
                        val cx = sx + w * 0.5f
                        val cy = sy + h * 0.5f
                        val lockR = min(w, h).coerceAtLeast(14f) * 0.28f
                        drawCircle(color = Color(0xFF1F0B0D), radius = lockR, center = Offset(cx, cy))
                        drawCircle(color = LockVermilion, radius = lockR, center = Offset(cx, cy), style = Stroke(1.5f))
                        drawCircle(color = KeyBrassHighlight, radius = lockR * 0.30f, center = Offset(cx, cy))
                    }
                }
            }

            InteractableType.AMMO_BOX -> {
                val accent = if (item.weaponId == WeaponId.SHOTGUN) AmmoShotgunBand else AmmoPistolBand
                drawRoundRect(color = CastShadowColor, topLeft = Offset(sx + 2.5f, sy + 3f), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = AmmoTinBody, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRect(color = accent, topLeft = Offset(sx + 2.5f, sy + h * 0.36f), size = Size((w - 5f).coerceAtLeast(2f), h * 0.28f))
                drawRoundRect(color = AmmoTinRim, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f), style = Stroke(1.1f))
            }

            InteractableType.JOKER_BOX -> {
                drawRoundRect(color = CastShadowColor, topLeft = Offset(sx + 2.5f, sy + 3f), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = JokerCaseFill, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = JokerCaseGold.copy(alpha = 0.85f), topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f), style = Stroke(1.2f))
                val cx = sx + w * 0.5f
                val cy = sy + h * 0.5f
                val dx = w * 0.21f
                val dy = h * 0.25f
                val diamond = Path().apply {
                    moveTo(cx, cy - dy)
                    lineTo(cx + dx, cy)
                    lineTo(cx, cy + dy)
                    lineTo(cx - dx, cy)
                    close()
                }
                drawPath(path = diamond, color = JokerCaseGold)
            }

            InteractableType.MEDICAL_SUPPLY -> {
                drawRoundRect(color = CastShadowColor, topLeft = Offset(sx + 2.5f, sy + 3f), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = MedEnamelFill, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = MedEnamelRim, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f), style = Stroke(1.2f))
                val cx = sx + w * 0.5f
                val cy = sy + h * 0.5f
                val arm = min(w, h) * 0.25f
                val strokeW = (min(w, h) * 0.16f).coerceAtLeast(2.6f)
                drawLine(color = MedCrossOlive, start = Offset(cx - arm, cy), end = Offset(cx + arm, cy), strokeWidth = strokeW)
                drawLine(color = MedCrossOlive, start = Offset(cx, cy - arm), end = Offset(cx, cy + arm), strokeWidth = strokeW)
            }

            InteractableType.WEAPON_PICKUP -> {
                drawRoundRect(color = CastShadowColor, topLeft = Offset(sx + 3f, sy + 3.5f), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = WeaponCaseFill, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = WeaponCaseRim, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f), style = Stroke(1.2f))
                drawLine(color = BladeSteel.copy(alpha = 0.85f), start = Offset(sx + w * 0.16f, sy + h * 0.48f), end = Offset(sx + w * 0.84f, sy + h * 0.48f), strokeWidth = 2.8f, cap = StrokeCap.Round)
                drawLine(color = WeaponStockWood, start = Offset(sx + w * 0.22f, sy + h * 0.48f), end = Offset(sx + w * 0.34f, sy + h * 0.70f), strokeWidth = 2.6f, cap = StrokeCap.Round)
            }

            InteractableType.INSPECT_POINT -> {
                val cx = sx + w * 0.5f
                val cy = sy + h * 0.5f
                val radius = min(w, h) * 0.40f
                drawCircle(color = CastShadowColor, radius = radius, center = Offset(cx + 1.5f, cy + 2f))
                drawCircle(color = InspectBaseFill, radius = radius, center = Offset(cx, cy))
                drawCircle(color = InspectAccentMuted.copy(alpha = 0.80f), radius = radius, center = Offset(cx, cy), style = Stroke(1.2f))
                val lensCenter = Offset(cx - radius * 0.12f, cy - radius * 0.12f)
                val lensR = radius * 0.34f
                drawCircle(color = InspectAccentMuted, radius = lensR, center = lensCenter, style = Stroke(1.5f))
                drawLine(
                    color = InspectAccentMuted,
                    start = Offset(lensCenter.x + lensR * 0.72f, lensCenter.y + lensR * 0.72f),
                    end = Offset(cx + radius * 0.48f, cy + radius * 0.48f),
                    strokeWidth = 1.9f,
                    cap = StrokeCap.Round
                )
            }

            InteractableType.EVIDENCE_PICKUP -> {
                drawRoundRect(color = CastShadowColor, topLeft = Offset(sx + 2f, sy + 2.5f), size = Size(w, h), cornerRadius = CornerRadius(2f, 2f))
                drawRoundRect(color = EvidencePaperFill, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(2f, 2f))
                drawRoundRect(color = EvidencePaperBorder, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(2f, 2f), style = Stroke(1.1f))
                drawLine(color = EvidenceInk, start = Offset(sx + w * 0.20f, sy + h * 0.32f), end = Offset(sx + w * 0.80f, sy + h * 0.32f), strokeWidth = 1.5f)
                drawLine(color = EvidenceInk, start = Offset(sx + w * 0.20f, sy + h * 0.52f), end = Offset(sx + w * 0.70f, sy + h * 0.52f), strokeWidth = 1.4f)
                drawLine(color = EvidenceInk, start = Offset(sx + w * 0.20f, sy + h * 0.72f), end = Offset(sx + w * 0.58f, sy + h * 0.72f), strokeWidth = 1.4f)
            }

            InteractableType.KEY_PICKUP -> {
                val cy = sy + h * 0.5f
                val cx = sx + w * 0.5f
                drawOval(color = CastShadowColor, topLeft = Offset(cx - w * 0.38f, cy - h * 0.20f + 3f), size = Size(w * 0.76f, h * 0.44f))
                val bowCenter = Offset(sx + w * 0.32f, cy)
                val bowR = min(w, h) * 0.20f
                drawCircle(color = KeyBrassHighlight, radius = bowR, center = bowCenter, style = Stroke(2.0f))
                drawLine(color = KeyBrass, start = Offset(bowCenter.x + bowR, cy), end = Offset(sx + w * 0.82f, cy), strokeWidth = 2.2f, cap = StrokeCap.Round)
                drawLine(color = KeyBrass, start = Offset(sx + w * 0.66f, cy), end = Offset(sx + w * 0.66f, cy + bowR * 0.85f), strokeWidth = 1.8f, cap = StrokeCap.Round)
                drawLine(color = KeyBrass, start = Offset(sx + w * 0.78f, cy), end = Offset(sx + w * 0.78f, cy + bowR * 0.70f), strokeWidth = 1.8f, cap = StrokeCap.Round)
            }

            InteractableType.PUZZLE_TERMINAL -> {
                val accent = if (isPuzzleSolved) PuzzleSolvedMuted else PuzzleAccentMuted
                drawRoundRect(color = CastShadowColor, topLeft = Offset(sx + 2.5f, sy + 3f), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = PuzzleFill, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f))
                drawRoundRect(color = accent.copy(alpha = 0.8f), topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(3f, 3f), style = Stroke(1.2f))
                drawRect(color = accent.copy(alpha = 0.85f), topLeft = Offset(sx + w * 0.20f, sy + h * 0.18f), size = Size(w * 0.60f, h * 0.16f))
                val dotR = (min(w, h) * 0.068f).coerceAtLeast(1.9f)
                drawCircle(color = BonePip, radius = dotR, center = Offset(sx + w * 0.34f, sy + h * 0.56f))
                drawCircle(color = BonePip, radius = dotR, center = Offset(sx + w * 0.66f, sy + h * 0.56f))
                drawCircle(color = BonePip, radius = dotR, center = Offset(sx + w * 0.34f, sy + h * 0.78f))
                drawCircle(color = BonePip, radius = dotR, center = Offset(sx + w * 0.66f, sy + h * 0.78f))
            }

            InteractableType.SCENE_TRANSITION -> {
                val borderAccent = if (isDoorLocked) LockVermilion else DoorBrassTrim
                val plateFill = if (isDoorLocked) Color(0xFF1F1113) else Color(0xFF141A19)
                drawRoundRect(color = plateFill, topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(2f, 2f))
                drawRoundRect(color = borderAccent.copy(alpha = 0.85f), topLeft = Offset(sx, sy), size = Size(w, h), cornerRadius = CornerRadius(2f, 2f), style = Stroke(1.3f))
                val cx = sx + w * 0.5f
                val cy = sy + h * 0.5f
                if (isDoorLocked) {
                    val lockR = min(w, h).coerceAtLeast(14f) * 0.26f
                    drawCircle(color = Color(0xFF1A090B), radius = lockR, center = Offset(cx, cy))
                    drawCircle(color = LockVermilion, radius = lockR, center = Offset(cx, cy), style = Stroke(1.5f))
                    drawCircle(color = KeyBrassHighlight, radius = lockR * 0.30f, center = Offset(cx, cy))
                } else {
                    val chev = min(w, h) * 0.22f
                    val path1 = Path().apply {
                        moveTo(cx - chev, cy - chev * 0.52f)
                        lineTo(cx, cy + chev * 0.14f)
                        lineTo(cx + chev, cy - chev * 0.52f)
                    }
                    val path2 = Path().apply {
                        moveTo(cx - chev, cy + chev * 0.06f)
                        lineTo(cx, cy + chev * 0.72f)
                        lineTo(cx + chev, cy + chev * 0.06f)
                    }
                    drawPath(path = path1, color = DoorBrassTrim, style = Stroke(width = 1.7f, cap = StrokeCap.Round))
                    drawPath(path = path2, color = TargetOchre, style = Stroke(width = 1.7f, cap = StrokeCap.Round))
                }
            }
        }
    }

    private fun computeSweptBeamAngle(
        mode: MovementAnimMode,
        frameIndex: Int,
        previousFacing: Direction8,
        facing: Direction8
    ): Float {
        val targetAngle = atan2(facing.unitY, facing.unitX)
        if (mode != MovementAnimMode.TURN || previousFacing == facing) {
            return targetAngle
        }
        val startAngle = atan2(previousFacing.unitY, previousFacing.unitX)
        var delta = targetAngle - startAngle
        while (delta > PI) delta -= (2.0 * PI).toFloat()
        while (delta < -PI) delta += (2.0 * PI).toFloat()
        val t = when (frameIndex.coerceIn(0, 3)) {
            0 -> 0.16f
            1 -> 0.50f
            2 -> 0.84f
            else -> 1.0f
        }
        return startAngle + delta * t
    }

    private fun DrawScope.drawProvisionalEnemy(
        enemy: ExplorationEnemyRuntime,
        center: Offset,
        pixelsPerTile: Float
    ) {
        val cfg = enemy.config
        val halfW = cfg.colliderHalfWidth * pixelsPerTile
        val fx = enemy.facing.unitX
        val fy = enemy.facing.unitY
        val rx = -fy
        val ry = fx
        val frame = enemy.animation.frameIndex
        val isWalking = enemy.animation.mode == MovementAnimMode.WALK

        val stride = when {
            isWalking && frame == 1 -> 1f
            isWalking && frame == 3 -> -1f
            else -> 0f
        }
        val bobY = when {
            isWalking && (frame == 1 || frame == 3) -> -pixelsPerTile * 0.05f
            !isWalking && frame == 1 -> -pixelsPerTile * 0.025f
            else -> 0f
        }

        // Restrained horror dread floor wash under active threat
        when (enemy.aiState) {
            EnemyAiBehaviorState.CHASE -> {
                val dreadR = halfW * 1.95f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to ChaseVermilion.copy(alpha = 0.26f),
                        0.55f to ChaseVermilion.copy(alpha = 0.08f),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = dreadR
                    ),
                    radius = dreadR,
                    center = center
                )
            }

            EnemyAiBehaviorState.ALERT -> {
                val dreadR = halfW * 1.70f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to AlertOchre.copy(alpha = 0.24f),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = dreadR
                    ),
                    radius = dreadR,
                    center = center
                )
            }

            EnemyAiBehaviorState.PATROL, EnemyAiBehaviorState.RETURN -> Unit
        }

        drawOval(
            color = Color(0xB3000000),
            topLeft = Offset(center.x - halfW * 1.04f, center.y - halfW * 0.58f + pixelsPerTile * 0.14f),
            size = Size(halfW * 2.08f, halfW * 1.22f)
        )

        val bodyCenter = Offset(center.x, center.y + bobY)

        val footSpread = halfW * 0.44f
        val strideDist = halfW * 0.46f * stride
        val footR = halfW * 0.22f
        drawCircle(
            color = Color(0xFF120F0F),
            radius = footR,
            center = Offset(
                bodyCenter.x - rx * footSpread + fx * strideDist,
                bodyCenter.y - ry * footSpread + fy * strideDist + pixelsPerTile * 0.08f
            )
        )
        drawCircle(
            color = Color(0xFF120F0F),
            radius = footR,
            center = Offset(
                bodyCenter.x + rx * footSpread - fx * strideDist,
                bodyCenter.y + ry * footSpread - fy * strideDist + pixelsPerTile * 0.08f
            )
        )

        when (cfg.archetype) {
            EnemyArchetype.NURSE -> {
                val shoulderSpan = halfW * 0.56f
                drawCircle(color = NurseScrubsDark, radius = halfW * 0.40f, center = Offset(bodyCenter.x - rx * shoulderSpan, bodyCenter.y - ry * shoulderSpan))
                drawCircle(color = NurseScrubsDark, radius = halfW * 0.40f, center = Offset(bodyCenter.x + rx * shoulderSpan, bodyCenter.y + ry * shoulderSpan))
                drawCircle(color = NurseScrubs, radius = halfW * 0.68f, center = bodyCenter)
                drawCircle(color = SilhouetteRim, radius = halfW * 0.68f, center = bodyCenter, style = Stroke(1.3f))
                val handStart = Offset(bodyCenter.x + rx * halfW * 0.52f + fx * halfW * 0.24f, bodyCenter.y + ry * halfW * 0.52f + fy * halfW * 0.24f)
                val bladeTip = Offset(handStart.x + fx * halfW * 0.72f, handStart.y + fy * halfW * 0.72f)
                drawLine(color = BladeSteel, start = handStart, end = bladeTip, strokeWidth = 2.4f, cap = StrokeCap.Round)
                val headCenter = Offset(bodyCenter.x + fx * halfW * 0.08f, bodyCenter.y + fy * halfW * 0.08f - pixelsPerTile * 0.04f)
                drawCircle(color = Color(0xFF2F2B2B), radius = halfW * 0.44f, center = headCenter)
                drawCircle(color = Color(0xFFD9D4CA), radius = halfW * 0.24f, center = Offset(headCenter.x - fx * halfW * 0.09f, headCenter.y - fy * halfW * 0.09f))
            }

            EnemyArchetype.PATIENT -> {
                val shoulderSpan = halfW * 0.72f
                drawCircle(color = PatientStraps, radius = halfW * 0.50f, center = Offset(bodyCenter.x - rx * shoulderSpan, bodyCenter.y - ry * shoulderSpan))
                drawCircle(color = PatientStraps, radius = halfW * 0.50f, center = Offset(bodyCenter.x + rx * shoulderSpan, bodyCenter.y + ry * shoulderSpan))
                drawCircle(color = PatientCanvas, radius = halfW * 0.78f, center = bodyCenter)
                drawCircle(color = SilhouetteRim, radius = halfW * 0.78f, center = bodyCenter, style = Stroke(1.3f))
                drawLine(color = PatientStraps, start = Offset(bodyCenter.x - halfW * 0.48f, bodyCenter.y - halfW * 0.44f), end = Offset(bodyCenter.x + halfW * 0.48f, bodyCenter.y + halfW * 0.44f), strokeWidth = 2.6f)
                drawLine(color = PatientStraps, start = Offset(bodyCenter.x + halfW * 0.48f, bodyCenter.y - halfW * 0.44f), end = Offset(bodyCenter.x - halfW * 0.48f, bodyCenter.y + halfW * 0.44f), strokeWidth = 2.6f)
                val headCenter = Offset(bodyCenter.x + fx * halfW * 0.22f, bodyCenter.y + fy * halfW * 0.22f - pixelsPerTile * 0.03f)
                drawCircle(color = Color(0xFF827569), radius = halfW * 0.44f, center = headCenter)
                drawCircle(color = SilhouetteRim, radius = halfW * 0.44f, center = headCenter, style = Stroke(1.3f))
            }

            EnemyArchetype.SURGEON -> {
                val shoulderSpan = halfW * 0.66f
                drawCircle(color = Color(0xFF141113), radius = halfW * 0.46f, center = Offset(bodyCenter.x - rx * shoulderSpan, bodyCenter.y - ry * shoulderSpan))
                drawCircle(color = Color(0xFF141113), radius = halfW * 0.46f, center = Offset(bodyCenter.x + rx * shoulderSpan, bodyCenter.y + ry * shoulderSpan))
                drawCircle(color = SurgeonApron, radius = halfW * 0.74f, center = bodyCenter)
                drawCircle(color = Color(0xFF3E262A), radius = halfW * 0.74f, center = bodyCenter, style = Stroke(1.3f))
                val sawStart = Offset(bodyCenter.x + rx * halfW * 0.56f + fx * halfW * 0.20f, bodyCenter.y + ry * halfW * 0.56f + fy * halfW * 0.20f)
                val sawTip = Offset(sawStart.x + fx * halfW * 0.90f, sawStart.y + fy * halfW * 0.90f)
                drawLine(color = BladeSteel, start = sawStart, end = sawTip, strokeWidth = 3.2f, cap = StrokeCap.Round)
                val headCenter = Offset(bodyCenter.x + fx * halfW * 0.14f, bodyCenter.y + fy * halfW * 0.14f - pixelsPerTile * 0.04f)
                drawCircle(color = SurgeonMask, radius = halfW * 0.44f, center = headCenter)
                drawCircle(color = SilhouetteRim, radius = halfW * 0.44f, center = headCenter, style = Stroke(1.3f))
            }
        }
    }
}
