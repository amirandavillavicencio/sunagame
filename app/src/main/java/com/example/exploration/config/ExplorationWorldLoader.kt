package com.example.exploration.config

import android.content.res.AssetManager
import com.example.exploration.model.Direction8
import com.example.exploration.model.ExplorationSceneConfig
import com.example.exploration.model.ExplorationWorldBundle
import com.example.exploration.model.InteractableType
import com.example.exploration.model.ObstacleKind
import com.example.exploration.model.SceneEntryPoint
import com.example.exploration.model.SceneInteractable
import com.example.exploration.model.SceneObstacle
import com.example.exploration.model.TransitionCategory
import com.example.exploration.model.Vec2
import com.example.exploration.model.WorldManifest
import com.example.exploration.model.WorldManifestSceneEntry
import com.example.exploration.model.WorldRect
import com.example.investigation.config.InvestigationConfigLoader

data class SceneTransitionsPatch(
    val sceneId: String,
    val sectorId: String? = null,
    val floorLevel: Int? = null,
    val floorLabel: String? = null,
    val entryPoints: List<SceneEntryPoint> = emptyList(),
    val exits: List<SceneInteractable> = emptyList()
)

/**
 * Loads interconnected multi-scene exploration worlds from external JSON manifests and
 * per-scene transition files using a pure Kotlin JSON reader (Android + JVM test identical).
 */
object ExplorationWorldLoader {

    const val DEFAULT_WORLD_MANIFEST_PATH = "exploration/provisional_world_manifest.json"

