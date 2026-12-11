package com.example.ui.combat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.combat.engine.ProgressionCalculator
import com.example.combat.model.CombatState
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.ProgressionConfig
import com.example.ui.theme.ForensicMonoFont
import com.example.ui.theme.HorrorAbyss
import com.example.ui.theme.HorrorAmber
import com.example.ui.theme.HorrorAmberGlow
import com.example.ui.theme.HorrorBoneText
import com.example.ui.theme.HorrorCrimson
import com.example.ui.theme.HorrorCrimsonBright
import com.example.ui.theme.HorrorEcgFine
import com.example.ui.theme.HorrorIronDark
import com.example.ui.theme.HorrorIronPanel
import com.example.ui.theme.HorrorMutedAsh
import com.example.ui.theme.HorrorRustBorder
import com.example.ui.theme.HorrorSteelBorder
import com.example.ui.theme.PixelHeaderFont
import com.example.ui.theme.RetroTerminalFont
import kotlin.math.roundToInt

/**
 * Simple survival-horror dossier overlay to inspect Suna's level, experience,
 * six core attributes, and allocate available attribute points.
 */
@Composable
fun PlayerAttributesDialog(
    state: CombatState,
    baseMaxHp: Int,
    progressionConfig: ProgressionConfig,
    onAllocateAttribute: (PlayerAttribute) -> Unit,
    onDismiss: () -> Unit
) {
    val prog = state.progression
    val canAllocate = state.canAllocateAttributes

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.86f)
                .background(HorrorIronDark, RoundedCornerShape(4.dp))
                .border(2.dp, HorrorRustBorder, RoundedCornerShape(4.dp))
                .padding(14.dp)
                .testTag("attributes_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header: Detective level, XP bar, available points & close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "FICHA DE SUNA · NIVEL ${prog.level}",
                                fontFamily = PixelHeaderFont,
                                fontSize = 13.sp,
                                color = HorrorAmberGlow,
                                modifier = Modifier.testTag("attributes_level_text")
                            )
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (prog.unspentAttributePoints > 0) Color(0xFF3A2410) else HorrorIronPanel,
                                        RoundedCornerShape(3.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (prog.unspentAttributePoints > 0) HorrorAmberGlow else HorrorSteelBorder,
                                        RoundedCornerShape(3.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                    .testTag("attributes_unspent_points")
                            ) {
                                Text(
                                    text = "PUNTOS DISP.: ${prog.unspentAttributePoints}",
                                    fontFamily = PixelHeaderFont,
                                    fontSize = 9.sp,
                                    color = if (prog.unspentAttributePoints > 0) HorrorAmberGlow else HorrorMutedAsh
                                )
                            }
                        }

                        // XP progress strip
                        Row(
                            modifier = Modifier.fillMaxWidth(0.85f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(10.dp)
                                    .background(HorrorAbyss, RoundedCornerShape(2.dp))
                                    .border(1.dp, HorrorSteelBorder, RoundedCornerShape(2.dp))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(prog.xpProgressFraction)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(HorrorAmber, HorrorAmberGlow)
                                            )
                                        )
                                )
                            }
                            Text(
                                text = "XP ${prog.currentXp}/${prog.xpToNextLevel} · TOTAL ${prog.totalXpEarned}",
                                fontFamily = ForensicMonoFont,
                                fontSize = 10.sp,
                                color = HorrorBoneText,
                                modifier = Modifier.testTag("attributes_xp_text")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(1.dp, HorrorSteelBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("close_attributes_btn")
                    ) {
                        Text(
                            text = "CERRAR",
                            fontFamily = PixelHeaderFont,
                            fontSize = 10.sp,
                            color = HorrorBoneText
                        )
                    }
                }

                // Six attributes arranged in 2 columns x 3 rows for crisp widescreen scanning
                val rows = PlayerAttribute.entries.chunked(2)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { attribute ->
                                val points = prog.attributeLevel(attribute)
                                val effectLine = formatAttributeBonus(
                                    attribute = attribute,
                                    points = points,
                                    baseMaxHp = baseMaxHp,
                                    progressionConfig = progressionConfig,
                                    state = state
                                )
                                AttributeCard(
                                    attribute = attribute,
                                    points = points,
                                    effectLine = effectLine,
                                    canAllocate = canAllocate,
                                    onAllocate = { onAllocateAttribute(attribute) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Footer reminder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(HorrorAbyss, RoundedCornerShape(3.dp))
                        .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Los puntos no asignados se conservan. Subir de nivel no recupera salud ni munición.",
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = HorrorMutedAsh,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SALUD ${state.playerHp}/${state.playerMaxHp}",
                        fontFamily = PixelHeaderFont,
                        fontSize = 9.sp,
                        color = HorrorEcgFine
                    )
                }
            }
        }
    }
}

