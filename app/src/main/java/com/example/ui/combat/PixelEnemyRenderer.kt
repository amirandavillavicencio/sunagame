package com.example.ui.combat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.combat.model.EnemyArchetype
import com.example.combat.model.EnemyCombatState
import com.example.combat.model.EnemyVisualState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 32-bit dark pixel-art first-person horror enemy renderer.
 * Draws articulated multi-part pixel-grid sprites with Silent Hill / Resident Evil Gaiden mood:
 * idle breathing & uncanny head spasms, attack telegraph wind-up, first-person lunge,
 * hit flash & blood particle recoil, parry spark stagger, and defeat collapse.
 */
@Composable
fun PixelEnemyStage(
    enemy: EnemyCombatState,
    parryProgress: Float,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "enemy_idle_loop")
    val breathPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath_phase"
    )
    val twitchCycle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "twitch_cycle"
    )

    val lungeScale by animateFloatAsState(
        targetValue = when (enemy.visualState) {
            EnemyVisualState.ATTACKING -> 1.38f
            EnemyVisualState.TELEGRAPH -> 1.04f + parryProgress * 0.14f
            EnemyVisualState.APPROACHING -> 1.10f
            EnemyVisualState.PREPARING -> 1.04f
            EnemyVisualState.HIT_REACT -> 0.90f
            EnemyVisualState.PARRIED -> 0.86f
            EnemyVisualState.DEFEATED -> 0.78f
            EnemyVisualState.IDLE -> 1.0f
        },
        animationSpec = tween(
            durationMillis = if (enemy.visualState == EnemyVisualState.ATTACKING) 110 else 180,
            easing = FastOutSlowInEasing
        ),
        label = "enemy_lunge_scale"
    )

    val defeatDrop by animateFloatAsState(
        targetValue = if (enemy.visualState == EnemyVisualState.DEFEATED) 1f else 0f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "enemy_defeat_drop"
    )

    val hitRecoilX by animateFloatAsState(
        targetValue = when (enemy.visualState) {
            EnemyVisualState.HIT_REACT -> 14f
            EnemyVisualState.PARRIED -> -18f
            else -> 0f
        },
        animationSpec = tween(durationMillis = 120),
        label = "enemy_recoil_x"
    )

    Box(
        modifier = modifier.semantics {
            contentDescription = "${enemy.config.name}, salud ${enemy.currentHp} de ${enemy.config.maxHp}"
        }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val gridW = 48f
            val gridH = 54f
            val px = minOf(size.width / gridW, size.height / gridH).coerceAtLeast(2f)
            val spriteW = gridW * px
            val spriteH = gridH * px
            val originX = (size.width - spriteW) / 2f
            val originY = (size.height - spriteH) / 2f + px * 2f

            val breathY = sin(breathPhase) * px * 0.85f
            val idleSwayX = cos(breathPhase * 0.5f) * px * 0.6f

            // Silent Hill style erratic head spasm on brief intervals
            val headTwitchPx = when {
                enemy.visualState == EnemyVisualState.TELEGRAPH ->
                    sin(parryProgress * 42f) * px * 1.1f
                twitchCycle in 0.76f..0.82f -> px * 1.5f
                twitchCycle in 0.82f..0.85f -> -px * 1.2f
                else -> 0f
            }

            val telegraphShakeX = if (enemy.visualState == EnemyVisualState.TELEGRAPH) {
                sin(parryProgress * 65f) * px * (0.4f + parryProgress * 0.9f)
            } else 0f

            // Subtle chiaroscuro back-rim separating enemy silhouette from the obsidian corridor behind it
            val isTelegraph = enemy.visualState == EnemyVisualState.TELEGRAPH
            val rimCenter = Offset(size.width / 2f, originY + spriteH * 0.36f)
            val rimRadius = spriteW * 0.50f
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to if (isTelegraph) Color(0x2CC42E36) else Color(0x1ADFCDA8),
                    0.55f to if (isTelegraph) Color(0x0ED69A42) else Color(0x08A8B4AE),
                    1.0f to Color.Transparent,
                    center = rimCenter,
                    radius = rimRadius
                ),
                radius = rimRadius,
                center = rimCenter,
                alpha = (1f - defeatDrop * 0.8f)
            )

            // Deep grounded shadow beneath enemy feet
            val shadowAlpha = (1f - defeatDrop * 0.7f) * 0.88f
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xF0020304), Color.Transparent),
                    center = Offset(size.width / 2f, originY + spriteH * 0.94f),
                    radius = spriteW * 0.48f
                ),
                topLeft = Offset(size.width / 2f - spriteW * 0.46f, originY + spriteH * 0.86f),
                size = Size(spriteW * 0.92f, spriteH * 0.16f),
                alpha = shadowAlpha
            )

            val alpha = (1f - defeatDrop * 0.72f).coerceIn(0.18f, 1f)
            val pivot = Offset(size.width / 2f, originY + spriteH * 0.62f)
            val rotationDeg = when (enemy.visualState) {
                EnemyVisualState.HIT_REACT -> 7f
                EnemyVisualState.PARRIED -> -11f
                EnemyVisualState.DEFEATED -> 16f * defeatDrop
                else -> 0f
            }

            withTransform({
                translate(
                    left = idleSwayX + telegraphShakeX + hitRecoilX * (px * 0.16f),
                    top = breathY + defeatDrop * spriteH * 0.24f
                )
                scale(scaleX = lungeScale, scaleY = lungeScale, pivot = pivot)
                rotate(degrees = rotationDeg, pivot = pivot)
            }) {
                when (enemy.config.archetype) {
                    EnemyArchetype.NURSE -> drawPixelNurse(
                        originX = originX,
                        originY = originY,
                        px = px,
                        headTwitchPx = headTwitchPx,
                        visualState = enemy.visualState,
                        parryProgress = parryProgress,
                        alpha = alpha
                    )

                    EnemyArchetype.PATIENT -> drawPixelPatient(
                        originX = originX,
                        originY = originY,
                        px = px,
                        headTwitchPx = headTwitchPx,
                        visualState = enemy.visualState,
                        parryProgress = parryProgress,
                        alpha = alpha
                    )

                    EnemyArchetype.SURGEON -> drawPixelSurgeon(
                        originX = originX,
                        originY = originY,
                        px = px,
                        headTwitchPx = headTwitchPx,
                        visualState = enemy.visualState,
                        parryProgress = parryProgress,
                        alpha = alpha
                    )
                }

                // White/crimson retro hit flash silhouette overlay
                if (enemy.visualState == EnemyVisualState.HIT_REACT) {
                    drawHitParticles(originX, originY, px)
                }

                // Metallic parry spark burst
                if (enemy.visualState == EnemyVisualState.PARRIED) {
                    drawParrySparks(originX, originY, px)
                }

                // Telegraph crimson-amber weapon glint
                if (enemy.visualState == EnemyVisualState.TELEGRAPH) {
                    val inSweetSpot = parryProgress in enemy.config.parryWindowStart..enemy.config.parryWindowEnd
                    drawTelegraphGlint(
                        center = Offset(originX + 35f * px, originY + 13f * px),
                        px = px,
                        isSweetSpot = inSweetSpot,
                        progress = parryProgress
                    )
                }
            }

            // First-person diagonal slash marks across viewport on enemy impact
            if (enemy.visualState == EnemyVisualState.ATTACKING) {
                drawSlashMarks(size.width, size.height, px)
            }
        }
    }
}

