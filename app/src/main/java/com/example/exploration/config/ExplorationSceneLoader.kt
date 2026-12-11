package com.example.exploration.config

import android.content.res.AssetManager
import com.example.combat.model.EnemyArchetype
import com.example.combat.model.HealingItemType
import com.example.combat.model.WeaponId
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.InteractableType
import com.example.exploration.model.ObstacleKind
import com.example.exploration.model.SceneEnemySpawn
import com.example.exploration.model.SceneInteractable
import com.example.exploration.model.SceneObstacle
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldRect
import com.example.investigation.config.InvestigationConfigLoader
import com.example.investigation.model.DoorLockDefinition

/**
 * Loads external 2D exploration scene definitions from JSON configuration files.
 * Uses a pure Kotlin JSON parser (zero Android org.json dependency) so the exact
 * asset configuration can be parsed and verified identically on Android and JVM tests.
 */
object ExplorationSceneLoader {

    const val DEFAULT_PROVISIONAL_SCENE_PATH = "exploration/provisional_test_stage.json"
    const val DEFAULT_PROVISIONAL_INTERACTABLES_PATH = "exploration/provisional_test_stage_interactables.json"
    const val DEFAULT_PROVISIONAL_ENEMIES_PATH = "exploration/provisional_test_stage_enemies.json"
    const val DEFAULT_PROVISIONAL_INVESTIGATION_NODES_PATH = "exploration/provisional_test_stage_investigation_nodes.json"

