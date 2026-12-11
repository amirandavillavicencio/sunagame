package com.example.combat.save

import com.example.combat.model.CombatPhase
import com.example.combat.model.CombatStats
import com.example.combat.model.HealingItemType
import com.example.combat.model.PlayerAttribute
import com.example.combat.model.Rank
import com.example.combat.model.Suit
import com.example.combat.model.WeaponId
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure Kotlin deterministic JSON serializer/parser with SHA-256 integrity envelope.
 * Zero Android framework dependencies so serialization and corruption tests run
 * identically on device and in local JVM unit tests.
 */
object SaveJsonCodec {

    fun encodeEnvelope(data: SaveGameData): String {
        val canonicalPayload = encodePayload(data)
        val checksum = sha256Hex(canonicalPayload)
        return buildString {
            append('{')
            append("\"format\":"); appendJsonString(this, SAVE_ENVELOPE_FORMAT); append(',')
            append("\"schemaVersion\":"); append(data.schemaVersion); append(',')
            append("\"checksumSha256\":"); appendJsonString(this, checksum); append(',')
            append("\"payload\":"); append(canonicalPayload)
            append('}')
        }
    }

    fun decodeEnvelope(rawJson: String): Result<SaveGameData> = runCatching {
        val root = JsonReader(rawJson).parseRootObject()
        val format = root.requireString("format")
        require(format == SAVE_ENVELOPE_FORMAT) { "Formato de archivo de guardado inválido" }

        val schemaVersion = root.requireInt("schemaVersion")
        require(schemaVersion in 1..SAVE_SCHEMA_VERSION) {
            "Versión de guardado no soportada: $schemaVersion"
        }

        val expectedChecksum = root.requireString("checksumSha256")
        val payloadObj = root.requireObject("payload")
        val data = decodePayload(payloadObj, schemaVersion)

        // Verify exact SHA-256 over canonical re-encoded payload to catch any tampering or truncation
        val recomputed = sha256Hex(encodePayload(data))
        require(recomputed.equals(expectedChecksum, ignoreCase = true)) {
            "Suma de verificación SHA-256 inválida (archivo dañado o alterado)"
        }
        data
    }