@Composable
private fun AttributeCard(
    attribute: PlayerAttribute,
    points: Int,
    effectLine: String,
    canAllocate: Boolean,
    onAllocate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .background(HorrorIronPanel, RoundedCornerShape(3.dp))
            .border(
                width = 1.dp,
                color = if (points > 0) HorrorAmber.copy(alpha = 0.7f) else HorrorSteelBorder,
                shape = RoundedCornerShape(3.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("attribute_row_${attribute.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = attribute.shortCode,
                    fontFamily = PixelHeaderFont,
                    fontSize = 9.sp,
                    color = HorrorAmber
                )
                Text(
                    text = attribute.displayName.uppercase(),
                    fontFamily = PixelHeaderFont,
                    fontSize = 10.sp,
                    color = HorrorBoneText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = attribute.description,
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                color = HorrorMutedAsh,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = effectLine,
                fontFamily = ForensicMonoFont,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (points > 0) HorrorAmberGlow else HorrorBoneText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$points",
                fontFamily = RetroTerminalFont,
                fontSize = 24.sp,
                color = if (points > 0) HorrorAmberGlow else HorrorBoneText,
                modifier = Modifier.testTag("attribute_value_${attribute.name.lowercase()}")
            )

            Button(
                onClick = onAllocate,
                enabled = canAllocate,
                shape = RoundedCornerShape(3.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = HorrorCrimson,
                    contentColor = HorrorBoneText,
                    disabledContainerColor = HorrorAbyss,
                    disabledContentColor = HorrorMutedAsh
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (canAllocate) HorrorAmberGlow else HorrorSteelBorder
                ),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("allocate_attr_${attribute.name.lowercase()}")
            ) {
                Text(
                    text = "+1",
                    fontFamily = PixelHeaderFont,
                    fontSize = 11.sp
                )
            }
        }
    }
}

private fun formatAttributeBonus(
    attribute: PlayerAttribute,
    points: Int,
    baseMaxHp: Int,
    progressionConfig: ProgressionConfig,
    state: CombatState
): String = when (attribute) {
    PlayerAttribute.VITALITY -> {
        val maxHp = ProgressionCalculator.effectiveMaxHp(baseMaxHp, state.progression, progressionConfig)
        val bonus = points * progressionConfig.vitalityMaxHpPerPoint
        "VIDA MÁX.: $maxHp (+$bonus HP)"
    }
    PlayerAttribute.AIM -> {
        val bonus = ProgressionCalculator.aimWeaponDamageBonus(state.progression, progressionConfig)
        "DAÑO BASE ARMAS: +$bonus"
    }
    PlayerAttribute.DEFENSE -> {
        val red = points * progressionConfig.defenseDamageReductionPerPoint
        "REDUCCIÓN DE DAÑO: -$red (MÍN. ${progressionConfig.defenseMinDamageTaken})"
    }
    PlayerAttribute.LUCK -> {
        val pct = (ProgressionCalculator.specialCardFindChance(state.progression, progressionConfig) * 100f).roundToInt()
        "CARTAS ESPECIALES: $pct%"
    }
    PlayerAttribute.INTELLIGENCE -> {
        val pct = (points * progressionConfig.intelligenceComboMultiplierPerPoint * 100f).roundToInt()
        "COMBINACIONES CARIOCA: +$pct% MULT."
    }
    PlayerAttribute.MEDICINE -> {
        val pct = (points * progressionConfig.medicineHealBonusPercentPerPoint * 100f).roundToInt()
        "CURACIÓN OBJETOS: +$pct%"
    }
}
