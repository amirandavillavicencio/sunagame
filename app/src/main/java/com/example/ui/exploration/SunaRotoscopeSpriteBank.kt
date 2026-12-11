package com.example.ui.exploration

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.exploration.model.Direction8
import com.example.exploration.model.MovementAnimMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Frame-by-frame rotoscoped pixel-art sprite bank for Suna Detective (44x44 logical pixels).
 *
 * Inspired by Another World (1991) and Prince of Persia (1989):
 * - Every locomotion phase (IDLE, START_WALK, WALK, STOP_WALK, TURN) uses discrete
 *   hand-authored biomechanical poses with crouched knees, forward torso lean, grounded
 *   footfalls, explicit weight drops, trailing trenchcoat hem physics, defensive arm bracing,
 *   and articulated low-held feline tail follow-through.
 * - Preserves Suna's original feline detective identity and weathered trenchcoat palette.
 * - Pre-bakes crisp nearest-neighbor ImageBitmap frames cached in memory so gameplay runs
 *   at a locked 60 FPS independently of the sprite's artistic frame cadence.
 */
object SunaRotoscopeSpriteBank {

    const val SPRITE_PX = 44

    // Suna's original detective trenchcoat & feline fur palette (calibrated for chiaroscuro lighting)
    private const val INK = 0xFF0D0B0B.toInt()
    private const val SHADOW_DARK = 0xCC020304.toInt()
    private const val SHADOW_SOFT = 0x7A020304.toInt()

    private const val BOOT_SOLE = 0xFF0E0D0D.toInt()
    private const val BOOT_TOP = 0xFF2F2926.toInt()
    private const val TROUSER_DARK = 0xFF1D1A19.toInt()
    private const val TROUSER_KNEE = 0xFF39332F.toInt()

    private const val COAT_INNER = 0xFF1A1512.toInt()
    private const val COAT_DARK = 0xFF2D241E.toInt()
    private const val COAT_MID = 0xFF5A4B3E.toInt()
    private const val COAT_LIGHT = 0xFF7D6956.toInt()
    private const val COAT_COLLAR = 0xFF98826B.toInt()
    private const val COAT_BELT = 0xFF221B17.toInt()
    private const val COAT_BUCKLE = 0xFFA6854F.toInt()

    private const val FUR_DARK = 0xFF191514.toInt()
    private const val FUR_MID = 0xFF2E2725.toInt()
    private const val FUR_RIM = 0xFF473E3A.toInt()
    private const val EAR_INNER = 0xFF634E44.toInt()
    private const val MUZZLE_LIGHT = 0xFFD9C1A3.toInt()
    private const val MUZZLE_SHADE = 0xFFA58D73.toInt()
    private const val EYE_GLINT = 0xFFD9B262.toInt()

    private const val TAIL_DARK = 0xFF1C1716.toInt()
    private const val TAIL_RIDGE = 0xFF3A312D.toInt()
    private const val TAIL_TIP = 0xFF837361.toInt()

    private const val GLOVE_DARK = 0xFF1B1817.toInt()
    private const val LAMP_METAL = 0xFF3D4447.toInt()
    private const val LAMP_BEZEL = 0xFF6F787A.toInt()
    private const val LAMP_LENS_ON = 0xFFF7E4B2.toInt()
    private const val LAMP_LENS_HALO = 0x88E8C884.toInt()
    private const val LAMP_LENS_OFF = 0xFF25292B.toInt()

    /**
     * Discrete rotoscoped biomechanical keyframe in Suna's body-local coordinate space:
     * +fwd = forward in facing direction, +right = Suna's right side, +up = vertical lift above floor.
     */
    data class SunaPose(
        val hipDropPx: Float,          // >0 sinks pelvis deeper into crouched stance (weight absorption)
        val torsoLeanFwd: Float,       // forward hunch/lean of upper spine
        val torsoTwistRad: Float,      // upper-body yaw relative to facing (used on TURN & stride counter-rotation)
        val headTwistRad: Float,       // independent head/ear lead twist (Another World / PoP style)
        val earPinBack: Float,         // 0 = guarded alert, +1 = pinned back in fear/fatigue
        val leftFootFwd: Float,
        val leftFootSide: Float,
        val leftFootLift: Float,
        val leftKneeFwd: Float,        // explicit flexed knee bend
        val rightFootFwd: Float,
        val rightFootSide: Float,
        val rightFootLift: Float,
        val rightKneeFwd: Float,
        val coatLagFwd: Float,         // <0 trails behind stride, >0 swings forward on sudden STOP_WALK!
        val coatFlare: Float,          // hem flare during weight drop or pivot
        val leftArmFwd: Float,         // defensive left arm braced near chest or counter-balancing
        val leftArmOut: Float,
        val rightArmFwd: Float,        // flashlight arm extension
        val rightArmDrop: Float,       // arm height drop (lowers further when flashlight is OFF)
        val tailSwaySide: Float,       // lateral tail curve (-left, +right) with 1-2 frame secondary lag
        val tailTipWhip: Float,        // extra tip curl/whip follow-through
        val tailHeight: Float          // low defensive tail height (-1 tucked low, 0 neutral cautious)
    )

    // --- 6-FRAME CAUTIOUS EXHAUSTED IDLE (slow guarded breathing + subtle feline vigilance) ---
    private val idlePoses = listOf(
        SunaPose(
            hipDropPx = 1.0f, torsoLeanFwd = 2.0f, torsoTwistRad = 0.0f, headTwistRad = 0.0f, earPinBack = 0.35f,
            leftFootFwd = 0.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.0f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.4f,
            coatLagFwd = -0.3f, coatFlare = 0.2f, leftArmFwd = 1.4f, leftArmOut = -3.4f,
            rightArmFwd = 3.2f, rightArmDrop = 0.0f, tailSwaySide = -1.4f, tailTipWhip = -0.6f, tailHeight = -0.5f
        ),
        SunaPose(
            hipDropPx = 0.4f, torsoLeanFwd = 1.8f, torsoTwistRad = 0.03f, headTwistRad = 0.06f, earPinBack = 0.22f,
            leftFootFwd = 0.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 1.8f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.3f,
            coatLagFwd = -0.2f, coatFlare = 0.0f, leftArmFwd = 1.6f, leftArmOut = -3.3f,
            rightArmFwd = 3.4f, rightArmDrop = -0.3f, tailSwaySide = -0.8f, tailTipWhip = -0.2f, tailHeight = -0.3f
        ),
        SunaPose(
            hipDropPx = 0.6f, torsoLeanFwd = 2.1f, torsoTwistRad = 0.05f, headTwistRad = 0.24f, earPinBack = 0.15f,
            leftFootFwd = 0.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 1.9f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.3f,
            coatLagFwd = -0.2f, coatFlare = 0.1f, leftArmFwd = 1.8f, leftArmOut = -3.2f,
            rightArmFwd = 3.5f, rightArmDrop = -0.2f, tailSwaySide = 0.2f, tailTipWhip = 0.8f, tailHeight = -0.35f
        ),
        SunaPose(
            hipDropPx = 1.6f, torsoLeanFwd = 2.5f, torsoTwistRad = 0.0f, headTwistRad = 0.02f, earPinBack = 0.50f,
            leftFootFwd = 0.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.3f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.6f,
            coatLagFwd = -0.5f, coatFlare = 0.5f, leftArmFwd = 1.1f, leftArmOut = -3.5f,
            rightArmFwd = 2.9f, rightArmDrop = 0.5f, tailSwaySide = 1.0f, tailTipWhip = 0.5f, tailHeight = -0.65f
        ),
        SunaPose(
            hipDropPx = 1.3f, torsoLeanFwd = 2.3f, torsoTwistRad = -0.04f, headTwistRad = -0.22f, earPinBack = 0.42f,
            leftFootFwd = 0.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.1f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.5f,
            coatLagFwd = -0.4f, coatFlare = 0.3f, leftArmFwd = 1.2f, leftArmOut = -3.5f,
            rightArmFwd = 3.0f, rightArmDrop = 0.3f, tailSwaySide = 0.3f, tailTipWhip = -0.9f, tailHeight = -0.6f
        ),
        SunaPose(
            hipDropPx = 1.1f, torsoLeanFwd = 2.1f, torsoTwistRad = -0.02f, headTwistRad = -0.05f, earPinBack = 0.38f,
            leftFootFwd = 0.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.0f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.4f,
            coatLagFwd = -0.3f, coatFlare = 0.2f, leftArmFwd = 1.3f, leftArmOut = -3.4f,
            rightArmFwd = 3.1f, rightArmDrop = 0.1f, tailSwaySide = -0.9f, tailTipWhip = -0.7f, tailHeight = -0.55f
        )
    )

