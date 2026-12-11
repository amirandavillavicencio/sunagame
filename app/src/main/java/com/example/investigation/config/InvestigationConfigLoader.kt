package com.example.investigation.config

import android.content.res.AssetManager
import com.example.investigation.model.DoorLockDefinition
import com.example.investigation.model.EvidenceCategory
import com.example.investigation.model.EvidenceDefinition
import com.example.investigation.model.InspectionDefinition
import com.example.investigation.model.InvestigationContentBundle
import com.example.investigation.model.KeyDefinition
import com.example.investigation.model.PuzzleDefinition
import com.example.investigation.model.PuzzleMechanicType
import com.example.investigation.model.PuzzleOption
import com.example.investigation.model.UnlockCondition

/**
 * Loads external JSON investigation content (clues, documents, evidences, keys,
 * inspectables, unlock conditions, and configurable puzzles) cleanly separated from logic.
 * Pure Kotlin JSON reader so Android and JVM unit tests execute the identical parser.
 */
object InvestigationConfigLoader {

    const val DEFAULT_PROVISIONAL_CONTENT_PATH = "investigation/provisional_investigation_content.json"

    fun loadFromAssets(
        assetManager: AssetManager,
        assetPath: String = DEFAULT_PROVISIONAL_CONTENT_PATH
    ): InvestigationContentBundle = runCatching {
        val raw = assetManager.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        parseContentJson(raw).getOrThrow()
    }.getOrElse {
        DefaultProvisionalInvestigationContent.create()
    }

    fun parseContentJson(rawJson: String): Result<InvestigationContentBundle> = runCatching {
        val root = InvJsonReader(rawJson).parseRootObject()

        val evidences = LinkedHashMap<String, EvidenceDefinition>()
        root.optionalArray("evidences").forEachIndexed { idx, raw ->
            val obj = raw.asJsonObject("evidences[$idx]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Evidencia sin id en índice $idx" }
            require(id !in evidences) { "ID de evidencia duplicado: $id" }
            val category = EvidenceCategory.fromId(obj.requireString("category"))
                ?: error("Categoría de evidencia inválida en '$id'")
            evidences[id] = EvidenceDefinition(
                id = id,
                category = category,
                title = obj.requireString("title"),
                summary = obj.optionalString("summary") ?: "",
                bodyText = obj.optionalString("bodyText") ?: "",
                isImportant = obj.optionalBoolean("isImportant", false),
                customXpReward = obj.optionalNullableInt("customXpReward"),
                grantsFlag = obj.optionalString("grantsFlag")?.takeIf { it.isNotBlank() }
            )
        }

        val keys = LinkedHashMap<String, KeyDefinition>()
        root.optionalArray("keys").forEachIndexed { idx, raw ->
            val obj = raw.asJsonObject("keys[$idx]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Llave sin id en índice $idx" }
            require(id !in keys) { "ID de llave duplicado: $id" }
            keys[id] = KeyDefinition(
                id = id,
                name = obj.requireString("name"),
                description = obj.optionalString("description") ?: "",
                grantsFlag = obj.optionalString("grantsFlag")?.takeIf { it.isNotBlank() }
            )
        }

        val inspections = LinkedHashMap<String, InspectionDefinition>()
        root.optionalArray("inspections").forEachIndexed { idx, raw ->
            val obj = raw.asJsonObject("inspections[$idx]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Inspección sin id en índice $idx" }
            require(id !in inspections) { "ID de inspección duplicado: $id" }
            inspections[id] = InspectionDefinition(
                id = id,
                title = obj.requireString("title"),
                description = obj.requireString("description"),
                unlocksEvidenceId = obj.optionalString("unlocksEvidenceId")?.takeIf { it.isNotBlank() },
                grantsFlag = obj.optionalString("grantsFlag")?.takeIf { it.isNotBlank() },
                isMilestone = obj.optionalBoolean("isMilestone", false),
                customXpReward = obj.optionalNullableInt("customXpReward")
            )
        }

        val puzzles = LinkedHashMap<String, PuzzleDefinition>()
        root.optionalArray("puzzles").forEachIndexed { idx, raw ->
            val obj = raw.asJsonObject("puzzles[$idx]")
            val id = obj.requireString("id").trim()
            require(id.isNotEmpty()) { "Acertijo sin id en índice $idx" }
            require(id !in puzzles) { "ID de acertijo duplicado: $id" }

            val mechanic = PuzzleMechanicType.fromId(obj.requireString("mechanic"))
                ?: error("Mecánica de acertijo inválida en '$id'")
            val options = obj.optionalArray("options").mapIndexed { optIdx, rawOpt ->
                val optObj = rawOpt.asJsonObject("puzzles[$idx].options[$optIdx]")
                PuzzleOption(
                    id = optObj.requireString("id").trim(),
                    label = optObj.requireString("label")
                )
            }
            val optionIds = options.map { it.id }.toSet()
            val solutionCode = obj.optionalString("solutionCode")?.trim()
            val solutionSequence = obj.optionalStringList("solutionSequence")
            val solutionOptionId = obj.optionalString("solutionOptionId")?.trim()

            when (mechanic) {
                PuzzleMechanicType.CODE_LOCK -> {
                    require(!solutionCode.isNullOrBlank()) { "Acertijo CODE_LOCK '$id' requiere solutionCode" }
                }
                PuzzleMechanicType.SEQUENCE -> {
                    require(options.isNotEmpty()) { "Acertijo SEQUENCE '$id' requiere options" }
                    require(solutionSequence.isNotEmpty()) { "Acertijo SEQUENCE '$id' requiere solutionSequence" }
                    require(solutionSequence.all { it in optionIds }) {
                        "solutionSequence contiene opción inexistente en '$id'"
                    }
                }
                PuzzleMechanicType.MULTIPLE_CHOICE -> {
                    require(options.isNotEmpty()) { "Acertijo MULTIPLE_CHOICE '$id' requiere options" }
                    require(!solutionOptionId.isNullOrBlank() && solutionOptionId in optionIds) {
                        "Acertijo MULTIPLE_CHOICE '$id' requiere solutionOptionId válido"
                    }
                }
            }

            val unlockCondition = obj.optionalObject("unlockCondition")?.let { parseCondition(it) }
            puzzles[id] = PuzzleDefinition(
                id = id,
                title = obj.requireString("title"),
                promptText = obj.requireString("promptText"),
                mechanic = mechanic,
                codeLength = obj.optionalInt("codeLength", solutionCode?.length ?: 4).coerceIn(1, 12),
                solutionCode = solutionCode,
                options = options,
                solutionSequence = solutionSequence,
                solutionOptionId = solutionOptionId,
                unlockCondition = unlockCondition,
                rewardFlag = obj.optionalString("rewardFlag")?.takeIf { it.isNotBlank() },
                rewardEvidenceId = obj.optionalString("rewardEvidenceId")?.takeIf { it.isNotBlank() },
                rewardKeyId = obj.optionalString("rewardKeyId")?.takeIf { it.isNotBlank() },
                unlocksDoorId = obj.optionalString("unlocksDoorId")?.takeIf { it.isNotBlank() },
                customXpReward = obj.optionalNullableInt("customXpReward")
            )
        }

        InvestigationContentBundle(
            evidences = evidences,
            keys = keys,
            inspections = inspections,
            puzzles = puzzles
        )
    }