private fun DrawScope.pRect(
    ox: Float,
    oy: Float,
    px: Float,
    gx: Float,
    gy: Float,
    gw: Float,
    gh: Float,
    color: Color,
    alpha: Float = 1f
) {
    drawRect(
        color = color.copy(alpha = color.alpha * alpha),
        topLeft = Offset(ox + gx * px, oy + gy * px),
        size = Size(gw * px, gh * px)
    )
}

/**
 * Archetype 1: Enfermera Sin Pulso (Silent Hill-inspired bandaged hospital nurse with rusted scalpel)
 */
private fun DrawScope.drawPixelNurse(
    originX: Float,
    originY: Float,
    px: Float,
    headTwitchPx: Float,
    visualState: EnemyVisualState,
    parryProgress: Float,
    alpha: Float
) {
    val hitFlash = visualState == EnemyVisualState.HIT_REACT
    val outline = Color(0xFF0C0A0C)
    val dressBase = if (hitFlash) Color(0xFFEDE2D8) else Color(0xFF8C8B7D)
    val dressShade = if (hitFlash) Color(0xFFD68D8D) else Color(0xFF56574C)
    val dressHighlight = if (hitFlash) Color(0xFFFFFFFF) else Color(0xFFB3B09E)
    val bandage = if (hitFlash) Color(0xFFFFFFFF) else Color(0xFFA89C89)
    val bandageDark = if (hitFlash) Color(0xFFD4A0A0) else Color(0xFF6B5E52)
    val blood = Color(0xFF7E151B)
    val bloodBright = Color(0xFFB5222B)
    val steel = Color(0xFFAAB4B8)
    val rust = Color(0xFF6E3524)

    val weaponLiftY = when (visualState) {
        EnemyVisualState.TELEGRAPH -> -5f - parryProgress * 4f
        EnemyVisualState.ATTACKING -> 7f
        EnemyVisualState.PARRIED -> -6f
        else -> 0f
    }

    // Legs & tattered hem
    pRect(originX, originY, px, 17f, 40f, 5f, 11f, outline, alpha)
    pRect(originX, originY, px, 26f, 40f, 5f, 11f, outline, alpha)
    pRect(originX, originY, px, 18f, 40f, 3f, 10f, bandageDark, alpha)
    pRect(originX, originY, px, 27f, 40f, 3f, 10f, bandageDark, alpha)
    pRect(originX, originY, px, 17f, 48f, 5f, 3f, Color(0xFF221F20), alpha)
    pRect(originX, originY, px, 26f, 48f, 5f, 3f, Color(0xFF221F20), alpha)

    // Hospital nurse uniform torso & skirt
    pRect(originX, originY, px, 13f, 17f, 22f, 25f, outline, alpha)
    pRect(originX, originY, px, 14f, 18f, 20f, 23f, dressBase, alpha)
    pRect(originX, originY, px, 14f, 18f, 5f, 23f, dressShade, alpha)
    pRect(originX, originY, px, 29f, 18f, 5f, 23f, dressShade, alpha)
    pRect(originX, originY, px, 20f, 19f, 7f, 18f, dressHighlight, alpha)

    // Waist belt & apron stains
    pRect(originX, originY, px, 14f, 28f, 20f, 2f, Color(0xFF393632), alpha)
    pRect(originX, originY, px, 18f, 22f, 4f, 5f, blood, alpha)
    pRect(originX, originY, px, 21f, 26f, 5f, 7f, blood, alpha)
    pRect(originX, originY, px, 22f, 33f, 3f, 5f, bloodBright, alpha)
    pRect(originX, originY, px, 15f, 35f, 4f, 4f, dressShade, alpha)

    // Left twitching arm
    pRect(originX, originY, px, 9f, 19f, 5f, 17f, outline, alpha)
    pRect(originX, originY, px, 10f, 20f, 3f, 14f, bandage, alpha)
    pRect(originX, originY, px, 10f, 27f, 3f, 5f, bandageDark, alpha)
    pRect(originX, originY, px, 10f, 33f, 3f, 3f, blood, alpha)

    // Right arm holding rusted surgical scalpel / bone-knife
    val armY = 18f + weaponLiftY
    pRect(originX, originY, px, 34f, armY, 6f, 15f, outline, alpha)
    pRect(originX, originY, px, 35f, armY + 1f, 4f, 12f, bandage, alpha)
    pRect(originX, originY, px, 35f, armY + 8f, 4f, 4f, blood, alpha)

    // Rusted scalpel blade
    val bladeY = armY - 9f
    pRect(originX, originY, px, 36f, bladeY, 3f, 11f, outline, alpha)
    pRect(originX, originY, px, 37f, bladeY + 1f, 1.5f, 9f, steel, alpha)
    pRect(originX, originY, px, 37f, bladeY + 2f, 1.5f, 3f, rust, alpha)
    pRect(originX, originY, px, 37f, bladeY + 1f, 1.5f, 2f, bloodBright, alpha)

    // Neck & bandaged twitching head
    val hx = originX + headTwitchPx
    pRect(hx, originY, px, 21f, 14f, 6f, 5f, bandageDark, alpha)
    pRect(hx, originY, px, 17f, 5f, 14f, 11f, outline, alpha)
    pRect(hx, originY, px, 18f, 6f, 12f, 9f, bandage, alpha)
    // Bandage wrap stripes
    pRect(hx, originY, px, 18f, 8f, 12f, 1f, bandageDark, alpha)
    pRect(hx, originY, px, 18f, 11f, 12f, 1f, bandageDark, alpha)
    pRect(hx, originY, px, 20f, 12f, 8f, 2f, blood, alpha)
    // Hollow dark sockets with faint eerie pinpoint glow during telegraph
    val eyeColor = if (visualState == EnemyVisualState.TELEGRAPH) Color(0xFFFF463D) else Color(0xFF1A0E10)
    pRect(hx, originY, px, 20f, 9f, 2f, 2f, eyeColor, alpha)
    pRect(hx, originY, px, 26f, 9f, 2f, 2f, eyeColor, alpha)

    // Vintage hospital nurse cap with tarnished red cross
    pRect(hx, originY, px, 18f, 1f, 12f, 5f, outline, alpha)
    pRect(hx, originY, px, 19f, 2f, 10f, 3f, dressHighlight, alpha)
    pRect(hx, originY, px, 23f, 2f, 2f, 3f, bloodBright, alpha)
    pRect(hx, originY, px, 22f, 3f, 4f, 1f, bloodBright, alpha)
}

