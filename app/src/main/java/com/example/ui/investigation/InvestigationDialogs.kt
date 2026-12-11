package com.example.ui.investigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.investigation.model.EvidenceCategory
import com.example.investigation.model.EvidenceDefinition
import com.example.investigation.model.InspectionDefinition
import com.example.investigation.model.InvestigationContentBundle
import com.example.investigation.model.InvestigationState
import com.example.investigation.model.KeyDefinition
import com.example.investigation.model.PuzzleDefinition
import com.example.investigation.model.PuzzleMechanicType
import com.example.investigation.model.PuzzleSubmission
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
import com.example.ui.theme.HorrorSteelBorder
import com.example.ui.theme.PixelHeaderFont

private enum class NotebookTab(val label: String) {
    ALL("TODAS"),
    CLUES("PISTAS"),
    DOCUMENTS("DOCS"),
    EVIDENCES("EVID."),
    KEYS("LLAVES"),
    PUZZLES("ACERTIJOS")
}

/**
 * Landscape survival-horror Investigation Notebook modal.
 * Strictly displays discovered clues, documents, evidences, collected keys, and puzzle statuses
 * loaded from external JSON without hardcoding narrative content.
 */
@Composable
fun InvestigationNotebookDialog(
    content: InvestigationContentBundle,
    state: InvestigationState,
    canAttemptPuzzle: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    var selectedTab by remember { mutableStateOf(NotebookTab.ALL) }
    var selectedEntryId by remember(selectedTab) { mutableStateOf<String?>(null) }

    val discoveredAll = remember(content, state.discoveredEvidenceIds) {
        state.discoveredEvidenceIds.mapNotNull { content.evidences[it] }
    }
    val filteredEvidences = remember(discoveredAll, selectedTab) {
        when (selectedTab) {
            NotebookTab.ALL -> discoveredAll
            NotebookTab.CLUES -> discoveredAll.filter { it.category == EvidenceCategory.CLUE }
            NotebookTab.DOCUMENTS -> discoveredAll.filter { it.category == EvidenceCategory.DOCUMENT }
            NotebookTab.EVIDENCES -> discoveredAll.filter { it.category == EvidenceCategory.EVIDENCE }
            NotebookTab.KEYS, NotebookTab.PUZZLES -> emptyList()
        }
    }
    val ownedKeys = remember(content, state.collectedKeyIds) {
        state.collectedKeyIds.mapNotNull { content.keys[it] }
    }
    val puzzlesList = remember(content, state.solvedPuzzleIds) {
        content.puzzles.values.toList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD8050608))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("investigation_notebook_dialog"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HorrorIronDark, RoundedCornerShape(4.dp))
                .border(1.5.dp, HorrorAmber, RoundedCornerShape(4.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = HorrorAmberGlow,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.notebook_title),
                            fontFamily = PixelHeaderFont,
                            fontSize = 12.sp,
                            color = HorrorAmberGlow
                        )
                        Text(
                            text = "REGISTROS: ${discoveredAll.size}  ·  LLAVES: ${ownedKeys.size}  ·  ACERTIJOS: ${state.solvedPuzzleIds.size}/${puzzlesList.size}",
                            fontFamily = ForensicMonoFont,
                            fontSize = 9.sp,
                            color = HorrorMutedAsh
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .background(HorrorIronPanel, RoundedCornerShape(3.dp))
                        .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                        .testTag("notebook_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = HorrorBoneText
                    )
                }
            }

            // Category tabs (48dp touch height)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NotebookTab.entries.forEach { tab ->
                    val count = when (tab) {
                        NotebookTab.ALL -> discoveredAll.size
                        NotebookTab.CLUES -> discoveredAll.count { it.category == EvidenceCategory.CLUE }
                        NotebookTab.DOCUMENTS -> discoveredAll.count { it.category == EvidenceCategory.DOCUMENT }
                        NotebookTab.EVIDENCES -> discoveredAll.count { it.category == EvidenceCategory.EVIDENCE }
                        NotebookTab.KEYS -> ownedKeys.size
                        NotebookTab.PUZZLES -> puzzlesList.size
                    }
                    val active = selectedTab == tab
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .background(
                                if (active) Color(0xFF332312) else HorrorIronPanel,
                                RoundedCornerShape(3.dp)
                            )
                            .border(
                                width = if (active) 1.5.dp else 1.dp,
                                color = if (active) HorrorAmberGlow else HorrorSteelBorder,
                                shape = RoundedCornerShape(3.dp)
                            )
                            .clickable { selectedTab = tab }
                            .padding(horizontal = 12.dp)
                            .testTag("notebook_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${tab.label} ($count)",
                            fontFamily = PixelHeaderFont,
                            fontSize = 9.sp,
                            color = if (active) HorrorAmberGlow else HorrorBoneText
                        )
                    }
                }
            }

            // Split-pane content: List (left) + Detail viewer (right)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Left list pane
                Box(
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxHeight()
                        .background(HorrorAbyss, RoundedCornerShape(3.dp))
                        .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                        .padding(6.dp)
                ) {
                    when (selectedTab) {
                        NotebookTab.KEYS -> {
                            if (ownedKeys.isEmpty()) {
                                EmptyNotebookHint("Sin llaves recogidas.")
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    items(ownedKeys, key = { it.id }) { keyItem ->
                                        val isSel = selectedEntryId == keyItem.id ||
                                            (selectedEntryId == null && ownedKeys.first().id == keyItem.id)
                                        NotebookListItemRow(
                                            title = keyItem.name,
                                            subtitle = "LLAVE · ${keyItem.id}",
                                            badge = "EN POSESIÓN",
                                            badgeColor = HorrorAmberGlow,
                                            isSelected = isSel,
                                            onClick = { selectedEntryId = keyItem.id }
                                        )
                                    }
                                }
                            }
                        }

                        NotebookTab.PUZZLES -> {
                            if (puzzlesList.isEmpty()) {
                                EmptyNotebookHint("Sin acertijos registrados.")
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    items(puzzlesList, key = { it.id }) { puzzle ->
                                        val solved = puzzle.id in state.solvedPuzzleIds
                                        val unlocked = canAttemptPuzzle(puzzle.id)
                                        val isSel = selectedEntryId == puzzle.id ||
                                            (selectedEntryId == null && puzzlesList.first().id == puzzle.id)
                                        val statusLabel = when {
                                            solved -> "RESUELTO"
                                            unlocked -> "PENDIENTE"
                                            else -> "BLOQUEADO"
                                        }
                                        val statusColor = when {
                                            solved -> HorrorEcgFine
                                            unlocked -> HorrorAmber
                                            else -> HorrorCrimsonBright
                                        }
                                        NotebookListItemRow(
                                            title = puzzle.title,
                                            subtitle = puzzle.mechanic.name,
                                            badge = statusLabel,
                                            badgeColor = statusColor,
                                            isSelected = isSel,
                                            onClick = { selectedEntryId = puzzle.id }
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            if (filteredEvidences.isEmpty()) {
                                EmptyNotebookHint("Sin registros en esta categoría.")
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    items(filteredEvidences, key = { it.id }) { ev ->
                                        val isSel = selectedEntryId == ev.id ||
                                            (selectedEntryId == null && filteredEvidences.first().id == ev.id)
                                        NotebookListItemRow(
                                            title = ev.title,
                                            subtitle = ev.summary,
                                            badge = ev.category.labelEs,
                                            badgeColor = if (ev.isImportant) HorrorAmberGlow else HorrorEcgFine,
                                            isSelected = isSel,
                                            onClick = { selectedEntryId = ev.id }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Right detail pane
                Column(
                    modifier = Modifier
                        .weight(0.55f)
                        .fillMaxHeight()
                        .background(HorrorIronPanel, RoundedCornerShape(3.dp))
                        .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (selectedTab) {
                        NotebookTab.KEYS -> {
                            val keyDef: KeyDefinition? = ownedKeys.firstOrNull { it.id == selectedEntryId }
                                ?: ownedKeys.firstOrNull()
                            if (keyDef == null) {
                                EmptyNotebookHint("Recoge llaves durante la exploración para consultarlas aquí.")
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, tint = HorrorAmberGlow, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = keyDef.name.uppercase(),
                                        fontFamily = PixelHeaderFont,
                                        fontSize = 11.sp,
                                        color = HorrorAmberGlow
                                    )
                                }
                                Text(
                                    text = "ID: ${keyDef.id}",
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 9.sp,
                                    color = HorrorMutedAsh
                                )
                                Text(
                                    text = keyDef.description,
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 11.sp,
                                    color = HorrorBoneText
                                )
                            }
                        }

                        NotebookTab.PUZZLES -> {
                            val puzzle: PuzzleDefinition? = puzzlesList.firstOrNull { it.id == selectedEntryId }
                                ?: puzzlesList.firstOrNull()
                            if (puzzle == null) {
                                EmptyNotebookHint("No hay acertijos configurados.")
                            } else {
                                val solved = puzzle.id in state.solvedPuzzleIds
                                val unlocked = canAttemptPuzzle(puzzle.id)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (solved) Icons.Filled.CheckCircle else if (unlocked) Icons.Filled.Dialpad else Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = if (solved) HorrorEcgFine else if (unlocked) HorrorAmberGlow else HorrorCrimsonBright,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = puzzle.title.uppercase(),
                                        fontFamily = PixelHeaderFont,
                                        fontSize = 11.sp,
                                        color = HorrorBoneText
                                    )
                                }
                                Text(
                                    text = "MECÁNICA: ${puzzle.mechanic.name}  ·  ESTADO: ${if (solved) "RESUELTO" else if (unlocked) "DISPONIBLE" else "BLOQUEADO"}",
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 9.sp,
                                    color = if (solved) HorrorEcgFine else HorrorAmber
                                )
                                Text(
                                    text = puzzle.promptText,
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 11.sp,
                                    color = HorrorBoneText
                                )
                            }
                        }

                        else -> {
                            val ev: EvidenceDefinition? = filteredEvidences.firstOrNull { it.id == selectedEntryId }
                                ?: filteredEvidences.firstOrNull()
                            if (ev == null) {
                                EmptyNotebookHint("Inspecciona objetos y recoge evidencias para completar el cuaderno.")
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Description,
                                        contentDescription = null,
                                        tint = HorrorAmberGlow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = ev.title.uppercase(),
                                        fontFamily = PixelHeaderFont,
                                        fontSize = 11.sp,
                                        color = HorrorAmberGlow
                                    )
                                }
                                Text(
                                    text = buildString {
                                        append(ev.category.labelEs)
                                        if (ev.isImportant) append(" · CLAVE DE INVESTIGACIÓN")
                                        append(" · ID: ${ev.id}")
                                    },
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 9.sp,
                                    color = HorrorEcgFine
                                )
                                Text(
                                    text = ev.summary,
                                    fontFamily = ForensicMonoFont,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = HorrorBoneText
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(HorrorAbyss, RoundedCornerShape(3.dp))
                                        .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = ev.bodyText,
                                        fontFamily = ForensicMonoFont,
                                        fontSize = 11.sp,
                                        color = HorrorBoneText
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotebookListItemRow(
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) Color(0xFF2B2217) else HorrorIronDark,
                RoundedCornerShape(3.dp)
            )
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) HorrorAmberGlow else HorrorSteelBorder,
                shape = RoundedCornerShape(3.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = PixelHeaderFont,
                fontSize = 9.sp,
                color = if (isSelected) HorrorAmberGlow else HorrorBoneText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = ForensicMonoFont,
                fontSize = 9.sp,
                color = HorrorMutedAsh,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = badge,
            fontFamily = ForensicMonoFont,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            color = badgeColor
        )
    }
}

@Composable
private fun EmptyNotebookHint(message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            fontFamily = ForensicMonoFont,
            fontSize = 11.sp,
            color = HorrorMutedAsh
        )
    }
}

/**
 * Forensic modal displayed when Suna inspects a world element.
 */
@Composable
fun InspectionDetailDialog(
    inspection: InspectionDefinition,
    discoveredEvidence: EvidenceDefinition?,
    xpGained: Int,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD8050608))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
            .testTag("inspection_detail_dialog"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(500.dp)
                .background(HorrorIronDark, RoundedCornerShape(4.dp))
                .border(1.5.dp, HorrorAmber, RoundedCornerShape(4.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = HorrorAmberGlow,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = inspection.title.uppercase(),
                    fontFamily = PixelHeaderFont,
                    fontSize = 12.sp,
                    color = HorrorAmberGlow
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HorrorAbyss, RoundedCornerShape(3.dp))
                    .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = inspection.description,
                    fontFamily = ForensicMonoFont,
                    fontSize = 11.sp,
                    color = HorrorBoneText
                )
            }

            if (discoveredEvidence != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1A291F), RoundedCornerShape(3.dp))
                        .border(1.dp, HorrorEcgFine, RoundedCornerShape(3.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "REGISTRADO EN CUADERNO (${discoveredEvidence.category.labelEs})",
                            fontFamily = PixelHeaderFont,
                            fontSize = 8.sp,
                            color = HorrorEcgFine
                        )
                        Text(
                            text = discoveredEvidence.title,
                            fontFamily = ForensicMonoFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = HorrorBoneText
                        )
                    }
                    if (xpGained > 0) {
                        Text(
                            text = "+$xpGained XP",
                            fontFamily = PixelHeaderFont,
                            fontSize = 10.sp,
                            color = HorrorAmberGlow
                        )
                    }
                }
            } else if (xpGained > 0) {
                Text(
                    text = "+$xpGained XP DE INVESTIGACIÓN",
                    fontFamily = PixelHeaderFont,
                    fontSize = 10.sp,
                    color = HorrorAmberGlow
                )
            }

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(3.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF332312),
                    contentColor = HorrorAmberGlow
                ),
                border = BorderStroke(1.dp, HorrorAmberGlow),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("inspection_close_btn")
            ) {
                Text(
                    text = stringResource(R.string.action_close),
                    fontFamily = PixelHeaderFont,
                    fontSize = 10.sp
                )
            }
        }
    }
}

