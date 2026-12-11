package com.example.combat.config

import android.content.res.AssetManager
import com.example.combat.model.CombatBalanceConfig
import com.example.combat.model.CombatConfigBundle
import com.example.combat.model.ComboConfig
import com.example.combat.model.CorridorScene
import com.example.combat.model.EnemyActionType
import com.example.combat.model.EnemyArchetype
import com.example.combat.model.EnemyConfig
import com.example.combat.model.ExperienceConfig
import com.example.combat.model.ExperienceSource
import com.example.combat.model.HandComboType
import com.example.combat.model.HealingItemConfig
import com.example.combat.model.HealingItemType
import com.example.combat.model.JokerConfig
import com.example.combat.model.JokerRuleType
import com.example.combat.model.ProgressionConfig
import com.example.combat.model.Rank
import com.example.combat.model.WeaponConfig
import com.example.combat.model.WeaponId
import com.example.combat.model.WeaponSoundProfile
import org.json.JSONObject

object DefaultCombatConfigs {

    fun create(): CombatConfigBundle = CombatConfigBundle(
        weapons = defaultWeapons(),
        rankBonuses = Rank.entries.associateWith { it.defaultDamageBonus },
        combinations = defaultCombinations(),
        jokers = defaultJokers(),
        enemies = defaultEnemies(),
        balance = defaultBalance(),
        healingItems = defaultHealingItems(),
        experience = defaultExperience(),
        progression = defaultProgression()
    )

    fun defaultWeapons(): Map<WeaponId, WeaponConfig> = mapOf(
        WeaponId.PISTOL to WeaponConfig(
            id = WeaponId.PISTOL,
            name = "Pistola 9mm",
            shortName = "PISTOLA",
            baseDamage = 8,
            handSize = 6,
            initialAmmoCount = 24,
            recoilIntensity = 1.0f,
            soundProfile = WeaponSoundProfile.PISTOL,
            caliberTag = "9x19MM",
            description = "Arma reglamentaria. Daño constante y control rápido."
        ),
        WeaponId.SHOTGUN to WeaponConfig(
            id = WeaponId.SHOTGUN,
            name = "Escopeta M870",
            shortName = "ESCOPETA",
            baseDamage = 15,
            handSize = 4,
            initialAmmoCount = 16,
            recoilIntensity = 1.8f,
            soundProfile = WeaponSoundProfile.SHOTGUN,
            caliberTag = "12 GAUGE",
            description = "Impacto devastador a corta distancia con retroceso pesado."
        )
    )

    fun defaultCombinations(): Map<HandComboType, ComboConfig> = mapOf(
        HandComboType.SINGLE to ComboConfig(
            type = HandComboType.SINGLE,
            displayName = "Carta Individual",
            shortLabel = "INDIVIDUAL",
            flatBonus = 0,
            multiplier = 1.0f
        ),
        HandComboType.PAIR to ComboConfig(
            type = HandComboType.PAIR,
            displayName = "Par",
            shortLabel = "PAR",
            flatBonus = 3,
            multiplier = 1.35f
        ),
        HandComboType.THREE_OF_A_KIND to ComboConfig(
            type = HandComboType.THREE_OF_A_KIND,
            displayName = "Trío",
            shortLabel = "TRÍO",
            flatBonus = 8,
            multiplier = 1.85f
        ),
        HandComboType.STRAIGHT_FLUSH_3 to ComboConfig(
            type = HandComboType.STRAIGHT_FLUSH_3,
            displayName = "Escalera del Mismo Palo (3)",
            shortLabel = "ESCALERA ×3",
            flatBonus = 12,
            multiplier = 2.35f
        ),
        HandComboType.STRAIGHT_FLUSH_4 to ComboConfig(
            type = HandComboType.STRAIGHT_FLUSH_4,
            displayName = "Escalera del Mismo Palo (4)",
            shortLabel = "ESCALERA ×4",
            flatBonus = 18,
            multiplier = 3.0f
        ),
        HandComboType.STRAIGHT_FLUSH_5 to ComboConfig(
            type = HandComboType.STRAIGHT_FLUSH_5,
            displayName = "Escalera del Mismo Palo (5)",
            shortLabel = "ESCALERA ×5",
            flatBonus = 26,
            multiplier = 3.8f
        )
    )