/**
 * Archetype 2: Paciente de Contención (Hunched asylum patient in torn straitjacket & steel pipe)
 */
private fun DrawScope.drawPixelPatient(
    originX: Float,
    originY: Float,
    px: Float,
    headTwitchPx: Float,
    visualState: EnemyVisualState,
    parryProgress: Float,
    alpha: Float
) {
    val hitFlash = visualState == EnemyVisualState.HIT_REACT
    val outline = Color(0xFF0A0A0C)
    val jacket = if (hitFlash) Color(0xFFF4EDE4) else Color(0xFF9C9178)
    val jacketDark = if (hitFlash) Color(0xFFD6A096) else Color(0xFF615847)
    val leather = Color(0xFF3E291F)
    val buckle = Color(0xFF968E7A)
    val skin = if (hitFlash) Color(0xFFFFFFFF) else Color(0xFF8E9082)
    val blood = Color(0xFF8A161C)

    val chargeLift = when (visualState) {
        EnemyVisualState.TELEGRAPH -> -3f - parryProgress * 4f
        EnemyVisualState.ATTACKING -> 5f
        else -> 0f
    }

    // Heavy stance legs
    pRect(originX, originY, px, 14f, 39f, 7f, 12f, outline, alpha)
    pRect(originX, originY, px, 27f, 39f, 7f, 12f, outline, alpha)
    pRect(originX, originY, px, 15f, 40f, 5f, 10f, Color(0xFF3A3D3B), alpha)
    pRect(originX, originY, px, 28f, 40f, 5f, 10f, Color(0xFF3A3D3B), alpha)

    // Hunched broad straitjacket torso
    pRect(originX, originY, px, 10f, 15f + chargeLift * 0.4f, 28f, 26f, outline, alpha)
    pRect(originX, originY, px, 11f, 16f + chargeLift * 0.4f, 26f, 24f, jacket, alpha)
    pRect(originX, originY, px, 11f, 16f + chargeLift * 0.4f, 6f, 24f, jacketDark, alpha)
    pRect(originX, originY, px, 31f, 16f + chargeLift * 0.4f, 6f, 24f, jacketDark, alpha)

    // Restraint leather straps & metal buckles
    val ty = 16f + chargeLift * 0.4f
    pRect(originX, originY, px, 11f, ty + 5f, 26f, 3f, leather, alpha)
    pRect(originX, originY, px, 11f, ty + 14f, 26f, 3f, leather, alpha)
    pRect(originX, originY, px, 22f, ty + 5f, 4f, 3f, buckle, alpha)
    pRect(originX, originY, px, 22f, ty + 14f, 4f, 3f, buckle, alpha)
    // Torn sleeve hanging & blood smears
    pRect(originX, originY, px, 7f, ty + 6f, 4f, 19f, jacketDark, alpha)
    pRect(originX, originY, px, 15f, ty + 9f, 6f, 5f, blood, alpha)

    // Right broken-free arm swinging rusted hospital bed-rail
    val armY = ty + 2f + chargeLift
    pRect(originX, originY, px, 36f, armY, 6f, 14f, outline, alpha)
    pRect(originX, originY, px, 37f, armY + 1f, 4f, 12f, skin, alpha)
    pRect(originX, originY, px, 38f, armY - 10f, 3f, 14f, Color(0xFF6B5C50), alpha)
    pRect(originX, originY, px, 39f, armY - 10f, 1f, 12f, Color(0xFFB5A99D), alpha)

    // Hunched gaunt head with iron muzzle-strap
    val hx = originX + headTwitchPx
    val hy = 6f + chargeLift * 0.5f
    pRect(hx, originY, px, 17f, hy, 14f, 12f, outline, alpha)
    pRect(hx, originY, px, 18f, hy + 1f, 12f, 10f, skin, alpha)
    pRect(hx, originY, px, 18f, hy + 7f, 12f, 3f, leather, alpha)
    pRect(hx, originY, px, 21f, hy + 7f, 6f, 3f, Color(0xFF4F5557), alpha)
    val eyeColor = if (visualState == EnemyVisualState.TELEGRAPH) Color(0xFFFFB238) else Color(0xFF221314)
    pRect(hx, originY, px, 20f, hy + 4f, 3f, 2f, eyeColor, alpha)
    pRect(hx, originY, px, 26f, hy + 4f, 3f, 2f, eyeColor, alpha)
}

