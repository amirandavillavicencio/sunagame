package com.example.ui.combat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.example.combat.model.AmmoReserveInventoryEntry
import com.example.combat.model.GeneralInventorySnapshot
import com.example.combat.model.HealingItemType
import com.example.combat.model.JokerInventoryEntry
import com.example.combat.model.MedicalSupplyInventoryEntry
import com.example.combat.model.PlayingCard
import com.example.combat.model.Suit
import com.example.combat.model.WeaponId
import com.example.combat.model.WeaponInventoryEntry
import com.example.ui.theme.AuteurAshQuiet
import com.example.ui.theme.AuteurBoneDim
import com.example.ui.theme.AuteurCardEdge
import com.example.ui.theme.AuteurCardMatte
import com.example.ui.theme.AuteurControlDark
import com.example.ui.theme.AuteurHairline
import com.example.ui.theme.AuteurInkPaper
import com.example.ui.theme.AuteurOchre
import com.example.ui.theme.AuteurOchreBright
import com.example.ui.theme.AuteurVermilion
import com.example.ui.theme.AuteurVermilionBright
import com.example.ui.theme.AuteurVoid
import com.example.ui.theme.CardInkCrimson
import com.example.ui.theme.CardInkDark
import com.example.ui.theme.EditorialSerifFont
import com.example.ui.theme.ForensicMonoFont
import com.example.ui.theme.HorrorEcgFine
import com.example.ui.theme.TacticalCondensedFont
import kotlin.math.roundToInt

/**
 * Material, low-chrome category views for Suna Detective's General Inventory.
 * Eliminates nested cards, admin badges, and database-table phrasing in favor of
 * tangible weapon silhouettes, miniature physical playing cards, relic plaques,
 * and field survival supplies.
 */