    fun defaultJokers(): List<JokerConfig> = listOf(
        JokerConfig(
            id = "joker_forense",
            name = "El Forense",
            code = "J-01",
            ruleType = JokerRuleType.SUIT_DARK_BONUS,
            flatBonus = 4,
            multiplier = 1.0f,
            threshold = 0,
            defaultEquipped = true,
            description = "+4 daño por jugada que incluya Picas (♠) o Tréboles (♣)."
        ),
        JokerConfig(
            id = "joker_hemorragia",
            name = "Hemorragia",
            code = "J-02",
            ruleType = JokerRuleType.SUIT_RED_MULT,
            flatBonus = 0,
            multiplier = 1.2f,
            threshold = 0,
            defaultEquipped = true,
            description = "×1.2 daño si disparas al menos una carta roja (♥ / ♦)."
        ),
        JokerConfig(
            id = "joker_calibre_doble",
            name = "Calibre Doble",
            code = "J-03",
            ruleType = JokerRuleType.PAIR_OR_TRIO_BOOST,
            flatBonus = 5,
            multiplier = 1.2f,
            threshold = 0,
            defaultEquipped = true,
            description = "+5 daño y ×1.2 al disparar un Par o un Trío."
        ),
        JokerConfig(
            id = "joker_escalpelo",
            name = "Pulso Escalpelo",
            code = "J-04",
            ruleType = JokerRuleType.STRAIGHT_FLUSH_BOOST,
            flatBonus = 8,
            multiplier = 1.35f,
            threshold = 0,
            defaultEquipped = false,
            description = "+8 daño y ×1.35 al disparar Escalera del mismo palo."
        ),
        JokerConfig(
            id = "joker_ultimo_aliento",
            name = "Último Aliento",
            code = "J-05",
            ruleType = JokerRuleType.LOW_AMMO_OR_HP_MULT,
            flatBonus = 0,
            multiplier = 1.3f,
            threshold = 8,
            defaultEquipped = false,
            description = "×1.3 daño si el arma equipada tiene ≤8 cartas o salud ≤50%."
        ),
        JokerConfig(
            id = "joker_reflejo_acero",
            name = "Reflejo de Acero",
            code = "J-06",
            ruleType = JokerRuleType.POST_PARRY_COUNTER,
            flatBonus = 6,
            multiplier = 1.35f,
            threshold = 0,
            defaultEquipped = false,
            description = "Tras un Parry exitoso, tu siguiente disparo gana +6 daño y ×1.35."
        )
    )

    fun defaultEnemies(): List<EnemyConfig> = listOf(
        EnemyConfig(
            id = "nurse_hollow",
            name = "Enfermera Sin Pulso",
            archetype = EnemyArchetype.NURSE,
            maxHp = 140,
            attackDamage = 18,
            telegraphDurationMs = 1650L,
            parryWindowStart = 0.56f,
            parryWindowEnd = 0.80f,
            corridorScene = CorridorScene.WARD,
            attackLabel = "TAJO DE BISTURÍ",
            wardTag = "PABELLÓN 3B",
            actionPattern = listOf(EnemyActionType.PREPARE, EnemyActionType.ATTACK)
        ),
        EnemyConfig(
            id = "patient_restraint",
            name = "Paciente de Contención",
            archetype = EnemyArchetype.PATIENT,
            maxHp = 190,
            attackDamage = 24,
            telegraphDurationMs = 1450L,
            parryWindowStart = 0.59f,
            parryWindowEnd = 0.81f,
            corridorScene = CorridorScene.WARD,
            attackLabel = "EMBESTIDA BRUTAL",
            wardTag = "AISLAMIENTO",
            actionPattern = listOf(EnemyActionType.PREPARE, EnemyActionType.ATTACK)
        ),
        EnemyConfig(
            id = "surgeon_faceless",
            name = "Cirujano del Sótano",
            archetype = EnemyArchetype.SURGEON,
            maxHp = 250,
            attackDamage = 29,
            telegraphDurationMs = 1350L,
            parryWindowStart = 0.62f,
            parryWindowEnd = 0.82f,
            corridorScene = CorridorScene.MORGUE,
            attackLabel = "SIERRA QUIRÚRGICA",
            wardTag = "MORGUE -2",
            actionPattern = listOf(EnemyActionType.PREPARE, EnemyActionType.ATTACK)
        )
    )