/**
 * Archetype 3: Cirujano del Sótano (Tall morgue surgeon with dark rubber apron, cracked goggles & bone-saw)
 */
private fun DrawScope.drawPixelSurgeon(
    originX: Float,
    originY: Float,
    px: Float,
    headTwitchPx: Float,
    visualState: EnemyVisualState,
    parryProgress: Float,
    alpha: Float
) {
    val hitFlash = visualState == EnemyVisualState.HIT_REACT
    val outline = Color(0xFF07080A)
    val coat = if (hitFlash) Color(0xFFE7EFF0) else Color(0xFF394A4A)
    val coatDark = if (hitFlash) Color(0xFFB4C5C7) else Color(0xFF212D2E)
    val apron = if (hitFlash) Color(0xFFD9B6B6) else Color(0xFF2A2120)
    val blood = Color(0xFF8C141B)
    val steel = Color(0xFFC2CFD4)
    val mask = if (hitFlash) Color(0xFFFFFFFF) else Color(0xFF8A968F)

    val sawLift = when (visualState) {
        EnemyVisualState.TELEGRAPH -> -6f - parryProgress * 5f
        EnemyVisualState.ATTACKING -> 8f
        EnemyVisualState.PARRIED -> -8f
        else -> 0f
    }

    // Boots & long surgeon coat
    pRect(originX, originY, px, 16f, 41f, 6f, 10f, outline, alpha)
    pRect(originX, originY, px, 26f, 41f, 6f, 10f, outline, alpha)
    pRect(originX, originY, px, 12f, 15f, 24f, 28f, outline, alpha)
    pRect(originX, originY, px, 13f, 16f, 22f, 26f, coat, alpha)
    pRect(originX, originY, px, 13f, 16f, 5f, 26f, coatDark, alpha)
    pRect(originX, originY, px, 30f, 16f, 5f, 26f, coatDark, alpha)

    // Heavy rubber butcher/morgue apron with arterial splatter
    pRect(originX, originY, px, 16f, 18f, 16f, 22f, apron, alpha)
    pRect(originX, originY, px, 18f, 21f, 6f, 8f, blood, alpha)
    pRect(originX, originY, px, 23f, 26f, 6f, 10f, blood, alpha)
    pRect(originX, originY, px, 20f, 31f, 3f, 6f, Color(0xFFBC2028), alpha)

    // Left gloved arm
    pRect(originX, originY, px, 8f, 17f, 5f, 18f, outline, alpha)
    pRect(originX, originY, px, 9f, 18f, 3f, 16f, coatDark, alpha)
    pRect(originX, originY, px, 9f, 30f, 3f, 4f, Color(0xFF5D2A24), alpha)

    // Right arm wielding jagged bone-saw
    val armY = 16f + sawLift
    pRect(originX, originY, px, 35f, armY, 6f, 15f, outline, alpha)
    pRect(originX, originY, px, 36f, armY + 1f, 4f, 13f, coat, alpha)
    // Bone-saw blade
    pRect(originX, originY, px, 36f, armY - 12f, 5f, 14f, outline, alpha)
    pRect(originX, originY, px, 37f, armY - 11f, 3f, 12f, steel, alpha)
    pRect(originX, originY, px, 37f, armY - 9f, 1f, 2f, outline, alpha)
    pRect(originX, originY, px, 37f, armY - 5f, 1f, 2f, outline, alpha)
    pRect(originX, originY, px, 37f, armY - 1f, 1f, 2f, outline, alpha)
    pRect(originX, originY, px, 38f, armY - 10f, 2f, 5f, blood, alpha)

    // Hooded head, surgical mask & cold reflective goggles
    val hx = originX + headTwitchPx
    pRect(hx, originY, px, 16f, 3f, 16f, 13f, outline, alpha)
    pRect(hx, originY, px, 17f, 4f, 14f, 11f, coatDark, alpha)
    pRect(hx, originY, px, 19f, 10f, 10f, 4f, mask, alpha)
    pRect(hx, originY, px, 22f, 11f, 4f, 2f, blood, alpha)
    // Surgical goggles
    val lensColor = if (visualState == EnemyVisualState.TELEGRAPH) Color(0xFFFF4A3D) else Color(0xFF7FA8A3)
    pRect(hx, originY, px, 18f, 6f, 5f, 4f, outline, alpha)
    pRect(hx, originY, px, 25f, 6f, 5f, 4f, outline, alpha)
    pRect(hx, originY, px, 19f, 7f, 3f, 2f, lensColor, alpha)
    pRect(hx, originY, px, 26f, 7f, 3f, 2f, lensColor, alpha)
}