    internal fun encodePayload(data: SaveGameData): String = buildString {
        append('{')
        append("\"schemaVersion\":"); append(data.schemaVersion); append(',')
        append("\"savedAtEpochMs\":"); append(data.savedAtEpochMs); append(',')
        append("\"trigger\":"); appendJsonString(this, data.trigger.name); append(',')
        append("\"phase\":"); appendJsonString(this, data.phase.name); append(',')
        append("\"encounterNumber\":"); append(data.encounterNumber); append(',')
        append("\"lastEnemyId\":"); appendJsonString(this, data.lastEnemyId); append(',')
        append("\"lastEnemyName\":"); appendJsonString(this, data.lastEnemyName); append(',')
        append("\"playerHp\":"); append(data.playerHp); append(',')
        append("\"playerMaxHp\":"); append(data.playerMaxHp); append(',')
        append("\"equippedWeaponId\":"); appendJsonString(this, data.equippedWeaponId.name); append(',')

        append("\"weapons\":[")
        data.weapons.forEachIndexed { idx, w ->
            if (idx > 0) append(',')
            append('{')
            append("\"weaponId\":"); appendJsonString(this, w.weaponId.name); append(',')
            append("\"hand\":"); appendCardList(this, w.hand); append(',')
            append("\"reserve\":"); appendCardList(this, w.reserve); append(',')
            append("\"consumedCards\":"); appendCardList(this, w.consumedCards)
            append('}')
        }
        append("],")

        append("\"ownedJokerIds\":"); appendStringList(this, data.ownedJokerIds); append(',')
        append("\"equippedJokerIds\":"); appendStringList(this, data.equippedJokerIds); append(',')

        append("\"healingInventory\":{")
        HealingItemType.entries.forEachIndexed { idx, type ->
            if (idx > 0) append(',')
            appendJsonString(this, type.name); append(':'); append(data.healingInventory[type] ?: 0)
        }
        append("},")

        append("\"progression\":{")
        append("\"level\":"); append(data.progression.level); append(',')
        append("\"currentXp\":"); append(data.progression.currentXp); append(',')
        append("\"xpToNextLevel\":"); append(data.progression.xpToNextLevel); append(',')
        append("\"totalXpEarned\":"); append(data.progression.totalXpEarned); append(',')
        append("\"unspentAttributePoints\":"); append(data.progression.unspentAttributePoints); append(',')
        append("\"attributes\":{")
        PlayerAttribute.entries.forEachIndexed { idx, attr ->
            if (idx > 0) append(',')
            appendJsonString(this, attr.name); append(':'); append(data.progression.attributes[attr] ?: 0)
        }
        append("}},")

        append("\"defeatedEnemyIds\":"); appendStringList(this, data.defeatedEnemyIds); append(',')
        append("\"completedEncounterNumbers\":[")
        data.completedEncounterNumbers.sorted().forEachIndexed { idx, n ->
            if (idx > 0) append(',')
            append(n)
        }
        append("],")

        append("\"stats\":{")
        append("\"encountersCleared\":"); append(data.stats.encountersCleared); append(',')
        append("\"shotsFired\":"); append(data.stats.shotsFired); append(',')
        append("\"totalDamageDealt\":"); append(data.stats.totalDamageDealt); append(',')
        append("\"parriesAttempted\":"); append(data.stats.parriesAttempted); append(',')
        append("\"parriesLanded\":"); append(data.stats.parriesLanded); append(',')
        append("\"cardsConsumedTotal\":"); append(data.stats.cardsConsumedTotal)
        append("},")

        append("\"lootCardSequence\":"); append(data.lootCardSequence); append(',')

        append("\"exploration\":{")
        append("\"currentZoneId\":")
        if (data.exploration.currentZoneId == null) append("null") else appendJsonString(this, data.exploration.currentZoneId)
        append(',')
        append("\"playerPosX\":")
        appendOptionalCoord(this, data.exploration.playerPosX)
        append(',')
        append("\"playerPosY\":")
        appendOptionalCoord(this, data.exploration.playerPosY)
        append(',')
        append("\"playerFacing\":")
        if (data.exploration.playerFacing == null) append("null") else appendJsonString(this, data.exploration.playerFacing)
        append(',')
        append("\"visitedRoomIds\":"); appendStringList(this, data.exploration.visitedRoomIds.sorted()); append(',')
        append("\"discoveredClueIds\":"); appendStringList(this, data.exploration.discoveredClueIds.sorted()); append(',')
        append("\"inspectedObjectIds\":"); appendStringList(this, data.exploration.inspectedObjectIds.sorted()); append(',')
        append("\"collectedKeyIds\":"); appendStringList(this, data.exploration.collectedKeyIds.sorted()); append(',')
        append("\"solvedPuzzleIds\":"); appendStringList(this, data.exploration.solvedPuzzleIds.sorted()); append(',')
        append("\"unlockedDoorIds\":"); appendStringList(this, data.exploration.unlockedDoorIds.sorted()); append(',')
        append("\"openedContainerIds\":"); appendStringList(this, data.exploration.openedContainerIds.sorted()); append(',')
        append("\"doorStates\":{")
        data.exploration.doorStates.entries.sortedBy { it.key }.forEachIndexed { idx, (doorId, isOpen) ->
            if (idx > 0) append(',')
            appendJsonString(this, doorId); append(':'); append(isOpen)
        }
        append("},")
        append("\"defeatedWorldEnemyIds\":"); appendStringList(this, data.exploration.defeatedWorldEnemyIds.sorted()); append(',')
        append("\"awardedXpEventIds\":"); appendStringList(this, data.exploration.awardedXpEventIds.sorted()); append(',')
        append("\"narrativeFlags\":"); appendStringList(this, data.exploration.narrativeFlags.sorted()); append(',')
        append("\"sceneStates\":{")
        data.exploration.sceneStates.entries.sortedBy { it.key }.forEachIndexed { idx, (sceneId, sceneState) ->
            if (idx > 0) append(',')
            appendJsonString(this, sceneId); append(":{")
            append("\"collectedInteractableIds\":"); appendStringList(this, sceneState.collectedInteractableIds.sorted()); append(',')
            append("\"doorStates\":{")
            sceneState.doorStates.entries.sortedBy { it.key }.forEachIndexed { dIdx, (doorId, isOpen) ->
                if (dIdx > 0) append(',')
                appendJsonString(this, doorId); append(':'); append(isOpen)
            }
            append("},")
            append("\"defeatedWorldEnemyIds\":"); appendStringList(this, sceneState.defeatedWorldEnemyIds.sorted())
            append('}')
        }
        append('}')
        append('}')
        append('}')
    }