    fun defaultBalance(): CombatBalanceConfig = CombatBalanceConfig(
        playerMaxHp = 100,
        encounterRecoveryHp = 0,
        maxEquippedJokers = 3,
        parryCardCost = 1,
        emergencyMeleeDamage = 6,
        shotAnimationMs = 420L,
        enemyHitReactionMs = 440L,
        enemyAttackImpactMs = 460L,
        parryResolutionMs = 540L
    )

    fun defaultHealingItems(): Map<HealingItemType, HealingItemConfig> = mapOf(
        HealingItemType.BANDAGE to HealingItemConfig(
            type = HealingItemType.BANDAGE,
            name = "Vendaje",
            shortName = "VENDAJE",
            healAmount = 15,
            initialCount = 1,
            description = "Gasa estéril de emergencia. Recupera 15 HP."
        ),
        HealingItemType.PAINKILLERS to HealingItemConfig(
            type = HealingItemType.PAINKILLERS,
            name = "Analgésicos",
            shortName = "ANALGÉSICOS",
            healAmount = 30,
            initialCount = 1,
            description = "Frasco clínico de analgésicos. Recupera 30 HP."
        ),
        HealingItemType.MEDKIT to HealingItemConfig(
            type = HealingItemType.MEDKIT,
            name = "Botiquín",
            shortName = "BOTIQUÍN",
            healAmount = 60,
            initialCount = 1,
            description = "Botiquín hospitalario completo. Recupera 60 HP."
        )
    )

    fun defaultExperience(): ExperienceConfig = ExperienceConfig(
        xpToNextLevel = listOf(100, 140, 190, 250, 320, 400, 500, 620, 760, 920),
        overflowLevelStepXp = 180,
        defaultEnemyXp = 50,
        enemyXpRewards = mapOf(
            "nurse_hollow" to 60,
            "patient_restraint" to 90,
            "surgeon_faceless" to 130
        ),
        investigationXpRewards = mapOf(
            ExperienceSource.CLUE_DISCOVERED to 25,
            ExperienceSource.PUZZLE_SOLVED to 55,
            ExperienceSource.INVESTIGATION_MILESTONE to 80
        )
    )

    fun defaultProgression(): ProgressionConfig = ProgressionConfig(
        startingLevel = 1,
        attributePointsPerLevel = 1,
        vitalityMaxHpPerPoint = 10,
        aimWeaponBaseDamagePerPoint = 2,
        defenseDamageReductionPerPoint = 2,
        defenseMinDamageTaken = 1,
        luckBaseSpecialCardChance = 0.08f,
        luckSpecialCardChancePerPoint = 0.06f,
        luckMaxSpecialCardChance = 0.65f,
        specialCardRanks = listOf(Rank.ACE, Rank.KING, Rank.QUEEN, Rank.JACK),
        intelligenceComboMultiplierPerPoint = 0.12f,
        medicineHealBonusPercentPerPoint = 0.15f
    )
}

object CombatConfigLoader {

