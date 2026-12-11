package com.example.ui.combat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.combat.model.EnemyActionType
import com.example.combat.model.EnemyCombatState
import com.example.combat.model.JokerConfig
import com.example.combat.model.PlayingCard
import com.example.combat.model.WeaponAmmoState
import com.example.combat.model.WeaponConfig
import com.example.combat.model.WeaponId
import com.example.ui.theme.AuteurAshQuiet
import com.example.ui.theme.AuteurBoneDim
import com.example.ui.theme.AuteurCardEdge
import com.example.ui.theme.AuteurCardMatte
import com.example.ui.theme.AuteurCardSelected
import com.example.ui.theme.AuteurControlDark
import com.example.ui.theme.AuteurHairline
import com.example.ui.theme.AuteurInkPaper
import com.example.ui.theme.AuteurOchre
import com.example.ui.theme.AuteurOchreBright
import com.example.ui.theme.AuteurVermilion
import com.example.ui.theme.AuteurVermilionBright
import com.example.ui.theme.AuteurVermilionDeep
import com.example.ui.theme.AuteurVoid
import com.example.ui.theme.CardInkCrimson
import com.example.ui.theme.CardInkDark
import com.example.ui.theme.EditorialSerifFont
import com.example.ui.theme.ForensicMonoFont
import com.example.ui.theme.HorrorEcgCaution
import com.example.ui.theme.HorrorEcgDanger
import com.example.ui.theme.HorrorEcgFine
import com.example.ui.theme.HorrorParrySteel
import com.example.ui.theme.TacticalCondensedFont

private val SubtleInkShadow = Shadow(
    color = Color(0xCC000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 4f
)

/**
 * Frameless clinical vital readout — pure ECG trace + stark condensed numeral.
 * Zero enclosing boxes, zero redundant status tags.
 */
@Composable
fun EcgVitalMonitor(
    hp: Int,
    maxHp: Int,
    encounterNumber: Int,
    wardTag: String,
    parryCounterReady: Boolean,
    modifier: Modifier = Modifier
) {
    val fraction = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val ecgColor = when {
        fraction > 0.55f -> HorrorEcgFine
        fraction > 0.28f -> HorrorEcgCaution
        else -> HorrorEcgDanger
    }

    val infinite = rememberInfiniteTransition(label = "ecg_pulse")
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
        label = "ecg_sweep"
    )

    Column(
        modifier = modifier.semantics {
            contentDescription = "Salud de Suna: $hp de $maxHp"
        },
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Borderless live ECG trace directly over darkness
            Canvas(
                modifier = Modifier
                    .width(44.dp)
                    .height(20.dp)
            ) {
                val midY = size.height * 0.58f
                drawLine(
                    color = ecgColor.copy(alpha = 0.22f),
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 1f
                )
                if (hp > 0) {
                    val path = Path()
                    val steps = 28
                    for (i in 0..steps) {
                        val nx = i.toFloat() / steps
                        val phase = (nx - sweep + 1f) % 1f
                        val spike = when {
                            phase in 0.08f..0.13f -> -size.height * 0.16f
                            phase in 0.13f..0.17f -> size.height * 0.14f
                            phase in 0.17f..0.21f -> -size.height * 0.46f
                            phase in 0.21f..0.25f -> size.height * 0.28f
                            phase in 0.25f..0.31f -> -size.height * 0.10f
                            else -> 0f
                        }
                        val x = nx * size.width
                        val y = (midY + spike).coerceIn(1.5f, size.height - 1.5f)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = ecgColor,
                        style = Stroke(width = 1.8f, cap = StrokeCap.Round)
                    )
                } else {
                    drawLine(
                        color = HorrorEcgDanger,
                        start = Offset(0f, midY),
                        end = Offset(size.width, midY),
                        strokeWidth = 1.8f
                    )
                }
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$hp",
                    style = TextStyle(
                        fontFamily = TacticalCondensedFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        lineHeight = 22.sp,
                        color = if (fraction <= 0.28f) HorrorEcgDanger else AuteurInkPaper,
                        shadow = SubtleInkShadow
                    )
                )
                Text(
                    text = "/$maxHp",
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = AuteurAshQuiet,
                        shadow = SubtleInkShadow
                    ),
                    modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                )
            }
        }

        if (parryCounterReady) {
            Text(
                text = "CONTRAATAQUE ACTIVO",
                style = TextStyle(
                    fontFamily = TacticalCondensedFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp,
                    color = AuteurOchreBright,
                    shadow = SubtleInkShadow
                )
            )
        }
    }
}