    fun loadFromAssets(
        assetManager: AssetManager,
        assetPath: String = DEFAULT_PROVISIONAL_SCENE_PATH,
        interactablesPath: String? = DEFAULT_PROVISIONAL_INTERACTABLES_PATH,
        enemiesPath: String? = DEFAULT_PROVISIONAL_ENEMIES_PATH,
        investigationNodesPath: String? = DEFAULT_PROVISIONAL_INVESTIGATION_NODES_PATH
    ): ExplorationSceneConfig {
        val baseScene = runCatching {
            val raw = assetManager.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseSceneJson(raw).getOrThrow()
        }.getOrElse {
            DefaultProvisionalScene.create()
        }

        val interactables = if (interactablesPath.isNullOrBlank()) {
            baseScene.interactables
        } else {
            runCatching {
                val rawInter = assetManager.open(interactablesPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseInteractablesJson(rawInter).getOrThrow()
            }.getOrElse {
                DefaultProvisionalScene.defaultInteractables()
            }
        }

        val enemies = if (enemiesPath.isNullOrBlank()) {
            baseScene.enemies
        } else {
            runCatching {
                val rawEnemies = assetManager.open(enemiesPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseEnemiesJson(rawEnemies).getOrThrow()
            }.getOrElse {
                DefaultProvisionalScene.defaultEnemies()
            }
        }

        val assembled = baseScene.copy(interactables = interactables, enemies = enemies)
        if (investigationNodesPath.isNullOrBlank()) return assembled

        val (invNodes, doorLocks) = runCatching {
            val rawInv = assetManager.open(investigationNodesPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseInvestigationNodesJson(rawInv).getOrThrow()
        }.getOrElse {
            DefaultProvisionalScene.defaultInvestigationNodes() to DefaultProvisionalScene.defaultDoorLocks()
        }
        return mergeInvestigationNodes(assembled, invNodes, doorLocks)
    }

    fun parseInvestigationNodesJson(
        rawJson: String
    ): Result<Pair<List<SceneInteractable>, List<DoorLockDefinition>>> = runCatching {
        val root = SceneJsonReader(rawJson).parseRootObject()
        val seenIds = HashSet<String>()

        val doorLocks = (root["doorLocks"] as? List<*>).orEmpty().mapIndexed { idx, raw ->
            InvestigationConfigLoader.parseDoorLockObject(raw.asJsonObject("doorLocks[$idx]"))
        }

        val nodes = (root["nodes"] as? List<*>).orEmpty().mapIndexed { idx, raw ->
            val obj = raw.asJsonObject("nodes[$idx]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Nodo de investigación sin id en índice $idx" }
            require(seenIds.add(id)) { "ID de nodo de investigación duplicado: $id" }

            val type = InteractableType.fromId(obj.requireString("type"))
                ?: error("Tipo de nodo de investigación desconocido para '$id'")
            val rect = WorldRect(
                x = obj.requireFloat("x"),
                y = obj.requireFloat("y"),
                width = obj.requireFloat("width"),
                height = obj.requireFloat("height")
            )
            require(rect.width > 0f && rect.height > 0f) { "Dimensiones inválidas en nodo '$id'" }

            val inspectionId = obj.optionalString("inspectionId")?.takeIf { it.isNotBlank() }
            val evidenceId = obj.optionalString("evidenceId")?.takeIf { it.isNotBlank() }
            val keyId = obj.optionalString("keyId")?.takeIf { it.isNotBlank() }
            val puzzleId = obj.optionalString("puzzleId")?.takeIf { it.isNotBlank() }
            val requiredKeyId = obj.optionalString("requiredKeyId")?.takeIf { it.isNotBlank() }
            val unlockCondition = obj.optionalObject("unlockCondition")?.let {
                InvestigationConfigLoader.parseCondition(it)
            }
            val lockHint = obj.optionalString("lockHint")?.takeIf { it.isNotBlank() }

            when (type) {
                InteractableType.INSPECT_POINT -> require(inspectionId != null) { "INSPECT_POINT '$id' requiere inspectionId" }
                InteractableType.EVIDENCE_PICKUP -> require(evidenceId != null) { "EVIDENCE_PICKUP '$id' requiere evidenceId" }
                InteractableType.KEY_PICKUP -> require(keyId != null) { "KEY_PICKUP '$id' requiere keyId" }
                InteractableType.PUZZLE_TERMINAL -> require(puzzleId != null) { "PUZZLE_TERMINAL '$id' requiere puzzleId" }
                else -> Unit
            }

            SceneInteractable(
                id = id,
                type = type,
                label = obj.optionalString("label") ?: id,
                rect = rect,
                interactionRadius = obj.optionalFloat("interactionRadius", 1.3f).coerceIn(0.4f, 4.0f),
                startsOpen = obj.optionalBoolean("startsOpen", false),
                blocksWhenClosed = obj.optionalBoolean("blocksWhenClosed", true),
                inspectionId = inspectionId,
                evidenceId = evidenceId,
                keyId = keyId,
                puzzleId = puzzleId,
                requiredKeyId = requiredKeyId,
                unlockCondition = unlockCondition,
                lockHint = lockHint
            )
        }

        nodes to doorLocks
    }

    fun mergeInvestigationNodes(
        scene: ExplorationSceneConfig,
        nodes: List<SceneInteractable>,
        doorLocks: List<DoorLockDefinition>
    ): ExplorationSceneConfig {
        val locksByDoorId = doorLocks.associateBy { it.doorId }
        val existingIds = scene.interactables.map { it.id }.toSet()
        val updatedExisting = scene.interactables.map { item ->
            val lock = locksByDoorId[item.id]
            if (lock != null && item.type == InteractableType.DOOR) {
                item.copy(
                    requiredKeyId = lock.requiredKeyId ?: item.requiredKeyId,
                    unlockCondition = lock.unlockCondition ?: item.unlockCondition,
                    lockHint = lock.lockHint ?: item.lockHint
                )
            } else {
                item
            }
        }
        val extraNodes = nodes.filterNot { it.id in existingIds }
        return scene.copy(interactables = updatedExisting + extraNodes)
    }

    fun parseEnemiesJson(rawJson: String): Result<List<SceneEnemySpawn>> = runCatching {
        val root = SceneJsonReader(rawJson).parseRootObject()
        val items = root.requireArray("enemies")
        val seenIds = HashSet<String>()

        items.mapIndexed { index, rawItem ->
            val obj = rawItem.asJsonObject("enemy[$index]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Enemigo sin identificador único en índice $index" }
            require(seenIds.add(id)) { "Identificador de enemigo duplicado: $id" }

            val combatEnemyId = obj.requireString("combatEnemyId").trim()
            require(combatEnemyId.isNotEmpty()) { "Enemigo '$id' requiere combatEnemyId" }

            val archetypeRaw = obj.requireString("archetype").trim()
            val archetype = EnemyArchetype.entries.firstOrNull {
                it.name.equals(archetypeRaw, ignoreCase = true)
            } ?: error("Arquetipo de enemigo inválido '$archetypeRaw' en '$id'")

            val label = obj.optionalString("label")?.takeIf { it.isNotBlank() } ?: id
            val spawnObj = obj.requireObject("spawn")
            val spawn = Vec2(
                x = spawnObj.requireFloat("x"),
                y = spawnObj.requireFloat("y")
            )

            val patrolSpeed = obj.requireFloat("patrolSpeed")
            val chaseSpeed = obj.requireFloat("chaseSpeed")
            require(patrolSpeed > 0f && chaseSpeed > 0f) {
                "Velocidades inválidas para enemigo '$id'"
            }

            val detectionRadius = obj.requireFloat("detectionRadius")
            require(detectionRadius > 0.5f) {
                "Radio de detección inválido para enemigo '$id'"
            }
            val loseSightRadius = obj.optionalFloat("loseSightRadius", detectionRadius * 1.45f)
            require(loseSightRadius >= detectionRadius) {
                "loseSightRadius debe ser >= detectionRadius en '$id'"
            }

            val alertDuration = obj.optionalFloat("alertDurationSec", 0.32f).coerceIn(0.05f, 2.0f)
            val patrolPause = obj.optionalFloat("patrolPauseSec", 0.45f).coerceIn(0f, 4.0f)
            val halfW = obj.optionalFloat("colliderHalfWidth", 0.35f).coerceIn(0.15f, 1.0f)
            val halfH = obj.optionalFloat("colliderHalfHeight", 0.35f).coerceIn(0.15f, 1.0f)
            val contactRadius = obj.optionalFloat("contactRadius", 0.74f).coerceIn(0.35f, 1.8f)

            val rawWaypoints = obj.requireArray("waypoints")
            require(rawWaypoints.isNotEmpty()) { "Enemigo '$id' requiere al menos un punto de patrullaje" }
            val waypoints = rawWaypoints.mapIndexed { wpIdx, rawWp ->
                val wpObj = rawWp.asJsonObject("enemy[$index].waypoints[$wpIdx]")
                Vec2(
                    x = wpObj.requireFloat("x"),
                    y = wpObj.requireFloat("y")
                )
            }

            SceneEnemySpawn(
                id = id,
                combatEnemyId = combatEnemyId,
                archetype = archetype,
                label = label,
                spawnPosition = spawn,
                patrolWaypoints = waypoints,
                patrolSpeed = patrolSpeed,
                chaseSpeed = chaseSpeed,
                detectionRadius = detectionRadius,
                loseSightRadius = loseSightRadius,
                alertDurationSec = alertDuration,
                patrolPauseSec = patrolPause,
                colliderHalfWidth = halfW,
                colliderHalfHeight = halfH,
                contactRadius = contactRadius
            )
        }
    }

    fun parseInteractablesJson(rawJson: String): Result<List<SceneInteractable>> = runCatching {
        val root = SceneJsonReader(rawJson).parseRootObject()
        val items = root.requireArray("interactables")
        val seenIds = HashSet<String>()

        items.mapIndexed { index, rawItem ->
            val obj = rawItem.asJsonObject("interactable[$index]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Interactuable sin identificador único en índice $index" }
            require(seenIds.add(id)) { "Identificador de interactuable duplicado: $id" }

            val type = InteractableType.fromId(obj.requireString("type"))
                ?: error("Tipo de interactuable desconocido para '$id'")
            val label = obj.optionalString("label") ?: id
            val rect = WorldRect(
                x = obj.requireFloat("x"),
                y = obj.requireFloat("y"),
                width = obj.requireFloat("width"),
                height = obj.requireFloat("height")
            )
            require(rect.width > 0f && rect.height > 0f) { "Dimensiones inválidas en interactuable '$id'" }
            val radius = obj.optionalFloat("interactionRadius", 1.3f).coerceIn(0.4f, 4.0f)

            val weaponId = obj.optionalString("weaponId")?.let {
                WeaponId.fromId(it) ?: error("Arma inválida '$it' en interactuable '$id'")
            }
            val ammoCount = obj.optionalInt("ammoCount", 0).coerceAtLeast(0)
            val healingType = obj.optionalString("healingItemType")?.let {
                HealingItemType.fromId(it) ?: error("Suministro médico inválido '$it' en interactuable '$id'")
            }
            val quantity = obj.optionalInt("quantity", 1).coerceAtLeast(1)

            when (type) {
                InteractableType.AMMO_BOX -> {
                    require(weaponId != null) { "Caja de munición '$id' requiere weaponId" }
                    require(ammoCount > 0) { "Caja de munición '$id' requiere ammoCount > 0" }
                }
                InteractableType.MEDICAL_SUPPLY -> {
                    require(healingType != null) { "Suministro médico '$id' requiere healingItemType" }
                }
                InteractableType.WEAPON_PICKUP -> {
                    require(weaponId != null) { "Arma recogible '$id' requiere weaponId" }
                }
                InteractableType.DOOR,
                InteractableType.JOKER_BOX,
                InteractableType.INSPECT_POINT,
                InteractableType.EVIDENCE_PICKUP,
                InteractableType.KEY_PICKUP,
                InteractableType.PUZZLE_TERMINAL,
                InteractableType.SCENE_TRANSITION -> Unit
            }

            SceneInteractable(
                id = id,
                type = type,
                label = label,
                rect = rect,
                interactionRadius = radius,
                startsOpen = obj.optionalBoolean("startsOpen", false),
                blocksWhenClosed = obj.optionalBoolean("blocksWhenClosed", true),
                weaponId = weaponId,
                ammoCount = ammoCount,
                healingItemType = healingType,
                quantity = quantity
            )
        }
    }

    fun parseSceneJson(rawJson: String): Result<ExplorationSceneConfig> = runCatching {
        val root = SceneJsonReader(rawJson).parseRootObject()
        val sceneId = root.requireString("sceneId")
        val displayName = root.optionalString("displayName") ?: sceneId.uppercase()
        val worldWidth = root.requireFloat("worldWidth")
        val worldHeight = root.requireFloat("worldHeight")
        require(worldWidth > 2f && worldHeight > 2f) { "Dimensiones de escenario inválidas" }

        val tileSizeWorld = root.optionalFloat("tileSizeWorld", 1.0f).coerceAtLeast(0.25f)

        val spawnObj = root.requireObject("spawn")
        val spawn = Vec2(
            x = spawnObj.requireFloat("x"),
            y = spawnObj.requireFloat("y")
        )

        val playerObj = root.optionalObject("player")
        val playerSpeed = (playerObj?.optionalFloat("speedUnitsPerSec", 4.8f) ?: 4.8f).coerceAtLeast(0.5f)
        val halfW = (playerObj?.optionalFloat("colliderHalfWidth", 0.34f) ?: 0.34f).coerceIn(0.1f, 1.5f)
        val halfH = (playerObj?.optionalFloat("colliderHalfHeight", 0.34f) ?: 0.34f).coerceIn(0.1f, 1.5f)

        val cameraObj = root.optionalObject("camera")
        val followSpeed = (cameraObj?.optionalFloat("followSpeed", 8.5f) ?: 8.5f).coerceAtLeast(0.5f)
        val visibleTilesY = (cameraObj?.optionalFloat("visibleTilesY", 9.5f) ?: 9.5f).coerceIn(4f, 30f)

        val obstacles = root.requireArray("obstacles").mapIndexed { index, rawObs ->
            val obj = rawObs.asJsonObject("obstacle[$index]")
            val id = obj.optionalString("id") ?: "obs_$index"
            val kind = ObstacleKind.fromId(obj.optionalString("kind"))
            val rect = WorldRect(
                x = obj.requireFloat("x"),
                y = obj.requireFloat("y"),
                width = obj.requireFloat("width"),
                height = obj.requireFloat("height")
            )
            require(rect.width > 0f && rect.height > 0f) { "Obstáculo inválido '$id'" }
            SceneObstacle(id = id, kind = kind, rect = rect)
        }

        val sectorId = root.optionalString("sectorId")?.takeIf { it.isNotBlank() } ?: "sector_default"
        val floorLevel = root.optionalInt("floorLevel", 1)
        val floorLabel = root.optionalString("floorLabel")?.takeIf { it.isNotBlank() } ?: "P$floorLevel"

        ExplorationSceneConfig(
            sceneId = sceneId,
            displayName = displayName,
            worldWidth = worldWidth,
            worldHeight = worldHeight,
            tileSizeWorld = tileSizeWorld,
            spawnPosition = spawn,
            playerSpeedUnitsPerSec = playerSpeed,
            playerColliderHalfWidth = halfW,
            playerColliderHalfHeight = halfH,
            cameraFollowSpeed = followSpeed,
            cameraVisibleTilesY = visibleTilesY,
            obstacles = obstacles,
            sectorId = sectorId,
            floorLevel = floorLevel,
            floorLabel = floorLabel
        )
    }

    // --- Minimal strict pure-Kotlin JSON reader ---

    private class SceneJsonReader(private val text: String) {
        private var pos = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val obj = parseObject()
            skipWhitespace()
            require(pos == text.length) { "Contenido inesperado tras JSON de escenario" }
            return obj
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) error("Fin inesperado del JSON")
            return when (text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { consumeLiteral("true"); true }
                'f' -> { consumeLiteral("false"); false }
                'n' -> { consumeLiteral("null"); null }
                '-', in '0'..'9' -> parseNumber()
                else -> error("Carácter inesperado '${text[pos]}' en posición $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek('}')) { pos++; return map }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                map[key] = parseValue()
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek('}') -> { pos++; return map }
                    else -> error("Se esperaba ',' o '}' en posición $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (peek(']')) { pos++; return list }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek(']') -> { pos++; return list }
                    else -> error("Se esperaba ',' o ']' en posición $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) error("Escape incompleto")
                        when (val esc = text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val code = text.substring(pos, pos + 4).toInt(16)
                                pos += 4
                                sb.append(code.toChar())
                            }
                            else -> error("Escape inválido \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Cadena sin cierre")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
            var isFloat = false
            if (peek('.')) {
                isFloat = true; pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (peek('e') || peek('E')) {
                isFloat = true; pos++
                if (peek('+') || peek('-')) pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val token = text.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun consumeLiteral(lit: String) {
            require(text.startsWith(lit, pos)) { "Literal inválido en $pos" }
            pos += lit.length
        }

        private fun expect(ch: Char) {
            require(pos < text.length && text[pos] == ch) { "Se esperaba '$ch' en $pos" }
            pos++
        }

        private fun peek(ch: Char): Boolean = pos < text.length && text[pos] == ch
        private fun skipWhitespace() { while (pos < text.length && text[pos].isWhitespace()) pos++ }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asJsonObject(label: String): Map<String, Any?> =
        (this as? Map<String, Any?>) ?: error("Objeto esperado para $label")

    private fun Map<String, Any?>.requireString(key: String): String =
        (this[key] as? String) ?: error("Falta cadena '$key'")

    private fun Map<String, Any?>.optionalString(key: String): String? =
        this[key] as? String

    private fun Map<String, Any?>.requireFloat(key: String): Float =
        (this[key] as? Number)?.toFloat() ?: error("Falta número '$key'")

    private fun Map<String, Any?>.optionalFloat(key: String, default: Float): Float =
        (this[key] as? Number)?.toFloat() ?: default

    private fun Map<String, Any?>.optionalInt(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<String, Any?>.optionalBoolean(key: String, default: Boolean): Boolean =
        (this[key] as? Boolean) ?: default

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.requireObject(key: String): Map<String, Any?> =
        (this[key] as? Map<String, Any?>) ?: error("Falta objeto '$key'")

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optionalObject(key: String): Map<String, Any?>? =
        this[key] as? Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.requireArray(key: String): List<Any?> =
        (this[key] as? List<Any?>) ?: error("Falta arreglo '$key'")
}

object DefaultProvisionalScene {
    fun create(): ExplorationSceneConfig = ExplorationSceneConfig(
        sceneId = "provisional_test_stage",
        displayName = "ESCENARIO PROVISIONAL · SECTOR 0",
        worldWidth = 26f,
        worldHeight = 18f,
        tileSizeWorld = 1f,
        spawnPosition = Vec2(4.5f, 9.0f),
        playerSpeedUnitsPerSec = 4.8f,
        playerColliderHalfWidth = 0.34f,
        playerColliderHalfHeight = 0.34f,
        cameraFollowSpeed = 8.5f,
        cameraVisibleTilesY = 9.5f,
        obstacles = listOf(
            SceneObstacle("wall_north", ObstacleKind.WALL, WorldRect(0f, 0f, 26f, 1f)),
            SceneObstacle("wall_south", ObstacleKind.WALL, WorldRect(0f, 17f, 26f, 1f)),
            SceneObstacle("wall_west", ObstacleKind.WALL, WorldRect(0f, 1f, 1f, 16f)),
            SceneObstacle("wall_east", ObstacleKind.WALL, WorldRect(25f, 1f, 1f, 16f)),
            SceneObstacle("partition_west_top", ObstacleKind.WALL, WorldRect(8f, 1f, 1f, 5.5f)),
            SceneObstacle("partition_west_bottom", ObstacleKind.WALL, WorldRect(8f, 11.5f, 1f, 5.5f)),
            SceneObstacle("partition_east_mid", ObstacleKind.WALL, WorldRect(17f, 5f, 1f, 8f)),
            SceneObstacle("partition_north_alcove", ObstacleKind.WALL, WorldRect(12f, 4f, 5f, 1f)),
            SceneObstacle("pillar_nw", ObstacleKind.OBSTACLE, WorldRect(3.5f, 4f, 1.5f, 1.5f)),
            SceneObstacle("pillar_sw", ObstacleKind.OBSTACLE, WorldRect(3.5f, 12.5f, 1.5f, 1.5f)),
            SceneObstacle("block_center_a", ObstacleKind.OBSTACLE, WorldRect(11.5f, 8.2f, 2.4f, 1.6f)),
            SceneObstacle("block_center_b", ObstacleKind.OBSTACLE, WorldRect(12f, 13f, 2f, 1.2f)),
            SceneObstacle("block_east_top", ObstacleKind.OBSTACLE, WorldRect(20.5f, 3.5f, 2f, 2f)),
            SceneObstacle("block_east_bottom", ObstacleKind.OBSTACLE, WorldRect(20.5f, 12f, 2.2f, 1.8f))
        )
    )

    fun defaultInteractables(): List<SceneInteractable> = listOf(
        SceneInteractable(
            id = "door_west_corridor",
            type = InteractableType.DOOR,
            label = "Puerta Sector Central",
            rect = WorldRect(8.15f, 8.0f, 0.7f, 2.0f),
            interactionRadius = 1.35f,
            startsOpen = false,
            blocksWhenClosed = true
        ),
        SceneInteractable(
            id = "door_east_wing",
            type = InteractableType.DOOR,
            label = "Puerta Ala Este",
            rect = WorldRect(17.15f, 3.0f, 0.7f, 2.0f),
            interactionRadius = 1.35f,
            startsOpen = false,
            blocksWhenClosed = true
        ),
        SceneInteractable(
            id = "ammo_pistol_west_01",
            type = InteractableType.AMMO_BOX,
            label = "Caja 9mm (Pistola)",
            rect = WorldRect(2.0f, 6.4f, 0.85f, 0.7f),
            interactionRadius = 1.25f,
            weaponId = WeaponId.PISTOL,
            ammoCount = 4
        ),
        SceneInteractable(
            id = "ammo_shotgun_center_01",
            type = InteractableType.AMMO_BOX,
            label = "Caja 12G (Escopeta)",
            rect = WorldRect(10.0f, 11.4f, 0.9f, 0.7f),
            interactionRadius = 1.25f,
            weaponId = WeaponId.SHOTGUN,
            ammoCount = 3
        ),
        SceneInteractable(
            id = "joker_box_alcove_01",
            type = InteractableType.JOKER_BOX,
            label = "Caja Especial de Joker",
            rect = WorldRect(14.2f, 2.0f, 0.95f, 0.85f),
            interactionRadius = 1.3f
        ),
        SceneInteractable(
            id = "joker_box_east_02",
            type = InteractableType.JOKER_BOX,
            label = "Caja Especial de Joker",
            rect = WorldRect(22.8f, 8.6f, 0.95f, 0.85f),
            interactionRadius = 1.3f
        ),
        SceneInteractable(
            id = "med_bandage_west_01",
            type = InteractableType.MEDICAL_SUPPLY,
            label = "Vendaje Estéril",
            rect = WorldRect(6.2f, 11.8f, 0.75f, 0.7f),
            interactionRadius = 1.25f,
            healingItemType = HealingItemType.BANDAGE,
            quantity = 1
        ),
        SceneInteractable(
            id = "med_painkillers_center_01",
            type = InteractableType.MEDICAL_SUPPLY,
            label = "Analgésicos",
            rect = WorldRect(14.8f, 15.1f, 0.75f, 0.7f),
            interactionRadius = 1.25f,
            healingItemType = HealingItemType.PAINKILLERS,
            quantity = 1
        ),
        SceneInteractable(
            id = "med_medkit_east_01",
            type = InteractableType.MEDICAL_SUPPLY,
            label = "Botiquín de Emergencia",
            rect = WorldRect(22.6f, 14.8f, 0.85f, 0.75f),
            interactionRadius = 1.3f,
            healingItemType = HealingItemType.MEDKIT,
            quantity = 1
        ),
        SceneInteractable(
            id = "weapon_shotgun_case_01",
            type = InteractableType.WEAPON_PICKUP,
            label = "Maletín Escopeta M870",
            rect = WorldRect(19.6f, 7.6f, 1.15f, 0.75f),
            interactionRadius = 1.35f,
            weaponId = WeaponId.SHOTGUN,
            ammoCount = 3
        )
    )

    fun defaultEnemies(): List<SceneEnemySpawn> = listOf(
        SceneEnemySpawn(
            id = "enemy_west_nurse",
            combatEnemyId = "nurse_hollow",
            archetype = EnemyArchetype.NURSE,
            label = "Enfermera Sin Pulso",
            spawnPosition = Vec2(6.4f, 2.5f),
            patrolWaypoints = listOf(
                Vec2(6.4f, 2.5f),
                Vec2(2.4f, 2.5f),
                Vec2(6.4f, 2.5f),
                Vec2(6.4f, 6.2f)
            ),
            patrolSpeed = 1.85f,
            chaseSpeed = 3.15f,
            detectionRadius = 4.2f,
            loseSightRadius = 6.2f,
            alertDurationSec = 0.34f,
            patrolPauseSec = 0.5f,
            colliderHalfWidth = 0.34f,
            colliderHalfHeight = 0.34f,
            contactRadius = 0.72f
        ),
        SceneEnemySpawn(
            id = "enemy_center_patient",
            combatEnemyId = "patient_restraint",
            archetype = EnemyArchetype.PATIENT,
            label = "Paciente de Contención",
            spawnPosition = Vec2(15.5f, 6.4f),
            patrolWaypoints = listOf(
                Vec2(15.5f, 6.4f),
                Vec2(15.5f, 11.2f),
                Vec2(10.3f, 11.2f),
                Vec2(10.3f, 6.4f)
            ),
            patrolSpeed = 1.65f,
            chaseSpeed = 3.85f,
            detectionRadius = 4.9f,
            loseSightRadius = 7.2f,
            alertDurationSec = 0.30f,
            patrolPauseSec = 0.55f,
            colliderHalfWidth = 0.38f,
            colliderHalfHeight = 0.38f,
            contactRadius = 0.78f
        ),
        SceneEnemySpawn(
            id = "enemy_east_surgeon",
            combatEnemyId = "surgeon_faceless",
            archetype = EnemyArchetype.SURGEON,
            label = "Cirujano del Sótano",
            spawnPosition = Vec2(23.6f, 10.4f),
            patrolWaypoints = listOf(
                Vec2(23.6f, 10.4f),
                Vec2(23.6f, 15.4f),
                Vec2(19.1f, 15.4f),
                Vec2(19.1f, 10.4f)
            ),
            patrolSpeed = 2.15f,
            chaseSpeed = 3.55f,
            detectionRadius = 5.6f,
            loseSightRadius = 7.8f,
            alertDurationSec = 0.28f,
            patrolPauseSec = 0.40f,
            colliderHalfWidth = 0.36f,
            colliderHalfHeight = 0.36f,
            contactRadius = 0.76f
        )
    )

    fun defaultDoorLocks(): List<DoorLockDefinition> = listOf(
        DoorLockDefinition(
            doorId = "door_east_wing",
            requiredKeyId = "key_test_01",
            lockHint = "Cerradura bloqueada · Requiere Llave de Prueba 01"
        )
    )

    fun defaultInvestigationNodes(): List<SceneInteractable> = listOf(
        SceneInteractable(
            id = "node_inspect_01",
            type = InteractableType.INSPECT_POINT,
            label = "Punto de Inspección 01",
            rect = WorldRect(2.1f, 9.4f, 0.85f, 0.8f),
            interactionRadius = 1.35f,
            inspectionId = "inspect_point_01"
        ),
        SceneInteractable(
            id = "node_doc_01",
            type = InteractableType.EVIDENCE_PICKUP,
            label = "Documento de Prueba 01",
            rect = WorldRect(2.1f, 14.6f, 0.8f, 0.75f),
            interactionRadius = 1.3f,
            evidenceId = "doc_test_01"
        ),
        SceneInteractable(
            id = "node_key_01",
            type = InteractableType.KEY_PICKUP,
            label = "Llave de Prueba 01",
            rect = WorldRect(10.2f, 2.0f, 0.75f, 0.7f),
            interactionRadius = 1.3f,
            keyId = "key_test_01"
        ),
        SceneInteractable(
            id = "node_puzzle_code_01",
            type = InteractableType.PUZZLE_TERMINAL,
            label = "Panel Numérico de Prueba",
            rect = WorldRect(15.6f, 2.0f, 0.9f, 0.8f),
            interactionRadius = 1.35f,
            puzzleId = "puzzle_code_01"
        ),
        SceneInteractable(
            id = "node_evidence_01",
            type = InteractableType.EVIDENCE_PICKUP,
            label = "Evidencia de Prueba 01",
            rect = WorldRect(19.2f, 2.0f, 0.8f, 0.75f),
            interactionRadius = 1.3f,
            evidenceId = "evidence_test_01"
        ),
        SceneInteractable(
            id = "node_puzzle_seq_01",
            type = InteractableType.PUZZLE_TERMINAL,
            label = "Mecanismo de Secuencia",
            rect = WorldRect(23.3f, 5.8f, 0.9f, 0.8f),
            interactionRadius = 1.35f,
            puzzleId = "puzzle_seq_01"
        )
    )
}
