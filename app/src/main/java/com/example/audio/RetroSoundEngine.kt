package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class RetroSfx {
    PISTOL_SHOT,
    SHOTGUN_BLAST,
    MELEE_HIT,
    ENEMY_HIT,
    ENEMY_TELEGRAPH,
    PARRY_SUCCESS,
    PARRY_FAIL,
    PLAYER_DAMAGE,
    WEAPON_SWAP,
    CARD_SELECT,
    VICTORY,
    DEFEAT
}

/**
 * 100% offline 32-bit retro survival-horror procedural PCM sound effect engine.
 * Synthesizes gritty low-fi audio buffers in memory and plays them via AudioTrack.
 */
class RetroSoundEngine {

    private val sampleRate = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val buffers = mutableMapOf<RetroSfx, ShortArray>()

    @Volatile
    var isMuted: Boolean = false

    init {
        scope.launch {
            buffers[RetroSfx.PISTOL_SHOT] = synthPistolShot()
            buffers[RetroSfx.SHOTGUN_BLAST] = synthShotgunBlast()
            buffers[RetroSfx.MELEE_HIT] = synthMeleeHit()
            buffers[RetroSfx.ENEMY_HIT] = synthEnemyHit()
            buffers[RetroSfx.ENEMY_TELEGRAPH] = synthEnemyTelegraph()
            buffers[RetroSfx.PARRY_SUCCESS] = synthParrySuccess()
            buffers[RetroSfx.PARRY_FAIL] = synthParryFail()
            buffers[RetroSfx.PLAYER_DAMAGE] = synthPlayerDamage()
            buffers[RetroSfx.WEAPON_SWAP] = synthWeaponSwap()
            buffers[RetroSfx.CARD_SELECT] = synthCardSelect()
            buffers[RetroSfx.VICTORY] = synthVictory()
            buffers[RetroSfx.DEFEAT] = synthDefeat()
        }
    }

    fun play(sfx: RetroSfx) {
        if (isMuted) return
        val pcm = buffers[sfx] ?: return
        scope.launch {
            playBuffer(pcm)
        }
    }

    fun release() {
        scope.cancel()
    }