/**
 * Editorial floating enemy dossier header — Disco Elysium serif title, razor-thin solid life rule,
 * and immediate unboxed intent cue floating in the upper negative space.
 */
@Composable
fun EnemyThreatBar(
    enemy: EnemyCombatState,
    effectiveAttackDamage: Int = enemy.config.attackDamage,
    modifier: Modifier = Modifier
) {
    val animatedHp by animateFloatAsState(
        targetValue = enemy.hpFraction,
        animationSpec = tween(durationMillis = 280),
        label = "enemy_hp_bar"
    )

    val (intentLabel, intentColor, isAttackIntent) = when (enemy.nextAction) {
        EnemyActionType.ATTACK -> Triple("ATACA · $effectiveAttackDamage", AuteurVermilionBright, true)
        EnemyActionType.PREPARE -> Triple("PREPARA", AuteurOchre, false)
        EnemyActionType.APPROACH -> Triple("AVANZA", AuteurBoneDim, false)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // Editorial serif creature title
        Text(
            text = enemy.config.name.uppercase(),
            style = TextStyle(
                fontFamily = EditorialSerifFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                letterSpacing = 2.2.sp,
                color = AuteurInkPaper,
                shadow = SubtleInkShadow
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Surgical 2.5dp solid life line (zero box, zero gradient)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(AuteurVermilionDeep)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedHp)
                    .background(AuteurVermilionBright)
            )
        }

        // Whisper-clean HP readout (left) + immediate intent marker (right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${enemy.currentHp} / ${enemy.config.maxHp}",
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 9.sp,
                    color = AuteurBoneDim,
                    shadow = SubtleInkShadow
                )
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.testTag("enemy_intent_badge")
            ) {
                // Distinct geometric shape language: diamond for imminent danger, quiet bar for non-attack
                Canvas(modifier = Modifier.size(6.dp)) {
                    if (isAttackIntent) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val diamond = Path().apply {
                            moveTo(cx, 0f)
                            lineTo(size.width, cy)
                            lineTo(cx, size.height)
                            lineTo(0f, cy)
                            close()
                        }
                        drawPath(diamond, color = intentColor)
                    } else {
                        drawRect(
                            color = intentColor,
                            topLeft = Offset(1f, size.height * 0.3f),
                            size = Size(size.width - 2f, size.height * 0.4f)
                        )
                    }
                }
                Text(
                    text = intentLabel,
                    style = TextStyle(
                        fontFamily = TacticalCondensedFont,
                        fontWeight = if (isAttackIntent) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 1.1.sp,
                        color = intentColor,
                        shadow = SubtleInkShadow
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Quiet, frameless Joker relic strip — no heavy container when empty;
 * slender tactile slips that elevate cleanly when triggered by the selected combo.
 */
@Composable
fun JokerRelicTray(
    activeJokers: List<JokerConfig>,
    highlightedIds: Set<String>,
    onOpenDossier: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onOpenDossier)
            .padding(horizontal = 4.dp)
            .testTag("joker_tray_button")
            .semantics { contentDescription = "Reliquias Joker activas, pulsar para inspeccionar" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (activeJokers.isEmpty()) {
            Text(
                text = "JOKERS · 0",
                style = TextStyle(
                    fontFamily = TacticalCondensedFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    letterSpacing = 1.sp,
                    color = AuteurBoneDim.copy(alpha = 0.82f),
                    shadow = SubtleInkShadow
                )
            )
        } else {
            activeJokers.forEach { joker ->
                val isTriggered = joker.id in highlightedIds
                val liftY by animateDpAsState(
                    targetValue = if (isTriggered) (-3).dp else 0.dp,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                    label = "joker_lift"
                )
                val accentColor by animateColorAsState(
                    targetValue = if (isTriggered) AuteurOchreBright else AuteurOchre.copy(alpha = 0.55f),
                    label = "joker_accent"
                )
                val badgeText = buildString {
                    if (joker.flatBonus > 0) append("+${joker.flatBonus}")
                    if (joker.flatBonus > 0 && joker.multiplier > 1.01f) append(" ")
                    if (joker.multiplier > 1.01f) append("×${formatMult(joker.multiplier)}")
                }

                Row(
                    modifier = Modifier
                        .offset(y = liftY)
                        .background(
                            if (isTriggered) Color(0xD9231B12) else AuteurControlDark,
                            RoundedCornerShape(1.5.dp)
                        )
                        .height(30.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(accentColor)
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = joker.code,
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            lineHeight = 10.sp,
                            color = if (isTriggered) AuteurInkPaper else AuteurBoneDim,
                            maxLines = 1
                        )
                        Text(
                            text = badgeText,
                            fontFamily = ForensicMonoFont,
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            color = if (isTriggered) AuteurOchreBright else AuteurOchre,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tactile matte forensic playing card — Balatro physical presence integrated directly into combat.
 * Flat matte bone card stock (zero gradients, zero neon glow), subtle hand fan angle,
 * sharp snap lift on selection with grounded contact shadow and crisp vermilion ink order notch.
 */
@Composable
fun ForensicPlayingCard(
    card: PlayingCard,
    isSelected: Boolean,
    selectionIndex: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    fanAngleDeg: Float = 0f,
    fanArcOffsetDp: Float = 0f,
    modifier: Modifier = Modifier
) {
    val liftY by animateDpAsState(
        targetValue = if (isSelected) (-14).dp else fanArcOffsetDp.dp,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 480f),
        label = "card_lift"
    )
    val rotation by animateFloatAsState(
        targetValue = if (isSelected) 0f else fanAngleDeg,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "card_tilt"
    )
    val paperBg by animateColorAsState(
        targetValue = if (isSelected) AuteurCardSelected else Color(0xFFC5BDA8),
        animationSpec = tween(140),
        label = "card_paper"
    )
    val edgeColor by animateColorAsState(
        targetValue = if (isSelected) AuteurVermilion else AuteurCardEdge,
        animationSpec = tween(140),
        label = "card_edge"
    )
    val inkColor = if (card.suit.isRed) CardInkCrimson else CardInkDark

    Box(
        modifier = modifier
            .offset(y = liftY)
            .graphicsLayer {
                rotationZ = rotation
            }
            .width(54.dp)
            .height(76.dp)
            .drawBehind {
                // Grounded physical drop shadow (no luminous glow)
                val shadowOffsetY = if (isSelected) 9.dp.toPx() else 4.dp.toPx()
                val shadowOffsetX = if (isSelected) 2.dp.toPx() else 1.5.dp.toPx()
                drawRoundRect(
                    color = Color(0x99000000),
                    topLeft = Offset(shadowOffsetX, shadowOffsetY),
                    size = size,
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
            .clip(RoundedCornerShape(2.dp))
            .background(paperBg)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = edgeColor,
                shape = RoundedCornerShape(2.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("card_item_${card.id}")
            .semantics {
                contentDescription = "${card.rank.symbol} de ${card.suit.displayName}, valor +${card.damageBonus}" +
                    if (isSelected) ", seleccionada" else ""
            }
            .padding(horizontal = 4.dp, vertical = 3.dp)
    ) {
        // Top-left typographic rank + suit mark
        Column(
            modifier = Modifier.align(Alignment.TopStart),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = card.rank.symbol,
                fontFamily = TacticalCondensedFont,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                lineHeight = 14.sp,
                color = inkColor
            )
            Text(
                text = card.suit.symbol,
                fontFamily = ForensicMonoFont,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                color = inkColor
            )
        }

        // Iconic centered suit pip
        Text(
            text = card.suit.symbol,
            fontSize = 23.sp,
            color = inkColor.copy(alpha = if (isSelected) 0.94f else 0.82f),
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = 2.dp)
        )

        // Quiet ink bonus value at bottom-right
        Text(
            text = "+${card.damageBonus}",
            fontFamily = ForensicMonoFont,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF474036),
            modifier = Modifier.align(Alignment.BottomEnd)
        )

        // Sharp vermilion selection notch at top-right (order of selection)
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(AuteurVermilion, RoundedCornerShape(1.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "${selectionIndex + 1}",
                    fontFamily = TacticalCondensedFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    lineHeight = 10.sp,
                    color = AuteurInkPaper
                )
            }
        }
    }
}

/**
 * Frameless left-edge dual weapon selector (Pistola / Escopeta).
 * Zero boxed borders — uses a crisp vertical accent rule and clear typographic contrast.
 */
@Composable
fun WeaponSwitchCluster(
    equippedWeaponId: WeaponId,
    weapons: Map<WeaponId, WeaponConfig>,
    ammoStates: Map<WeaponId, WeaponAmmoState>,
    canSwitch: Boolean,
    onSelectWeapon: (WeaponId) -> Unit,
    aimDamageBonus: Int = 0,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(WeaponId.PISTOL, WeaponId.SHOTGUN).forEach { id ->
            val cfg = weapons.getValue(id)
            val ammo = ammoStates.getValue(id)
            val selected = equippedWeaponId == id

            val accentBarColor = when {
                ammo.isDepleted -> AuteurVermilionBright
                selected -> AuteurOchreBright
                else -> AuteurHairline
            }
            val rowBg = if (selected) Color(0xA60E1013) else Color.Transparent

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(rowBg, RoundedCornerShape(1.5.dp))
                    .clickable(enabled = canSwitch) { onSelectWeapon(id) }
                    .testTag(if (id == WeaponId.PISTOL) "weapon_pistol_btn" else "weapon_shotgun_btn")
                    .semantics {
                        contentDescription = "${cfg.name}, mano ${ammo.hand.size}, reserva ${ammo.reserve.size}"
                    }
                    .padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Vertical state rule
                Box(
                    modifier = Modifier
                        .width(if (selected) 2.5.dp else 1.dp)
                        .height(if (selected) 28.dp else 18.dp)
                        .background(accentBarColor)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cfg.shortName,
                        style = TextStyle(
                            fontFamily = TacticalCondensedFont,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp,
                            color = if (selected) AuteurInkPaper else AuteurBoneDim.copy(alpha = 0.78f),
                            shadow = SubtleInkShadow
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = "DMG ${cfg.baseDamage + aimDamageBonus}",
                        style = TextStyle(
                            fontFamily = ForensicMonoFont,
                            fontSize = 8.sp,
                            color = if (selected) AuteurBoneDim else AuteurBoneDim.copy(alpha = 0.56f),
                            shadow = SubtleInkShadow
                        ),
                        maxLines = 1
                    )
                }

                // Compact hand / reserve count
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "${ammo.hand.size}",
                        style = TextStyle(
                            fontFamily = TacticalCondensedFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            lineHeight = 16.sp,
                            color = when {
                                ammo.hand.isEmpty() -> AuteurVermilionBright
                                selected -> AuteurInkPaper
                                else -> AuteurBoneDim
                            },
                            shadow = SubtleInkShadow
                        )
                    )
                    Text(
                        text = "/${ammo.reserve.size}",
                        style = TextStyle(
                            fontFamily = ForensicMonoFont,
                            fontSize = 9.sp,
                            color = if (ammo.reserve.isEmpty()) AuteurVermilionBright else AuteurAshQuiet,
                            shadow = SubtleInkShadow
                        ),
                        modifier = Modifier.padding(start = 1.dp, bottom = 2.dp)
                    )
                }
            }
        }
    }
}

/**
 * Resident Evil Gaiden-inspired razor parry timing rail.
 * Frameless, sits cleanly in the lower clearing without ever covering the creature.
 */
@Composable
fun ParryTimingGauge(
    progress: Float,
    windowStart: Float,
    windowEnd: Float,
    attackLabel: String,
    hasCardsForParry: Boolean,
    onTapParry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inSweetSpot = progress in windowStart..windowEnd

    Column(
        modifier = modifier
            .clickable(enabled = hasCardsForParry, onClick = onTapParry)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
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
                Canvas(modifier = Modifier.size(6.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val diamond = Path().apply {
                        moveTo(cx, 0f)
                        lineTo(size.width, cy)
                        lineTo(cx, size.height)
                        lineTo(0f, cy)
                        close()
                    }
                    drawPath(diamond, color = AuteurVermilionBright)
                }
                Text(
                    text = attackLabel.uppercase(),
                    style = TextStyle(
                        fontFamily = TacticalCondensedFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        letterSpacing = 1.6.sp,
                        color = AuteurInkPaper,
                        shadow = Shadow(
                            color = Color(0xF0000000),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 5f
                        )
                    )
                )
            }
            Text(
                text = when {
                    !hasCardsForParry -> "SIN CARTAS"
                    inSweetSpot -> "BLOQUEA AHORA"
                    else -> "PARRY · -1 CARTA"
                },
                style = TextStyle(
                    fontFamily = TacticalCondensedFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 1.4.sp,
                    color = if (inSweetSpot) AuteurOchreBright else AuteurInkPaper,
                    shadow = Shadow(
                        color = Color(0xF0000000),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 5f
                    )
                )
            )
        }

        // Razor timing rail (8dp height, no chunky enclosing panel)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            val trackTop = size.height * 0.2f
            val trackHeight = size.height * 0.6f

            // Matte dark rail
            drawRect(
                color = Color(0xCC090A0C),
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackHeight)
            )
            // Top & bottom subtle hairlines
            drawLine(
                color = AuteurHairline,
                start = Offset(0f, trackTop),
                end = Offset(size.width, trackTop),
                strokeWidth = 1f
            )
            drawLine(
                color = AuteurHairline,
                start = Offset(0f, trackTop + trackHeight),
                end = Offset(size.width, trackTop + trackHeight),
                strokeWidth = 1f
            )

            // Strike window zone
            val sweetLeft = size.width * windowStart
            val sweetWidth = size.width * (windowEnd - windowStart)
            drawRect(
                color = if (inSweetSpot) AuteurOchreBright else AuteurVermilion.copy(alpha = 0.85f),
                topLeft = Offset(sweetLeft, trackTop),
                size = Size(sweetWidth, trackHeight)
            )

            // Sharp center tick
            val centerTick = sweetLeft + sweetWidth / 2f
            drawLine(
                color = AuteurVoid,
                start = Offset(centerTick, trackTop),
                end = Offset(centerTick, trackTop + trackHeight),
                strokeWidth = 1.5f
            )

            // Sweeping bone needle extending slightly beyond the rail
            val cursorX = (progress.coerceIn(0f, 1f)) * size.width
            drawRect(
                color = if (inSweetSpot) Color.White else AuteurInkPaper,
                topLeft = Offset((cursorX - 2f).coerceIn(0f, size.width - 4f), 0f),
                size = Size(4f, size.height)
            )
        }
    }
}