    private fun decodePayload(obj: Map<String, Any?>, envelopeVersion: Int): SaveGameData {
        val payloadVersion = obj.requireInt("schemaVersion")
        require(payloadVersion == envelopeVersion) { "Inconsistencia de versión de esquema" }

        val phaseName = obj.requireString("phase")
        val phase = CombatPhase.entries.firstOrNull { it.name == phaseName }
            ?: error("Fase desconocida: $phaseName")

        val equippedWeaponId = WeaponId.fromId(obj.requireString("equippedWeaponId"))
            ?: error("Arma equipada inválida")

        val weapons = obj.requireArray("weapons").map { rawW ->
            val wObj = rawW.asJsonObject("weapon")
            val wId = WeaponId.fromId(wObj.requireString("weaponId"))
                ?: error("ID de arma inválido")
            SavedWeaponAmmoRecord(
                weaponId = wId,
                hand = wObj.requireArray("hand").map { decodeCard(it.asJsonObject("card")) },
                reserve = wObj.requireArray("reserve").map { decodeCard(it.asJsonObject("card")) },
                consumedCards = wObj.requireArray("consumedCards").map { decodeCard(it.asJsonObject("card")) }
            )
        }

        val healingObj = obj.requireObject("healingInventory")
        val healingMap = HealingItemType.entries.associateWith { type ->
            healingObj.optionalInt(type.name, 0)
        }

        val progObj = obj.requireObject("progression")
        val attrsObj = progObj.requireObject("attributes")
        val attributes = PlayerAttribute.entries.associateWith { attr ->
            attrsObj.optionalInt(attr.name, 0)
        }
        val progression = SavedProgressionRecord(
            level = progObj.requireInt("level"),
            currentXp = progObj.requireInt("currentXp"),
            xpToNextLevel = progObj.requireInt("xpToNextLevel"),
            totalXpEarned = progObj.requireInt("totalXpEarned"),
            unspentAttributePoints = progObj.requireInt("unspentAttributePoints"),
            attributes = attributes
        )

        val statsObj = obj.requireObject("stats")
        val stats = CombatStats(
            encountersCleared = statsObj.requireInt("encountersCleared"),
            shotsFired = statsObj.requireInt("shotsFired"),
            totalDamageDealt = statsObj.requireInt("totalDamageDealt"),
            parriesAttempted = statsObj.requireInt("parriesAttempted"),
            parriesLanded = statsObj.requireInt("parriesLanded"),
            cardsConsumedTotal = statsObj.requireInt("cardsConsumedTotal")
        )

        val expObj = obj.optionalObject("exploration")
        val exploration = if (expObj != null) {
            SavedExplorationRecord(
                currentZoneId = expObj.optionalString("currentZoneId"),
                playerPosX = expObj.optionalFloat("playerPosX"),
                playerPosY = expObj.optionalFloat("playerPosY"),
                playerFacing = expObj.optionalString("playerFacing"),
                visitedRoomIds = expObj.optionalStringList("visitedRoomIds").toSet(),
                discoveredClueIds = expObj.optionalStringList("discoveredClueIds").toSet(),
                inspectedObjectIds = expObj.optionalStringList("inspectedObjectIds").toSet(),
                collectedKeyIds = expObj.optionalStringList("collectedKeyIds").toSet(),
                solvedPuzzleIds = expObj.optionalStringList("solvedPuzzleIds").toSet(),
                unlockedDoorIds = expObj.optionalStringList("unlockedDoorIds").toSet(),
                openedContainerIds = expObj.optionalStringList("openedContainerIds").toSet(),
                doorStates = expObj.optionalBooleanMap("doorStates"),
                defeatedWorldEnemyIds = expObj.optionalStringList("defeatedWorldEnemyIds").toSet(),
                awardedXpEventIds = expObj.optionalStringList("awardedXpEventIds").toSet(),
                narrativeFlags = expObj.optionalStringList("narrativeFlags").toSet(),
                sceneStates = expObj.optionalSceneStatesMap("sceneStates")
            )
        } else {
            SavedExplorationRecord()
        }

        return SaveGameData(
            schemaVersion = payloadVersion,
            savedAtEpochMs = obj.requireLong("savedAtEpochMs"),
            trigger = SaveTrigger.fromId(obj.requireString("trigger")),
            phase = phase,
            encounterNumber = obj.requireInt("encounterNumber"),
            lastEnemyId = obj.requireString("lastEnemyId"),
            lastEnemyName = obj.requireString("lastEnemyName"),
            playerHp = obj.requireInt("playerHp"),
            playerMaxHp = obj.requireInt("playerMaxHp"),
            equippedWeaponId = equippedWeaponId,
            weapons = weapons,
            ownedJokerIds = obj.requireStringList("ownedJokerIds"),
            equippedJokerIds = obj.requireStringList("equippedJokerIds"),
            healingInventory = healingMap,
            progression = progression,
            defeatedEnemyIds = obj.requireStringList("defeatedEnemyIds"),
            completedEncounterNumbers = obj.requireIntList("completedEncounterNumbers").toSet(),
            stats = stats,
            lootCardSequence = obj.optionalInt("lootCardSequence", 0),
            exploration = exploration
        )
    }