    internal fun parseCondition(obj: Map<String, Any?>): UnlockCondition {
        return when (val type = obj.requireString("type").trim().uppercase()) {
            "HAS_KEY" -> UnlockCondition.HasKey(obj.requireString("id").trim())
            "HAS_EVIDENCE" -> UnlockCondition.HasEvidence(obj.requireString("id").trim())
            "SOLVED_PUZZLE" -> UnlockCondition.SolvedPuzzle(obj.requireString("id").trim())
            "HAS_FLAG" -> UnlockCondition.HasFlag(obj.requireString("id").trim())
            "INSPECTED" -> UnlockCondition.InspectedObject(obj.requireString("id").trim())
            "ALL_OF" -> {
                val children = obj.requireArray("conditions").mapIndexed { idx, raw ->
                    parseCondition(raw.asJsonObject("ALL_OF[$idx]"))
                }
                require(children.isNotEmpty()) { "Condición ALL_OF vacía" }
                UnlockCondition.AllOf(children)
            }
            "ANY_OF" -> {
                val children = obj.requireArray("conditions").mapIndexed { idx, raw ->
                    parseCondition(raw.asJsonObject("ANY_OF[$idx]"))
                }
                require(children.isNotEmpty()) { "Condición ANY_OF vacía" }
                UnlockCondition.AnyOf(children)
            }
            else -> error("Tipo de condición de desbloqueo desconocido: $type")
        }
    }

    fun parseDoorLockObject(obj: Map<String, Any?>): DoorLockDefinition {
        val doorId = obj.requireString("doorId").trim()
        require(doorId.isNotEmpty()) { "doorLock requiere doorId" }
        return DoorLockDefinition(
            doorId = doorId,
            requiredKeyId = obj.optionalString("requiredKeyId")?.takeIf { it.isNotBlank() },
            unlockCondition = obj.optionalObject("unlockCondition")?.let { parseCondition(it) },
            lockHint = obj.optionalString("lockHint")?.takeIf { it.isNotBlank() }
        )
    }

    // --- Minimal strict pure-Kotlin JSON reader ---

    private class InvJsonReader(private val text: String) {
        private var pos = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val obj = parseObject()
            skipWhitespace()
            require(pos == text.length) { "Contenido inesperado tras JSON de investigación" }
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