    // --- 4-FRAME START_WALK (Prince of Persia anticipation -> cautious lift -> reach -> weighted plant) ---
    private val startWalkPoses = listOf(
        // 0: Anticipation crouch — bends knees deeper, leans forward cautiously before lifting foot
        SunaPose(
            hipDropPx = 2.2f, torsoLeanFwd = 3.0f, torsoTwistRad = -0.06f, headTwistRad = 0.0f, earPinBack = 0.45f,
            leftFootFwd = 0.6f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.4f,
            rightFootFwd = -1.2f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.8f,
            coatLagFwd = -0.7f, coatFlare = 0.4f, leftArmFwd = 0.9f, leftArmOut = -3.6f,
            rightArmFwd = 3.4f, rightArmDrop = 0.3f, tailSwaySide = -0.6f, tailTipWhip = -0.4f, tailHeight = -0.8f
        ),
        // 1: Lead foot lifts cautiously while right leg anchors weight
        SunaPose(
            hipDropPx = 1.4f, torsoLeanFwd = 3.4f, torsoTwistRad = 0.04f, headTwistRad = 0.02f, earPinBack = 0.38f,
            leftFootFwd = 2.0f, leftFootSide = -2.3f, leftFootLift = 2.4f, leftKneeFwd = 3.4f,
            rightFootFwd = -1.6f, rightFootSide = 2.3f, rightFootLift = 0f, rightKneeFwd = 1.2f,
            coatLagFwd = -1.6f, coatFlare = 0.5f, leftArmFwd = 0.3f, leftArmOut = -3.9f,
            rightArmFwd = 3.8f, rightArmDrop = 0.0f, tailSwaySide = 0.8f, tailTipWhip = -0.3f, tailHeight = -0.7f
        ),
        // 2: Probing forward reach — front boot hovers to test dark tile
        SunaPose(
            hipDropPx = 1.0f, torsoLeanFwd = 3.6f, torsoTwistRad = 0.10f, headTwistRad = -0.02f, earPinBack = 0.32f,
            leftFootFwd = 4.2f, leftFootSide = -2.2f, leftFootLift = 1.3f, leftKneeFwd = 3.9f,
            rightFootFwd = -2.8f, rightFootSide = 2.3f, rightFootLift = 0.4f, rightKneeFwd = 0.5f,
            coatLagFwd = -2.3f, coatFlare = 0.7f, leftArmFwd = -0.3f, leftArmOut = -4.1f,
            rightArmFwd = 4.1f, rightArmDrop = -0.1f, tailSwaySide = 1.7f, tailTipWhip = 0.7f, tailHeight = -0.55f
        ),
        // 3: First weighted heel-strike — pelvis absorbs impact, coat trails
        SunaPose(
            hipDropPx = 2.5f, torsoLeanFwd = 3.3f, torsoTwistRad = 0.08f, headTwistRad = 0.0f, earPinBack = 0.42f,
            leftFootFwd = 3.6f, leftFootSide = -2.2f, leftFootLift = 0f, leftKneeFwd = 3.5f,
            rightFootFwd = -3.4f, rightFootSide = 2.2f, rightFootLift = 1.2f, rightKneeFwd = 0.2f,
            coatLagFwd = -2.6f, coatFlare = 1.0f, leftArmFwd = 0.2f, leftArmOut = -3.8f,
            rightArmFwd = 3.7f, rightArmDrop = 0.4f, tailSwaySide = 2.1f, tailTipWhip = 1.3f, tailHeight = -0.75f
        )
    )