@Composable
internal fun WeaponsCategoryPane(
    snapshot: GeneralInventorySnapshot,
    onSwitchWeapon: (WeaponId) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        SectionLedgerHeader(
            title = "ARMAMENTO",
            count = "${snapshot.weapons.size}",
            status = if (snapshot.canSwitchWeapon) "CAMBIO LIBRE" else "CAMBIO BLOQUEADO",
            statusColor = if (snapshot.canSwitchWeapon) AuteurOchre else AuteurAshQuiet
        )

        Spacer(modifier = Modifier.height(8.dp))

        snapshot.weapons.forEachIndexed { idx, entry ->
            WeaponLedgerRow(
                entry = entry,
                onSwitchWeapon = onSwitchWeapon
            )
            if (idx < snapshot.weapons.lastIndex) {
                HairlineRule(modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun WeaponLedgerRow(
    entry: WeaponInventoryEntry,
    onSwitchWeapon: (WeaponId) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (entry.isEquipped) {
                    Modifier.background(
                        Brush.horizontalGradient(
                            0.0f to Color(0x20C99646),
                            0.65f to Color(0x0DC99646),
                            1.0f to Color.Transparent
                        )
                    )
                } else {
                    Modifier
                }
            )
            .padding(vertical = 10.dp, horizontal = 8.dp)
            .testTag("inventory_weapon_${entry.weapon.id.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Tactile weapon profile silhouette
        WeaponProfileIllustration(
            weaponId = entry.weapon.id,
            isEquipped = entry.isEquipped,
            modifier = Modifier.size(width = 86.dp, height = 46.dp)
        )

        // Editorial weapon identity & live ammo telemetry
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = entry.weapon.name.uppercase(),
                    style = TextStyle(
                        fontFamily = EditorialSerifFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        letterSpacing = 1.4.sp,
                        color = if (entry.isEquipped) AuteurInkPaper else AuteurBoneDim
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.weapon.caliberTag,
                    modifier = Modifier.padding(bottom = 2.dp),
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = if (entry.isEquipped) AuteurOchre else AuteurAshQuiet
                    )
                )
            }

            Text(
                text = entry.weapon.description,
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 10.sp,
                    color = AuteurAshQuiet
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Clean inline telemetry metrics + physical chamber pips
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val aimSuffix = if (entry.aimBonusDamage > 0) "+${entry.aimBonusDamage}" else ""
                InlineMetric(label = "DAÑO", value = "${entry.effectiveBaseDamage}$aimSuffix")
                InlineMetric(
                    label = "MANO",
                    value = "${entry.handCount}/${entry.handCapacity}",
                    valueColor = if (entry.isDepleted) AuteurVermilionBright else AuteurInkPaper
                )
                InlineMetric(
                    label = "RESERVA",
                    value = "${entry.reserveCount}",
                    valueColor = if (entry.reserveCount == 0) AuteurVermilionBright else AuteurBoneDim
                )
                if (entry.consumedCount > 0) {
                    InlineMetric(label = "USADAS", value = "${entry.consumedCount}", valueColor = AuteurAshQuiet)
                }

                // Tactile card-pip gauge for hand readiness
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(entry.handCapacity.coerceAtMost(8)) { slot ->
                        val loaded = slot < entry.handCount
                        Box(
                            modifier = Modifier
                                .size(width = 4.dp, height = 10.dp)
                                .background(
                                    color = when {
                                        loaded && entry.isEquipped -> AuteurOchreBright
                                        loaded -> AuteurBoneDim
                                        else -> AuteurHairline
                                    },
                                    shape = RoundedCornerShape(1.dp)
                                )
                        )
                    }
                }
            }
        }

        // Right-aligned equip state / tactile plate
        if (entry.isEquipped) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(AuteurOchreBright, CircleShape)
                )
                Text(
                    text = "EQUIPADA",
                    style = TextStyle(
                        fontFamily = TacticalCondensedFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        letterSpacing = 1.4.sp,
                        color = AuteurOchreBright
                    )
                )
            }
        } else {
            AuteurActionPlate(
                label = "EQUIPAR",
                enabled = entry.canSwitchTo,
                accentColor = AuteurOchreBright,
                onClick = { onSwitchWeapon(entry.weapon.id) },
                modifier = Modifier.testTag("inventory_equip_weapon_${entry.weapon.id.name.lowercase()}")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AmmoCategoryPane(snapshot: GeneralInventorySnapshot) {
    val luckPct = (snapshot.specialCardFindChance * 100f).roundToInt()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        SectionLedgerHeader(
            title = "NAIPES Y RESERVAS",
            count = "${snapshot.totalAmmoRemaining}",
            status = "SUERTE ESPECIALES · $luckPct%",
            statusColor = AuteurOchre
        )

        Spacer(modifier = Modifier.height(6.dp))

        snapshot.ammoReserves.forEachIndexed { idx, entry ->
            AmmoReserveSection(entry = entry)
            if (idx < snapshot.ammoReserves.lastIndex) {
                HairlineRule(modifier = Modifier.padding(vertical = 10.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmmoReserveSection(entry: AmmoReserveInventoryEntry) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag("inventory_ammo_${entry.weapon.id.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Weapon reserve title row + suit tallies aligned cleanly on one horizon
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = entry.weapon.name.uppercase(),
                    style = TextStyle(
                        fontFamily = EditorialSerifFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        letterSpacing = 1.2.sp,
                        color = if (entry.isEquipped) AuteurOchreBright else AuteurInkPaper
                    )
                )
                Text(
                    text = "MANO ${entry.handCards.size}/${entry.weapon.handSize} · RES ${entry.reserveCount}",
                    modifier = Modifier.padding(bottom = 1.dp),
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = if (entry.totalRemaining == 0) AuteurVermilionBright else AuteurBoneDim
                    )
                )
            }

            // Frameless 4-suit summary
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Suit.entries.forEach { suit ->
                    val totCount = entry.suitCountsTotalRemaining[suit] ?: 0
                    val resCount = entry.suitCountsInReserve[suit] ?: 0
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = suit.symbol,
                            style = TextStyle(
                                fontFamily = ForensicMonoFont,
                                fontSize = 12.sp,
                                color = if (suit.isRed) AuteurVermilionBright else AuteurInkPaper
                            )
                        )
                        Text(
                            text = "$totCount",
                            style = TextStyle(
                                fontFamily = TacticalCondensedFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = AuteurInkPaper
                            )
                        )
                        Text(
                            text = "($resCount)",
                            modifier = Modifier.padding(bottom = 1.dp),
                            style = TextStyle(
                                fontFamily = ForensicMonoFont,
                                fontSize = 9.sp,
                                color = AuteurAshQuiet
                            )
                        )
                    }
                }
            }
        }

        // Physical miniature playing cards representing the live hand
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "MANO",
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 9.sp,
                    letterSpacing = 0.8.sp,
                    color = AuteurAshQuiet
                )
            )
            if (entry.handCards.isEmpty()) {
                Text(
                    text = "Sin naipes cargados",
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = AuteurVermilionBright
                    )
                )
            } else {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    entry.handCards.forEach { card ->
                        MiniaturePlayingCard(card = card)
                    }
                }
            }
        }

        // Clean frameless reserve rank ledger (zero tiny bordered chips)
        if (entry.rankCountsInReserve.isEmpty()) {
            Text(
                text = "RESERVA AGOTADA · ESPECIALES RESTANTES: ${entry.specialCardsTotalRemaining}",
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 10.sp,
                    color = AuteurVermilionBright
                )
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "RESERVA",
                        style = TextStyle(
                            fontFamily = ForensicMonoFont,
                            fontSize = 9.sp,
                            letterSpacing = 0.8.sp,
                            color = AuteurAshQuiet
                        ),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    entry.rankCountsInReserve.forEach { (rank, count) ->
                        val isSpecial = rank.symbol in setOf("A", "K", "Q", "J")
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = rank.symbol,
                                style = TextStyle(
                                    fontFamily = TacticalCondensedFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = if (isSpecial) AuteurOchreBright else AuteurInkPaper
                                )
                            )
                            Text(
                                text = "×$count",
                                modifier = Modifier.padding(bottom = 1.dp),
                                style = TextStyle(
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 10.sp,
                                    color = AuteurBoneDim
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = "A/K/Q/J · ${entry.specialCardsInReserve} res (${entry.specialCardsTotalRemaining})",
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 9.sp,
                        color = AuteurAshQuiet
                    )
                )
            }
        }
    }
}

