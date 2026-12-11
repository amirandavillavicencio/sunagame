package com.example.combat.save

import com.example.combat.engine.ProgressionCalculator
import com.example.combat.model.CombatConfigBundle
import com.example.combat.model.CombatPhase
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.PlayerProgressionState
import com.example.exploration.model.Direction8

/**
 * Semantic integrity validator for decoded local save files.
 * Rejects tampered, inconsistent, or mid-combat save payloads so saving/loading
 * can never heal HP, duplicate cards/items/jokers, exceed caps, or corrupt progression.
 */
object SaveStateValidator {

    fun validate(data: SaveGameData, config: CombatConfigBundle): Result<Unit> = runCatching {
        require(data.schemaVersion in 1..SAVE_SCHEMA_VERSION) {
            "Versión de guardado no soportada: ${data.schemaVersion}"
        }
        require(data.phase == CombatPhase.ENCOUNTER_VICTORY || data.phase == CombatPhase.OUT_OF_COMBAT) {
            "Fase de guardado inválida (no se permite guardar en combate activo ni tras derrota): ${data.phase}"
        }
        require(data.encounterNumber >= 1) {
            "Número de encuentro inválido: ${data.encounterNumber}"
        }

        // Progression invariants
        val prog = data.progression
        require(prog.level >= 1) { "Nivel inválido: ${prog.level}" }
        require(prog.currentXp >= 0) { "Experiencia actual negativa" }
        require(prog.totalXpEarned >= 0) { "Experiencia total negativa" }
        require(prog.unspentAttributePoints >= 0) { "Puntos de atributo negativos" }
        val expectedXpToNext = config.experience.xpRequiredForLevel(prog.level)
        require(prog.xpToNextLevel == expectedXpToNext) {
            "Umbral de XP inconsistente para nivel ${prog.level}"
        }
        require(prog.currentXp < expectedXpToNext) {
            "Experiencia actual supera el umbral del nivel ${prog.level}"
        }
        PlayerAttribute.entries.forEach { attr ->
            val value = prog.attributes[attr] ?: 0
            require(value >= 0) { "Atributo negativo: ${attr.name}" }
        }
        val expectedTotalPoints = ((prog.level - config.progression.startingLevel).coerceAtLeast(0)) *
            config.progression.attributePointsPerLevel
        val spentPoints = PlayerAttribute.entries.sumOf { prog.attributes[it] ?: 0 }
        require(spentPoints + prog.unspentAttributePoints == expectedTotalPoints) {
            "Balance de puntos de atributo inconsistente (gastados=$spentPoints, libres=${prog.unspentAttributePoints}, esperados=$expectedTotalPoints)"
        }

        // Health invariants (recomputed against Vitality to prevent forged HP)
        val progState = PlayerProgressionState(
            level = prog.level,
            currentXp = prog.currentXp,
            xpToNextLevel = prog.xpToNextLevel,
            totalXpEarned = prog.totalXpEarned,
            unspentAttributePoints = prog.unspentAttributePoints,
            attributes = PlayerAttribute.entries.associateWith { prog.attributes[it] ?: 0 }
        )
        val expectedMaxHp = ProgressionCalculator.effectiveMaxHp(
            baseMaxHp = config.balance.playerMaxHp,
            progression = progState,
            config = config.progression
        )
        require(data.playerMaxHp == expectedMaxHp) {
            "Salud máxima inconsistente (guardada=${data.playerMaxHp}, esperada=$expectedMaxHp)"
        }
        require(data.playerHp in 1..expectedMaxHp) {
            "Salud actual fuera de rango: ${data.playerHp}/$expectedMaxHp"
        }

        // Weapons & independent card ammo invariants
        require(data.weapons.isNotEmpty()) { "El guardado no contiene armas" }
        val seenWeapons = HashSet<String>()
        data.weapons.forEach { weaponRecord ->
            require(weaponRecord.weaponId in config.weapons) {
                "Arma desconocida en guardado: ${weaponRecord.weaponId}"
            }
            require(seenWeapons.add(weaponRecord.weaponId.name)) {
                "Arma duplicada en guardado: ${weaponRecord.weaponId}"
            }
            val weaponCfg = config.weapons.getValue(weaponRecord.weaponId)
            require(weaponRecord.hand.size <= weaponCfg.handSize) {
                "Mano excede el límite de ${weaponCfg.handSize} cartas para ${weaponRecord.weaponId}"
            }
            val allCardIds = HashSet<String>()
            (weaponRecord.hand + weaponRecord.reserve + weaponRecord.consumedCards).forEach { card ->
                require(card.id.isNotBlank()) { "Naipe con identificador vacío" }
                require(allCardIds.add(card.id)) {
                    "Naipe duplicado detectado en ${weaponRecord.weaponId}: ${card.id}"
                }
                require(card.damageBonus >= 0) { "Bonificación de daño negativa en naipe ${card.id}" }
            }
        }
        require(data.weapons.any { it.weaponId == data.equippedWeaponId }) {
            "El arma equipada ${data.equippedWeaponId} no existe entre las armas adquiridas"
        }

        // Joker invariants (no duplicates, equipped must be subset of owned, max cap respected)
        val validJokerIds = config.jokers.map { it.id }.toSet()
        val ownedSet = LinkedHashSet<String>()
        data.ownedJokerIds.forEach { jokerId ->
            require(jokerId in validJokerIds) { "Joker desconocido: $jokerId" }
            require(ownedSet.add(jokerId)) { "Joker duplicado en inventario: $jokerId" }
        }
        require(data.equippedJokerIds.size <= config.balance.maxEquippedJokers) {
            "Se excede el límite de ${config.balance.maxEquippedJokers} jokers equipados"
        }
        val equippedSet = LinkedHashSet<String>()
        data.equippedJokerIds.forEach { jokerId ->
            require(jokerId in ownedSet) { "Joker equipado no pertenece al inventario: $jokerId" }
            require(equippedSet.add(jokerId)) { "Joker equipado duplicado: $jokerId" }
        }

        // Medical supplies invariants
        data.healingInventory.forEach { (type, count) ->
            require(count >= 0) { "Cantidad negativa de suministro médico: ${type.name}" }
        }

        // Encounter & stats invariants
        require(data.stats.encountersCleared >= 0) { "Contador de combates negativo" }
        require(data.stats.shotsFired >= 0) { "Contador de disparos negativo" }
        require(data.stats.totalDamageDealt >= 0) { "Daño total negativo" }
        require(data.stats.parriesAttempted >= 0) { "Parries intentados negativo" }
        require(data.stats.parriesLanded in 0..data.stats.parriesAttempted) {
            "Parries exitosos inconsistentes"
        }
        require(data.stats.cardsConsumedTotal >= 0) { "Cartas consumidas negativo" }
        require(data.lootCardSequence >= 0) { "Secuencia de botín negativa" }
        require(data.completedEncounterNumbers.all { it >= 1 }) {
            "Número de encuentro completado inválido"
        }
        if (data.phase == CombatPhase.ENCOUNTER_VICTORY) {
            require(data.encounterNumber in data.completedEncounterNumbers) {
                "Victoria guardada sin registrar el encuentro ${data.encounterNumber} como completado"
            }
        }

        // Exploration position invariants (optional until entered)
        val exp = data.exploration
        val hasX = exp.playerPosX != null
        val hasY = exp.playerPosY != null
        require(hasX == hasY) { "Coordenadas de exploración incompletas" }
        if (exp.playerPosX != null && exp.playerPosY != null) {
            require(exp.playerPosX.isFinite() && exp.playerPosY.isFinite()) {
                "Coordenadas de exploración no finitas"
            }
            require(exp.playerPosX >= 0f && exp.playerPosY >= 0f) {
                "Coordenadas de exploración negativas"
            }
        }
        if (exp.playerFacing != null) {
            require(Direction8.fromId(exp.playerFacing) != null) {
                "Dirección de personaje inválida: ${exp.playerFacing}"
            }
        }
        require(exp.openedContainerIds.all { it.isNotBlank() }) {
            "Identificador vacío en objetos recogidos"
        }
        require(exp.doorStates.keys.all { it.isNotBlank() }) {
            "Identificador vacío en estado de puertas"
        }
        require(exp.defeatedWorldEnemyIds.all { it.isNotBlank() }) {
            "Identificador vacío en enemigos derrotados del escenario"
        }
        require(exp.discoveredClueIds.all { it.isNotBlank() }) {
            "Identificador vacío en evidencias descubiertas"
        }
        require(exp.inspectedObjectIds.all { it.isNotBlank() }) {
            "Identificador vacío en inspecciones registradas"
        }
        require(exp.collectedKeyIds.all { it.isNotBlank() }) {
            "Identificador vacío en llaves recolectadas"
        }
        require(exp.solvedPuzzleIds.all { it.isNotBlank() }) {
            "Identificador vacío en acertijos resueltos"
        }
        require(exp.unlockedDoorIds.all { it.isNotBlank() }) {
            "Identificador vacío en puertas desbloqueadas"
        }
        require(exp.awardedXpEventIds.all { it.isNotBlank() }) {
            "Identificador vacío en recompensas de experiencia de investigación"
        }
        require(exp.narrativeFlags.all { it.isNotBlank() }) {
            "Identificador vacío en banderas de investigación"
        }
        require(exp.visitedRoomIds.all { it.isNotBlank() }) {
            "Identificador vacío en escenarios visitados"
        }
        exp.sceneStates.forEach { (sceneId, sceneState) ->
            require(sceneId.isNotBlank()) { "Identificador de escenario vacío en sceneStates" }
            require(sceneState.collectedInteractableIds.all { it.isNotBlank() }) {
                "Identificador vacío en objetos recogidos del escenario '$sceneId'"
            }
            require(sceneState.doorStates.keys.all { it.isNotBlank() }) {
                "Identificador vacío en puertas del escenario '$sceneId'"
            }
            require(sceneState.defeatedWorldEnemyIds.all { it.isNotBlank() }) {
                "Identificador vacío en enemigos derrotados del escenario '$sceneId'"
            }
        }
    }
}