    // --- 8-FRAME ROTOSCOPED CAUTIOUS WALK (Contact / Down / Passing / High x2) ---
    private val walkPoses = listOf(
        // 0: LEFT CONTACT (heel strikes ahead, right pushes off behind)
        SunaPose(
            hipDropPx = 1.3f, torsoLeanFwd = 3.2f, torsoTwistRad = 0.12f, headTwistRad = -0.04f, earPinBack = 0.36f,
            leftFootFwd = 4.4f, leftFootSide = -2.2f, leftFootLift = 0f, leftKneeFwd = 3.6f,
            rightFootFwd = -3.8f, rightFootSide = 2.2f, rightFootLift = 0.9f, rightKneeFwd = -0.4f,
            coatLagFwd = -2.2f, coatFlare = 0.8f, leftArmFwd = -0.4f, leftArmOut = -3.9f,
            rightArmFwd = 4.0f, rightArmDrop = 0.1f, tailSwaySide = 1.9f, tailTipWhip = 1.1f, tailHeight = -0.6f
        ),
        // 1: LEFT DOWN (deepest crouch absorbing weight onto planted left sole, tired dip)
        SunaPose(
            hipDropPx = 2.8f, torsoLeanFwd = 3.5f, torsoTwistRad = 0.07f, headTwistRad = -0.02f, earPinBack = 0.48f,
            leftFootFwd = 2.0f, leftFootSide = -2.2f, leftFootLift = 0f, leftKneeFwd = 3.4f,
            rightFootFwd = -2.6f, rightFootSide = 2.3f, rightFootLift = 2.3f, rightKneeFwd = 0.4f,
            coatLagFwd = -2.8f, coatFlare = 1.2f, leftArmFwd = 0.4f, leftArmOut = -3.7f,
            rightArmFwd = 3.5f, rightArmDrop = 0.5f, tailSwaySide = 2.2f, tailTipWhip = 1.5f, tailHeight = -0.8f
        ),
        // 2: LEFT PASSING (body transfers over grounded left foot, right knee lifts past)
        SunaPose(
            hipDropPx = 0.7f, torsoLeanFwd = 2.9f, torsoTwistRad = -0.02f, headTwistRad = 0.02f, earPinBack = 0.32f,
            leftFootFwd = -0.4f, leftFootSide = -2.2f, leftFootLift = 0f, leftKneeFwd = 1.8f,
            rightFootFwd = 0.8f, rightFootSide = 2.2f, rightFootLift = 2.9f, rightKneeFwd = 2.9f,
            coatLagFwd = -1.7f, coatFlare = 0.5f, leftArmFwd = 1.5f, leftArmOut = -3.4f,
            rightArmFwd = 3.3f, rightArmDrop = -0.1f, tailSwaySide = 0.4f, tailTipWhip = 1.2f, tailHeight = -0.5f
        ),
        // 3: LEFT HIGH / RIGHT PROBE (left heel pushes off, right foot probes forward cautiously)
        SunaPose(
            hipDropPx = 0.5f, torsoLeanFwd = 3.3f, torsoTwistRad = -0.09f, headTwistRad = 0.04f, earPinBack = 0.30f,
            leftFootFwd = -2.7f, leftFootSide = -2.2f, leftFootLift = 0.6f, leftKneeFwd = 0.2f,
            rightFootFwd = 3.7f, rightFootSide = 2.2f, rightFootLift = 1.6f, rightKneeFwd = 3.7f,
            coatLagFwd = -1.9f, coatFlare = 0.6f, leftArmFwd = 2.2f, leftArmOut = -3.3f,
            rightArmFwd = 3.6f, rightArmDrop = -0.2f, tailSwaySide = -1.1f, tailTipWhip = -0.2f, tailHeight = -0.45f
        ),
        // 4: RIGHT CONTACT (right heel strikes firmly ahead, left pushes off behind)
        SunaPose(
            hipDropPx = 1.3f, torsoLeanFwd = 3.2f, torsoTwistRad = -0.12f, headTwistRad = 0.04f, earPinBack = 0.36f,
            leftFootFwd = -3.8f, leftFootSide = -2.2f, leftFootLift = 0.9f, leftKneeFwd = -0.4f,
            rightFootFwd = 4.4f, rightFootSide = 2.2f, rightFootLift = 0f, rightKneeFwd = 3.6f,
            coatLagFwd = -2.2f, coatFlare = 0.8f, leftArmFwd = 2.4f, leftArmOut = -3.4f,
            rightArmFwd = 3.1f, rightArmDrop = 0.1f, tailSwaySide = -1.9f, tailTipWhip = -1.1f, tailHeight = -0.6f
        ),
        // 5: RIGHT DOWN (deepest crouch absorbing weight onto planted right sole)
        SunaPose(
            hipDropPx = 2.8f, torsoLeanFwd = 3.5f, torsoTwistRad = -0.07f, headTwistRad = 0.02f, earPinBack = 0.48f,
            leftFootFwd = -2.6f, leftFootSide = -2.3f, leftFootLift = 2.3f, leftKneeFwd = 0.4f,
            rightFootFwd = 2.0f, rightFootSide = 2.2f, rightFootLift = 0f, rightKneeFwd = 3.4f,
            coatLagFwd = -2.8f, coatFlare = 1.2f, leftArmFwd = 1.6f, leftArmOut = -3.5f,
            rightArmFwd = 3.4f, rightArmDrop = 0.5f, tailSwaySide = -2.2f, tailTipWhip = -1.5f, tailHeight = -0.8f
        ),
        // 6: RIGHT PASSING (body transfers over grounded right foot, left knee lifts past)
        SunaPose(
            hipDropPx = 0.7f, torsoLeanFwd = 2.9f, torsoTwistRad = 0.02f, headTwistRad = -0.02f, earPinBack = 0.32f,
            leftFootFwd = 0.8f, leftFootSide = -2.2f, leftFootLift = 2.9f, leftKneeFwd = 2.9f,
            rightFootFwd = -0.4f, rightFootSide = 2.2f, rightFootLift = 0f, rightKneeFwd = 1.8f,
            coatLagFwd = -1.7f, coatFlare = 0.5f, leftArmFwd = 0.6f, leftArmOut = -3.7f,
            rightArmFwd = 3.7f, rightArmDrop = -0.1f, tailSwaySide = -0.4f, tailTipWhip = -1.2f, tailHeight = -0.5f
        ),
        // 7: RIGHT HIGH / LEFT PROBE (right heel pushes off, left foot probes forward cautiously)
        SunaPose(
            hipDropPx = 0.5f, torsoLeanFwd = 3.3f, torsoTwistRad = 0.09f, headTwistRad = -0.04f, earPinBack = 0.30f,
            leftFootFwd = 3.7f, leftFootSide = -2.2f, leftFootLift = 1.6f, leftKneeFwd = 3.7f,
            rightFootFwd = -2.7f, rightFootSide = 2.2f, rightFootLift = 0.6f, rightKneeFwd = 0.2f,
            coatLagFwd = -1.9f, coatFlare = 0.6f, leftArmFwd = -0.1f, leftArmOut = -3.9f,
            rightArmFwd = 3.9f, rightArmDrop = -0.2f, tailSwaySide = 1.1f, tailTipWhip = 0.2f, tailHeight = -0.45f
        )
    )

    // --- 4-FRAME STOP_WALK (Braking step -> knee compression + coat swing forward -> gather -> settle) ---
    private val stopWalkPoses = listOf(
        // 0: Braking front plant — torso leans with inertia, coat hem swings FORWARD past legs!
        SunaPose(
            hipDropPx = 1.9f, torsoLeanFwd = 3.8f, torsoTwistRad = 0.05f, headTwistRad = 0.0f, earPinBack = 0.45f,
            leftFootFwd = 3.5f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 3.6f,
            rightFootFwd = -2.4f, rightFootSide = 2.4f, rightFootLift = 0.9f, rightKneeFwd = 0.6f,
            coatLagFwd = 1.6f, coatFlare = 1.2f, leftArmFwd = 2.2f, leftArmOut = -3.8f,
            rightArmFwd = 3.8f, rightArmDrop = 0.4f, tailSwaySide = 1.5f, tailTipWhip = 1.8f, tailHeight = -0.7f
        ),
        // 1: Knee compression & trailing foot drag
        SunaPose(
            hipDropPx = 2.5f, torsoLeanFwd = 2.9f, torsoTwistRad = -0.03f, headTwistRad = 0.04f, earPinBack = 0.52f,
            leftFootFwd = 2.1f, leftFootSide = -2.5f, leftFootLift = 0f, leftKneeFwd = 2.9f,
            rightFootFwd = -1.3f, rightFootSide = 2.5f, rightFootLift = 1.0f, rightKneeFwd = 1.3f,
            coatLagFwd = 1.1f, coatFlare = 0.9f, leftArmFwd = 1.8f, leftArmOut = -3.6f,
            rightArmFwd = 3.3f, rightArmDrop = 0.5f, tailSwaySide = 0.4f, tailTipWhip = 1.1f, tailHeight = -0.85f
        ),
        // 2: Rear foot plants securely, torso pulls back into cautious balance, coat rebounds
        SunaPose(
            hipDropPx = 1.4f, torsoLeanFwd = 2.1f, torsoTwistRad = 0.0f, headTwistRad = -0.06f, earPinBack = 0.36f,
            leftFootFwd = 1.1f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.1f,
            rightFootFwd = -0.9f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.5f,
            coatLagFwd = -0.7f, coatFlare = 0.4f, leftArmFwd = 1.5f, leftArmOut = -3.4f,
            rightArmFwd = 3.1f, rightArmDrop = 0.1f, tailSwaySide = -0.9f, tailTipWhip = -0.5f, tailHeight = -0.6f
        ),
        // 3: Quiet exhale settle back into crouched guard
        SunaPose(
            hipDropPx = 1.0f, torsoLeanFwd = 2.0f, torsoTwistRad = 0.0f, headTwistRad = 0.0f, earPinBack = 0.35f,
            leftFootFwd = 0.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.0f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.4f,
            coatLagFwd = -0.3f, coatFlare = 0.2f, leftArmFwd = 1.4f, leftArmOut = -3.4f,
            rightArmFwd = 3.2f, rightArmDrop = 0.0f, tailSwaySide = -1.2f, tailTipWhip = -0.6f, tailHeight = -0.5f
        )
    )