    private fun decodeCard(obj: Map<String, Any?>): SavedCardRecord {
        val rank = Rank.fromId(obj.requireString("rank")) ?: error("Rango de naipe inválido")
        val suitName = obj.requireString("suit")
        val suit = Suit.entries.firstOrNull { it.name == suitName } ?: error("Palo inválido: $suitName")
        return SavedCardRecord(
            id = obj.requireString("id"),
            rank = rank,
            suit = suit,
            damageBonus = obj.requireInt("damageBonus")
        )
    }

    private fun appendCardList(sb: StringBuilder, cards: List<SavedCardRecord>) {
        sb.append('[')
        cards.forEachIndexed { idx, c ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            sb.append("\"id\":"); appendJsonString(sb, c.id); sb.append(',')
            sb.append("\"rank\":"); appendJsonString(sb, c.rank.id); sb.append(',')
            sb.append("\"suit\":"); appendJsonString(sb, c.suit.name); sb.append(',')
            sb.append("\"damageBonus\":"); sb.append(c.damageBonus)
            sb.append('}')
        }
        sb.append(']')
    }

    private fun appendOptionalCoord(sb: StringBuilder, value: Float?) {
        if (value == null || !value.isFinite()) {
            sb.append("null")
        } else {
            val quantized = (value * 1000f).roundToInt() / 1000f
            sb.append(String.format(Locale.US, "%.3f", quantized))
        }
    }

