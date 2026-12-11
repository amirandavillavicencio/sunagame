package com.example.combat

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.engine.InventoryProjector
import com.example.combat.model.CombatPhase
import com.example.combat.model.CombatStats
import com.example.combat.model.ExplorationResourceGrant
import com.example.combat.model.HealingItemType
import com.example.combat.model.InventoryCategory
import com.example.combat.model.WeaponId
import com.example.ui.combat.GeneralInventoryDialog
import com.example.ui.theme.AuteurVoid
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
class InventoryArtDirectionScreenshotTest {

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
        get() = System.getProperty("suna.inventory.prefix") ?: "after"

    private fun buildRichSnapshot() = run {
        val cfg = DefaultCombatConfigs.create()
        val engine = CombatEngine(cfg, kotlin.random.Random(11L))
        // Populate realistic mid-run resources using authentic engine hooks (zero mocked fields)
        engine.acquireExplorationResource(ExplorationResourceGrant.WeaponGrant(WeaponId.SHOTGUN, bonusAmmoCards = 4))
        engine.acquireExplorationResource(ExplorationResourceGrant.SpecialJokerBoxGrant)
        engine.acquireExplorationResource(ExplorationResourceGrant.SpecialJokerBoxGrant)
        engine.acquireExplorationResource(ExplorationResourceGrant.SpecialJokerBoxGrant)
        engine.acquireExplorationResource(ExplorationResourceGrant.HealingSupplyGrant(HealingItemType.BANDAGE, 2))
        engine.acquireExplorationResource(ExplorationResourceGrant.HealingSupplyGrant(HealingItemType.PAINKILLERS, 1))
        engine.acquireExplorationResource(ExplorationResourceGrant.HealingSupplyGrant(HealingItemType.MEDKIT, 1))

        val ownedJokers = engine.state.ownedJokers
        val stateOutOfCombat = engine.state.copy(
            phase = CombatPhase.OUT_OF_COMBAT,
            playerHp = 68,
            playerMaxHp = 100,
            activeJokers = ownedJokers.take(2),
            stats = CombatStats(
                encountersCleared = 3,
                shotsFired = 11,
                parriesAttempted = 5,
                parriesLanded = 4
            )
        )
        Pair(InventoryProjector.createSnapshot(stateOutOfCombat, cfg), stateOutOfCombat.stats)
    }

    private fun captureAllWindowsBitmap(fileName: String) {
        Shadows.shadowOf(composeRule.activity.mainLooper).idle()
        val activityRoot = composeRule.activity.window.decorView.findViewById<android.view.View>(android.R.id.content)
        val width = activityRoot.width.coerceAtLeast(1)
        val height = activityRoot.height.coerceAtLeast(1)
        assertTrue("Expected laid out view, got ${width}x${height}", width > 100 && height > 100)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        composeRule.runOnUiThread {
            val windowViews = WindowInspector.getGlobalWindowViews()
            if (windowViews.isNotEmpty()) {
                val baseLoc = IntArray(2)
                activityRoot.getLocationOnScreen(baseLoc)
                windowViews.forEach { winView ->
                    val loc = IntArray(2)
                    winView.getLocationOnScreen(loc)
                    canvas.save()
                    canvas.translate((loc[0] - baseLoc[0]).toFloat(), (loc[1] - baseLoc[1]).toFloat())
                    winView.draw(canvas)
                    canvas.restore()
                }
            } else {
                activityRoot.draw(canvas)
            }
        }
        val out = File(outputDir, fileName)
        FileOutputStream(out).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        println("SAVED_INVENTORY_SCREENSHOT=${out.absolutePath} (${bitmap.width}x${bitmap.height})")
    }

    private fun captureCategory(category: InventoryCategory, suffix: String) {
        val (snapshot, stats) = buildRichSnapshot()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AuteurVoid)
                ) {
                    GeneralInventoryDialog(
                        snapshot = snapshot,
                        selectedCategory = category,
                        stats = stats,
                        canSaveManually = true,
                        saveStatusMessage = null,
                        onSelectCategory = {},
                        onSwitchWeapon = {},
                        onToggleJoker = {},
                        onUseHealingItem = {},
                        onManualSave = {},
                        onReturnToMenu = {},
                        onResetRun = {},
                        onDismiss = {}
                    )
                }
            }
        }
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(48L)
        }
        captureAllWindowsBitmap("${prefix}_inventory_${suffix}.png")
    }

    @Test
    fun captureWeaponsTab() = captureCategory(InventoryCategory.WEAPONS, "weapons")

    @Test
    fun captureAmmoTab() = captureCategory(InventoryCategory.AMMO, "ammo")

    @Test
    fun captureJokersTab() = captureCategory(InventoryCategory.JOKERS, "jokers")

    @Test
    fun captureMedicalTab() = captureCategory(InventoryCategory.MEDICAL_SUPPLIES, "medical")
}