    // --- 4-FRAME ROTOSCOPED PIVOT TURN (Head/Ear lead -> Torso twist & pivot -> Step-around -> Settle) ---
    private val turnPoses = listOf(
        // 0: Head & ears snap toward new facing while torso & boots still lag behind
        SunaPose(
            hipDropPx = 1.8f, torsoLeanFwd = 2.4f, torsoTwistRad = -0.78f, headTwistRad = 0.58f, earPinBack = 0.20f,
            leftFootFwd = 0.6f, leftFootSide = -2.6f, leftFootLift = 0f, leftKneeFwd = 2.2f,
            rightFootFwd = -1.4f, rightFootSide = 2.4f, rightFootLift = 0.4f, rightKneeFwd = 1.4f,
            coatLagFwd = -1.2f, coatFlare = 1.0f, leftArmFwd = 0.8f, leftArmOut = -4.0f,
            rightArmFwd = 2.6f, rightArmDrop = 0.2f, tailSwaySide = -2.8f, tailTipWhip = -2.4f, tailHeight = -0.5f
        ),
        // 1: Torso twists halfway on ball of stance foot; coat flares outward with centrifugal lag
        SunaPose(
            hipDropPx = 2.3f, torsoLeanFwd = 2.8f, torsoTwistRad = -0.38f, headTwistRad = 0.28f, earPinBack = 0.28f,
            leftFootFwd = 1.8f, leftFootSide = -2.9f, leftFootLift = 2.2f, leftKneeFwd = 3.1f,
            rightFootFwd = -0.8f, rightFootSide = 2.1f, rightFootLift = 0f, rightKneeFwd = 1.9f,
            coatLagFwd = -1.9f, coatFlare = 1.6f, leftArmFwd = 0.2f, leftArmOut = -4.3f,
            rightArmFwd = 3.4f, rightArmDrop = 0.1f, tailSwaySide = -3.4f, tailTipWhip = -3.0f, tailHeight = -0.45f
        ),
        // 2: Step-around boot plants in new direction; tail whips in wide trailing arc
        SunaPose(
            hipDropPx = 1.9f, torsoLeanFwd = 3.1f, torsoTwistRad = -0.08f, headTwistRad = 0.04f, earPinBack = 0.34f,
            leftFootFwd = 2.8f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.9f,
            rightFootFwd = -2.1f, rightFootSide = 2.6f, rightFootLift = 1.2f, rightKneeFwd = 1.0f,
            coatLagFwd = -1.4f, coatFlare = 1.1f, leftArmFwd = 1.1f, leftArmOut = -3.7f,
            rightArmFwd = 3.8f, rightArmDrop = 0.2f, tailSwaySide = -2.2f, tailTipWhip = -2.2f, tailHeight = -0.6f
        ),
        // 3: Grounded settled stance facing new direction
        SunaPose(
            hipDropPx = 1.2f, torsoLeanFwd = 2.4f, torsoTwistRad = 0.0f, headTwistRad = 0.0f, earPinBack = 0.36f,
            leftFootFwd = 1.2f, leftFootSide = -2.4f, leftFootLift = 0f, leftKneeFwd = 2.2f,
            rightFootFwd = -1.0f, rightFootSide = 2.4f, rightFootLift = 0f, rightKneeFwd = 1.4f,
            coatLagFwd = -0.5f, coatFlare = 0.4f, leftArmFwd = 1.4f, leftArmOut = -3.4f,
            rightArmFwd = 3.3f, rightArmDrop = 0.0f, tailSwaySide = -0.8f, tailTipWhip = -1.0f, tailHeight = -0.55f
        )
    )

    private data class CacheKey(
        val mode: MovementAnimMode,
        val direction: Direction8,
        val frameIndex: Int,
        val flashlightOn: Boolean,
        val turnSign: Int // -1, 0, +1 for turn chirality
    )

    private val spriteCache = HashMap<CacheKey, ImageBitmap>(256)

    fun frameCountFor(mode: MovementAnimMode): Int = when (mode) {
        MovementAnimMode.IDLE -> idlePoses.size
        MovementAnimMode.START_WALK -> startWalkPoses.size
        MovementAnimMode.WALK -> walkPoses.size
        MovementAnimMode.STOP_WALK -> stopWalkPoses.size
        MovementAnimMode.TURN -> turnPoses.size
    }

    fun getSprite(
        mode: MovementAnimMode,
        direction: Direction8,
        frameIndex: Int,
        flashlightOn: Boolean,
        previousDirection: Direction8 = direction
    ): ImageBitmap {
        val poses = posesFor(mode)
        val safeIdx = frameIndex.coerceIn(0, poses.lastIndex)
        val turnSign = if (mode == MovementAnimMode.TURN) {
            computeTurnSign(previousDirection, direction)
        } else {
            0
        }
        val key = CacheKey(mode, direction, safeIdx, flashlightOn, turnSign)
        return spriteCache.getOrPut(key) {
            bakeSpriteFrame(
                pose = poses[safeIdx],
                direction = direction,
                flashlightOn = flashlightOn,
                turnSign = turnSign
            )
        }
    }

    private fun posesFor(mode: MovementAnimMode): List<SunaPose> = when (mode) {
        MovementAnimMode.IDLE -> idlePoses
        MovementAnimMode.START_WALK -> startWalkPoses
        MovementAnimMode.WALK -> walkPoses
        MovementAnimMode.STOP_WALK -> stopWalkPoses
        MovementAnimMode.TURN -> turnPoses
    }

    private fun computeTurnSign(from: Direction8, to: Direction8): Int {
        val a0 = atan2(from.unitY, from.unitX)
        val a1 = atan2(to.unitY, to.unitX)
        var diff = a1 - a0
        while (diff > PI) diff -= (2.0 * PI).toFloat()
        while (diff < -PI) diff += (2.0 * PI).toFloat()
        return if (diff >= 0f) 1 else -1
    }