    fun loadFromAssets(assets: AssetManager): CombatConfigBundle {
        val defaults = DefaultCombatConfigs.create()
        val weapons = runCatching { parseWeapons(readAsset(assets, "config/weapons.json")) }
            .getOrNull()?.takeIf { it.isNotEmpty() } ?: defaults.weapons
        val rankBonuses = runCatching { parseRanks(readAsset(assets, "config/cards.json")) }
            .getOrNull()?.takeIf { it.isNotEmpty() } ?: defaults.rankBonuses
        val combinations = runCatching { parseCombinations(readAsset(assets, "config/combinations.json")) }
            .getOrNull()?.takeIf { it.isNotEmpty() } ?: defaults.combinations
        val jokers = runCatching { parseJokers(readAsset(assets, "config/jokers.json")) }
            .getOrNull()?.takeIf { it.isNotEmpty() } ?: defaults.jokers
        val enemies = runCatching { parseEnemies(readAsset(assets, "config/enemies.json")) }
            .getOrNull()?.takeIf { it.isNotEmpty() } ?: defaults.enemies
        val balance = runCatching { parseBalance(readAsset(assets, "config/combat_balance.json")) }
            .getOrNull() ?: defaults.balance
        val healingItems = runCatching { parseHealingItems(readAsset(assets, "config/healing_items.json")) }
            .getOrNull()?.takeIf { it.isNotEmpty() } ?: defaults.healingItems
        val experience = runCatching { parseExperience(readAsset(assets, "config/experience.json")) }
            .getOrNull() ?: defaults.experience
        val progression = runCatching { parseProgression(readAsset(assets, "config/progression.json")) }
            .getOrNull() ?: defaults.progression

        return CombatConfigBundle(
            weapons = defaults.weapons + weapons,
            rankBonuses = defaults.rankBonuses + rankBonuses,
            combinations = defaults.combinations + combinations,
            jokers = jokers,
            enemies = enemies,
            balance = balance,
            healingItems = defaults.healingItems + healingItems,
            experience = experience,
            progression = progression
        )
    }

    private fun readAsset(assets: AssetManager, path: String): String =
        assets.open(path).bufferedReader().use { it.readText() }