private fun DrawScope.drawHitParticles(ox: Float, oy: Float, px: Float) {
    val offsets = listOf(
        14f to 16f, 21f to 12f, 29f to 18f, 34f to 24f,
        12f to 27f, 24f to 22f, 31f to 14f, 19f to 30f
    )
    offsets.forEachIndexed { idx, (gx, gy) ->
        val c = if (idx % 2 == 0) Color(0xFFD9262E) else Color(0xFFFFE5B8)
        drawRect(
            color = c,
            topLeft = Offset(ox + gx * px, oy + gy * px),
            size = Size(px * 2.2f, px * 2.2f)
        )
    }
}

private fun DrawScope.drawParrySparks(ox: Float, oy: Float, px: Float) {
    val cx = ox + 26f * px
    val cy = oy + 20f * px
    val rays = 8
    for (i in 0 until rays) {
        val angle = (i * 2.0 * PI / rays).toFloat()
        val dist = px * (5f + (i % 2) * 3.5f)
        val sx = cx + cos(angle) * dist
        val sy = cy + sin(angle) * dist
        drawLine(
            color = if (i % 2 == 0) Color(0xFFFFF6D6) else Color(0xFFF3C35D),
            start = Offset(cx, cy),
            end = Offset(sx, sy),
            strokeWidth = px * 0.9f
        )
    }
}