    private fun appendStringList(sb: StringBuilder, list: List<String>) {
        sb.append('[')
        list.forEachIndexed { idx, s ->
            if (idx > 0) sb.append(',')
            appendJsonString(sb, s)
        }
        sb.append(']')
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    internal fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                append(HEX_CHARS[(b.toInt() ushr 4) and 0xF])
                append(HEX_CHARS[b.toInt() and 0xF])
            }
        }
    }

    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )

    // --- Minimal strict recursive-descent JSON reader (pure Kotlin) ---

    private class JsonReader(private val text: String) {
        private var pos = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val obj = parseObject()
            skipWhitespace()
            require(pos == text.length) { "Contenido inesperado tras el fin del JSON" }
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
                else -> error("Carácter JSON inesperado '${text[pos]}' en posición $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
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
            if (peek(']')) {
                pos++
                return list
            }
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
                        if (pos >= text.length) error("Secuencia de escape incompleta")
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
                                require(pos + 4 <= text.length) { "Escape unicode incompleto" }
                                val code = text.substring(pos, pos + 4).toInt(16)
                                pos += 4
                                sb.append(code.toChar())
                            }
                            else -> error("Escape JSON inválido: \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Cadena JSON sin cierre")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
            var isFloat = false
            if (peek('.')) {
                isFloat = true
                pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (peek('e') || peek('E')) {
                isFloat = true
                pos++
                if (peek('+') || peek('-')) pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val token = text.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun consumeLiteral(lit: String) {
            require(text.startsWith(lit, pos)) { "Literal inválido en posición $pos" }
            pos += lit.length
        }

        private fun expect(ch: Char) {
            require(pos < text.length && text[pos] == ch) { "Se esperaba '$ch' en posición $pos" }
            pos++
        }

        private fun peek(ch: Char): Boolean = pos < text.length && text[pos] == ch

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asJsonObject(label: String): Map<String, Any?> =
        (this as? Map<String, Any?>) ?: error("Se esperaba objeto JSON para $label")

    private fun Map<String, Any?>.requireString(key: String): String =
        (this[key] as? String) ?: error("Falta cadena requerida '$key'")

    private fun Map<String, Any?>.optionalString(key: String): String? =
        this[key] as? String

    private fun Map<String, Any?>.requireInt(key: String): Int =
        (this[key] as? Number)?.toInt() ?: error("Falta entero requerido '$key'")

    private fun Map<String, Any?>.optionalInt(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<String, Any?>.optionalFloat(key: String): Float? =
        (this[key] as? Number)?.toFloat()?.let { (it * 1000f).roundToInt() / 1000f }

    private fun Map<String, Any?>.requireLong(key: String): Long =
        (this[key] as? Number)?.toLong() ?: error("Falta entero largo requerido '$key'")

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.requireObject(key: String): Map<String, Any?> =
        (this[key] as? Map<String, Any?>) ?: error("Falta objeto requerido '$key'")

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optionalObject(key: String): Map<String, Any?>? =
        this[key] as? Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.requireArray(key: String): List<Any?> =
        (this[key] as? List<Any?>) ?: error("Falta arreglo requerido '$key'")

    private fun Map<String, Any?>.requireStringList(key: String): List<String> =
        requireArray(key).map { (it as? String) ?: error("Elemento no es cadena en '$key'") }

    private fun Map<String, Any?>.optionalStringList(key: String): List<String> =
        (this[key] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optionalBooleanMap(key: String): Map<String, Boolean> {
        val raw = this[key] as? Map<*, *> ?: return emptyMap()
        val result = LinkedHashMap<String, Boolean>()
        raw.forEach { (k, v) ->
            if (k is String && v is Boolean) {
                result[k] = v
            }
        }
        return result
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optionalSceneStatesMap(key: String): Map<String, SavedSceneWorldState> {
        val raw = this[key] as? Map<*, *> ?: return emptyMap()
        val result = LinkedHashMap<String, SavedSceneWorldState>()
        raw.forEach { (sceneKey, value) ->
            if (sceneKey is String && value is Map<*, *>) {
                val obj = value as Map<String, Any?>
                result[sceneKey] = SavedSceneWorldState(
                    collectedInteractableIds = obj.optionalStringList("collectedInteractableIds").toSet(),
                    doorStates = obj.optionalBooleanMap("doorStates"),
                    defeatedWorldEnemyIds = obj.optionalStringList("defeatedWorldEnemyIds").toSet()
                )
            }
        }
        return result
    }

    private fun Map<String, Any?>.requireIntList(key: String): List<Int> =
        requireArray(key).map { (it as? Number)?.toInt() ?: error("Elemento no es entero en '$key'") }
}
