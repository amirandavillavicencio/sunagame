package com.example.exploration

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.exploration.config.ExplorationWorldLoader
import com.example.exploration.model.CharacterAnimationState
import com.example.exploration.model.Direction8
import com.example.exploration.model.EnemyAiBehaviorState
import com.example.exploration.model.ExplorationEnemyRuntime
import com.example.exploration.model.ExplorationState
import com.example.exploration.model.MovementAnimMode
import com.example.exploration.model.NearbyInteractable
import com.example.exploration.model.Vec2
import com.example.investigation.model.InvestigationState
import com.example.ui.exploration.ExplorationViewport
import com.example.ui.theme.SunaDetectiveTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w844dp-h390dp-land-xhdpi")
class ExplorationArtDirectionScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outputDir = File("/app/applet/.aistudio/artifacts/brain/b5cf8413-ba5a-48ed-9848-ccf431194205").let { primary ->
        if (primary.parentFile?.exists() == true) {
            primary.apply { mkdirs() }
        } else {
            File("build/art_screenshots").apply { mkdirs() }
        }
    }

    private val prefix: String
        get() = System.getenv("SUNA_CAPTURE_PREFIX")
            ?: System.getProperty("suna.exploration.prefix")
            ?: "after"

    private fun captureActivityBitmap(fileName: String) {
        Shadows.shadowOf(composeRule.activity.mainLooper).idle()
        val rootView = composeRule.activity.window.decorView.findViewById<android.view.View>(android.R.id.content)
        val width = rootView.width.coerceAtLeast(1)
        val height = rootView.height.coerceAtLeast(1)
        assertTrue("Expected laid out view, got ${width}x${height}", width > 100 && height > 100)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        composeRule.runOnUiThread {
            rootView.draw(canvas)
        }
        val out = File(outputDir, fileName)
        FileOutputStream(out).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        println("SAVED_EXPLORATION_SCREENSHOT=${out.absolutePath} (${bitmap.width}x${bitmap.height})")
    }

    @Test
    fun captureExplorationCorridor() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val world = ExplorationWorldLoader.loadWorldFromAssets(app.assets)
        val scene = world.scenes.getValue(world.startSceneId)
        val door = scene.interactables.first { it.id == "door_west_corridor" }
        val playerPos = Vec2(7.05f, 8.95f)

        val enemies = scene.enemies.map { spawn ->
            if (spawn.id == "enemy_west_nurse") {
                ExplorationEnemyRuntime(
                    config = spawn,
                    position = Vec2(6.4f, 5.4f),
                    facing = Direction8.SOUTH,
                    aiState = EnemyAiBehaviorState.PATROL,
                    animation = CharacterAnimationState(MovementAnimMode.WALK, Direction8.SOUTH, frameIndex = 1)
                )
            } else {
                ExplorationEnemyRuntime(
                    config = spawn,
                    position = spawn.spawnPosition,
                    facing = Direction8.SOUTH,
                    aiState = EnemyAiBehaviorState.PATROL
                )
            }
        }

        val explorationState = ExplorationState(
            scene = scene,
            playerPosition = playerPos,
            facing = Direction8.EAST,
            animation = CharacterAnimationState(MovementAnimMode.IDLE, Direction8.EAST, frameIndex = 0),
            cameraCenter = Vec2(7.0f, 8.6f),
            nearbyInteractable = NearbyInteractable(
                interactable = door,
                distance = 0.78f,
                actionLabel = "ABRIR PUERTA",
                isDoorOpen = false
            ),
            enemies = enemies
        )

        val baseCombat = CombatEngine(DefaultCombatConfigs.create(), kotlin.random.Random(7L)).state
        val combatState = baseCombat.copy(
            phase = CombatPhase.OUT_OF_COMBAT,
            playerHp = 84,
            playerMaxHp = 100,
            progression = baseCombat.progression.copy(level = 2, currentXp = 45, xpToNextLevel = 150, unspentAttributePoints = 1)
        )
        val invState = InvestigationState(
            discoveredEvidenceIds = setOf("doc_test_01"),
            collectedKeyIds = setOf("key_test_01")
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                ExplorationViewport(
                    initialExplorationState = explorationState,
                    explorationResetEpoch = 1L,
                    combat = combatState,
                    investigationState = invState,
                    saveStatusMessage = null,
                    interactionMessage = null,
                    isPaused = true,
                    onStepFrame = { _, _, _, _ -> explorationState },
                    onInteractNearby = { explorationState },
                    onEnemyContact = {},
                    onManualSave = {},
                    onOpenNotebook = {},
                    onOpenAttributes = {},
                    onOpenInventory = {},
                    onReturnToMenu = {}
                )
            }
        }
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(48L)
        }
        captureActivityBitmap("${prefix}_exploration_corridor.png")
    }

    @Test
    fun captureExplorationChaseAndFeedback() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val world = ExplorationWorldLoader.loadWorldFromAssets(app.assets)
        val scene = world.scenes.getValue(world.startSceneId)
        val terminal = scene.interactables.first { it.id == "node_puzzle_code_01" }
        val playerPos = Vec2(14.5f, 6.0f)

        val enemies = scene.enemies.map { spawn ->
            if (spawn.id == "enemy_center_patient") {
                ExplorationEnemyRuntime(
                    config = spawn,
                    position = Vec2(15.6f, 8.2f),
                    facing = Direction8.NORTH_WEST,
                    aiState = EnemyAiBehaviorState.CHASE,
                    animation = CharacterAnimationState(MovementAnimMode.WALK, Direction8.NORTH_WEST, frameIndex = 1)
                )
            } else {
                ExplorationEnemyRuntime(
                    config = spawn,
                    position = spawn.spawnPosition,
                    facing = Direction8.SOUTH,
                    aiState = EnemyAiBehaviorState.PATROL
                )
            }
        }

        val explorationState = ExplorationState(
            scene = scene,
            playerPosition = playerPos,
            facing = Direction8.NORTH_EAST,
            animation = CharacterAnimationState(MovementAnimMode.WALK, Direction8.NORTH_EAST, frameIndex = 1),
            cameraCenter = Vec2(14.4f, 6.2f),
            nearbyInteractable = NearbyInteractable(
                interactable = terminal,
                distance = 1.12f,
                actionLabel = "EXAMINAR PANEL",
                isDoorOpen = false
            ),
            enemies = enemies
        )

        val baseCombat = CombatEngine(DefaultCombatConfigs.create(), kotlin.random.Random(7L)).state
        val combatState = baseCombat.copy(
            phase = CombatPhase.OUT_OF_COMBAT,
            playerHp = 34,
            playerMaxHp = 100
        )
        val invState = InvestigationState(
            discoveredEvidenceIds = setOf("doc_test_01", "evidence_test_01")
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                ExplorationViewport(
                    initialExplorationState = explorationState,
                    explorationResetEpoch = 2L,
                    combat = combatState,
                    investigationState = invState,
                    saveStatusMessage = null,
                    interactionMessage = "PISTA REGISTRADA · +15 XP",
                    isPaused = true,
                    onStepFrame = { _, _, _, _ -> explorationState },
                    onInteractNearby = { explorationState },
                    onEnemyContact = {},
                    onManualSave = {},
                    onOpenNotebook = {},
                    onOpenAttributes = {},
                    onOpenInventory = {},
                    onReturnToMenu = {}
                )
            }
        }
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(48L)
        }
        captureActivityBitmap("${prefix}_exploration_chase_feedback.png")
    }
}