@Composable
private fun MiniaturePlayingCard(card: PlayingCard) {
    val inkColor = if (card.suit.isRed) CardInkCrimson else CardInkDark
    val cardShape = RoundedCornerShape(2.dp)
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 46.dp)
            .clip(cardShape)
            .background(AuteurCardMatte)
            .border(1.dp, AuteurCardEdge, cardShape)
            .padding(horizontal = 4.dp, vertical = 3.dp)
    ) {
        Text(
            text = card.rank.symbol,
            modifier = Modifier.align(Alignment.TopStart),
            style = TextStyle(
                fontFamily = TacticalCondensedFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = inkColor
            )
        )
        Text(
            text = card.suit.symbol,
            modifier = Modifier.align(Alignment.Center),
            style = TextStyle(
                fontFamily = ForensicMonoFont,
                fontSize = 14.sp,
                color = inkColor
            )
        )
    }
}

@Composable
internal fun JokersCategoryPane(
    snapshot: GeneralInventorySnapshot,
    onToggleJoker: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        SectionLedgerHeader(
            title = "JOKERS",
            count = "${snapshot.equippedJokerCount}/${snapshot.maxEquippedJokers} · ${snapshot.ownedJokerCount}/${snapshot.totalCatalogJokers}",
            status = if (snapshot.canModifyJokers) "GESTIÓN ACTIVA" else "BLOQUEADO EN COMBATE",
            statusColor = if (snapshot.canModifyJokers) AuteurOchre else AuteurVermilionBright,
            statusTag = "joker_lock_status"
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (snapshot.jokers.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 28.dp, horizontal = 8.dp)
                    .testTag("joker_empty_inventory"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "SIN RELIQUIAS REGISTRADAS",
                    style = TextStyle(
                        fontFamily = EditorialSerifFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        letterSpacing = 1.4.sp,
                        color = AuteurBoneDim
                    )
                )
                Text(
                    text = "Se hallan en cajas especiales del hospital y se equipan fuera de combate (máximo ${snapshot.maxEquippedJokers}).",
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = AuteurAshQuiet
                    )
                )
            }
        } else {
            val atLimit = snapshot.equippedJokerCount >= snapshot.maxEquippedJokers
            snapshot.jokers.forEachIndexed { idx, entry ->
                JokerRelicRow(
                    entry = entry,
                    canModifyJokers = snapshot.canModifyJokers,
                    atLimit = atLimit,
                    maxEquipped = snapshot.maxEquippedJokers,
                    onToggleJoker = onToggleJoker
                )
                if (idx < snapshot.jokers.lastIndex) {
                    HairlineRule(modifier = Modifier.padding(vertical = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun JokerRelicRow(
    entry: JokerInventoryEntry,
    canModifyJokers: Boolean,
    atLimit: Boolean,
    maxEquipped: Int,
    onToggleJoker: (String) -> Unit
) {
    val actionLabel = when {
        entry.isEquipped && !canModifyJokers -> "BLOQUEADO"
        entry.isEquipped -> "RETIRAR"
        !canModifyJokers -> "GUARDADO"
        atLimit -> "LÍMITE $maxEquipped/$maxEquipped"
        else -> "EQUIPAR"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (entry.isEquipped) {
                    Modifier.background(
                        Brush.horizontalGradient(
                            0.0f to Color(0x1EC99646),
                            0.65f to Color(0x0AC99646),
                            1.0f to Color.Transparent
                        )
                    )
                } else {
                    Modifier
                }
            )
            .padding(vertical = 8.dp, horizontal = 6.dp)
            .testTag("joker_option_${entry.joker.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Tactile miniature forensic tarot / relic plaque
        JokerRelicPlaque(
            code = entry.joker.code,
            isEquipped = entry.isEquipped
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = entry.joker.name.uppercase(),
                    style = TextStyle(
                        fontFamily = EditorialSerifFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        letterSpacing = 1.2.sp,
                        color = if (entry.isEquipped) AuteurInkPaper else AuteurBoneDim
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.isEquipped) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .background(AuteurOchreBright, CircleShape)
                    )
                }
            }
            Text(
                text = entry.joker.description,
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 10.sp,
                    color = AuteurBoneDim
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        AuteurActionPlate(
            label = actionLabel,
            enabled = entry.canToggle,
            accentColor = if (entry.isEquipped) AuteurOchreBright else AuteurBoneDim,
            onClick = { onToggleJoker(entry.joker.id) }
        )
    }
}

@Composable
private fun JokerRelicPlaque(
    code: String,
    isEquipped: Boolean
) {
    val shape = RoundedCornerShape(2.dp)
    val rimColor = if (isEquipped) AuteurOchreBright else AuteurHairline
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 50.dp)
            .clip(shape)
            .background(if (isEquipped) Color(0xFF1E1820) else Color(0xFF131417))
            .border(if (isEquipped) 1.2.dp else 1.dp, rimColor, shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.36f
            val dx = size.width * 0.22f
            val dy = size.height * 0.17f
            val diamond = Path().apply {
                moveTo(cx, cy - dy)
                lineTo(cx + dx, cy)
                lineTo(cx, cy + dy)
                lineTo(cx - dx, cy)
                close()
            }
            drawPath(
                path = diamond,
                color = if (isEquipped) AuteurOchreBright else AuteurAshQuiet,
                style = Stroke(width = 1.3f)
            )
        }
        Text(
            text = code,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 5.dp),
            style = TextStyle(
                fontFamily = ForensicMonoFont,
                fontSize = 8.sp,
                letterSpacing = 0.4.sp,
                color = if (isEquipped) AuteurOchreBright else AuteurAshQuiet
            )
        )
    }
}

@Composable
internal fun MedicalCategoryPane(
    snapshot: GeneralInventorySnapshot,
    onUseHealingItem: (HealingItemType) -> Unit
) {
    val needsHealing = snapshot.playerHp in 1 until snapshot.playerMaxHp
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        SectionLedgerHeader(
            title = "SUMINISTROS MÉDICOS",
            count = "${snapshot.totalMedicalSupplies}",
            status = when {
                snapshot.canUseMedicalOutOfCombat -> "USO LIBRE"
                snapshot.canUseMedicalInCombat -> "CONSUME 1 TURNO"
                else -> "NO DISPONIBLE"
            },
            statusColor = if (snapshot.canUseMedicalOutOfCombat) HorrorEcgFine else AuteurOchre
        )

        Spacer(modifier = Modifier.height(6.dp))

        snapshot.medicalSupplies.forEachIndexed { idx, entry ->
            MedicalSupplyRow(
                entry = entry,
                needsHealing = needsHealing,
                onUseHealingItem = onUseHealingItem
            )
            if (idx < snapshot.medicalSupplies.lastIndex) {
                HairlineRule(modifier = Modifier.padding(vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun MedicalSupplyRow(
    entry: MedicalSupplyInventoryEntry,
    needsHealing: Boolean,
    onUseHealingItem: (HealingItemType) -> Unit
) {
    val actionLabel = when {
        entry.quantity <= 0 -> "AGOTADO"
        !needsHealing -> "VIDA MÁX."
        entry.canUseNow && entry.consumesTurnOnUse -> "USAR · 1T"
        entry.canUseNow -> "APLICAR"
        else -> "ESPERA"
    }
    val hasBonus = entry.effectiveHealAmount > entry.config.healAmount

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 6.dp)
            .testTag("heal_item_${entry.config.type.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Physical medical supply illustration
        MedicalSupplyIllustration(
            type = entry.config.type,
            depleted = entry.quantity <= 0,
            modifier = Modifier.size(44.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = entry.config.name.uppercase(),
                    style = TextStyle(
                        fontFamily = EditorialSerifFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        letterSpacing = 1.2.sp,
                        color = if (entry.quantity > 0) AuteurInkPaper else AuteurAshQuiet
                    )
                )
                Text(
                    text = "+${entry.effectiveHealAmount} HP" + if (hasBonus) " (base ${entry.config.healAmount})" else "",
                    modifier = Modifier.padding(bottom = 1.dp),
                    style = TextStyle(
                        fontFamily = TacticalCondensedFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        letterSpacing = 0.6.sp,
                        color = if (entry.quantity > 0) HorrorEcgFine else AuteurAshQuiet
                    )
                )
            }
            Text(
                text = entry.config.description,
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 10.sp,
                    color = AuteurAshQuiet
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Stark condensed stock count
        Text(
            text = "×${entry.quantity}",
            style = TextStyle(
                fontFamily = TacticalCondensedFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                color = if (entry.quantity > 0) AuteurInkPaper else AuteurAshQuiet
            )
        )

        AuteurActionPlate(
            label = actionLabel,
            enabled = entry.canUseNow,
            accentColor = HorrorEcgFine,
            onClick = { onUseHealingItem(entry.config.type) },
            modifier = Modifier.testTag("use_heal_btn_${entry.config.type.name.lowercase()}")
        )
    }
}

// -----------------------------------------------------------------------------
// Shared Auteur Ledger Primitives & Custom Physical Object Silhouettes
// -----------------------------------------------------------------------------

@Composable
internal fun SectionLedgerHeader(
    title: String,
    count: String,
    status: String,
    statusColor: Color,
    statusTag: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontFamily = TacticalCondensedFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        letterSpacing = 1.6.sp,
                        color = AuteurBoneDim
                    )
                )
                Text(
                    text = count,
                    style = TextStyle(
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        color = AuteurAshQuiet
                    )
                )
            }
            Text(
                text = status,
                style = TextStyle(
                    fontFamily = ForensicMonoFont,
                    fontSize = 9.sp,
                    letterSpacing = 0.8.sp,
                    color = statusColor
                ),
                modifier = if (statusTag != null) Modifier.testTag(statusTag) else Modifier
            )
        }
        HairlineRule()
    }
}

@Composable
internal fun HairlineRule(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(AuteurHairline)
    )
}

