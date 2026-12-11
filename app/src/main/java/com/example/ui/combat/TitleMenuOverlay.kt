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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.combat.save.SaveSummary
import com.example.combat.save.SaveTrigger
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

/**
 * Sober survival-horror entry overlay offering Nueva partida and Continuar
 * backed strictly by local persistent storage (offline, no user account required).
 */
@Composable
fun TitleMenuOverlay(
    saveSummary: SaveSummary?,
    corruptedSaveMessage: String?,
    onContinueGame: () -> Unit,
    onNewGame: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color(0xE8060709),
                    0.5f to Color(0xD80A0B0E),
                    1.0f to Color(0xF5060709)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("title_menu_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .background(HorrorIronDark.copy(alpha = 0.96f), RoundedCornerShape(4.dp))
                .border(2.dp, HorrorRustBorder, RoundedCornerShape(4.dp))
                .padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left dossier column: Title & local save snapshot
            Column(
                modifier = Modifier.weight(1.25f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.app_name).uppercase(),
                        fontFamily = PixelHeaderFont,
                        fontSize = 18.sp,
                        color = HorrorAmberGlow
                    )
                    Text(
                        text = stringResource(R.string.save_menu_subtitle),
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = HorrorMutedAsh
                    )
                }

                when {
                    saveSummary != null -> {
                        SavedFileSummaryCard(summary = saveSummary)
                    }
                    corruptedSaveMessage != null -> {
                        CorruptedSaveBanner(reason = corruptedSaveMessage)
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(HorrorIronPanel, RoundedCornerShape(3.dp))
                                .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                                .padding(12.dp)
                                .testTag("no_save_banner")
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.save_no_file_title),
                                    fontFamily = PixelHeaderFont,
                                    fontSize = 10.sp,
                                    color = HorrorBoneText
                                )
                                Text(
                                    text = stringResource(R.string.save_no_file_desc),
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 10.sp,
                                    color = HorrorMutedAsh
                                )
                            }
                        }
                    }
                }
            }

            // Right action column: Continuar & Nueva partida (52dp+ touch targets)
            Column(
                modifier = Modifier.weight(0.85f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val canContinue = saveSummary != null
                Button(
                    onClick = onContinueGame,
                    enabled = canContinue,
                    shape = RoundedCornerShape(3.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HorrorCrimson,
                        contentColor = HorrorBoneText,
                        disabledContainerColor = HorrorIronPanel,
                        disabledContentColor = HorrorMutedAsh
                    ),
                    border = BorderStroke(
                        width = if (canContinue) 1.5.dp else 1.dp,
                        color = if (canContinue) HorrorAmberGlow else HorrorSteelBorder
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("continue_game_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.menu_continue_game),
                        fontFamily = PixelHeaderFont,
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = onNewGame,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(1.5.dp, HorrorAmber),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("new_game_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = HorrorAmberGlow,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.menu_new_game),
                        fontFamily = PixelHeaderFont,
                        fontSize = 11.sp,
                        color = HorrorBoneText
                    )
                }

                Text(
                    text = stringResource(R.string.save_rules_footnote),
                    fontFamily = ForensicMonoFont,
                    fontSize = 9.sp,
                    color = HorrorMutedAsh
                )
            }
        }
    }
}

@Composable
private fun SavedFileSummaryCard(summary: SaveSummary) {
    val triggerText = when (summary.trigger) {
        SaveTrigger.AUTO_POST_COMBAT -> "GUARDADO AUTOMÁTICO"
        SaveTrigger.MANUAL -> "GUARDADO MANUAL"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(HorrorIronPanel, RoundedCornerShape(3.dp))
            .border(1.dp, HorrorAmber.copy(alpha = 0.75f), RoundedCornerShape(3.dp))
            .padding(10.dp)
            .testTag("save_summary_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Save,
                    contentDescription = null,
                    tint = HorrorAmberGlow,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = triggerText,
                    fontFamily = PixelHeaderFont,
                    fontSize = 9.sp,
                    color = HorrorAmberGlow
                )
            }
            Text(
                text = "V${summary.schemaVersion}",
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                color = HorrorMutedAsh
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(HorrorAbyss, RoundedCornerShape(2.dp))
                .border(1.dp, HorrorSteelBorder, RoundedCornerShape(2.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SummaryMetric("NIVEL", "${summary.level}", HorrorAmberGlow)
            SummaryMetric("SALUD", "${summary.playerHp}/${summary.playerMaxHp}", HorrorEcgFine)
            SummaryMetric("COMBATES", "${summary.encountersCleared}", HorrorBoneText)
            SummaryMetric("MUNICIÓN", "${summary.totalAmmoRemaining}", HorrorBoneText)
            SummaryMetric("CURAS", "${summary.totalMedicalSupplies}", HorrorBoneText)
        }

        if (summary.recoveredFromBackup) {
            Text(
                text = "AVISO: Archivo principal dañado; restaurado desde copia de seguridad verificada.",
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = HorrorAmber,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            val posText = if (summary.playerPosX != null && summary.playerPosY != null) {
                java.lang.String.format(
                    java.util.Locale.US,
                    "POS (%.2f, %.2f) · ENCUENTROS: %d",
                    summary.playerPosX,
                    summary.playerPosY,
                    summary.encountersCleared
                )
            } else {
                "ÚLTIMO ENCUENTRO COMPLETADO: #${summary.encounterNumber} (${summary.lastEnemyName.uppercase()})"
            }
            Text(
                text = posText,
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                color = HorrorMutedAsh,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            fontFamily = PixelHeaderFont,
            fontSize = 7.sp,
            color = HorrorMutedAsh
        )
        Text(
            text = value,
            fontFamily = RetroTerminalFont,
            fontSize = 18.sp,
            color = valueColor
        )
    }
}

@Composable
private fun CorruptedSaveBanner(reason: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF221012), RoundedCornerShape(3.dp))
            .border(1.dp, HorrorCrimsonBright, RoundedCornerShape(3.dp))
            .padding(10.dp)
            .testTag("corrupted_save_banner"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = stringResource(R.string.cd_save_corrupted_warning),
            tint = HorrorCrimsonBright,
            modifier = Modifier.size(18.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = stringResource(R.string.save_corrupted_title),
                fontFamily = PixelHeaderFont,
                fontSize = 9.sp,
                color = HorrorCrimsonBright
            )
            Text(
                text = reason,
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                color = HorrorBoneText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.save_corrupted_hint),
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                color = HorrorMutedAsh
            )
        }
    }
}