    fun loadWorldFromAssets(
        assetManager: AssetManager,
        manifestPath: String = DEFAULT_WORLD_MANIFEST_PATH
    ): ExplorationWorldBundle = loadWorldFromReader(manifestPath) { assetPath ->
        assetManager.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrElse {
        DefaultProvisionalWorld.create()
    }

    /**
     * Generic pure-Kotlin world loader usable with AssetManager, filesystem (JVM tests), or in-memory maps.
     */
    fun loadWorldFromReader(
        manifestPath: String,
        readText: (String) -> String
    ): Result<ExplorationWorldBundle> = runCatching {
        val manifest = parseWorldManifestJson(readText(manifestPath)).getOrThrow()
        val scenesMap = LinkedHashMap<String, ExplorationSceneConfig>()

        for (entry in manifest.scenes) {
            val baseScene = ExplorationSceneLoader.parseSceneJson(readText(entry.scenePath)).getOrThrow()
            require(baseScene.sceneId == entry.sceneId) {
                "El sceneId '${baseScene.sceneId}' en '${entry.scenePath}' no coincide con el manifiesto '${entry.sceneId}'"
            }

            val interactables = if (!entry.interactablesPath.isNullOrBlank()) {
                ExplorationSceneLoader.parseInteractablesJson(readText(entry.interactablesPath)).getOrThrow()
            } else {
                baseScene.interactables
            }

            val enemies = if (!entry.enemiesPath.isNullOrBlank()) {
                ExplorationSceneLoader.parseEnemiesJson(readText(entry.enemiesPath)).getOrThrow()
            } else {
                baseScene.enemies
            }

            var assembled = baseScene.copy(interactables = interactables, enemies = enemies)

            if (!entry.investigationNodesPath.isNullOrBlank()) {
                val (invNodes, doorLocks) = ExplorationSceneLoader.parseInvestigationNodesJson(
                    readText(entry.investigationNodesPath)
                ).getOrThrow()
                assembled = ExplorationSceneLoader.mergeInvestigationNodes(assembled, invNodes, doorLocks)
            }

            if (!entry.transitionsPath.isNullOrBlank()) {
                val patch = parseSceneTransitionsJson(readText(entry.transitionsPath)).getOrThrow()
                require(patch.sceneId == entry.sceneId) {
                    "El sceneId '${patch.sceneId}' en '${entry.transitionsPath}' no coincide con '${entry.sceneId}'"
                }
                assembled = mergeTransitions(assembled, patch)
            }

            scenesMap[assembled.sceneId] = assembled
        }

        ExplorationWorldBundle(
            worldId = manifest.worldId,
            startSceneId = manifest.startSceneId,
            startEntryPointId = manifest.startEntryPointId,
            scenes = scenesMap
        )
    }

    fun parseWorldManifestJson(rawJson: String): Result<WorldManifest> = runCatching {
        val root = WorldJsonReader(rawJson).parseRootObject()
        val worldId = root.requireString("worldId").trim()
        require(worldId.isNotEmpty()) { "worldId vacío en manifiesto de escenarios" }
        val startSceneId = root.requireString("startSceneId").trim()
        require(startSceneId.isNotEmpty()) { "startSceneId vacío en manifiesto de escenarios" }
        val startEntryPointId = root.optionalString("startEntryPointId")?.trim()?.takeIf { it.isNotEmpty() }

        val rawScenes = root.requireArray("scenes")
        require(rawScenes.isNotEmpty()) { "El manifiesto debe definir al menos un escenario" }

        val seenSceneIds = HashSet<String>()
        val entries = rawScenes.mapIndexed { idx, raw ->
            val obj = raw.asJsonObject("scenes[$idx]")
            val sceneId = obj.requireString("sceneId").trim()
            require(sceneId.isNotEmpty()) { "Escenario sin sceneId en índice $idx" }
            require(seenSceneIds.add(sceneId)) { "Escenario duplicado en manifiesto: $sceneId" }
            val scenePath = obj.requireString("scenePath").trim()
            require(scenePath.isNotEmpty()) { "Escenario '$sceneId' sin scenePath" }

            WorldManifestSceneEntry(
                sceneId = sceneId,
                scenePath = scenePath,
                interactablesPath = obj.optionalString("interactablesPath")?.trim()?.takeIf { it.isNotEmpty() },
                enemiesPath = obj.optionalString("enemiesPath")?.trim()?.takeIf { it.isNotEmpty() },
                investigationNodesPath = obj.optionalString("investigationNodesPath")?.trim()?.takeIf { it.isNotEmpty() },
                transitionsPath = obj.optionalString("transitionsPath")?.trim()?.takeIf { it.isNotEmpty() }
            )
        }

        WorldManifest(
            worldId = worldId,
            startSceneId = startSceneId,
            startEntryPointId = startEntryPointId,
            scenes = entries
        )
    }

    fun parseSceneTransitionsJson(rawJson: String): Result<SceneTransitionsPatch> = runCatching {
        val root = WorldJsonReader(rawJson).parseRootObject()
        val sceneId = root.requireString("sceneId").trim()
        require(sceneId.isNotEmpty()) { "Archivo de transiciones sin sceneId" }

        val sectorId = root.optionalString("sectorId")?.trim()?.takeIf { it.isNotEmpty() }
        val floorLevel = root.optionalIntOrNull("floorLevel")
        val floorLabel = root.optionalString("floorLabel")?.trim()?.takeIf { it.isNotEmpty() }

        val seenEntryIds = HashSet<String>()
        val entryPoints = (root["entryPoints"] as? List<*>).orEmpty().mapIndexed { idx, raw ->
            val obj = raw.asJsonObject("entryPoints[$idx]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Punto de entrada sin id en índice $idx" }
            require(seenEntryIds.add(id)) { "Punto de entrada duplicado '$id' en escenario '$sceneId'" }
            val facing = Direction8.fromId(obj.optionalString("facing")) ?: Direction8.SOUTH
            SceneEntryPoint(
                id = id,
                position = Vec2(obj.requireFloat("x"), obj.requireFloat("y")),
                facing = facing,
                label = obj.optionalString("label")?.takeIf { it.isNotBlank() } ?: id
            )
        }

        val seenExitIds = HashSet<String>()
        val exits = (root["exits"] as? List<*>).orEmpty().mapIndexed { idx, raw ->
            val obj = raw.asJsonObject("exits[$idx]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Punto de salida sin id en índice $idx" }
            require(seenExitIds.add(id)) { "Punto de salida duplicado '$id' en escenario '$sceneId'" }

            val rect = WorldRect(
                x = obj.requireFloat("x"),
                y = obj.requireFloat("y"),
                width = obj.requireFloat("width"),
                height = obj.requireFloat("height")
            )
            require(rect.width > 0f && rect.height > 0f) { "Dimensiones inválidas en salida '$id'" }

            val targetSceneId = obj.requireString("targetSceneId").trim()
            val targetEntryPointId = obj.requireString("targetEntryPointId").trim()
            val category = TransitionCategory.fromId(obj.optionalString("transitionCategory"))
            val requiredKeyId = obj.optionalString("requiredKeyId")?.trim()?.takeIf { it.isNotEmpty() }
            val unlockCondition = obj.optionalObject("unlockCondition")?.let {
                InvestigationConfigLoader.parseCondition(it)
            }
            val lockHint = obj.optionalString("lockHint")?.trim()?.takeIf { it.isNotEmpty() }

            SceneInteractable(
                id = id,
                type = InteractableType.SCENE_TRANSITION,
                label = obj.optionalString("label")?.takeIf { it.isNotBlank() } ?: id,
                rect = rect,
                interactionRadius = obj.optionalFloat("interactionRadius", 1.4f).coerceIn(0.4f, 4.0f),
                startsOpen = true,
                blocksWhenClosed = false,
                requiredKeyId = requiredKeyId,
                unlockCondition = unlockCondition,
                lockHint = lockHint,
                targetSceneId = targetSceneId,
                targetEntryPointId = targetEntryPointId,
                transitionCategory = category
            )
        }

        SceneTransitionsPatch(
            sceneId = sceneId,
            sectorId = sectorId,
            floorLevel = floorLevel,
            floorLabel = floorLabel,
            entryPoints = entryPoints,
            exits = exits
        )
    }

    fun mergeTransitions(
        scene: ExplorationSceneConfig,
        patch: SceneTransitionsPatch
    ): ExplorationSceneConfig {
        val existingIds = scene.interactables.map { it.id }.toSet()
        val extraExits = patch.exits.filterNot { it.id in existingIds }
        val mergedEntryPoints = (scene.entryPoints.associateBy { it.id } +
            patch.entryPoints.associateBy { it.id }).values.toList()
        return scene.copy(
            sectorId = patch.sectorId ?: scene.sectorId,
            floorLevel = patch.floorLevel ?: scene.floorLevel,
            floorLabel = patch.floorLabel ?: scene.floorLabel,
            entryPoints = mergedEntryPoints,
            interactables = scene.interactables + extraExits
        )
    }

    // --- Minimal strict pure-Kotlin JSON reader ---

    private class WorldJsonReader(private val text: String) {
        private var pos = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val obj = parseObject()
            skipWhitespace()
            require(pos == text.length) { "Contenido inesperado tras JSON de mundo" }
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

    private fun Map<String, Any?>.optionalIntOrNull(key: String): Int? =
        (this[key] as? Number)?.toInt()

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optionalObject(key: String): Map<String, Any?>? =
        this[key] as? Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.requireArray(key: String): List<Any?> =
        (this[key] as? List<Any?>) ?: error("Falta arreglo '$key'")
}

object DefaultProvisionalWorld {
    fun create(): ExplorationWorldBundle {
        val stage = ExplorationSceneLoader.mergeInvestigationNodes(
            scene = DefaultProvisionalScene.create().copy(
                interactables = DefaultProvisionalScene.defaultInteractables(),
                enemies = DefaultProvisionalScene.defaultEnemies(),
                sectorId = "sector_0",
                floorLevel = 1,
                floorLabel = "P1",
                entryPoints = listOf(
                    SceneEntryPoint("entry_stage_start", Vec2(4.5f, 9.0f), Direction8.SOUTH, "Inicio Sector 0"),
                    SceneEntryPoint("entry_stage_from_annex_main", Vec2(5.7f, 14.9f), Direction8.NORTH, "Llegada desde Anexo P2")
                )
            ),
            nodes = DefaultProvisionalScene.defaultInvestigationNodes(),
            doorLocks = DefaultProvisionalScene.defaultDoorLocks()
        ).let { s ->
            s.copy(
                interactables = s.interactables + SceneInteractable(
                    id = "exit_stage_to_annex_main",
                    type = InteractableType.SCENE_TRANSITION,
                    label = "Acceso Anexo P2",
                    rect = WorldRect(5.0f, 15.8f, 1.4f, 0.9f),
                    interactionRadius = 1.4f,
                    startsOpen = true,
                    blocksWhenClosed = false,
                    targetSceneId = "provisional_test_annex",
                    targetEntryPointId = "entry_annex_south",
                    transitionCategory = TransitionCategory.FLOOR
                )
            )
        }

        val annex = ExplorationSceneConfig(
            sceneId = "provisional_test_annex",
            displayName = "ESCENARIO PROVISIONAL · ANEXO P2",
            worldWidth = 16f,
            worldHeight = 12f,
            spawnPosition = Vec2(4.0f, 9.0f),
            sectorId = "sector_anexo",
            floorLevel = 2,
            floorLabel = "P2",
            obstacles = listOf(
                SceneObstacle("annex_wall_north", ObstacleKind.WALL, WorldRect(0f, 0f, 16f, 1f)),
                SceneObstacle("annex_wall_south", ObstacleKind.WALL, WorldRect(0f, 11f, 16f, 1f)),
                SceneObstacle("annex_wall_west", ObstacleKind.WALL, WorldRect(0f, 1f, 1f, 10f)),
                SceneObstacle("annex_wall_east", ObstacleKind.WALL, WorldRect(15f, 1f, 1f, 10f))
            ),
            entryPoints = listOf(
                SceneEntryPoint("entry_annex_south", Vec2(4.0f, 9.0f), Direction8.NORTH, "Entrada Sur Anexo P2")
            ),
            interactables = listOf(
                SceneInteractable(
                    id = "exit_annex_to_stage_main",
                    type = InteractableType.SCENE_TRANSITION,
                    label = "Regreso a Sector 0 (P1)",
                    rect = WorldRect(3.3f, 9.9f, 1.4f, 0.85f),
                    interactionRadius = 1.4f,
                    startsOpen = true,
                    blocksWhenClosed = false,
                    targetSceneId = "provisional_test_stage",
                    targetEntryPointId = "entry_stage_from_annex_main",
                    transitionCategory = TransitionCategory.FLOOR
                )
            )
        )

        return ExplorationWorldBundle(
            worldId = "provisional_world_v1",
            startSceneId = "provisional_test_stage",
            startEntryPointId = "entry_stage_start",
            scenes = linkedMapOf(
                stage.sceneId to stage,
                annex.sceneId to annex
            )
        )
    }
}