    private fun parseWeapons(json: String): Map<WeaponId, WeaponConfig> {
        val root = JSONObject(json)
        val array = root.getJSONArray("weapons")
        val map = mutableMapOf<WeaponId, WeaponConfig>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val id = WeaponId.fromId(obj.getString("id")) ?: continue
            map[id] = WeaponConfig(
                id = id,
                name = obj.getString("name"),
                shortName = obj.getString("shortName"),
                baseDamage = obj.getInt("baseDamage"),
                handSize = obj.getInt("handSize"),
                initialAmmoCount = obj.optInt("initialAmmoCount", if (id == WeaponId.PISTOL) 24 else 16),
                recoilIntensity = obj.getDouble("recoilIntensity").toFloat(),
                soundProfile = WeaponSoundProfile.fromId(obj.getString("soundProfile")),
                caliberTag = obj.getString("caliberTag"),
                description = obj.getString("description")
            )
        }
        return map
    }

    private fun parseRanks(json: String): Map<Rank, Int> {
        val root = JSONObject(json)
        val array = root.getJSONArray("ranks")
        val map = mutableMapOf<Rank, Int>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val rank = Rank.fromId(obj.getString("id")) ?: continue
            map[rank] = obj.getInt("damageBonus")
        }
        return map
    }

    private fun parseCombinations(json: String): Map<HandComboType, ComboConfig> {
        val root = JSONObject(json)
        val array = root.getJSONArray("combinations")
        val map = mutableMapOf<HandComboType, ComboConfig>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val type = HandComboType.fromId(obj.getString("type")) ?: continue
            map[type] = ComboConfig(
                type = type,
                displayName = obj.getString("displayName"),
                shortLabel = obj.getString("shortLabel"),
                flatBonus = obj.getInt("flatBonus"),
                multiplier = obj.getDouble("multiplier").toFloat()
            )
        }
        return map
    }

    private fun parseJokers(json: String): List<JokerConfig> {
        val root = JSONObject(json)
        val array = root.getJSONArray("jokers")
        val list = mutableListOf<JokerConfig>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val ruleType = JokerRuleType.fromId(obj.getString("ruleType")) ?: continue
            list.add(
                JokerConfig(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    code = obj.getString("code"),
                    ruleType = ruleType,
                    flatBonus = obj.getInt("flatBonus"),
                    multiplier = obj.getDouble("multiplier").toFloat(),
                    threshold = obj.optInt("threshold", 0),
                    defaultEquipped = obj.optBoolean("defaultEquipped", false),
                    description = obj.getString("description")
                )
            )
        }
        return list
    }

    internal fun parseEnemies(json: String): List<EnemyConfig> {
        val root = JSONObject(json)
        val array = root.getJSONArray("enemies")
        val list = mutableListOf<EnemyConfig>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val patternArray = obj.optJSONArray("actionPattern")
            val parsedPattern = buildList {
                if (patternArray != null) {
                    for (j in 0 until patternArray.length()) {
                        EnemyActionType.fromId(patternArray.optString(j))?.let { add(it) }
                    }
                }
            }.ifEmpty { listOf(EnemyActionType.PREPARE, EnemyActionType.ATTACK) }
            list.add(
                EnemyConfig(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    archetype = EnemyArchetype.fromId(obj.getString("archetype")),
                    maxHp = obj.getInt("maxHp"),
                    attackDamage = obj.getInt("attackDamage"),
                    telegraphDurationMs = obj.getLong("telegraphDurationMs"),
                    parryWindowStart = obj.getDouble("parryWindowStart").toFloat(),
                    parryWindowEnd = obj.getDouble("parryWindowEnd").toFloat(),
                    corridorScene = CorridorScene.fromId(obj.getString("corridorScene")),
                    attackLabel = obj.getString("attackLabel"),
                    wardTag = obj.getString("wardTag"),
                    actionPattern = parsedPattern
                )
            )
        }
        return list
    }

    private fun parseBalance(json: String): CombatBalanceConfig {
        val obj = JSONObject(json)
        return CombatBalanceConfig(
            playerMaxHp = obj.getInt("playerMaxHp"),
            encounterRecoveryHp = obj.getInt("encounterRecoveryHp"),
            maxEquippedJokers = obj.getInt("maxEquippedJokers"),
            parryCardCost = obj.getInt("parryCardCost"),
            emergencyMeleeDamage = obj.getInt("emergencyMeleeDamage"),
            shotAnimationMs = obj.getLong("shotAnimationMs"),
            enemyHitReactionMs = obj.getLong("enemyHitReactionMs"),
            enemyAttackImpactMs = obj.getLong("enemyAttackImpactMs"),
            parryResolutionMs = obj.getLong("parryResolutionMs")
        )
    }

    internal fun parseHealingItems(json: String): Map<HealingItemType, HealingItemConfig> {
        val root = JSONObject(json)
        val array = root.getJSONArray("healingItems")
        val map = mutableMapOf<HealingItemType, HealingItemConfig>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val type = HealingItemType.fromId(obj.getString("id")) ?: continue
            map[type] = HealingItemConfig(
                type = type,
                name = obj.getString("name"),
                shortName = obj.optString("shortName", obj.getString("name").uppercase()),
                healAmount = obj.getInt("healAmount").coerceAtLeast(0),
                initialCount = obj.optInt("initialCount", 0).coerceAtLeast(0),
                description = obj.optString("description", "")
            )
        }
        return map
    }

    internal fun parseExperience(json: String): ExperienceConfig {
        val defaults = DefaultCombatConfigs.defaultExperience()
        val root = JSONObject(json)

        val curveArray = root.optJSONArray("xpToNextLevel")
        val curve = buildList {
            if (curveArray != null) {
                for (i in 0 until curveArray.length()) {
                    val value = curveArray.optInt(i, 0)
                    if (value > 0) add(value)
                }
            }
        }.ifEmpty { defaults.xpToNextLevel }

        val enemyRewardsObj = root.optJSONObject("enemyXpRewards")
        val enemyRewards = mutableMapOf<String, Int>()
        if (enemyRewardsObj != null) {
            val keys = enemyRewardsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                enemyRewards[key] = enemyRewardsObj.optInt(key, defaults.defaultEnemyXp).coerceAtLeast(0)
            }
        }

        val investigationObj = root.optJSONObject("investigationXpRewards")
        val investigationRewards = mutableMapOf<ExperienceSource, Int>()
        if (investigationObj != null) {
            val keys = investigationObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val source = ExperienceSource.fromId(key) ?: continue
                investigationRewards[source] = investigationObj.optInt(key, 0).coerceAtLeast(0)
            }
        }

        return ExperienceConfig(
            xpToNextLevel = curve,
            overflowLevelStepXp = root.optInt("overflowLevelStepXp", defaults.overflowLevelStepXp).coerceAtLeast(1),
            defaultEnemyXp = root.optInt("defaultEnemyXp", defaults.defaultEnemyXp).coerceAtLeast(0),
            enemyXpRewards = if (enemyRewards.isEmpty()) defaults.enemyXpRewards else enemyRewards,
            investigationXpRewards = defaults.investigationXpRewards + investigationRewards
        )
    }

    internal fun parseProgression(json: String): ProgressionConfig {
        val defaults = DefaultCombatConfigs.defaultProgression()
        val root = JSONObject(json)

        val specialRanksArray = root.optJSONArray("specialCardRanks")
        val specialRanks = buildList {
            if (specialRanksArray != null) {
                for (i in 0 until specialRanksArray.length()) {
                    Rank.fromId(specialRanksArray.optString(i))?.let { add(it) }
                }
            }
        }.ifEmpty { defaults.specialCardRanks }

        return ProgressionConfig(
            startingLevel = root.optInt("startingLevel", defaults.startingLevel).coerceAtLeast(1),
            attributePointsPerLevel = root.optInt("attributePointsPerLevel", defaults.attributePointsPerLevel).coerceAtLeast(0),
            vitalityMaxHpPerPoint = root.optInt("vitalityMaxHpPerPoint", defaults.vitalityMaxHpPerPoint).coerceAtLeast(0),
            aimWeaponBaseDamagePerPoint = root.optInt("aimWeaponBaseDamagePerPoint", defaults.aimWeaponBaseDamagePerPoint).coerceAtLeast(0),
            defenseDamageReductionPerPoint = root.optInt("defenseDamageReductionPerPoint", defaults.defenseDamageReductionPerPoint).coerceAtLeast(0),
            defenseMinDamageTaken = root.optInt("defenseMinDamageTaken", defaults.defenseMinDamageTaken).coerceAtLeast(1),
            luckBaseSpecialCardChance = root.optDouble("luckBaseSpecialCardChance", defaults.luckBaseSpecialCardChance.toDouble()).toFloat().coerceIn(0f, 1f),
            luckSpecialCardChancePerPoint = root.optDouble("luckSpecialCardChancePerPoint", defaults.luckSpecialCardChancePerPoint.toDouble()).toFloat().coerceAtLeast(0f),
            luckMaxSpecialCardChance = root.optDouble("luckMaxSpecialCardChance", defaults.luckMaxSpecialCardChance.toDouble()).toFloat().coerceIn(0f, 1f),
            specialCardRanks = specialRanks,
            intelligenceComboMultiplierPerPoint = root.optDouble("intelligenceComboMultiplierPerPoint", defaults.intelligenceComboMultiplierPerPoint.toDouble()).toFloat().coerceAtLeast(0f),
            medicineHealBonusPercentPerPoint = root.optDouble("medicineHealBonusPercentPerPoint", defaults.medicineHealBonusPercentPerPoint.toDouble()).toFloat().coerceAtLeast(0f)
        )
    }
}