private fun DrawScope.drawTelegraphGlint(
    center: Offset,
    px: Float,
    isSweetSpot: Boolean,
    progress: Float
) {
    val color = if (isSweetSpot) Color(0xFFE8BC6A) else Color(0xFFD63B42)
    val core = if (isSweetSpot) Color(0xFFF5EFE0) else Color(0xFFFFB8B8)
    val arm = px * (if (isSweetSpot) 3.4f else 2.2f) * (0.75f + progress * 0.35f)
    val thick = (px * 0.65f).coerceAtLeast(1.5f)
    drawRect(
        color = color,
        topLeft = Offset(center.x - arm, center.y - thick / 2f),
        size = Size(arm * 2f, thick)
    )
    drawRect(
        color = color,
        topLeft = Offset(center.x - thick / 2f, center.y - arm),
        size = Size(thick, arm * 2f)
    )
    drawRect(
        color = core,
        topLeft = Offset(center.x - thick, center.y - thick),
        size = Size(thick * 2f, thick * 2f)
    )
}

private fun DrawScope.drawSlashMarks(w: Float, h: Float, px: Float) {
    val stroke = (px * 1.4f).coerceIn(4f, 12f)
    drawLine(
        color = Color(0xFFE02B34),
        start = Offset(w * 0.25f, h * 0.18f),
        end = Offset(w * 0.78f, h * 0.74f),
        strokeWidth = stroke
    )
    drawLine(
        color = Color(0xFFFFB5B5),
        start = Offset(w * 0.30f, h * 0.14f),
        end = Offset(w * 0.74f, h * 0.66f),
        strokeWidth = stroke * 0.5f
    )
}