    private fun playBuffer(pcm: ShortArray) {
        runCatching {
            val byteSize = pcm.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteSize.coerceAtLeast(1024))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()

            val durationMs = (pcm.size * 1000L) / sampleRate + 60L
            Thread.sleep(durationMs)
            track.stop()
            track.release()
        }
    }

    private fun synthPistolShot(): ShortArray {
        val len = (sampleRate * 0.28).toInt()
        val out = ShortArray(len)
        val rng = Random(101)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val crack = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 36.0)
            val punch = sin(2.0 * PI * (190.0 * exp(-t * 18.0) + 52.0) * t) * exp(-t * 22.0)
            val hallTail = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 9.0) * 0.22
            val sample = (crack * 0.72 + punch * 0.55 + hallTail).coerceIn(-1.0, 1.0)
            out[i] = quantizeRetro(sample)
        }
        return out
    }

    private fun synthShotgunBlast(): ShortArray {
        val len = (sampleRate * 0.46).toInt()
        val out = ShortArray(len)
        val rng = Random(202)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val boom = sin(2.0 * PI * (120.0 * exp(-t * 11.0) + 34.0) * t) * exp(-t * 9.5)
            val blastNoise = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 14.0) * 0.9
            val rack = if (t in 0.26..0.38) {
                val rt = t - 0.26
                (rng.nextDouble() * 2.0 - 1.0) * exp(-rt * 28.0) * 0.35 +
                    sin(2.0 * PI * 980.0 * rt) * exp(-rt * 35.0) * 0.22
            } else 0.0
            val sample = (boom * 0.75 + blastNoise * 0.65 + rack).coerceIn(-1.0, 1.0)
            out[i] = quantizeRetro(sample)
        }
        return out
    }

    private fun synthMeleeHit(): ShortArray {
        val len = (sampleRate * 0.18).toInt()
        val out = ShortArray(len)
        val rng = Random(303)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val thud = sin(2.0 * PI * 110.0 * exp(-t * 16.0) * t) * exp(-t * 20.0)
            val scrape = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 28.0) * 0.4
            out[i] = quantizeRetro((thud * 0.75 + scrape).coerceIn(-1.0, 1.0))
        }
        return out
    }

    private fun synthEnemyHit(): ShortArray {
        val len = (sampleRate * 0.22).toInt()
        val out = ShortArray(len)
        val rng = Random(404)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val crunch = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 24.0) * 0.65
            val flesh = sin(2.0 * PI * (260.0 * exp(-t * 14.0) + 60.0) * t) * exp(-t * 17.0)
            out[i] = quantizeRetro((crunch + flesh * 0.6).coerceIn(-1.0, 1.0))
        }
        return out
    }

    private fun synthEnemyTelegraph(): ShortArray {
        val len = (sampleRate * 0.36).toInt()
        val out = ShortArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val env = sin(PI * (t / 0.36)).coerceAtLeast(0.0)
            val freq1 = 220.0 + t * 440.0
            val freq2 = 233.0 + t * 475.0
            val wave = (sin(2.0 * PI * freq1 * t) + sin(2.0 * PI * freq2 * t)) * 0.32 * env
            out[i] = quantizeRetro(wave.coerceIn(-1.0, 1.0))
        }
        return out
    }

    private fun synthParrySuccess(): ShortArray {
        val len = (sampleRate * 0.38).toInt()
        val out = ShortArray(len)
        val rng = Random(505)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val metallic1 = sin(2.0 * PI * 1320.0 * t) * exp(-t * 9.0)
            val metallic2 = sin(2.0 * PI * 1985.0 * t) * exp(-t * 12.0)
            val metallic3 = sin(2.0 * PI * 2760.0 * t) * exp(-t * 16.0)
            val spark = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 55.0) * 0.55
            val sample = (metallic1 * 0.45 + metallic2 * 0.35 + metallic3 * 0.25 + spark).coerceIn(-1.0, 1.0)
            out[i] = quantizeRetro(sample)
        }
        return out
    }

    private fun synthParryFail(): ShortArray {
        val len = (sampleRate * 0.20).toInt()
        val out = ShortArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val dull = sin(2.0 * PI * (180.0 - t * 320.0).coerceAtLeast(65.0) * t) * exp(-t * 15.0)
            val buzz = sin(2.0 * PI * 92.0 * t) * exp(-t * 18.0) * 0.4
            out[i] = quantizeRetro((dull * 0.55 + buzz).coerceIn(-1.0, 1.0))
        }
        return out
    }

    private fun synthPlayerDamage(): ShortArray {
        val len = (sampleRate * 0.34).toInt()
        val out = ShortArray(len)
        val rng = Random(606)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val slash = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 19.0) * 0.72
            val lowImpact = sin(2.0 * PI * (95.0 * exp(-t * 10.0) + 36.0) * t) * exp(-t * 8.5)
            val sample = (slash + lowImpact * 0.78).coerceIn(-1.0, 1.0)
            out[i] = quantizeRetro(sample)
        }
        return out
    }

    private fun synthWeaponSwap(): ShortArray {
        val len = (sampleRate * 0.14).toInt()
        val out = ShortArray(len)
        val rng = Random(707)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val click1 = sin(2.0 * PI * 860.0 * t) * exp(-t * 55.0) * 0.45
            val click2 = if (t > 0.055) {
                val rt = t - 0.055
                sin(2.0 * PI * 1240.0 * rt) * exp(-rt * 55.0) * 0.45 +
                    (rng.nextDouble() * 2.0 - 1.0) * exp(-rt * 60.0) * 0.25
            } else 0.0
            out[i] = quantizeRetro((click1 + click2).coerceIn(-1.0, 1.0))
        }
        return out
    }

    private fun synthCardSelect(): ShortArray {
        val len = (sampleRate * 0.07).toInt()
        val out = ShortArray(len)
        val rng = Random(808)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val snap = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 95.0) * 0.38
            val tone = sin(2.0 * PI * 640.0 * t) * exp(-t * 80.0) * 0.28
            out[i] = quantizeRetro((snap + tone).coerceIn(-1.0, 1.0))
        }
        return out
    }

    private fun synthVictory(): ShortArray {
        val len = (sampleRate * 0.65).toInt()
        val out = ShortArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 3.8)
            val c1 = sin(2.0 * PI * 220.0 * t) // A3
            val c2 = sin(2.0 * PI * 261.63 * t) // C4
            val c3 = sin(2.0 * PI * 329.63 * t) // E4
            val sample = (c1 * 0.32 + c2 * 0.28 + c3 * 0.24) * env
            out[i] = quantizeRetro(sample.coerceIn(-1.0, 1.0))
        }
        return out
    }

    private fun synthDefeat(): ShortArray {
        val len = (sampleRate * 0.72).toInt()
        val out = ShortArray(len)
        for (i in 0 until len) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 2.2)
            // Eerie hospital ECG flatline tone
            val flatline = sin(2.0 * PI * 880.0 * t) * 0.34 * env +
                sin(2.0 * PI * 110.0 * t) * 0.25 * env
            out[i] = quantizeRetro(flatline.coerceIn(-1.0, 1.0))
        }
        return out
    }

    /**
     * Subtle 12-bit quantization for authentic 32-bit era PS1/GBA crunch.
     */
    private fun quantizeRetro(value: Double): Short {
        val steps = 2048.0
        val quantized = kotlin.math.round(value * steps) / steps
        return (quantized * 28000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}
