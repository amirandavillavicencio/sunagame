package com.example.ui.exploration

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import com.example.combat.model.CombatState
import com.example.exploration.model.ExplorationEnemyRuntime
import com.example.exploration.model.ExplorationState
import com.example.exploration.model.InteractableType
import com.example.investigation.model.InvestigationState
import com.example.ui.exploration.ExplorationRenderer.renderExplorationWorld
import com.example.ui.theme.AuteurAshQuiet
import com.example.ui.theme.AuteurBoneDim
import com.example.ui.theme.AuteurControlDark
import com.example.ui.theme.AuteurHairline
import com.example.ui.theme.AuteurInkPaper
import com.example.ui.theme.AuteurOchre
import com.example.ui.theme.AuteurOchreBright
import com.example.ui.theme.AuteurVermilionBright
import com.example.ui.theme.AuteurVoid
import com.example.ui.theme.EditorialSerifFont
import com.example.ui.theme.ForensicMonoFont
import com.example.ui.theme.HorrorEcgCaution
import com.example.ui.theme.HorrorEcgDanger
import com.example.ui.theme.HorrorEcgFine
import com.example.ui.theme.TacticalCondensedFont

private val ExplorationTextShadow = Shadow(
    color = Color(0xDD000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 4f
)

/**
 * Full-bleed landscape 60 FPS 2D top-down exploration viewport.
 * Visual direction: frameless auteur survival-horror HUD harmonized with CombatScreen,
 * giving full prominence to the architectural space, Suna, and the flashlight atmosphere.
 */
@Composable
fun ExplorationViewport(
    initialExplorationState: ExplorationState,
    explorationResetEpoch: Long,
    combat: CombatState,
    investigationState: InvestigationState,
    saveStatusMessage: String?,
    interactionMessage: String?,
    isPaused: Boolean,
    onStepFrame: (inputX: Float, inputY: Float, dtSeconds: Float, aspectRatio: Float) -> ExplorationState,
    onInteractNearby: () -> ExplorationState,
    onToggleFlashlight: () -> ExplorationState = { initialExplorationState },
    onEnemyContact: (ExplorationEnemyRuntime) -> Unit,
    onManualSave: () -> Unit,
    onOpenNotebook: () -> Unit,
    onOpenAttributes: () -> Unit,
    onOpenInventory: () -> Unit,
    onReturnToMenu: () -> Unit
) {
    val sunaAtlas = ImageBitmap.imageResource(R.drawable.suna_exploration_directions)
    val sunaLateralAtlas = ImageBitmap.imageResource(R.drawable.suna_exploration_lateral)
    val sunaPivotAtlas = ImageBitmap.imageResource(R.drawable.suna_exploration_pivots)
    var renderState by remember(explorationResetEpoch) { mutableStateOf(initialExplorationState) }
    var aspectRatio by remember { mutableFloatStateOf(16f / 9f) }

    // Mutable input holder avoids recomposing the entire screen on every touch sample
    val inputHolder = remember { FloatArray(2) }

    LaunchedEffect(isPaused, explorationResetEpoch) {
        if (isPaused) {
            inputHolder[0] = 0f
            inputHolder[1] = 0f
            return@LaunchedEffect
        }
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSec = ((frameNanos - lastFrameNanos).coerceAtLeast(0L)) / 1_000_000_000f
                    val nextState = onStepFrame(inputHolder[0], inputHolder[1], dtSec, aspectRatio)
                    renderState = nextState
                    val contact = nextState.pendingEncounterEnemy
                    if (contact != null) {
                        inputHolder[0] = 0f
                        inputHolder[1] = 0f
                        onEnemyContact(contact)
                    }
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AuteurVoid)
            .testTag("exploration_viewport")
    ) {
        // LAYER 0: 60 FPS top-down Canvas rendering
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    if (size.width > 0 && size.height > 0) {
                        aspectRatio = size.width.toFloat() / size.height.toFloat()
                    }
                }
                .testTag("exploration_canvas")
        ) {
            renderExplorationWorld(
                state = renderState,
                sunaAtlas = sunaAtlas,
                sunaLateralAtlas = sunaLateralAtlas,
                sunaPivotAtlas = sunaPivotAtlas,
                unlockedDoorIds = investigationState.unlockedDoorIds,
                solvedPuzzleIds = investigationState.solvedPuzzleIds
            )
        }

        // LAYER 1: Feather-soft top/bottom optical grounding so frameless typography reads effortlessly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xD4050608),
                        0.14f to Color(0x4E050608),
                        0.24f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1.0f to Color(0xBC050608)
                    )
                )
        )

        // LAYER 2: Frameless Auteur Survival-Horror Exploration HUD (respecting safeDrawing insets)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP STRIP: Borderless Vitals & Zone Identity (Left) | Quiet Utility Rail (Right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ExplorationVitalAndZoneStrip(
                    hp = combat.playerHp,
                    maxHp = combat.playerMaxHp,
                    floorLabel = renderState.scene.floorLabel,
                    sceneName = renderState.scene.displayName,
                    activeThreatCount = renderState.activeEnemies.size,
                    totalThreatCount = renderState.scene.enemies.size,
                    isAnyEnemyChasing = renderState.isAnyEnemyChasing
                )

                // Whisper-quiet top-right utility rail (all >= 48dp touch targets, zero boxes)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val saveLabel = stringResource(R.string.action_save_manual)
                    IconButton(
                        onClick = onManualSave,
                        enabled = combat.canSaveManually,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("exploration_save_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = saveLabel,
                            tint = if (combat.canSaveManually) AuteurOchre.copy(alpha = 0.88f) else AuteurAshQuiet.copy(alpha = 0.42f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    val hasUnspentPts = combat.progression.unspentAttributePoints > 0
                    val openAttrCd = stringResource(R.string.cd_open_attributes)
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clickable(onClick = onOpenAttributes)
                            .padding(horizontal = 8.dp)
                            .testTag("exploration_attributes_btn")
                            .semantics { contentDescription = openAttrCd },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "NV ${combat.progression.level}",
                            style = TextStyle(
                                fontFamily = TacticalCondensedFont,
                                fontWeight = if (hasUnspentPts) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                letterSpacing = 0.8.sp,
                                color = if (hasUnspentPts) AuteurOchreBright else AuteurBoneDim.copy(alpha = 0.78f),
                                shadow = ExplorationTextShadow
                            )
                        )
                        if (hasUnspentPts) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .background(AuteurOchreBright, CircleShape)
                            )
                        }
                    }

                    val notebookCd = stringResource(R.string.cd_open_notebook)
                    val totalNotebookEntries = investigationState.discoveredEvidenceIds.size +
                        investigationState.collectedKeyIds.size
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clickable(onClick = onOpenNotebook)
                            .padding(horizontal = 8.dp)
                            .testTag("exploration_notebook_btn")
                            .semantics { contentDescription = notebookCd },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = if (totalNotebookEntries > 0) AuteurOchre.copy(alpha = 0.90f) else AuteurBoneDim.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "$totalNotebookEntries",
                            style = TextStyle(
                                fontFamily = TacticalCondensedFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = if (totalNotebookEntries > 0) AuteurInkPaper.copy(alpha = 0.88f) else AuteurBoneDim.copy(alpha = 0.72f),
                                shadow = ExplorationTextShadow
                            )
                        )
                    }

                    IconButton(
                        onClick = onOpenInventory,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("exploration_inventory_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Inventory2,
                            contentDescription = stringResource(R.string.cd_open_inventory),
                            tint = AuteurBoneDim.copy(alpha = 0.72f),
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(
                        onClick = onReturnToMenu,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("exploration_menu_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Menu,
                            contentDescription = stringResource(R.string.menu_return_title),
                            tint = AuteurBoneDim.copy(alpha = 0.72f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // BOTTOM FOREGROUND: Quiet virtual thumbstick (left) + editorial feedback & interact plate (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                VirtualJoystick(
                    onVectorChanged = { x, y ->
                        inputHolder[0] = x
                        inputHolder[1] = y
                    },
                    contentDesc = stringResource(R.string.cd_virtual_joystick)
                )

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val feedbackText = interactionMessage ?: saveStatusMessage
                    if (!feedbackText.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .background(AuteurVoid.copy(alpha = 0.68f), RoundedCornerShape(2.dp))
                                .padding(start = 10.dp, end = 8.dp, top = 5.dp, bottom = 5.dp)
                                .testTag("exploration_feedback_banner"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = feedbackText,
                                style = TextStyle(
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp,
                                    color = AuteurInkPaper,
                                    shadow = ExplorationTextShadow
                                )
                            )
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(12.dp)
                                    .background(AuteurOchreBright)
                            )
                        }
                    }

                    val nearby = renderState.nearbyInteractable
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AnimatedVisibility(
                            visible = nearby != null,
                            enter = fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.94f),
                            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.94f)
                        ) {
                            if (nearby != null) {
                                val icon = when (nearby.interactable.type) {
                                    InteractableType.DOOR -> Icons.Filled.DoorFront
                                    InteractableType.AMMO_BOX -> Icons.Filled.Style
                                    InteractableType.JOKER_BOX -> Icons.Filled.AutoAwesome
                                    InteractableType.MEDICAL_SUPPLY -> Icons.Filled.MedicalServices
                                    InteractableType.WEAPON_PICKUP -> Icons.Filled.GpsFixed
                                    InteractableType.INSPECT_POINT -> Icons.Filled.Search
                                    InteractableType.EVIDENCE_PICKUP -> Icons.Filled.Description
                                    InteractableType.KEY_PICKUP -> Icons.Filled.Key
                                    InteractableType.PUZZLE_TERMINAL -> Icons.Filled.Dialpad
                                    InteractableType.SCENE_TRANSITION -> Icons.Filled.MeetingRoom
                                }
                                val plateShape = RoundedCornerShape(2.dp)
                                Row(
                                    modifier = Modifier
                                        .height(52.dp)
                                        .clip(plateShape)
                                        .background(AuteurControlDark)
                                        .border(1.dp, AuteurHairline, plateShape)
                                        .clickable { renderState = onInteractNearby() }
                                        .testTag("exploration_interact_btn"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Signature vertical ochre bar echoing CombatScreen's tactical discipline
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(52.dp)
                                            .background(AuteurOchreBright)
                                    )
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = nearby.actionLabel,
                                            tint = AuteurOchreBright,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Column(horizontalAlignment = Alignment.Start) {
                                            Text(
                                                text = nearby.actionLabel,
                                                style = TextStyle(
                                                    fontFamily = TacticalCondensedFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 14.sp,
                                                    letterSpacing = 1.2.sp,
                                                    color = AuteurInkPaper,
                                                    shadow = ExplorationTextShadow
                                                )
                                            )
                                            Text(
                                                text = nearby.interactable.label.uppercase(),
                                                style = TextStyle(
                                                    fontFamily = ForensicMonoFont,
                                                    fontSize = 9.sp,
                                                    letterSpacing = 0.4.sp,
                                                    color = AuteurBoneDim
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Manual tactile flashlight switch (zero batteries, zero stealth meter)
                        val lampOn = renderState.isFlashlightOn
                        val lampCd = stringResource(
                            if (lampOn) R.string.cd_toggle_flashlight_off else R.string.cd_toggle_flashlight_on
                        )
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(
                                    if (lampOn) AuteurControlDark.copy(alpha = 0.78f)
                                    else AuteurVoid.copy(alpha = 0.72f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (lampOn) AuteurOchre.copy(alpha = 0.65f) else AuteurHairline.copy(alpha = 0.48f),
                                    shape = CircleShape
                                )
                                .clickable { renderState = onToggleFlashlight() }
                                .testTag("exploration_flashlight_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (lampOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                contentDescription = lampCd,
                                tint = if (lampOn) AuteurOchreBright else AuteurBoneDim.copy(alpha = 0.56f),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Frameless clinical vital readout paired with quiet editorial serif location header.
 * Eliminates all prototype boxes and debug telemetry while maintaining instant readability.
 */
@Composable
private fun ExplorationVitalAndZoneStrip(
    hp: Int,
    maxHp: Int,
    floorLabel: String,
    sceneName: String,
    activeThreatCount: Int,
    totalThreatCount: Int,
    isAnyEnemyChasing: Boolean
) {
    val fraction = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val ecgColor = when {
        fraction > 0.55f -> HorrorEcgFine
        fraction > 0.28f -> HorrorEcgCaution
        else -> HorrorEcgDanger
    }

    val infinite = rememberInfiniteTransition(label = "exploration_ecg")
    val sweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (fraction > 0.55f) 1900 else if (fraction > 0.28f) 1280 else 840,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "exploration_ecg_sweep"
    )

    Row(
        modifier = Modifier
            .padding(top = 4.dp)
            .testTag("exploration_coords_hud"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Clinical ECG trace + stark condensed HP numeral (identical visual DNA to CombatScreen)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Canvas(modifier = Modifier.size(width = 38.dp, height = 16.dp)) {
                val w = size.width
                val h = size.height
                val midY = h * 0.58f
                val path = Path().apply {
                    moveTo(0f, midY)
                    lineTo(w * 0.24f, midY)
                    lineTo(w * 0.34f, midY - h * 0.16f)
                    lineTo(w * 0.43f, midY + h * 0.14f)
                    lineTo(w * 0.53f, midY - h * 0.48f)
                    lineTo(w * 0.62f, midY + h * 0.34f)
                    lineTo(w * 0.72f, midY)
                    lineTo(w, midY)
                }
                drawPath(
                    path = path,
                    color = ecgColor.copy(alpha = 0.28f),
                    style = Stroke(width = 1.1f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = path,
                    color = ecgColor.copy(alpha = 0.92f),
                    style = Stroke(width = 1.4f, cap = StrokeCap.Round)
                )
                val dotX = w * sweep
                drawCircle(
                    color = ecgColor,
                    radius = 2.0f,
                    center = Offset(dotX, midY)
                )
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$hp",
                    style = TextStyle(
                        fontFamily = TacticalCondensedFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 22.sp,
                        letterSpacing = 0.4.sp,
                        color = if (fraction <= 0.28f) AuteurVermilionBright else AuteurInkPaper,
                        shadow = ExplorationTextShadow
                    )
                )
                Text(
                    text = "/$maxHp",
                    modifier = Modifier.padding(start = 2.dp, bottom = 3.dp),
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = AuteurAshQuiet,
                        shadow = ExplorationTextShadow
                    )
                )
            }
        }

        // Whisper-thin vertical divider
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(AuteurHairline)
        )

        // Editorial serif zone title + understated threat state
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "$floorLabel · $sceneName",
                style = TextStyle(
                    fontFamily = EditorialSerifFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    letterSpacing = 1.2.sp,
                    color = AuteurInkPaper,
                    shadow = ExplorationTextShadow
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (totalThreatCount > 0) {
                val indicatorColor = when {
                    isAnyEnemyChasing -> AuteurVermilionBright
                    activeThreatCount == 0 -> HorrorEcgFine.copy(alpha = 0.8f)
                    else -> AuteurBoneDim
                }
                val statusLabel = when {
                    isAnyEnemyChasing -> "PERSECUCIÓN"
                    activeThreatCount == 0 -> "DESPEJADO"
                    else -> "$activeThreatCount HOSTILES"
                }
                Row(
                    modifier = Modifier.testTag("exploration_threat_badge"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isAnyEnemyChasing) 5.dp else 4.dp)
                            .background(
                                color = indicatorColor,
                                shape = CircleShape
                            )
                    )
                    Text(
                        text = statusLabel,
                        style = TextStyle(
                            fontFamily = if (isAnyEnemyChasing) TacticalCondensedFont else ForensicMonoFont,
                            fontWeight = if (isAnyEnemyChasing) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = if (isAnyEnemyChasing) 11.sp else 9.sp,
                            letterSpacing = if (isAnyEnemyChasing) 1.5.sp else 0.8.sp,
                            color = indicatorColor,
                            shadow = ExplorationTextShadow
                        )
                    )
                }
            }
        }
    }
}