    /**
     * Renders one discrete 44x44 crisp pixel-art frame of Suna Detective using an integer
     * pixel rasterizer with proper 3/4 top-down depth sorting (back-to-front per viewing angle)
     * and crisp 1px rotoscoped dark ink outlining around the character silhouette.
     */
    private fun bakeSpriteFrame(
        pose: SunaPose,
        direction: Direction8,
        flashlightOn: Boolean,
        turnSign: Int
    ): ImageBitmap {
        val pixels = IntArray(SPRITE_PX * SPRITE_PX)
        val bodyMask = BooleanArray(SPRITE_PX * SPRITE_PX)

        // Character anchor on ground plane inside the 44x44 pixel canvas:
        // Feet plant firmly around y = 34..36 so Suna's hunched head, ears, coat, and tail have room above & behind.
        val groundX = 22f
        val groundY = 34f

        val baseYaw = atan2(direction.unitY, direction.unitX)
        val twistMultiplier = if (turnSign < 0) -1f else 1f
        val bodyYaw = baseYaw + pose.torsoTwistRad * twistMultiplier
        val headYaw = bodyYaw + pose.headTwistRad * twistMultiplier

        // 3/4 top-down orthographic projection:
        // World X -> screen X, World Y -> screen Y * 0.62f, World Up Z -> screen -Y * 0.92f
        fun project(wx: Float, wy: Float, wz: Float): Pair<Float, Float> =
            (groundX + wx) to (groundY + wy * 0.62f - wz * 0.92f)

        // Basis vectors on ground plane for legs/hips (facing = baseYaw)
        val fx = cos(baseYaw)
        val fy = sin(baseYaw)
        val rx = -fy
        val ry = fx

        // Basis vectors for upper torso (rotated by torsoTwistRad on pivots/strides)
        val bfx = cos(bodyYaw)
        val bfy = sin(bodyYaw)
        val brx = -bfy
        val bry = bfx

        // Basis vectors for head & ears (independent head lead)
        val hfx = cos(headYaw)
        val hfy = sin(headYaw)
        val hrx = -hfy
        val hry = hfx

        // --- 1. GROUND CONTACT SHADOWS (directly under each foot + soft pelvis shadow) ---
        val lFootWx = fx * pose.leftFootFwd + rx * pose.leftFootSide
        val lFootWy = fy * pose.leftFootFwd + ry * pose.leftFootSide
        val rFootWx = fx * pose.rightFootFwd + rx * pose.rightFootSide
        val rFootWy = fy * pose.rightFootFwd + ry * pose.rightFootSide

        val (lShadowX, lShadowY) = project(lFootWx, lFootWy, 0f)
        val (rShadowX, rShadowY) = project(rFootWx, rFootWy, 0f)
        val (midShadowX, midShadowY) = project(fx * 0.4f, fy * 0.4f, 0f)

        // Soft ambient body shadow on floor
        fillEllipse(pixels, null, midShadowX, midShadowY + 0.5f, 7.2f, 3.6f, SHADOW_SOFT)
        // Firm grounded contact shadow directly under each sole (stronger & tighter when planted!)
        val lShadowR = if (pose.leftFootLift <= 0.1f) 3.0f else (2.4f - pose.leftFootLift * 0.22f).coerceAtLeast(1.3f)
        val rShadowR = if (pose.rightFootLift <= 0.1f) 3.0f else (2.4f - pose.rightFootLift * 0.22f).coerceAtLeast(1.3f)
        fillEllipse(
            pixels, null, lShadowX, lShadowY + 0.6f, lShadowR, lShadowR * 0.56f,
            if (pose.leftFootLift <= 0.1f) SHADOW_DARK else SHADOW_SOFT
        )
        fillEllipse(
            pixels, null, rShadowX, rShadowY + 0.6f, rShadowR, rShadowR * 0.56f,
            if (pose.rightFootLift <= 0.1f) SHADOW_DARK else SHADOW_SOFT
        )

        // --- 2. ANATOMICAL LANDMARKS IN 3D CHARACTER SPACE ---
        val hipZ = 10.6f - pose.hipDropPx
        val hipWx = fx * (pose.torsoLeanFwd * 0.25f)
        val hipWy = fy * (pose.torsoLeanFwd * 0.25f)

        val shoulderZ = hipZ + 7.4f - pose.torsoLeanFwd * 0.30f
        val shoulderWx = hipWx + bfx * (pose.torsoLeanFwd * 0.85f)
        val shoulderWy = hipWy + bfy * (pose.torsoLeanFwd * 0.85f)

        val headZ = shoulderZ + 4.3f
        val headWx = shoulderWx + hfx * (1.2f + pose.torsoLeanFwd * 0.25f)
        val headWy = shoulderWy + hfy * (1.2f + pose.torsoLeanFwd * 0.25f)

        // Crouched knee joints (bent forward in facing direction!)
        val lHipWx = hipWx + rx * (-2.0f)
        val lHipWy = hipWy + ry * (-2.0f)
        val rHipWx = hipWx + rx * 2.0f
        val rHipWy = hipWy + ry * 2.0f

        val lKneeWx = (lHipWx + lFootWx) * 0.5f + fx * pose.leftKneeFwd
        val lKneeWy = (lHipWy + lFootWy) * 0.5f + fy * pose.leftKneeFwd
        val lKneeZ = (hipZ + pose.leftFootLift) * 0.52f + 0.6f

        val rKneeWx = (rHipWx + rFootWx) * 0.5f + fx * pose.rightKneeFwd
        val rKneeWy = (rHipWy + rFootWy) * 0.5f + fy * pose.rightKneeFwd
        val rKneeZ = (hipZ + pose.rightFootLift) * 0.52f + 0.6f

        // Articulated 4-segment low-held feline tail emerging beneath back coat vent
        val tailSway = pose.tailSwaySide * twistMultiplier
        val tailWhip = pose.tailTipWhip * twistMultiplier
        val t0Wx = hipWx - bfx * 2.6f
        val t0Wy = hipWy - bfy * 2.6f
        val t0Z = hipZ - 1.2f

        val t1Wx = t0Wx - bfx * 3.1f + brx * (tailSway * 0.55f)
        val t1Wy = t0Wy - bfy * 3.1f + bry * (tailSway * 0.55f)
        val t1Z = (t0Z - 2.3f + pose.tailHeight * 0.7f).coerceAtLeast(3.0f)

        val t2Wx = t1Wx - bfx * 3.2f + brx * (tailSway * 1.05f)
        val t2Wy = t1Wy - bfy * 3.2f + bry * (tailSway * 1.05f)
        val t2Z = (t1Z - 1.6f + pose.tailHeight * 0.5f).coerceAtLeast(1.8f)

        val t3Wx = t2Wx - bfx * 2.4f + brx * (tailSway * 0.85f + tailWhip * 1.2f)
        val t3Wy = t2Wy - bfy * 2.4f + bry * (tailSway * 0.85f + tailWhip * 1.2f)
        val t3Z = (t2Z + 0.9f).coerceAtLeast(2.2f)

        // Arms (Left = guarded/defensive brace; Right = flashlight arm, drops lower when lamp OFF)
        val lShoulderWx = shoulderWx + brx * (-3.8f)
        val lShoulderWy = shoulderWy + bry * (-3.8f)
        val rShoulderWx = shoulderWx + brx * 3.8f
        val rShoulderWy = shoulderWy + bry * 3.8f

        val lElbowWx = lShoulderWx + brx * (-1.1f) + bfx * (pose.leftArmFwd * 0.45f)
        val lElbowWy = lShoulderWy + bry * (-1.1f) + bfy * (pose.leftArmFwd * 0.45f)
        val lElbowZ = shoulderZ - 3.6f

        val lHandWx = shoulderWx + brx * pose.leftArmOut + bfx * pose.leftArmFwd
        val lHandWy = shoulderWy + bry * pose.leftArmOut + bfy * pose.leftArmFwd
        val lHandZ = shoulderZ - 5.2f

        val lampOffDrop = if (flashlightOn) 0f else 2.1f
        val lampOffPullBack = if (flashlightOn) 0f else 1.4f
        val rElbowWx = rShoulderWx + brx * 1.0f + bfx * ((pose.rightArmFwd - lampOffPullBack) * 0.42f)
        val rElbowWy = rShoulderWy + bry * 1.0f + bfy * ((pose.rightArmFwd - lampOffPullBack) * 0.42f)
        val rElbowZ = shoulderZ - 3.4f - pose.rightArmDrop - lampOffDrop * 0.55f

        val rHandWx = rShoulderWx + brx * 0.7f + bfx * (pose.rightArmFwd - lampOffPullBack)
        val rHandWy = rShoulderWy + bry * 0.7f + bfy * (pose.rightArmFwd - lampOffPullBack)
        val rHandZ = shoulderZ - 3.6f - pose.rightArmDrop - lampOffDrop

        val lampTipWx = rHandWx + bfx * (if (flashlightOn) 2.5f else 1.8f)
        val lampTipWy = rHandWy + bfy * (if (flashlightOn) 2.5f else 1.8f)
        val lampTipZ = rHandZ + (if (flashlightOn) 0.3f else -0.8f)

        // --- 3. DEPTH-SORTED PAINTER'S LAYERS (ensures tail, legs, arms, coat, head overlap naturally in all 8 dirs) ---
        fun drawTail() {
            val p0 = project(t0Wx, t0Wy, t0Z)
            val p1 = project(t1Wx, t1Wy, t1Z)
            val p2 = project(t2Wx, t2Wy, t2Z)
            val p3 = project(t3Wx, t3Wy, t3Z)
            drawThickSegment(pixels, bodyMask, p0.first, p0.second, p1.first, p1.second, 1.45f, TAIL_DARK)
            drawThickSegment(pixels, bodyMask, p1.first, p1.second, p2.first, p2.second, 1.30f, TAIL_DARK)
            drawThickSegment(pixels, bodyMask, p1.first, p1.second - 0.5f, p2.first, p2.second - 0.5f, 0.55f, TAIL_RIDGE)
            drawThickSegment(pixels, bodyMask, p2.first, p2.second, p3.first, p3.second, 1.05f, TAIL_DARK)
            fillCircle(pixels, bodyMask, p3.first, p3.second, 1.05f, TAIL_TIP)
        }

        fun drawLeg(
            hipX: Float, hipY: Float,
            kneeX: Float, kneeY: Float, kneeZ: Float,
            footX: Float, footY: Float, footLift: Float
        ) {
            val pHip = project(hipX, hipY, hipZ)
            val pKnee = project(kneeX, kneeY, kneeZ)
            val pAnkle = project(footX, footY, footLift + 1.3f)
            val pToe = project(footX + fx * 1.7f, footY + fy * 1.7f, footLift + 0.5f)
            val pHeel = project(footX - fx * 0.9f, footY - fy * 0.9f, footLift + 0.5f)

            // Thigh & shin (flexed bent knee silhouette)
            drawThickSegment(pixels, bodyMask, pHip.first, pHip.second, pKnee.first, pKnee.second, 1.75f, TROUSER_DARK)
            drawThickSegment(pixels, bodyMask, pKnee.first, pKnee.second, pAnkle.first, pAnkle.second, 1.50f, TROUSER_DARK)
            fillCircle(pixels, bodyMask, pKnee.first, pKnee.second, 1.25f, TROUSER_KNEE)

            // Grounded heavy detective boot
            drawThickSegment(pixels, bodyMask, pHeel.first, pHeel.second, pToe.first, pToe.second, 1.45f, BOOT_SOLE)
            fillCircle(pixels, bodyMask, pToe.first, pToe.second - 0.5f, 1.15f, BOOT_TOP)
        }

        fun drawLeftArm() {
            val pS = project(lShoulderWx, lShoulderWy, shoulderZ - 0.5f)
            val pE = project(lElbowWx, lElbowWy, lElbowZ)
            val pH = project(lHandWx, lHandWy, lHandZ)
            drawThickSegment(pixels, bodyMask, pS.first, pS.second, pE.first, pE.second, 1.65f, COAT_DARK)
            drawThickSegment(pixels, bodyMask, pE.first, pE.second, pH.first, pH.second, 1.45f, COAT_MID)
            fillCircle(pixels, bodyMask, pH.first, pH.second, 1.25f, GLOVE_DARK)
        }

        fun drawRightArmAndFlashlight() {
            val pS = project(rShoulderWx, rShoulderWy, shoulderZ - 0.5f)
            val pE = project(rElbowWx, rElbowWy, rElbowZ)
            val pH = project(rHandWx, rHandWy, rHandZ)
            val pTip = project(lampTipWx, lampTipWy, lampTipZ)

            drawThickSegment(pixels, bodyMask, pS.first, pS.second, pE.first, pE.second, 1.65f, COAT_DARK)
            drawThickSegment(pixels, bodyMask, pE.first, pE.second, pH.first, pH.second, 1.50f, COAT_MID)
            fillCircle(pixels, bodyMask, pH.first, pH.second, 1.25f, GLOVE_DARK)

            // Metal detective flashlight cylinder
            drawThickSegment(pixels, bodyMask, pH.first, pH.second, pTip.first, pTip.second, 1.15f, LAMP_METAL)
            fillCircle(pixels, bodyMask, pTip.first, pTip.second, 1.15f, LAMP_BEZEL)
            if (flashlightOn) {
                fillCircle(pixels, null, pTip.first + bfx * 0.6f, pTip.second + bfy * 0.4f, 1.9f, LAMP_LENS_HALO)
                fillCircle(pixels, bodyMask, pTip.first + bfx * 0.4f, pTip.second + bfy * 0.2f, 0.95f, LAMP_LENS_ON)
            } else {
                fillCircle(pixels, bodyMask, pTip.first, pTip.second, 0.8f, LAMP_LENS_OFF)
            }
        }

        fun drawTrenchcoatTorso() {
            // Trailing split coat skirt (drapes from hip down to mid-shin, lagging/swinging with momentum!)
            val hemZ = hipZ - 5.1f
            val backHemWx = hipWx + bfx * (-2.6f + pose.coatLagFwd)
            val backHemWy = hipWy + bfy * (-2.6f + pose.coatLagFwd)
            val frontHemWx = hipWx + bfx * (1.8f + pose.coatLagFwd * 0.55f)
            val frontHemWy = hipWy + bfy * (1.8f + pose.coatLagFwd * 0.55f)

            val hemSpread = 4.3f + pose.coatFlare * 0.95f
            val pBackL = project(backHemWx + brx * (-hemSpread), backHemWy + bry * (-hemSpread), hemZ)
            val pBackR = project(backHemWx + brx * hemSpread, backHemWy + bry * hemSpread, hemZ)
            val pFrontL = project(frontHemWx + brx * (-hemSpread * 0.82f), frontHemWy + bry * (-hemSpread * 0.82f), hemZ + 0.5f)
            val pFrontR = project(frontHemWx + brx * (hemSpread * 0.82f), frontHemWy + bry * (hemSpread * 0.82f), hemZ + 0.5f)
            val pHipC = project(hipWx, hipWy, hipZ)
            val pShL = project(lShoulderWx, lShoulderWy, shoulderZ)
            val pShR = project(rShoulderWx, rShoulderWy, shoulderZ)
            val pShC = project(shoulderWx, shoulderWy, shoulderZ + 0.4f)

            // Deep inner coat lining beneath coat-tails
            fillTriangle(pixels, bodyMask, pHipC, pBackL, pBackR, COAT_INNER)
            // Back & side coat skirt flaps
            fillQuad(pixels, bodyMask, pShL, pShR, pBackR, pBackL, COAT_DARK)
            fillQuad(pixels, bodyMask, pShL, pShR, pFrontR, pFrontL, COAT_MID)

            // Sculpted crouched torso volume (hunched back/chest & shoulder pads)
            fillEllipse(pixels, bodyMask, pHipC.first, pHipC.second - 1.5f, 4.9f, 4.0f, COAT_MID)
            fillEllipse(pixels, bodyMask, pShC.first, pShC.second + 1.0f, 5.2f, 3.8f, COAT_MID)
            fillCircle(pixels, bodyMask, pShL.first, pShL.second + 0.5f, 2.3f, COAT_DARK)
            fillCircle(pixels, bodyMask, pShR.first, pShR.second + 0.5f, 2.3f, COAT_DARK)

            // Top directional shoulder highlight (catches faint overhead / lamp bounce)
            fillEllipse(pixels, bodyMask, pShC.first, pShC.second - 0.4f, 4.2f, 2.2f, COAT_LIGHT)

            // Detective coat waist belt & brass buckle
            val pBeltL = project(hipWx + brx * (-3.8f) + bfx * 0.8f, hipWy + bry * (-3.8f) + bfy * 0.8f, hipZ + 0.6f)
            val pBeltR = project(hipWx + brx * 3.8f + bfx * 0.8f, hipWy + bry * 3.8f + bfy * 0.8f, hipZ + 0.6f)
            drawThickSegment(pixels, bodyMask, pBeltL.first, pBeltL.second, pBeltR.first, pBeltR.second, 0.9f, COAT_BELT)
            if (bfy > -0.25f) {
                val pBuckle = project(hipWx + bfx * 2.2f, hipWy + bfy * 2.2f, hipZ + 0.6f)
                fillCircle(pixels, bodyMask, pBuckle.first, pBuckle.second, 0.85f, COAT_BUCKLE)
            }

            // Turned-up high detective trenchcoat collar framing Suna's hunched neck
            val pCollarL = project(shoulderWx + brx * (-2.9f), shoulderWy + bry * (-2.9f), shoulderZ + 1.6f)
            val pCollarR = project(shoulderWx + brx * 2.9f, shoulderWy + bry * 2.9f, shoulderZ + 1.6f)
            val pCollarB = project(shoulderWx - bfx * 2.0f, shoulderWy - bfy * 2.0f, shoulderZ + 1.8f)
            drawThickSegment(pixels, bodyMask, pCollarL.first, pCollarL.second, pCollarB.first, pCollarB.second, 1.35f, COAT_COLLAR)
            drawThickSegment(pixels, bodyMask, pCollarB.first, pCollarB.second, pCollarR.first, pCollarR.second, 1.35f, COAT_COLLAR)
        }

        fun drawFelineHeadAndEars() {
            val pHead = project(headWx, headWy, headZ)
            val headR = 3.85f

            // Back of dark feline head & fur silhouette
            fillCircle(pixels, bodyMask, pHead.first, pHead.second, headR, FUR_DARK)
            fillEllipse(pixels, bodyMask, pHead.first - hfx * 0.6f, pHead.second - 1.1f, headR * 0.72f, headR * 0.45f, FUR_MID)
            fillEllipse(pixels, bodyMask, pHead.first, pHead.second - 1.8f, headR * 0.45f, 1.1f, FUR_RIM)

            // Twin pointed feline ears (angled slightly back in tension/fear; clearly recognizable from ALL 8 angles!)
            val earBack = 0.8f + pose.earPinBack * 1.4f
            val earHeight = 4.6f - pose.earPinBack * 0.9f

            fun drawEar(sideSign: Float) {
                val baseWx = headWx + hrx * (sideSign * 2.4f) - hfx * 0.5f
                val baseWy = headWy + hry * (sideSign * 2.4f) - hfy * 0.5f
                val tipWx = headWx + hrx * (sideSign * (3.7f + pose.earPinBack * 0.6f)) - hfx * earBack
                val tipWy = headWy + hry * (sideSign * (3.7f + pose.earPinBack * 0.6f)) - hfy * earBack
                val pBaseIn = project(baseWx - hrx * (sideSign * 1.1f), baseWy - hry * (sideSign * 1.1f), headZ + 2.0f)
                val pBaseOut = project(baseWx + hrx * (sideSign * 0.8f), baseWy + hry * (sideSign * 0.8f), headZ + 1.0f)
                val pTip = project(tipWx, tipWy, headZ + earHeight)
                fillTriangle(pixels, bodyMask, pBaseIn, pBaseOut, pTip, FUR_DARK)
                // Subtle inner ear warmth visible when facing south/side
                if (hfy > -0.35f) {
                    val pInnerMid = (
                        (pBaseIn.first + pBaseOut.first + pTip.first) / 3f to
                            (pBaseIn.second + pBaseOut.second + pTip.second) / 3f
                        )
                    fillCircle(pixels, bodyMask, pInnerMid.first, pInnerMid.second, 0.75f, EAR_INNER)
                }
            }
            drawEar(-1f)
            drawEar(1f)

            // Feline muzzle & attentive eyes (visible whenever not facing pure North away from camera)
            if (hfy > -0.55f) {
                val muzzleWx = headWx + hfx * 2.7f
                val muzzleWy = headWy + hfy * 2.7f
                val pMuzzle = project(muzzleWx, muzzleWy, headZ - 0.9f)
                fillEllipse(pixels, bodyMask, pMuzzle.first, pMuzzle.second, 2.05f, 1.55f, MUZZLE_SHADE)
                fillEllipse(pixels, bodyMask, pMuzzle.first + hfx * 0.4f, pMuzzle.second - 0.2f, 1.45f, 1.10f, MUZZLE_LIGHT)

                // Subtle feline eye glints in shadow
                val lEyeWx = headWx + hfx * 2.4f + hrx * (-1.35f)
                val lEyeWy = headWy + hfy * 2.4f + hry * (-1.35f)
                val rEyeWx = headWx + hfx * 2.4f + hrx * 1.35f
                val rEyeWy = headWy + hfy * 2.4f + hry * 1.35f
                if (hfy > -0.10f || hrx * (-1f) * hfx >= -0.4f) {
                    val pLE = project(lEyeWx, lEyeWy, headZ + 0.35f)
                    setPixel(pixels, bodyMask, pLE.first.roundToInt(), pLE.second.roundToInt(), EYE_GLINT)
                }
                if (hfy > -0.10f || hrx * hfx >= -0.4f) {
                    val pRE = project(rEyeWx, rEyeWy, headZ + 0.35f)
                    setPixel(pixels, bodyMask, pRE.first.roundToInt(), pRE.second.roundToInt(), EYE_GLINT)
                }
            }
        }

        // Depth-sort limbs & tail by screen Y so occlusion looks 3D & natural in every cardinal + diagonal angle!
        val tailBehind = bfy >= -0.15f // When facing south/east/west, tail starts behind torso; when facing north, tail sits in front!
        if (tailBehind) drawTail()

        // Sort left vs right leg by Y depth
        if (lFootWy <= rFootWy) {
            drawLeg(lHipWx, lHipWy, lKneeWx, lKneeWy, lKneeZ, lFootWx, lFootWy, pose.leftFootLift)
            drawLeg(rHipWx, rHipWy, rKneeWx, rKneeWy, rKneeZ, rFootWx, rFootWy, pose.rightFootLift)
        } else {
            drawLeg(rHipWx, rHipWy, rKneeWx, rKneeWy, rKneeZ, rFootWx, rFootWy, pose.rightFootLift)
            drawLeg(lHipWx, lHipWy, lKneeWx, lKneeWy, lKneeZ, lFootWx, lFootWy, pose.leftFootLift)
        }

        // Back arm(s) behind torso when their shoulder sits higher (smaller Y) than torso center
        val lArmInFront = lHandWy >= shoulderWy - 0.3f
        val rArmInFront = rHandWy >= shoulderWy - 0.3f

        if (!lArmInFront) drawLeftArm()
        if (!rArmInFront) drawRightArmAndFlashlight()

        drawTrenchcoatTorso()

        if (lArmInFront) drawLeftArm()
        if (rArmInFront) drawRightArmAndFlashlight()
        if (!tailBehind) drawTail()

        drawFelineHeadAndEars()

        // --- 4. CRISP 1-PIXEL ROTOSCOPED SILHOUETTE OUTLINE (Another World / 32-bit horror clarity) ---
        val outlined = pixels.copyOf()
        for (y in 1 until SPRITE_PX - 1) {
            val row = y * SPRITE_PX
            for (x in 1 until SPRITE_PX - 1) {
                val idx = row + x
                if (!bodyMask[idx]) {
                    if (bodyMask[idx - 1] || bodyMask[idx + 1] ||
                        bodyMask[idx - SPRITE_PX] || bodyMask[idx + SPRITE_PX]
                    ) {
                        outlined[idx] = INK
                    }
                }
            }
        }

        val bmp = Bitmap.createBitmap(SPRITE_PX, SPRITE_PX, Bitmap.Config.ARGB_8888)
        bmp.setPixels(outlined, 0, SPRITE_PX, 0, 0, SPRITE_PX, SPRITE_PX)
        return bmp.asImageBitmap()
    }

