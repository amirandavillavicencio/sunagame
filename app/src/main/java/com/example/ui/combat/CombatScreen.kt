package com.example.ui.combat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.combat.engine.ProgressionCalculator
import com.example.combat.model.CombatPhase
import com.example.combat.model.CombatState
import com.example.combat.model.CorridorScene
import com.example.combat.model.InventoryCategory
import com.example.combat.model.WeaponId
import com.example.ui.exploration.ExplorationViewport
import com.example.ui.investigation.ConfigurablePuzzleDialog
import com.example.ui.investigation.InspectionDetailDialog
import com.example.ui.investigation.InvestigationNotebookDialog
import com.example.ui.theme.AuteurAshQuiet
import com.example.ui.theme.AuteurBoneDim
import com.example.ui.theme.AuteurControlDark
import com.example.ui.theme.AuteurControlMuted
import com.example.ui.theme.AuteurHairline
import com.example.ui.theme.AuteurInkPaper
import com.example.ui.theme.AuteurOchre
import com.example.ui.theme.AuteurOchreBright
import com.example.ui.theme.AuteurVermilion
import com.example.ui.theme.AuteurVermilionBright
import com.example.ui.theme.AuteurVoid
import com.example.ui.theme.EditorialSerifFont
import com.example.ui.theme.ForensicMonoFont
import com.example.ui.theme.HorrorAbyss
import com.example.ui.theme.HorrorAmber
import com.example.ui.theme.HorrorAmberGlow
import com.example.ui.theme.HorrorBoneText
import com.example.ui.theme.HorrorCrimsonBright
import com.example.ui.theme.HorrorEcgFine
import com.example.ui.theme.HorrorIronDark
import com.example.ui.theme.HorrorMutedAsh
import com.example.ui.theme.HorrorSteelBorder
import com.example.ui.theme.PixelHeaderFont
import com.example.ui.theme.TacticalCondensedFont
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val CombatTextShadow = Shadow(
    color = Color(0xCC000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 4f
)

@Composable
fun CombatScreen(
    viewModel: CombatViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val combat = uiState.combat

    BackHandler(
        enabled = !uiState.isTitleMenuOpen &&
            !uiState.isInventoryOpen &&
            !uiState.isAttributesOpen &&
            !uiState.isNotebookOpen &&
            uiState.activeInspectionModal == null &&
            uiState.activePuzzleModal == null &&
            !combat.isInCombat
    ) {
        viewModel.onReturnToTitleMenu()
    }

    // Camera impact/recoil shake
    val shakeAnim = remember { Animatable(0f) }
    LaunchedEffect(uiState.screenShakePulse) {
        if (uiState.screenShakePulse > 0L) {
            shakeAnim.snapTo(1f)
            shakeAnim.animateTo(0f, tween(durationMillis = 260))
        }
    }
    val shakeOffsetX = (sin(shakeAnim.value * 36f) * 14f * uiState.screenShakeIntensity * shakeAnim.value).roundToInt()
    val shakeOffsetY = (sin(shakeAnim.value * 24f) * 9f * uiState.screenShakeIntensity * shakeAnim.value).roundToInt()

    val backgroundRes = when (combat.enemy.config.corridorScene) {
        CorridorScene.WARD -> R.drawable.img_hospital_corridor_1796913477424
        CorridorScene.MORGUE -> R.drawable.img_hospital_morgue_1796913476912
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AuteurVoid)
    ) {
        if (uiState.isExploring) {
            ExplorationViewport(
                initialExplorationState = viewModel.currentExplorationState,
                explorationResetEpoch = uiState.explorationResetEpoch,
                combat = combat,
                investigationState = uiState.investigationState,
                saveStatusMessage = uiState.saveStatusMessage,
                interactionMessage = uiState.explorationInteractionMessage,
                isPaused = uiState.isTitleMenuOpen ||
                    uiState.isInventoryOpen ||
                    uiState.isAttributesOpen ||
                    uiState.isNotebookOpen ||
                    uiState.activeInspectionModal != null ||
                    uiState.activePuzzleModal != null ||
                    uiState.encounterTransition != null,
                onStepFrame = viewModel::onStepExplorationFrame,
                onInteractNearby = viewModel::onInteractNearby,
                onToggleFlashlight = viewModel::onToggleFlashlight,
                onEnemyContact = viewModel::onExplorationEnemyContact,
                onManualSave = viewModel::onManualSave,
                onOpenNotebook = { viewModel.onToggleNotebook(true) },
                onOpenAttributes = { viewModel.onToggleAttributes(true) },
                onOpenInventory = { viewModel.onToggleInventory(true) },
                onReturnToMenu = viewModel::onReturnToTitleMenu
            )
        } else {
            // LAYER 0: Full-bleed dark corridor — left unobstructed through the center
            Image(
                painter = painterResource(id = backgroundRes),
                contentDescription = stringResource(R.string.cd_hospital_background),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(shakeOffsetX, shakeOffsetY) }
            )

            // LAYER 0B: Option 2 Chiaroscuro Lighting — silences corridor flanks, stretcher, and ceiling fixture
            // into dominant obsidian penumbra, leaving a tight controlled spotlight sculpting the creature
            val isTelegraphLighting = combat.phase == CombatPhase.ENEMY_TELEGRAPH
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val focusCenter = Offset(size.width * 0.50f, size.height * 0.43f)
                // Dominant oppressive penumbra swallowing corridor walls, pipes & stretcher into shadow
                drawRect(
                    brush = Brush.radialGradient(
                        0.0f to Color(0x0E030405),
                        0.22f to Color(0x3A030405),
                        0.46f to Color(0xC2020304),
                        0.72f to Color(0xEE020304),
                        1.0f to Color(0xFA020304),
                        center = focusCenter,
                        radius = size.width * 0.44f
                    )
                )

                // Controlled tungsten / crimson-telegraph focal beam centered strictly on the creature
                val beamColor = if (isTelegraphLighting) Color(0x28C43038) else Color(0x1CECD49E)
                drawRect(
                    brush = Brush.radialGradient(
                        0.0f to beamColor,
                        0.50f to if (isTelegraphLighting) Color(0x0EA82A30) else Color(0x08D6B46E),
                        1.0f to Color.Transparent,
                        center = Offset(size.width * 0.50f, size.height * 0.39f),
                        radius = size.height * 0.50f
                    )
                )

                // Deep vertical obsidian curtains: silences ceiling fluorescent bar behind title & grounds cards
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color(0xFC020304),
                        0.15f to Color(0xB8020304),
                        0.28f to Color.Transparent,
                        0.62f to Color.Transparent,
                        0.80f to Color(0xCC020304),
                        1.0f to Color(0xFA020304)
                    )
                )

                // Subtle warm edge spill from Suna's hand light catching the lower-right weapon silhouette
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color(0x22E8CA8A),
                        0.58f to Color(0x08C8A664),
                        1.0f to Color.Transparent,
                        center = Offset(size.width * 0.87f, size.height * 0.65f),
                        radius = size.height * 0.28f
                    ),
                    radius = size.height * 0.28f,
                    center = Offset(size.width * 0.87f, size.height * 0.65f)
                )
            }

            // LAYER 1: Protagonist — First-Person Animated 32-bit Enemy centered in clean breathing room
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 52.dp, bottom = 108.dp)
                    .offset { IntOffset(shakeOffsetX / 2, shakeOffsetY / 2) },
                contentAlignment = Alignment.Center
            ) {
                PixelEnemyStage(
                    enemy = combat.enemy,
                    parryProgress = uiState.parryProgress,
                    modifier = Modifier
                        .fillMaxHeight(0.95f)
                        .width(244.dp)
                )

                // Frameless editorial impact / parry cue floating above the creature
                uiState.floatingCue?.let { cue ->
                    FloatingCombatBanner(
                        cue = cue,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 4.dp)
                    )
                }
            }

            // LAYER 2: First-Person Weapon Viewmodel — anchored cleanly in open right-hand foreground above actions
            PixelWeaponViewmodel(
                weaponId = combat.equippedWeaponId,
                recoilPulse = uiState.weaponRecoilPulse,
                swapPulse = uiState.weaponSwapPulse,
                parryGuardPulse = uiState.parryGuardPulse,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 94.dp)
                    .width(152.dp)
                    .height(106.dp)
            )

            // LAYER 3: Restrained atmospheric framing & combat hit/parry feedback flashes
            CrtAtmosphereOverlay(
                damageFlashAlpha = uiState.damageFlashAlpha,
                parryFlashAlpha = uiState.parryFlashAlpha
            )

            // LAYER 4: Frameless Auteur Survival-Horror HUD
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // TOP STRIP: Borderless Vitals (Left) | Dead-Center Editorial Enemy Dossier | Quiet Utility (Right)
                Box(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EcgVitalMonitor(
                        hp = combat.playerHp,
                        maxHp = combat.playerMaxHp,
                        encounterNumber = combat.encounterNumber,
                        wardTag = combat.enemy.config.wardTag,
                        parryCounterReady = combat.parryCounterReady,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 4.dp)
                    )

                    val effectiveEnemyDmg = ProgressionCalculator.effectiveIncomingDamage(
                        rawDamage = combat.enemy.config.attackDamage,
                        progression = combat.progression,
                        config = viewModel.progressionConfig
                    )
                    EnemyThreatBar(
                        enemy = combat.enemy,
                        effectiveAttackDamage = effectiveEnemyDmg,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .width(252.dp)
                    )

                    // Whisper-quiet top-right utility strip (48dp touch targets, zero decorative boxes)
                    Row(
                        modifier = Modifier.align(Alignment.TopEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        JokerRelicTray(
                            activeJokers = combat.activeJokers,
                            highlightedIds = uiState.highlightedJokerIds,
                            onOpenDossier = { viewModel.onToggleInventory(true, InventoryCategory.JOKERS) }
                        )

                        val hasUnspentPts = combat.progression.unspentAttributePoints > 0
                        val openAttrCd = stringResource(R.string.cd_open_attributes)
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable { viewModel.onToggleAttributes(true) }
                                .padding(horizontal = 8.dp)
                                .testTag("attributes_button")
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
                                    color = if (hasUnspentPts) AuteurOchreBright else AuteurBoneDim,
                                    shadow = CombatTextShadow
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

                        IconButton(
                            onClick = { viewModel.onToggleInventory(true) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("inventory_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Inventory2,
                                contentDescription = stringResource(R.string.cd_open_inventory),
                                tint = AuteurBoneDim,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        IconButton(
                            onClick = { viewModel.onToggleMute() },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("mute_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isMuted) {
                                    Icons.AutoMirrored.Filled.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                },
                                contentDescription = stringResource(R.string.cd_toggle_sound),
                                tint = if (uiState.isMuted) AuteurAshQuiet else AuteurBoneDim,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                // MIDDLE SPACE: Unobstructed stage — razor Parry rail appears ONLY in lower clearing during telegraph
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = combat.phase == CombatPhase.ENEMY_TELEGRAPH,
                        enter = fadeIn(tween(90)),
                        exit = fadeOut(tween(90))
                    ) {
                        ParryTimingGauge(
                            progress = uiState.parryProgress,
                            windowStart = combat.enemy.config.parryWindowStart,
                            windowEnd = combat.enemy.config.parryWindowEnd,
                            attackLabel = combat.enemy.config.attackLabel,
                            hasCardsForParry = combat.activeWeaponAmmo.hasHandCards,
                            onTapParry = { viewModel.onParryPressed() },
                            modifier = Modifier
                                .fillMaxWidth(0.46f)
                                .padding(bottom = 0.dp)
                                .testTag("parry_gauge_bar")
                        )
                    }
                }

                // BOTTOM FOREGROUND: Frameless Integrated Weapon Strip | Fanned Physical Hand | Primary Action
                val aimBonus = ProgressionCalculator.aimWeaponDamageBonus(
                    progression = combat.progression,
                    config = viewModel.progressionConfig
                )
                BottomCombatConsole(
                    combat = combat,
                    weapons = viewModel.weaponConfigs,
                    aimDamageBonus = aimBonus,
                    onSwitchWeapon = viewModel::onSwitchWeapon,
                    onCardClicked = viewModel::onCardClicked,
                    onClearSelection = viewModel::onClearSelection,
                    onFireClicked = viewModel::onFireClicked,
                    onReloadClicked = viewModel::onReloadClicked,
                    onDiscardClicked = viewModel::onDiscardClicked,
                    onParryClicked = viewModel::onParryPressed
                )
            }

            // LAYER 5: Encounter Victory / Game Over Dossier Overlay
            if (!uiState.isTitleMenuOpen &&
                (combat.phase == CombatPhase.ENCOUNTER_VICTORY || combat.phase == CombatPhase.GAME_OVER)
            ) {
                EncounterOutcomeOverlay(
                    combat = combat,
                    saveStatusMessage = uiState.saveStatusMessage,
                    onManualSave = viewModel::onManualSave,
                    onReturnToMenu = viewModel::onReturnToTitleMenu,
                    onReturnToExploration = viewModel::onReturnToExploration,
                    onOpenAttributes = { viewModel.onToggleAttributes(true) },
                    onOpenInventory = { viewModel.onToggleInventory(true) },
                    onNewRun = viewModel::onStartNewRun
                )
            }
        } // end combat viewport branch

        // LAYER 5B: Visual Transition Overlay between Top-Down Exploration and First-Person Combat
        AnimatedVisibility(
            visible = uiState.encounterTransition != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(190))
        ) {
            uiState.encounterTransition?.let { transition ->
                EncounterTransitionOverlay(transition = transition)
            }
        }

        // LAYER 6: Title / Entry Menu (Nueva partida & Continuar)
        if (uiState.isTitleMenuOpen) {
            TitleMenuOverlay(
                saveSummary = uiState.saveSummary,
                corruptedSaveMessage = uiState.saveCorruptedMessage,
                onContinueGame = viewModel::onContinueSavedGame,
                onNewGame = viewModel::onStartNewRun
            )
        }

        // Centralized General Inventory Modal (Weapons, Ammo, Jokers, Medical Supplies)
        if (uiState.isInventoryOpen) {
            val inventorySnapshot = remember(combat) {
                viewModel.buildInventorySnapshot(combat)
            }
            GeneralInventoryDialog(
                snapshot = inventorySnapshot,
                selectedCategory = uiState.selectedInventoryCategory,
                stats = combat.stats,
                canSaveManually = combat.canSaveManually,
                saveStatusMessage = uiState.saveStatusMessage,
                onSelectCategory = viewModel::onSelectInventoryCategory,
                onSwitchWeapon = viewModel::onSwitchWeapon,
                onToggleJoker = viewModel::onToggleJoker,
                onUseHealingItem = viewModel::onUseHealingItem,
                onManualSave = viewModel::onManualSave,
                onReturnToMenu = viewModel::onReturnToTitleMenu,
                onResetRun = viewModel::onStartNewRun,
                onDismiss = { viewModel.onToggleInventory(false) }
            )
        }

        // Detective Profile & Attributes Modal (Level, XP, 6 attributes & point allocation)
        if (uiState.isAttributesOpen) {
            PlayerAttributesDialog(
                state = combat,
                baseMaxHp = viewModel.baseMaxHp,
                progressionConfig = viewModel.progressionConfig,
                onAllocateAttribute = viewModel::onAllocateAttribute,
                onDismiss = { viewModel.onToggleAttributes(false) }
            )
        }

        // Investigation Notebook Modal (Clues, Documents, Evidences, Keys, Puzzles)
        if (uiState.isNotebookOpen) {
            InvestigationNotebookDialog(
                content = viewModel.investigationContentBundle,
                state = uiState.investigationState,
                canAttemptPuzzle = viewModel::canAttemptPuzzle,
                onDismiss = { viewModel.onToggleNotebook(false) }
            )
        }

        // World Inspection Detail Modal
        uiState.activeInspectionModal?.let { modal ->
            InspectionDetailDialog(
                inspection = modal.inspection,
                discoveredEvidence = modal.discoveredEvidence,
                xpGained = modal.xpGained,
                onDismiss = viewModel::onDismissInspection
            )
        }

        // Configurable JSON Puzzle Modal
        uiState.activePuzzleModal?.let { modal ->
            ConfigurablePuzzleDialog(
                puzzle = modal.puzzle,
                isSolved = modal.isSolved,
                feedbackMessage = modal.feedbackMessage,
                onSubmit = { submission ->
                    viewModel.onSubmitPuzzleAnswer(modal.puzzle.id, submission)
                },
                onDismiss = viewModel::onDismissPuzzle
            )
        }
    }
}

