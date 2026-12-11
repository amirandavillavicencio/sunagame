package com.example.ui.combat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.combat.model.CombatStats
import com.example.combat.model.GeneralInventorySnapshot
import com.example.combat.model.HealingItemType
import com.example.combat.model.InventoryCategory
import com.example.combat.model.WeaponId
import com.example.ui.theme.AuteurAshQuiet
import com.example.ui.theme.AuteurBoneDim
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

/**
 * Full-bleed auteur survival-horror General Inventory for Suna Detective.
 * Harmonized with CombatScreen and ExplorationViewport: frameless editorial header,
 * slim left dossier index, open material workspace, and comfortable 48dp+ landscape touch controls.
 * Reads exclusively from GeneralInventorySnapshot without altering any game logic or data.
 */
@Composable
fun GeneralInventoryDialog(
    snapshot: GeneralInventorySnapshot,
    selectedCategory: InventoryCategory,
    stats: CombatStats,
    canSaveManually: Boolean,
    saveStatusMessage: String?,
    onSelectCategory: (InventoryCategory) -> Unit,
    onSwitchWeapon: (WeaponId) -> Unit,
    onToggleJoker: (String) -> Unit,
    onUseHealingItem: (HealingItemType) -> Unit,
    onManualSave: () -> Unit,
    onReturnToMenu: () -> Unit,
    onResetRun: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        0.0f to Color(0xF7111514),
                        0.72f to Color(0xFA090B0C),
                        1.0f to Color(0xFC050607)
                    )
                )
                .testTag("general_inventory_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                // TOP STRIP: Editorial Title + Frameless Clinical Vitals (Left) | Quiet System Actions (Right)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "INVENTARIO",
                            style = TextStyle(
                                fontFamily = EditorialSerifFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 20.sp,
                                letterSpacing = 2.4.sp,
                                color = AuteurInkPaper
                            )
                        )

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(AuteurHairline)
                        )

                        InventoryVitalReadout(
                            hp = snapshot.playerHp,
                            maxHp = snapshot.playerMaxHp
                        )
                    }

                    // Frameless 48dp touch targets (zero boxes)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(enabled = canSaveManually, onClick = onManualSave)
                                .padding(horizontal = 10.dp)
                                .testTag("inventory_manual_save_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val tint = if (canSaveManually) AuteurOchreBright else AuteurAshQuiet.copy(alpha = 0.5f)
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = "Guardar partida",
                                tint = tint,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "GUARDAR",
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    letterSpacing = 1.1.sp,
                                    color = tint
                                )
                            )
                        }

                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(onClick = onReturnToMenu)
                                .padding(horizontal = 10.dp)
                                .testTag("inventory_menu_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "MENÚ",
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    letterSpacing = 1.1.sp,
                                    color = AuteurBoneDim
                                )
                            )
                        }

                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(onClick = onResetRun)
                                .padding(horizontal = 10.dp)
                                .testTag("inventory_reset_run_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "NUEVA",
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    letterSpacing = 1.1.sp,
                                    color = AuteurVermilionBright.copy(alpha = 0.88f)
                                )
                            )
                        }

                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .width(1.dp)
                                .height(18.dp)
                                .background(AuteurHairline)
                        )

                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 10.dp)
                                .testTag("close_inventory_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Cerrar inventario",
                                tint = AuteurInkPaper,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "CERRAR",
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    letterSpacing = 1.2.sp,
                                    color = AuteurInkPaper
                                )
                            )
                        }
                    }
                }

                HairlineRule(modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))

                // MAIN WORKSPACE: Slim frameless left dossier index + generous open material pane
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    // Left Editorial Index Rail (148dp, zero box border, fits all 4 categories with air)
                    Column(
                        modifier = Modifier
                            .width(148.dp)
                            .fillMaxHeight()
                            .padding(end = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            InventoryCategory.entries.forEach { category ->
                                val selected = selectedCategory == category
                                val countBadge = when (category) {
                                    InventoryCategory.WEAPONS -> "${snapshot.weapons.size}"
                                    InventoryCategory.AMMO -> "${snapshot.totalAmmoRemaining}"
                                    InventoryCategory.JOKERS -> "${snapshot.equippedJokerCount}/${snapshot.maxEquippedJokers}"
                                    InventoryCategory.MEDICAL_SUPPLIES -> "${snapshot.totalMedicalSupplies}"
                                }
                                CategoryIndexItem(
                                    category = category,
                                    count = countBadge,
                                    isSelected = selected,
                                    onClick = { onSelectCategory(category) }
                                )
                            }
                        }

                        // Quiet archival run ledger & save state whisper at base of left rail
                        Column(
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "COMB ${stats.encountersCleared} · DISP ${stats.shotsFired}",
                                style = TextStyle(
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 8.sp,
                                    letterSpacing = 0.4.sp,
                                    color = AuteurAshQuiet
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = "PARRY ${stats.parriesLanded}/${stats.parriesAttempted}",
                                style = TextStyle(
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 8.sp,
                                    letterSpacing = 0.4.sp,
                                    color = AuteurAshQuiet
                                ),
                                maxLines = 1
                            )
                            val saveNote = when {
                                !saveStatusMessage.isNullOrBlank() -> saveStatusMessage
                                !canSaveManually -> "Guardado bloqueado"
                                else -> "Guardado listo"
                            }
                            Text(
                                text = saveNote,
                                style = TextStyle(
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 8.sp,
                                    color = if (canSaveManually) AuteurOchre else AuteurAshQuiet
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("inventory_save_status")
                            )
                        }
                    }

                    // Single whisper-thin vertical divider separating index from open workspace
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(AuteurHairline)
                    )

                    // Open Material Detail Workspace (zero outer box, generous breathing room)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 18.dp, end = 4.dp)
                    ) {
                        when (selectedCategory) {
                            InventoryCategory.WEAPONS -> WeaponsCategoryPane(
                                snapshot = snapshot,
                                onSwitchWeapon = onSwitchWeapon
                            )
                            InventoryCategory.AMMO -> AmmoCategoryPane(snapshot = snapshot)
                            InventoryCategory.JOKERS -> JokersCategoryPane(
                                snapshot = snapshot,
                                onToggleJoker = onToggleJoker
                            )
                            InventoryCategory.MEDICAL_SUPPLIES -> MedicalCategoryPane(
                                snapshot = snapshot,
                                onUseHealingItem = onUseHealingItem
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryIndexItem(
    category: InventoryCategory,
    count: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(if (isSelected) Color(0x1AC99646) else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag("inventory_tab_${category.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Signature vertical ochre accent bar on active category
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(24.dp)
                .background(if (isSelected) AuteurOchreBright else Color.Transparent)
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = category.shortLabel,
                style = TextStyle(
                    fontFamily = TacticalCondensedFont,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.sp,
                    letterSpacing = 1.4.sp,
                    color = if (isSelected) AuteurInkPaper else AuteurBoneDim
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = count,
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 10.sp,
                    color = if (isSelected) AuteurOchreBright else AuteurAshQuiet
                )
            )
        }
    }
}

@Composable
private fun InventoryVitalReadout(
    hp: Int,
    maxHp: Int
) {
    val fraction = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val ecgColor = when {
        fraction > 0.55f -> HorrorEcgFine
        fraction > 0.28f -> HorrorEcgCaution
        else -> HorrorEcgDanger
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Canvas(modifier = Modifier.size(width = 32.dp, height = 14.dp)) {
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
                color = ecgColor.copy(alpha = 0.90f),
                style = Stroke(width = 1.3f, cap = StrokeCap.Round)
            )
        }

        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "$hp",
                style = TextStyle(
                    fontFamily = TacticalCondensedFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    color = if (fraction <= 0.28f) AuteurVermilionBright else AuteurInkPaper
                )
            )
            Text(
                text = "/$maxHp",
                modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 10.sp,
                    color = AuteurAshQuiet
                )
            )
        }
    }
}