/**
 * Tactile, JSON-driven puzzle interaction modal supporting CODE_LOCK, SEQUENCE, and MULTIPLE_CHOICE.
 */
@Composable
fun ConfigurablePuzzleDialog(
    puzzle: PuzzleDefinition,
    isSolved: Boolean,
    feedbackMessage: String?,
    onSubmit: (PuzzleSubmission) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    var codeBuffer by remember(puzzle.id) { mutableStateOf("") }
    var sequenceBuffer by remember(puzzle.id) { mutableStateOf<List<String>>(emptyList()) }
    var selectedChoiceId by remember(puzzle.id) { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD8050608))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
            .testTag("configurable_puzzle_dialog"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(540.dp)
                .background(HorrorIronDark, RoundedCornerShape(4.dp))
                .border(1.5.dp, if (isSolved) HorrorEcgFine else HorrorAmber, RoundedCornerShape(4.dp))
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isSolved) Icons.Filled.CheckCircle else Icons.Filled.Dialpad,
                        contentDescription = null,
                        tint = if (isSolved) HorrorEcgFine else HorrorAmberGlow,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = puzzle.title.uppercase(),
                        fontFamily = PixelHeaderFont,
                        fontSize = 11.sp,
                        color = if (isSolved) HorrorEcgFine else HorrorAmberGlow
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .background(HorrorIronPanel, RoundedCornerShape(3.dp))
                        .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                        .testTag("puzzle_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = HorrorBoneText
                    )
                }
            }

            Text(
                text = puzzle.promptText,
                fontFamily = ForensicMonoFont,
                fontSize = 11.sp,
                color = HorrorBoneText
            )

            if (!feedbackMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSolved) Color(0xFF1A291F) else Color(0xFF2B1316),
                            RoundedCornerShape(3.dp)
                        )
                        .border(
                            1.dp,
                            if (isSolved) HorrorEcgFine else HorrorCrimsonBright,
                            RoundedCornerShape(3.dp)
                        )
                        .padding(8.dp)
                ) {
                    Text(
                        text = feedbackMessage,
                        fontFamily = ForensicMonoFont,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSolved) HorrorEcgFine else HorrorCrimsonBright
                    )
                }
            }

            if (isSolved) {
                Text(
                    text = "ACERTIJO RESUELTO · REGISTRO ACTUALIZADO",
                    fontFamily = PixelHeaderFont,
                    fontSize = 10.sp,
                    color = HorrorEcgFine
                )
            } else {
                when (puzzle.mechanic) {
                    PuzzleMechanicType.CODE_LOCK -> {
                        val padded = codeBuffer.padEnd(puzzle.codeLength, '_')
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(HorrorAbyss, RoundedCornerShape(3.dp))
                                .border(1.dp, HorrorAmber, RoundedCornerShape(3.dp))
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = padded.toCharArray().joinToString(" "),
                                fontFamily = PixelHeaderFont,
                                fontSize = 18.sp,
                                color = HorrorAmberGlow,
                                modifier = Modifier.testTag("puzzle_code_display")
                            )
                        }

                        // Compact 2-row numeric keypad for landscape screens (all buttons 48dp height)
                        val rows = listOf(listOf("1", "2", "3", "4", "5"), listOf("6", "7", "8", "9", "0"))
                        rows.forEach { digits ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                digits.forEach { digit ->
                                    OutlinedButton(
                                        onClick = {
                                            if (codeBuffer.length < puzzle.codeLength) {
                                                codeBuffer += digit
                                            }
                                        },
                                        shape = RoundedCornerShape(3.dp),
                                        border = BorderStroke(1.dp, HorrorSteelBorder),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("puzzle_key_$digit")
                                    ) {
                                        Text(
                                            text = digit,
                                            fontFamily = PixelHeaderFont,
                                            fontSize = 12.sp,
                                            color = HorrorBoneText
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { codeBuffer = "" },
                                shape = RoundedCornerShape(3.dp),
                                border = BorderStroke(1.dp, HorrorSteelBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("puzzle_clear_btn")
                            ) {
                                Text(
                                    text = "BORRAR",
                                    fontFamily = PixelHeaderFont,
                                    fontSize = 9.sp,
                                    color = HorrorBoneText
                                )
                            }
                            Button(
                                onClick = { onSubmit(PuzzleSubmission.CodeInput(codeBuffer)) },
                                enabled = codeBuffer.length == puzzle.codeLength,
                                shape = RoundedCornerShape(3.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = HorrorCrimson),
                                border = BorderStroke(1.dp, HorrorAmberGlow),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .height(48.dp)
                                    .testTag("puzzle_confirm_btn")
                            ) {
                                Text(
                                    text = "CONFIRMAR",
                                    fontFamily = PixelHeaderFont,
                                    fontSize = 10.sp,
                                    color = HorrorBoneText
                                )
                            }
                        }
                    }

                    PuzzleMechanicType.SEQUENCE -> {
                        val labelsById = remember(puzzle.options) { puzzle.options.associate { it.id to it.label } }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(HorrorAbyss, RoundedCornerShape(3.dp))
                                .border(1.dp, HorrorSteelBorder, RoundedCornerShape(3.dp))
                                .padding(10.dp)
                        ) {
                            val seqText = if (sequenceBuffer.isEmpty()) {
                                "SECUENCIA: (vacía)"
                            } else {
                                sequenceBuffer.mapIndexed { idx, id -> "${idx + 1}. ${labelsById[id] ?: id}" }
                                    .joinToString("  →  ")
                            }
                            Text(
                                text = seqText,
                                fontFamily = ForensicMonoFont,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = HorrorAmberGlow,
                                modifier = Modifier.testTag("puzzle_sequence_display")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            puzzle.options.forEach { option ->
                                OutlinedButton(
                                    onClick = {
                                        if (sequenceBuffer.size < puzzle.solutionSequence.size.coerceAtLeast(1)) {
                                            sequenceBuffer = sequenceBuffer + option.id
                                        }
                                    },
                                    shape = RoundedCornerShape(3.dp),
                                    border = BorderStroke(1.dp, HorrorAmber),
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("puzzle_seq_opt_${option.id}")
                                ) {
                                    Text(
                                        text = option.label,
                                        fontFamily = ForensicMonoFont,
                                        fontSize = 10.sp,
                                        color = HorrorBoneText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { sequenceBuffer = emptyList() },
                                shape = RoundedCornerShape(3.dp),
                                border = BorderStroke(1.dp, HorrorSteelBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("puzzle_clear_btn")
                            ) {
                                Text(
                                    text = "REINICIAR",
                                    fontFamily = PixelHeaderFont,
                                    fontSize = 9.sp,
                                    color = HorrorBoneText
                                )
                            }
                            Button(
                                onClick = { onSubmit(PuzzleSubmission.SequenceInput(sequenceBuffer)) },
                                enabled = sequenceBuffer.isNotEmpty(),
                                shape = RoundedCornerShape(3.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = HorrorCrimson),
                                border = BorderStroke(1.dp, HorrorAmberGlow),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .height(48.dp)
                                    .testTag("puzzle_confirm_btn")
                            ) {
                                Text(
                                    text = "CONFIRMAR",
                                    fontFamily = PixelHeaderFont,
                                    fontSize = 10.sp,
                                    color = HorrorBoneText
                                )
                            }
                        }
                    }

                    PuzzleMechanicType.MULTIPLE_CHOICE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            puzzle.options.forEach { option ->
                                val selected = selectedChoiceId == option.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .background(
                                            if (selected) Color(0xFF332312) else HorrorIronPanel,
                                            RoundedCornerShape(3.dp)
                                        )
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) HorrorAmberGlow else HorrorSteelBorder,
                                            shape = RoundedCornerShape(3.dp)
                                        )
                                        .clickable { selectedChoiceId = option.id }
                                        .padding(horizontal = 12.dp)
                                        .testTag("puzzle_choice_${option.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = option.label,
                                        fontFamily = ForensicMonoFont,
                                        fontSize = 11.sp,
                                        color = if (selected) HorrorAmberGlow else HorrorBoneText
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                selectedChoiceId?.let { onSubmit(PuzzleSubmission.ChoiceInput(it)) }
                            },
                            enabled = selectedChoiceId != null,
                            shape = RoundedCornerShape(3.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HorrorCrimson),
                            border = BorderStroke(1.dp, HorrorAmberGlow),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("puzzle_confirm_btn")
                        ) {
                            Text(
                                text = "CONFIRMAR",
                                fontFamily = PixelHeaderFont,
                                fontSize = 10.sp,
                                color = HorrorBoneText
                            )
                        }
                    }
                }
            }
        }
    }
}