/**
 * Restrained atmospheric framing — zero artificial scanline filters or random flicker dips.
 * Provides quiet peripheral depth framing and crisp functional combat impact flashes.
 */
@Composable
fun CrtAtmosphereOverlay(
    damageFlashAlpha: Float,
    parryFlashAlpha: Float,
    modifier: Modifier = Modifier
) {
    val animDamageFlash by animateFloatAsState(
        targetValue = damageFlashAlpha,
        animationSpec = tween(durationMillis = 140),
        label = "damage_flash"
    )
    val animParryFlash by animateFloatAsState(
        targetValue = parryFlashAlpha,
        animationSpec = tween(durationMillis = 120),
        label = "parry_flash"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        // Chiaroscuro peripheral framing keeping the illuminated center creature focal
        drawRect(
            brush = Brush.radialGradient(
                0.0f to Color.Transparent,
                0.60f to Color.Transparent,
                0.86f to Color(0x58020304),
                1.0f to Color(0xA6020304),
                center = Offset(size.width / 2f, size.height * 0.42f),
                radius = size.width * 0.62f
            )
        )

        // Functional vermilion edge pulse on player damage
        if (animDamageFlash > 0.01f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        AuteurVermilionBright.copy(alpha = animDamageFlash * 0.65f)
                    ),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.width * 0.56f
                )
            )
        }

        // Crisp steel flash on successful parry block
        if (animParryFlash > 0.01f) {
            drawRect(
                color = HorrorParrySteel.copy(alpha = animParryFlash * 0.28f)
            )
        }
    }
}

fun formatMult(mult: Float): String {
    val rounded = (mult * 100).toInt()
    return when {
        rounded % 100 == 0 -> "${rounded / 100}"
        rounded % 10 == 0 -> String.format(java.util.Locale.US, "%.1f", mult)
        else -> String.format(java.util.Locale.US, "%.2f", mult)
    }
}