    // --- Crisp Integer Pixel Rasterizer Helpers ---

    private fun setPixel(pixels: IntArray, mask: BooleanArray?, x: Int, y: Int, color: Int) {
        if (x !in 0 until SPRITE_PX || y !in 0 until SPRITE_PX) return
        val idx = y * SPRITE_PX + x
        val srcA = (color ushr 24) and 0xFF
        if (srcA == 255) {
            pixels[idx] = color
        } else if (srcA > 0) {
            val dst = pixels[idx]
            val dstA = (dst ushr 24) and 0xFF
            if (dstA == 0) {
                pixels[idx] = color
            } else {
                val invA = 255 - srcA
                val outR = (((color ushr 16) and 0xFF) * srcA + ((dst ushr 16) and 0xFF) * invA) / 255
                val outG = (((color ushr 8) and 0xFF) * srcA + ((dst ushr 8) and 0xFF) * invA) / 255
                val outB = ((color and 0xFF) * srcA + (dst and 0xFF) * invA) / 255
                val outA = (srcA + (dstA * invA) / 255).coerceIn(0, 255)
                pixels[idx] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
        if (mask != null && srcA >= 200) {
            mask[idx] = true
        }
    }

    private fun fillCircle(
        pixels: IntArray,
        mask: BooleanArray?,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int
    ) {
        fillEllipse(pixels, mask, cx, cy, radius, radius, color)
    }

    private fun fillEllipse(
        pixels: IntArray,
        mask: BooleanArray?,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        color: Int
    ) {
        if (rx <= 0.1f || ry <= 0.1f) return
        val minX = (cx - rx - 1f).toInt().coerceAtLeast(0)
        val maxX = (cx + rx + 1f).toInt().coerceAtMost(SPRITE_PX - 1)
        val minY = (cy - ry - 1f).toInt().coerceAtLeast(0)
        val maxY = (cy + ry + 1f).toInt().coerceAtMost(SPRITE_PX - 1)
        val invRx2 = 1f / (rx * rx)
        val invRy2 = 1f / (ry * ry)
        for (y in minY..maxY) {
            val dy = y + 0.5f - cy
            val dyTerm = dy * dy * invRy2
            for (x in minX..maxX) {
                val dx = x + 0.5f - cx
                if (dx * dx * invRx2 + dyTerm <= 1.0f) {
                    setPixel(pixels, mask, x, y, color)
                }
            }
        }
    }

    private fun drawThickSegment(
        pixels: IntArray,
        mask: BooleanArray?,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        radius: Float,
        color: Int
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val steps = (kotlin.math.hypot(dx, dy) * 2.2f).roundToInt().coerceAtLeast(1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            fillCircle(pixels, mask, x0 + dx * t, y0 + dy * t, radius, color)
        }
    }

    private fun fillTriangle(
        pixels: IntArray,
        mask: BooleanArray?,
        a: Pair<Float, Float>,
        b: Pair<Float, Float>,
        c: Pair<Float, Float>,
        color: Int
    ) {
        val minX = minOf(a.first, b.first, c.first).toInt().coerceAtLeast(0)
        val maxX = maxOf(a.first, b.first, c.first).toInt().coerceAtMost(SPRITE_PX - 1)
        val minY = minOf(a.second, b.second, c.second).toInt().coerceAtLeast(0)
        val maxY = maxOf(a.second, b.second, c.second).toInt().coerceAtMost(SPRITE_PX - 1)

        fun edge(p0: Pair<Float, Float>, p1: Pair<Float, Float>, px: Float, py: Float): Float =
            (px - p0.first) * (p1.second - p0.second) - (py - p0.second) * (p1.first - p0.first)

        val area = edge(a, b, c.first, c.second)
        if (abs(area) < 0.05f) return

        for (y in minY..maxY) {
            val py = y + 0.5f
            for (x in minX..maxX) {
                val px = x + 0.5f
                val w0 = edge(a, b, px, py)
                val w1 = edge(b, c, px, py)
                val w2 = edge(c, a, px, py)
                val inside = if (area > 0f) {
                    w0 >= 0f && w1 >= 0f && w2 >= 0f
                } else {
                    w0 <= 0f && w1 <= 0f && w2 <= 0f
                }
                if (inside) {
                    setPixel(pixels, mask, x, y, color)
                }
            }
        }
    }

    private fun fillQuad(
        pixels: IntArray,
        mask: BooleanArray?,
        a: Pair<Float, Float>,
        b: Pair<Float, Float>,
        c: Pair<Float, Float>,
        d: Pair<Float, Float>,
        color: Int
    ) {
        fillTriangle(pixels, mask, a, b, c, color)
        fillTriangle(pixels, mask, a, c, d, color)
    }
}