    private fun Map<String, Any?>.optionalInt(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<String, Any?>.optionalNullableInt(key: String): Int? =
        (this[key] as? Number)?.toInt()

    private fun Map<String, Any?>.optionalBoolean(key: String, default: Boolean): Boolean =
        (this[key] as? Boolean) ?: default

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optionalObject(key: String): Map<String, Any?>? =
        this[key] as? Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.requireArray(key: String): List<Any?> =
        (this[key] as? List<Any?>) ?: error("Falta arreglo '$key'")

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optionalArray(key: String): List<Any?> =
        (this[key] as? List<Any?>) ?: emptyList()

    private fun Map<String, Any?>.optionalStringList(key: String): List<String> =
        optionalArray(key).mapNotNull { it as? String }
}

/**
 * Neutral non-lore fallback bundle mirroring provisional_investigation_content.json.
 */
object DefaultProvisionalInvestigationContent {
    fun create(): InvestigationContentBundle = InvestigationContentBundle(
        evidences = linkedMapOf(
            "clue_test_01" to EvidenceDefinition(
                id = "clue_test_01",
                category = EvidenceCategory.CLUE,
                title = "Pista de Prueba 01",
                summary = "Registro provisional de pista para verificación del cuaderno.",
                bodyText = "Contenido provisional de pista (ID: clue_test_01). El texto narrativo definitivo se cargará desde archivo externo.",
                isImportant = true,
                grantsFlag = "flag_clue_test_01"
            ),
            "doc_test_01" to EvidenceDefinition(
                id = "doc_test_01",
                category = EvidenceCategory.DOCUMENT,
                title = "Documento de Prueba 01",
                summary = "Documento provisional de prueba para verificación de condiciones.",
                bodyText = "Contenido provisional de documento (ID: doc_test_01). Referencia técnica de código de prueba: 4072.",
                isImportant = false,
                grantsFlag = "flag_doc_test_01"
            ),
            "evidence_test_01" to EvidenceDefinition(
                id = "evidence_test_01",
                category = EvidenceCategory.EVIDENCE,
                title = "Evidencia de Prueba 01",
                summary = "Evidencia provisional de prueba con recompensa de experiencia.",
                bodyText = "Contenido provisional de evidencia (ID: evidence_test_01). Reemplazar posteriormente con contenido definitivo.",
                isImportant = true,
                grantsFlag = "flag_evidence_test_01"
            ),
            "evidence_puzzle_reward_01" to EvidenceDefinition(
                id = "evidence_puzzle_reward_01",
                category = EvidenceCategory.EVIDENCE,
                title = "Registro Desbloqueado 01",
                summary = "Evidencia otorgada al resolver el acertijo numérico de prueba.",
                bodyText = "Contenido provisional otorgado al completar puzzle_code_01. Secuencia de prueba: A -> C -> B.",
                isImportant = false,
                grantsFlag = "flag_puzzle_reward_01"
            )
        ),
        keys = linkedMapOf(
            "key_test_01" to KeyDefinition(
                id = "key_test_01",
                name = "Llave de Prueba 01",
                description = "Llave provisional configurada por JSON para desbloquear door_east_wing.",
                grantsFlag = "flag_has_key_test_01"
            )
        ),
        inspections = linkedMapOf(
            "inspect_point_01" to InspectionDefinition(
                id = "inspect_point_01",
                title = "Punto de Inspección 01",
                description = "Elemento inspeccionable provisional del escenario de prueba. Registra clue_test_01 al examinarse.",
                unlocksEvidenceId = "clue_test_01",
                grantsFlag = "flag_inspected_01"
            )
        ),
        puzzles = linkedMapOf(
            "puzzle_code_01" to PuzzleDefinition(
                id = "puzzle_code_01",
                title = "Panel Numérico de Prueba",
                promptText = "Acertijo configurable tipo CODE_LOCK (4 dígitos). Introduce el código configurado externamente.",
                mechanic = PuzzleMechanicType.CODE_LOCK,
                codeLength = 4,
                solutionCode = "4072",
                rewardFlag = "flag_puzzle_code_01_solved",
                rewardEvidenceId = "evidence_puzzle_reward_01"
            ),
            "puzzle_seq_01" to PuzzleDefinition(
                id = "puzzle_seq_01",
                title = "Mecanismo de Secuencia de Prueba",
                promptText = "Acertijo configurable tipo SEQUENCE. Selecciona los interruptores en el orden configurado externamente.",
                mechanic = PuzzleMechanicType.SEQUENCE,
                options = listOf(
                    PuzzleOption("OPT_A", "SÍMBOLO A"),
                    PuzzleOption("OPT_B", "SÍMBOLO B"),
                    PuzzleOption("OPT_C", "SÍMBOLO C")
                ),
                solutionSequence = listOf("OPT_A", "OPT_C", "OPT_B"),
                unlockCondition = UnlockCondition.HasFlag("flag_doc_test_01"),
                rewardFlag = "flag_zone_test_unlocked"
            )
        )
    )
}