@Composable
private fun InlineMetric(
    label: String,
    value: String,
    valueColor: Color = AuteurInkPaper
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(bottom = 1.dp),
            style = TextStyle(
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                letterSpacing = 0.5.sp,
                color = AuteurAshQuiet
            )
        )
        Text(
            text = value,
            style = TextStyle(
                fontFamily = TacticalCondensedFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = valueColor
            )
        )
    }
}

@Composable
internal fun AuteurActionPlate(
    label: String,
    enabled: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(2.dp)
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(if (enabled) AuteurControlDark else Color(0x66101214))
            .border(1.dp, if (enabled) AuteurHairline else Color(0x22D9D1C1), shape)
            .clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .fillMaxHeight()
                .background(if (enabled) accentColor else AuteurAshQuiet.copy(alpha = 0.35f))
        )
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp),
            style = TextStyle(
                fontFamily = TacticalCondensedFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 1.2.sp,
                color = if (enabled) AuteurInkPaper else AuteurAshQuiet
            )
        )
    }
}

@Composable
private fun WeaponProfileIllustration(
    weaponId: WeaponId,
    isEquipped: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val steelLight = if (isEquipped) Color(0xFF9EA5A2) else Color(0xFF6B716F)
        val steelDark = if (isEquipped) Color(0xFF474E4C) else Color(0xFF313635)
        val gripTone = if (isEquipped) Color(0xFF6A513B) else Color(0xFF46382C)

        when (weaponId) {
            WeaponId.PISTOL -> {
                // Crisp 9mm service pistol side profile
                drawRoundRect(
                    color = steelLight,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.66f, h * 0.24f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                // Barrel tip & front sight
                drawRect(
                    color = steelDark,
                    topLeft = Offset(w * 0.84f, h * 0.22f),
                    size = Size(w * 0.05f, h * 0.12f)
                )
                drawRect(
                    color = steelLight,
                    topLeft = Offset(w * 0.77f, h * 0.12f),
                    size = Size(w * 0.04f, h * 0.06f)
                )
                // Frame & trigger guard
                drawRect(
                    color = steelDark,
                    topLeft = Offset(w * 0.22f, h * 0.42f),
                    size = Size(w * 0.44f, h * 0.11f)
                )
                drawRect(
                    color = steelDark,
                    topLeft = Offset(w * 0.44f, h * 0.53f),
                    size = Size(w * 0.16f, h * 0.14f),
                    style = Stroke(width = 1.8f)
                )
                // Angled grip
                val grip = Path().apply {
                    moveTo(w * 0.24f, h * 0.46f)
                    lineTo(w * 0.40f, h * 0.46f)
                    lineTo(w * 0.34f, h * 0.88f)
                    lineTo(w * 0.16f, h * 0.88f)
                    close()
                }
                drawPath(path = grip, color = gripTone)
            }

            WeaponId.SHOTGUN -> {
                // M870 pump-action shotgun side profile
                // Long steel barrel + under-tube magazine
                drawRect(
                    color = steelLight,
                    topLeft = Offset(w * 0.36f, h * 0.24f),
                    size = Size(w * 0.58f, h * 0.12f)
                )
                drawRect(
                    color = steelDark,
                    topLeft = Offset(w * 0.38f, h * 0.38f),
                    size = Size(w * 0.46f, h * 0.10f)
                )
                // Walnut pump forend
                drawRoundRect(
                    color = gripTone,
                    topLeft = Offset(w * 0.56f, h * 0.35f),
                    size = Size(w * 0.22f, h * 0.16f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                // Receiver block
                drawRect(
                    color = steelDark,
                    topLeft = Offset(w * 0.24f, h * 0.26f),
                    size = Size(w * 0.18f, h * 0.24f)
                )
                // Heavy walnut shoulder stock
                val stock = Path().apply {
                    moveTo(w * 0.25f, h * 0.34f)
                    lineTo(w * 0.25f, h * 0.52f)
                    lineTo(w * 0.04f, h * 0.78f)
                    lineTo(w * 0.04f, h * 0.44f)
                    close()
                }
                drawPath(path = stock, color = gripTone)
            }
        }
    }
}

@Composable
private fun MedicalSupplyIllustration(
    type: HealingItemType,
    depleted: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val alpha = if (depleted) 0.36f else 1f

        when (type) {
            HealingItemType.BANDAGE -> {
                // Coiled linen gauze roll
                val cx = w * 0.48f
                val cy = h * 0.52f
                val r = w * 0.32f
                drawCircle(color = Color(0xFFB8B2A4).copy(alpha = alpha), radius = r, center = Offset(cx, cy))
                drawCircle(color = Color(0xFF474945).copy(alpha = alpha), radius = r, center = Offset(cx, cy), style = Stroke(1.4f))
                drawCircle(color = Color(0xFF3E423F).copy(alpha = alpha), radius = r * 0.35f, center = Offset(cx, cy), style = Stroke(1.3f))
                // Loose gauze tail
                drawRect(
                    color = Color(0xFFC8C2B4).copy(alpha = alpha),
                    topLeft = Offset(cx, cy + r * 0.52f),
                    size = Size(w * 0.38f, h * 0.15f)
                )
                // Clinical olive wrap band
                drawLine(
                    color = Color(0xFF4F825C).copy(alpha = alpha),
                    start = Offset(cx - r * 0.6f, cy - r * 0.15f),
                    end = Offset(cx + r * 0.6f, cy - r * 0.15f),
                    strokeWidth = 2.4f
                )
            }

            HealingItemType.PAINKILLERS -> {
                // Amber apothecary vial + matte cap + white label
                drawRoundRect(
                    color = Color(0xFF7B4A23).copy(alpha = alpha),
                    topLeft = Offset(w * 0.28f, h * 0.30f),
                    size = Size(w * 0.44f, h * 0.56f),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                drawRoundRect(
                    color = Color(0xFFA86F38).copy(alpha = alpha),
                    topLeft = Offset(w * 0.28f, h * 0.30f),
                    size = Size(w * 0.44f, h * 0.56f),
                    cornerRadius = CornerRadius(4f, 4f),
                    style = Stroke(1.2f)
                )
                // Cap
                drawRoundRect(
                    color = Color(0xFFC9C2B3).copy(alpha = alpha),
                    topLeft = Offset(w * 0.24f, h * 0.16f),
                    size = Size(w * 0.52f, h * 0.14f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                // Clinical paper label
                drawRect(
                    color = Color(0xFFD5CEBE).copy(alpha = alpha),
                    topLeft = Offset(w * 0.31f, h * 0.46f),
                    size = Size(w * 0.38f, h * 0.26f)
                )
                drawLine(
                    color = Color(0xFF3E3A33).copy(alpha = alpha),
                    start = Offset(w * 0.36f, h * 0.55f),
                    end = Offset(w * 0.64f, h * 0.55f),
                    strokeWidth = 1.6f
                )
                drawLine(
                    color = Color(0xFF3E3A33).copy(alpha = alpha),
                    start = Offset(w * 0.36f, h * 0.64f),
                    end = Offset(w * 0.58f, h * 0.64f),
                    strokeWidth = 1.4f
                )
            }

            HealingItemType.MEDKIT -> {
                // Enamel emergency trauma case with steel handle & muted clinical cross
                drawRoundRect(
                    color = Color(0xFF5D625E).copy(alpha = alpha),
                    topLeft = Offset(w * 0.36f, h * 0.14f),
                    size = Size(w * 0.28f, h * 0.14f),
                    cornerRadius = CornerRadius(2f, 2f),
                    style = Stroke(2.2f)
                )
                drawRoundRect(
                    color = Color(0xFFB3AEA0).copy(alpha = alpha),
                    topLeft = Offset(w * 0.14f, h * 0.26f),
                    size = Size(w * 0.72f, h * 0.58f),
                    cornerRadius = CornerRadius(3f, 3f)
                )
                drawRoundRect(
                    color = Color(0xFF474C48).copy(alpha = alpha),
                    topLeft = Offset(w * 0.14f, h * 0.26f),
                    size = Size(w * 0.72f, h * 0.58f),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = Stroke(1.3f)
                )
                val cx = w * 0.5f
                val cy = h * 0.55f
                val arm = w * 0.16f
                drawLine(
                    color = Color(0xFF4B7C57).copy(alpha = alpha),
                    start = Offset(cx - arm, cy),
                    end = Offset(cx + arm, cy),
                    strokeWidth = 4.2f,
                    cap = StrokeCap.Butt
                )
                drawLine(
                    color = Color(0xFF4B7C57).copy(alpha = alpha),
                    start = Offset(cx, cy - arm),
                    end = Offset(cx, cy + arm),
                    strokeWidth = 4.2f,
                    cap = StrokeCap.Butt
                )
            }
        }
    }
}
