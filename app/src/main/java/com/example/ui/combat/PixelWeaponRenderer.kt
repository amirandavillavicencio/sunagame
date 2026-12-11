package com.example.ui.combat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.combat.model.WeaponId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * First-person 32-bit pixel-art weapon viewmodel (Pistola 9mm & Escopeta M870).
 * Animates subtle breathing sway, weapon holster/draw swap, muzzle flash, kickback recoil,
 * ejected shell casing, and defensive parry guard sweep.
 */
@Composable
fun PixelWeaponViewmodel(
    weaponId: WeaponId,
    recoilPulse: Long,
    swapPulse: Long,
    parryGuardPulse: Long,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "weapon_sway")
    val swayPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sway_phase"
    )

    val recoilAnim = remember { Animatable(0f) }
    val muzzleFlashAnim = remember { Animatable(0f) }
    val swapDropAnim = remember { Animatable(0f) }
    val parrySwingAnim = remember { Animatable(0f) }

    LaunchedEffect(recoilPulse) {
        if (recoilPulse > 0L) {
            muzzleFlashAnim.snapTo(1f)
            recoilAnim.snapTo(1f)
            muzzleFlashAnim.animateTo(0f, tween(durationMillis = 120, easing = FastOutSlowInEasing))
            recoilAnim.animateTo(0f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(swapPulse) {
        if (swapPulse > 0L) {
            swapDropAnim.snapTo(1f)
            swapDropAnim.animateTo(0f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
        }
    }

    LaunchedEffect(parryGuardPulse) {
        if (parryGuardPulse > 0L) {
            parrySwingAnim.snapTo(1f)
            parrySwingAnim.animateTo(0f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        }
    }

    Canvas(
        modifier = modifier.semantics {
            contentDescription = if (weaponId == WeaponId.PISTOL) {
                "Pistola 9mm en primera persona"
            } else {
                "Escopeta M870 en primera persona"
            }
        }
    ) {
        val gridW = 34f
        val gridH = 26f
        val px = minOf(size.width / gridW, size.height / gridH).coerceAtLeast(2f)
        val ox = size.width - gridW * px
        val oy = size.height - gridH * px

        val swayX = cos(swayPhase) * px * 0.6f
        val swayY = sin(swayPhase * 2f) * px * 0.5f

        val recoilFactor = if (weaponId == WeaponId.SHOTGUN) 1.5f else 1.0f
        val kickX = recoilAnim.value * px * 3.2f * recoilFactor
        val kickY = recoilAnim.value * px * 3.8f * recoilFactor
        val kickRot = recoilAnim.value * 14f * recoilFactor

        val swapY = swapDropAnim.value * size.height * 0.65f
        val parryShiftX = -parrySwingAnim.value * size.width * 0.42f
        val parryRot = -parrySwingAnim.value * 36f

        val pivot = Offset(size.width * 0.78f, size.height * 0.92f)

        withTransform({
            translate(
                left = swayX + kickX + parryShiftX,
                top = swayY + kickY + swapY
            )
            rotate(degrees = kickRot + parryRot, pivot = pivot)
        }) {
            if (muzzleFlashAnim.value > 0.05f) {
                val muzzleOrigin = if (weaponId == WeaponId.PISTOL) {
                    Offset(ox + 9f * px, oy + 7f * px)
                } else {
                    Offset(ox + 5f * px, oy + 6f * px)
                }
                drawPixelMuzzleFlash(
                    center = muzzleOrigin,
                    px = px,
                    intensity = muzzleFlashAnim.value,
                    isShotgun = weaponId == WeaponId.SHOTGUN
                )
            }

            if (weaponId == WeaponId.PISTOL) {
                drawPixelPistol(ox, oy, px)
            } else {
                drawPixelShotgun(ox, oy, px)
            }

            // Ejected shell casing during recoil
            if (recoilAnim.value > 0.12f) {
                val progress = 1f - recoilAnim.value
                val shellX = ox + (18f + progress * 11f) * px
                val shellY = oy + (7f - sin(progress * PI).toFloat() * 6f) * px
                val shellColor = if (weaponId == WeaponId.SHOTGUN) Color(0xFFB5222B) else Color(0xFFD9AE4E)
                drawRect(
                    color = shellColor,
                    topLeft = Offset(shellX, shellY),
                    size = Size(px * 2.2f, px * 1.1f)
                )
            }
        }
    }
}

private fun DrawScope.wpRect(
    ox: Float,
    oy: Float,
    px: Float,
    gx: Float,
    gy: Float,
    gw: Float,
    gh: Float,
    color: Color
) {
    drawRect(
        color = color,
        topLeft = Offset(ox + gx * px, oy + gy * px),
        size = Size(gw * px, gh * px)
    )
}

private fun DrawScope.drawPixelPistol(ox: Float, oy: Float, px: Float) {
    val outline = Color(0xFF0A0B0D)
    val slideDark = Color(0xFF282E33)
    val slideMid = Color(0xFF424B52)
    val slideLight = Color(0xFF6B7780)
    val grip = Color(0xFF2B221D)
    val glove = Color(0xFF1F2124)
    val cuff = Color(0xFF4F463B)

    // Detective gloved hand & sleeve cuff
    wpRect(ox, oy, px, 19f, 17f, 14f, 10f, outline)
    wpRect(ox, oy, px, 20f, 18f, 12f, 8f, cuff)
    wpRect(ox, oy, px, 16f, 14f, 8f, 10f, outline)
    wpRect(ox, oy, px, 17f, 15f, 6f, 8f, glove)

    // Grip & trigger guard
    wpRect(ox, oy, px, 16f, 12f, 6f, 9f, grip)
    wpRect(ox, oy, px, 12f, 12f, 5f, 3f, outline)

    // 9mm Steel Slide angled in first-person perspective
    wpRect(ox, oy, px, 8f, 6f, 15f, 7f, outline)
    wpRect(ox, oy, px, 9f, 7f, 13f, 5f, slideMid)
    wpRect(ox, oy, px, 9f, 7f, 13f, 2f, slideLight)
    wpRect(ox, oy, px, 9f, 10f, 13f, 2f, slideDark)

    // Front iron sight & muzzle bore
    wpRect(ox, oy, px, 10f, 5f, 2f, 1f, slideLight)
    wpRect(ox, oy, px, 20f, 5f, 2f, 1f, slideLight)
    wpRect(ox, oy, px, 8f, 8f, 2f, 2f, Color(0xFF050506))
}

private fun DrawScope.drawPixelShotgun(ox: Float, oy: Float, px: Float) {
    val outline = Color(0xFF090A0C)
    val barrelDark = Color(0xFF202529)
    val barrelMid = Color(0xFF3A4248)
    val barrelHighlight = Color(0xFF67747D)
    val wood = Color(0xFF5C3522)
    val woodDark = Color(0xFF3A1F14)
    val glove = Color(0xFF1C1E21)
    val cuff = Color(0xFF4F463B)

    // Heavy twin-tube barrel & receiver
    wpRect(ox, oy, px, 3f, 5f, 25f, 6f, outline)
    wpRect(ox, oy, px, 4f, 6f, 23f, 2f, barrelHighlight)
    wpRect(ox, oy, px, 4f, 8f, 23f, 2f, barrelMid)
    // Under-barrel magazine tube
    wpRect(ox, oy, px, 5f, 10f, 17f, 3f, outline)
    wpRect(ox, oy, px, 6f, 10f, 15f, 2f, barrelDark)

    // Ribbed wooden pump forend
    wpRect(ox, oy, px, 10f, 11f, 9f, 5f, outline)
    wpRect(ox, oy, px, 11f, 12f, 7f, 3f, wood)
    wpRect(ox, oy, px, 12f, 12f, 1f, 3f, woodDark)
    wpRect(ox, oy, px, 14f, 12f, 1f, 3f, woodDark)
    wpRect(ox, oy, px, 16f, 12f, 1f, 3f, woodDark)

    // Receiver body & wooden stock
    wpRect(ox, oy, px, 20f, 9f, 13f, 12f, outline)
    wpRect(ox, oy, px, 21f, 10f, 8f, 7f, barrelMid)
    wpRect(ox, oy, px, 23f, 11f, 3f, 2f, Color(0xFF141618)) // ejection port
    wpRect(ox, oy, px, 25f, 14f, 8f, 11f, woodDark)
    wpRect(ox, oy, px, 26f, 15f, 6f, 9f, wood)

    // Detective gloved support hand & trenchcoat cuff
    wpRect(ox, oy, px, 12f, 15f, 6f, 8f, glove)
    wpRect(ox, oy, px, 22f, 18f, 11f, 8f, cuff)
    // Front bead sight
    wpRect(ox, oy, px, 5f, 4f, 2f, 1f, Color(0xFFD99B38))
}

private fun DrawScope.drawPixelMuzzleFlash(
    center: Offset,
    px: Float,
    intensity: Float,
    isShotgun: Boolean
) {
    val scale = (if (isShotgun) 1.65f else 1.05f) * intensity
    val outer = Color(0xFFE67828).copy(alpha = 0.85f * intensity)
    val mid = Color(0xFFF5C953).copy(alpha = 0.92f * intensity)
    val core = Color(0xFFFFF8DC).copy(alpha = intensity)

    val rOuter = px * 6.5f * scale
    val rMid = px * 4.2f * scale
    val rCore = px * 2.3f * scale

    // Jagged pixel-art cross/star flash
    drawRect(outer, Offset(center.x - rOuter, center.y - rCore * 0.7f), Size(rOuter * 2f, rCore * 1.4f))
    drawRect(outer, Offset(center.x - rCore * 0.7f, center.y - rOuter), Size(rCore * 1.4f, rOuter * 2f))
    drawRect(mid, Offset(center.x - rMid, center.y - rMid), Size(rMid * 2f, rMid * 2f))
    drawRect(core, Offset(center.x - rCore, center.y - rCore), Size(rCore * 2f, rCore * 2f))
}