@Composable
private fun BottomCombatConsole(
    combat: CombatState,
    weapons: Map<WeaponId, com.example.combat.model.WeaponConfig>,
    aimDamageBonus: Int,
    onSwitchWeapon: (WeaponId) -> Unit,
    onCardClicked: (String) -> Unit,
    onClearSelection: () -> Unit,
    onFireClicked: () -> Unit,
    onReloadClicked: () -> Unit,
    onDiscardClicked: () -> Unit,
    onParryClicked: () -> Unit
) {
    val isPlayerTurn = combat.phase == CombatPhase.PLAYER_TURN
    val isParryPhase = combat.phase == CombatPhase.ENEMY_TELEGRAPH
    val activeAmmo = combat.activeWeaponAmmo
    val activeWeaponCfg = weapons.getValue(combat.equippedWeaponId)
    val activeHand = activeAmmo.hand
    val emptySlots = (activeWeaponCfg.handSize - activeHand.size).coerceAtLeast(0)
    val preview = combat.previewDamage
    val hasSelection = combat.selectedCardIds.isNotEmpty()
    val canFire = isPlayerTurn && (preview != null || activeAmmo.isDepleted)
    val canReload = isPlayerTurn && emptySlots > 0 && activeAmmo.reserve.isNotEmpty()
    val canDiscard = isPlayerTurn && hasSelection && activeAmmo.reserve.size >= combat.selectedCardIds.size
    val reloadCount = minOf(emptySlots, activeAmmo.reserve.size)

    // Frameless bottom foreground — zero giant boxed container
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 2.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // LEFT: Frameless Weapon Strip
        WeaponSwitchCluster(
            equippedWeaponId = combat.equippedWeaponId,
            weapons = weapons,
            ammoStates = combat.weaponStates,
            canSwitch = isPlayerTurn,
            onSelectWeapon = onSwitchWeapon,
            aimDamageBonus = aimDamageBonus,
            modifier = Modifier.width(114.dp)
        )

        // CENTER: Floating Balatro Equation (unboxed, whisper-clean) + Fanned Physical Hand
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Contextual floating readout — completely invisible during idle so the corridor breathes
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    preview != null -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = preview.combo.config.shortLabel,
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    letterSpacing = 1.4.sp,
                                    color = AuteurOchreBright,
                                    shadow = CombatTextShadow
                                )
                            )
                            Text(
                                text = "${preview.totalFlatBeforeMult} × ${formatMult(preview.totalMultiplier)}",
                                style = TextStyle(
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 11.sp,
                                    color = AuteurInkPaper,
                                    shadow = CombatTextShadow
                                )
                            )
                            if (preview.triggeredJokers.isNotEmpty()) {
                                Text(
                                    text = "· J×${preview.triggeredJokers.size}",
                                    style = TextStyle(
                                        fontFamily = ForensicMonoFont,
                                        fontSize = 10.sp,
                                        color = AuteurOchre,
                                        shadow = CombatTextShadow
                                    )
                                )
                            }
                            Text(
                                text = "→ ${preview.finalDamage}",
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = AuteurOchreBright,
                                    shadow = CombatTextShadow
                                )
                            )
                            if (isPlayerTurn) {
                                Text(
                                    text = "×",
                                    style = TextStyle(
                                        fontFamily = TacticalCondensedFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = AuteurBoneDim,
                                        shadow = CombatTextShadow
                                    ),
                                    modifier = Modifier
                                        .clickable(onClick = onClearSelection)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                        .testTag("clear_selection_btn")
                                )
                            }
                        }
                    }

                    hasSelection && canDiscard -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${combat.selectedCardIds.size} SELECCIONADAS · DESCARTAR O COMPLETAR MANO",
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.sp,
                                    color = AuteurBoneDim,
                                    shadow = CombatTextShadow
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isPlayerTurn) {
                                Text(
                                    text = "×",
                                    style = TextStyle(
                                        fontFamily = TacticalCondensedFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = AuteurBoneDim,
                                        shadow = CombatTextShadow
                                    ),
                                    modifier = Modifier
                                        .clickable(onClick = onClearSelection)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                        .testTag("clear_selection_btn")
                                )
                            }
                        }
                    }

                    hasSelection -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "SIN COMBINACIÓN · RESERVA INSUFICIENTE",
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.sp,
                                    color = AuteurVermilionBright,
                                    shadow = CombatTextShadow
                                ),
                                maxLines = 1
                            )
                            if (isPlayerTurn) {
                                Text(
                                    text = "×",
                                    style = TextStyle(
                                        fontFamily = TacticalCondensedFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = AuteurBoneDim,
                                        shadow = CombatTextShadow
                                    ),
                                    modifier = Modifier
                                        .clickable(onClick = onClearSelection)
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                        .testTag("clear_selection_btn")
                                )
                            }
                        }
                    }

                    activeHand.isEmpty() && activeAmmo.reserve.isNotEmpty() -> {
                        Text(
                            text = "MANO VACÍA · RECARGAR (+$reloadCount) O CAMBIAR ARMA",
                            style = TextStyle(
                                fontFamily = TacticalCondensedFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                letterSpacing = 1.sp,
                                color = AuteurOchre,
                                shadow = CombatTextShadow
                            ),
                            maxLines = 1
                        )
                    }
                }
            }

            // Physical fanned playing card hand integrated directly over the corridor foreground
            if (activeAmmo.isDepleted) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "SIN MUNICIÓN · CAMBIA DE ARMA O USA CULATAZO",
                        style = TextStyle(
                            fontFamily = EditorialSerifFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            letterSpacing = 1.4.sp,
                            color = AuteurVermilionBright,
                            shadow = CombatTextShadow
                        ),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val totalSlots = activeHand.size + emptySlots
                val midIndex = (totalSlots - 1) / 2f
                Row(
                    modifier = Modifier
                        .height(98.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                        .testTag("active_hand_row"),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    activeHand.forEachIndexed { index, card ->
                        val selIndex = combat.selectedCardIds.indexOf(card.id)
                        val delta = index - midIndex
                        val fanAngle = (delta * 1.8f).coerceIn(-6f, 6f)
                        val fanArc = (abs(delta) * 1.4f).coerceAtMost(5f)
                        ForensicPlayingCard(
                            card = card,
                            isSelected = selIndex >= 0,
                            selectionIndex = selIndex,
                            enabled = isPlayerTurn,
                            onClick = { onCardClicked(card.id) },
                            fanAngleDeg = fanAngle,
                            fanArcOffsetDp = fanArc
                        )
                    }
                    repeat(emptySlots) { slotIndex ->
                        Box(
                            modifier = Modifier
                                .padding(bottom = 2.dp)
                                .width(50.dp)
                                .height(72.dp)
                                .border(0.75.dp, AuteurHairline, RoundedCornerShape(2.dp))
                                .testTag("empty_hand_slot_$slotIndex"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "·",
                                fontFamily = ForensicMonoFont,
                                fontSize = 14.sp,
                                color = AuteurAshQuiet.copy(alpha = 0.55f)
                            )
                        }
                    }
                }
            }
        }

        // RIGHT: Disciplined Action Hierarchy (1 stark CTA + 2 quiet unboxed secondary actions)
        Column(
            modifier = Modifier.width(148.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.End
        ) {
            if (isParryPhase) {
                Button(
                    onClick = onParryClicked,
                    enabled = activeAmmo.hasHandCards,
                    shape = RoundedCornerShape(2.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AuteurOchreBright,
                        contentColor = AuteurVoid,
                        disabledContainerColor = AuteurControlMuted,
                        disabledContentColor = AuteurAshQuiet
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .testTag("parry_button")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.combat_parry),
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            letterSpacing = 2.sp
                        )
                        Text(
                            text = if (activeAmmo.hasHandCards) "-1 CARTA" else "MANO VACÍA",
                            fontFamily = ForensicMonoFont,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (activeAmmo.hasHandCards) Color(0xFF2B1B0B) else AuteurAshQuiet
                        )
                    }
                }
            } else {
                // Primary CTA: matte vermilion plate, zero competing yellow border
                Button(
                    onClick = onFireClicked,
                    enabled = canFire,
                    shape = RoundedCornerShape(2.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AuteurVermilion,
                        contentColor = AuteurInkPaper,
                        disabledContainerColor = AuteurControlMuted,
                        disabledContentColor = AuteurAshQuiet
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("fire_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (preview != null) {
                            Arrangement.SpaceBetween
                        } else {
                            Arrangement.Center
                        }
                    ) {
                        Text(
                            text = if (activeAmmo.isDepleted) {
                                "CULATAZO"
                            } else {
                                stringResource(R.string.combat_fire)
                            },
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            letterSpacing = 1.6.sp,
                            maxLines = 1
                        )
                        if (preview != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(18.dp)
                                        .background(AuteurInkPaper.copy(alpha = 0.35f))
                                )
                                Text(
                                    text = "${preview.finalDamage}",
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = AuteurOchreBright
                                )
                            }
                        }
                    }
                }

                // Quiet unboxed hairline secondary controls (Reload & Discard)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuietActionLink(
                        label = "RECARGAR",
                        badge = if (canReload) "+$reloadCount" else null,
                        enabled = canReload,
                        accentColor = AuteurOchreBright,
                        onClick = onReloadClicked,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reload_button")
                    )
                    QuietActionLink(
                        label = "DESCARTAR",
                        badge = if (canDiscard) "${combat.selectedCardIds.size}" else null,
                        enabled = canDiscard,
                        accentColor = AuteurInkPaper,
                        onClick = onDiscardClicked,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("discard_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun QuietActionLink(
    label: String,
    badge: String?,
    enabled: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lineColor = if (enabled) accentColor.copy(alpha = 0.65f) else AuteurHairline
    val textColor = if (enabled) AuteurInkPaper else AuteurAshQuiet

    Box(
        modifier = modifier
            .height(40.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .drawBehind {
                val y = size.height - 3.dp.toPx()
                drawLine(
                    color = lineColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = if (enabled) 1.5.dp.toPx() else 0.75.dp.toPx()
                )
            }
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = TacticalCondensedFont,
                    fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = textColor,
                    shadow = CombatTextShadow
                ),
                maxLines = 1
            )
            if (badge != null) {
                Text(
                    text = badge,
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        color = accentColor,
                        shadow = CombatTextShadow
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FloatingCombatBanner(
    cue: FloatingDamageCue,
    modifier: Modifier = Modifier
) {
    val accent = when {
        cue.isHeal -> HorrorEcgFine
        cue.isParryBlock -> AuteurOchreBright
        cue.isPlayerHit -> AuteurVermilionBright
        else -> AuteurInkPaper
    }
    Column(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = when {
                cue.isHeal -> "+${cue.amount}"
                cue.isParryBlock -> "BLOQUEADO"
                cue.isPlayerHit -> "-${cue.amount}"
                else -> "-${cue.amount}"
            },
            style = TextStyle(
                fontFamily = TacticalCondensedFont,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                letterSpacing = 1.4.sp,
                color = accent,
                shadow = Shadow(
                    color = Color(0xF0000000),
                    offset = Offset(0f, 2f),
                    blurRadius = 6f
                )
            )
        )
        Text(
            text = cue.subtitle.uppercase(),
            style = TextStyle(
                fontFamily = ForensicMonoFont,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                color = AuteurBoneDim,
                shadow = CombatTextShadow
            )
        )
    }
}

@Composable
private fun EncounterOutcomeOverlay(
    combat: CombatState,
    saveStatusMessage: String?,
    onManualSave: () -> Unit,
    onReturnToMenu: () -> Unit,
    onReturnToExploration: () -> Unit,
    onOpenAttributes: () -> Unit,
    onOpenInventory: () -> Unit,
    onNewRun: () -> Unit
) {
    val isVictory = combat.phase == CombatPhase.ENCOUNTER_VICTORY
    val pistolAmmo = combat.weaponStates.getValue(WeaponId.PISTOL)
    val shotgunAmmo = combat.weaponStates.getValue(WeaponId.SHOTGUN)
    val xpGain = combat.lastExperienceGain
    val hasUnspentPts = combat.progression.unspentAttributePoints > 0
    val accent = if (isVictory) AuteurOchreBright else AuteurVermilionBright

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE6060709)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isVictory) {
                    stringResource(R.string.combat_victory_title)
                } else {
                    stringResource(R.string.combat_defeat_title)
                },
                fontFamily = EditorialSerifFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                letterSpacing = 2.8.sp,
                color = accent,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(1.dp)
                    .background(accent.copy(alpha = 0.55f))
            )

            if (isVictory && xpGain != null) {
                val levelSuffix = if (xpGain.levelsGained > 0) {
                    " · NIVEL ${xpGain.newLevel} (+${xpGain.attributePointsAwarded} PTO)"
                } else {
                    " · NV ${combat.progression.level} (${combat.progression.currentXp}/${combat.progression.xpToNextLevel})"
                }
                Text(
                    text = "+${xpGain.xpGained} XP$levelSuffix",
                    fontFamily = TacticalCondensedFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    letterSpacing = 1.2.sp,
                    color = if (xpGain.levelsGained > 0) AuteurOchreBright else HorrorEcgFine,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("victory_xp_banner")
                )
            }

            if (isVictory && !saveStatusMessage.isNullOrBlank()) {
                Text(
                    text = saveStatusMessage,
                    fontFamily = ForensicMonoFont,
                    fontSize = 10.sp,
                    color = AuteurOchre,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("victory_save_status")
                )
            }

            // Unboxed horizontal survival ledger separated by crisp hairlines
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(AuteurHairline)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatChip("NIVEL", "${combat.progression.level}")
                StatChip("SALUD", "${combat.playerHp}/${combat.playerMaxHp}")
                StatChip("PISTOLA", "${pistolAmmo.hand.size}/${pistolAmmo.reserve.size}")
                StatChip("ESCOPETA", "${shotgunAmmo.hand.size}/${shotgunAmmo.reserve.size}")
                StatChip("CURAS", "${combat.totalHealingItems}")
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(AuteurHairline)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onReturnToMenu,
                    shape = RoundedCornerShape(2.dp),
                    border = BorderStroke(0.75.dp, AuteurHairline),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(0.72f)
                        .height(48.dp)
                        .testTag("return_to_title_btn")
                ) {
                    Text(
                        text = stringResource(R.string.menu_return_title),
                        fontFamily = TacticalCondensedFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp,
                        color = AuteurBoneDim,
                        maxLines = 1
                    )
                }

                if (isVictory) {
                    OutlinedButton(
                        onClick = onManualSave,
                        enabled = combat.canSaveManually,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(0.75.dp, AuteurOchre.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(48.dp)
                            .testTag("manual_save_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = null,
                            tint = AuteurOchreBright,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_save_manual),
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            letterSpacing = 0.8.sp,
                            color = AuteurOchreBright,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenAttributes,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(
                            width = if (hasUnspentPts) 1.dp else 0.75.dp,
                            color = if (hasUnspentPts) AuteurOchreBright else AuteurHairline
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .height(48.dp)
                            .testTag("victory_attributes_btn")
                    ) {
                        Text(
                            text = if (hasUnspentPts) "ATRIB. (+${combat.progression.unspentAttributePoints})" else "ATRIBUTOS",
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            letterSpacing = 0.8.sp,
                            color = if (hasUnspentPts) AuteurOchreBright else AuteurInkPaper,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenInventory,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(0.75.dp, AuteurHairline),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(48.dp)
                            .testTag("victory_inventory_btn")
                    ) {
                        Text(
                            text = "INVENTARIO",
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            letterSpacing = 0.8.sp,
                            color = AuteurInkPaper,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = onReturnToExploration,
                        shape = RoundedCornerShape(2.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuteurVermilion,
                            contentColor = AuteurInkPaper
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("victory_explore_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.exploration_return),
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            letterSpacing = 1.2.sp,
                            color = AuteurInkPaper,
                            maxLines = 1
                        )
                    }
                } else {
                    Button(
                        onClick = onNewRun,
                        shape = RoundedCornerShape(2.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuteurVermilion,
                            contentColor = AuteurInkPaper
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("new_run_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = AuteurInkPaper,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.menu_new_game),
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            letterSpacing = 1.4.sp,
                            color = AuteurInkPaper,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            fontFamily = ForensicMonoFont,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp,
            color = AuteurAshQuiet
        )
        Text(
            text = value,
            fontFamily = TacticalCondensedFont,
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp,
            color = AuteurInkPaper
        )
    }
}

@Composable
private fun EncounterTransitionOverlay(
    transition: EncounterTransitionState
) {
    val isEnteringCombat = transition.mode == EncounterTransitionMode.ENTERING_COMBAT
    val accent = if (isEnteringCombat) AuteurVermilionBright else AuteurOchreBright

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    0.0f to if (isEnteringCombat) Color(0xF2140709) else Color(0xF212100B),
                    0.45f to Color(0xFA050608),
                    1.0f to Color(0xFF020304)
                )
            )
            .testTag("encounter_transition_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = transition.title,
                fontFamily = EditorialSerifFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                letterSpacing = 3.sp,
                color = accent,
                textAlign = TextAlign.Center
            )
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(1.dp)
                    .background(accent.copy(alpha = 0.6f))
            )
            Text(
                text = transition.subtitle,
                fontFamily = ForensicMonoFont,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
                color = AuteurBoneDim,
                textAlign = TextAlign.Center
            )
        }
    }
}
