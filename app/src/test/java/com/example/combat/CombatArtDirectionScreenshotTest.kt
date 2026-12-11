package com.example.combat

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.combat.config.DefaultCombatConfigs
import com.example.combat.engine.CombatEngine
import com.example.combat.model.CombatPhase
import com.example.combat.model.EnemyVisualState
import com.example.ui.combat.CombatScreen
import com.example.ui.combat.CombatUiState
import com.example.ui.combat.CombatViewModel
import com.example.ui.theme.SunaDetectiveTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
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
class CombatArtDirectionScreenshotTest {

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
        get() = System.getenv("SUNA_CAPTURE_PREFIX") ?: "after"

    @Suppress("UNCHECKED_CAST")
    private fun setUiState(viewModel: CombatViewModel, state: CombatUiState) {
        val field = CombatViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        val flow = field.get(viewModel) as MutableStateFlow<CombatUiState>
        flow.value = state
    }

    private fun buildDeterministicCombatState(
        selectComboCards: Boolean,
        telegraphPhase: Boolean
    ): com.example.combat.model.CombatState {
        val cfg = DefaultCombatConfigs.create()
        var engine = CombatEngine(cfg, kotlin.random.Random(7L))
        var s = engine.state
        if (selectComboCards) {
            for (seed in 1L..50L) {
                val candidate = CombatEngine(cfg, kotlin.random.Random(seed))
                val pair = candidate.state.activeWeaponAmmo.hand
                    .groupBy { it.rank }.values.firstOrNull { it.size >= 2 }
                if (pair != null) {
                    engine = candidate
                    s = candidate.state
                    pair.take(2).forEach { card ->
                        s = engine.toggleCardSelection(card.id)
                    }
                    break
                }
            }
        }
        if (telegraphPhase) {
            s = s.copy(
                phase = CombatPhase.ENEMY_TELEGRAPH,
                enemy = s.enemy.copy(visualState = EnemyVisualState.TELEGRAPH)
            )
        }
        return s
    }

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
        println("SAVED_SCREENSHOT=${out.absolutePath} (${bitmap.width}x${bitmap.height})")
    }

    @Test
    fun captureCombatPlayerTurn() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = CombatViewModel(app)
        val combatState = buildDeterministicCombatState(selectComboCards = true, telegraphPhase = false)
        val previewTriggered = combatState.previewDamage?.triggeredJokers?.map { it.joker.id }?.toSet().orEmpty()
        setUiState(
            vm,
            CombatUiState(
                combat = combatState,
                isTitleMenuOpen = false,
                isExploring = false,
                highlightedJokerIds = previewTriggered
            )
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                CombatScreen(viewModel = vm)
            }
        }
        repeat(8) {
            composeRule.mainClock.advanceTimeBy(48L)
        }
        captureActivityBitmap("${prefix}_combat_player_turn.png")
    }

    @Test
    fun captureCombatParryTelegraph() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = CombatViewModel(app)
        val combatState = buildDeterministicCombatState(selectComboCards = false, telegraphPhase = true)
        setUiState(
            vm,
            CombatUiState(
                combat = combatState,
                parryProgress = 0.62f,
                isTitleMenuOpen = false,
                isExploring = false
            )
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SunaDetectiveTheme {
                CombatScreen(viewModel = vm)
            }
        }
        repeat(8) {
            composeRule.mainClock.advanceTimeBy(48L)
        }
        captureActivityBitmap("${prefix}_combat_parry_telegraph.png")
    }
}
