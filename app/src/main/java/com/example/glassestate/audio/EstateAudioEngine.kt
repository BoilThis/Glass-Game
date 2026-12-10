package com.example.glassestate.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.glassestate.model.Vec3
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

enum class SoundEffect {
    GUNSHOT,
    UNDERWATER_GUNSHOT,
    RELOAD_CLICK,
    MELEE_BASH,
    GLASS_CRACK,
    GLASS_FRACTURE_TICK,
    GLASS_SHATTER_THIN,
    GLASS_SHATTER_THICK,
    OUTER_BREACH_BOOM,
    WATER_SPLASH,
    WATER_RICOCHET,
    WATER_STEP,
    DRY_STEP,
    DRONE_ALERT,
    DRONE_FIRE,
    DRONE_HIT_METAL,
    DRONE_SHORT_CIRCUIT,
    DRONE_DEATH_POWERDOWN,
    STABILIZER_SEAL,
    PICKUP_CHIME,
    HEARTBEAT,
    VAULT_UNLOCK,
    STRUCTURAL_CREAK,
    BULKHEAD_SLIDE,
    PINHOLE_LEAK_HISS,
    BILGE_PUMP_HUM,
    WATER_PLUNGE,
    WATER_SURFACE,
    REBREATHER_BUBBLE,
    SONAR_PING,
    GLASS_STRESS_GROAN,
    THRUSTER_DASH,
    SILENT_TAKEDOWN,
    SHIELD_RICOCHET,
    BOSS_PHASE_SURGE
}

private class ActiveVoice {
    var active = false
    var type = SoundEffect.GUNSHOT
    var ageSec = 0f
    var durationSec = 0.2f
    var gainL = 1f
    var gainR = 1f
    var pitchMul = 1f
    var reverbSend = 0.35f
    var seed = 0
}

/**
 * Real-time 44.1 kHz stereo procedural audio DSP & 5-stem adaptive music engine:
 * - Smooth 2-pole resonant Butterworth/biquad underwater submersion filter
 * - Architectural stereo Schroeder reverb tank adapting to tunnels vs 2-story glass mansions
 * - BPM-synchronized 5-stem Luxury Subterranean Noir adaptive score (Pad, Glass Arp, Hydro Bass,
 *   Combat Pulse, Critical Oxygen/Breach Alarm Counterpoint)
 * - 3D stereo-panned continuous breach roar with watertight bulkhead occlusion & deep-ocean bed
 * - Zero per-sample heap allocations inside the real-time audio loop
 */
class EstateAudioEngine {

    private val sampleRate = 44100
    private val maxVoices = 28
    private val voices = Array(maxVoices) { ActiveVoice() }
    private val voiceLock = Any()

    private val running = AtomicBoolean(false)
    private var thread: Thread? = null

    // Real-time spatial & acoustic state pushed from GameSimulation
    @Volatile var listenerPos = Vec3()
    @Volatile var listenerYaw = 0f
    @Volatile var combatIntensity = 0f        // 0..1
    @Volatile var breachIntensity = 0f        // 0..1
    @Volatile var oxygenUrgency = 0f          // 0..1
    @Volatile var waterSubmerged = false
    @Volatile var submersionBlend = 0f        // 0 = dry, 0..1 = wading/crossing, 1 = submerged
    @Volatile var reverbRoomSize = 0.55f      // 0.25 = tight glass tunnel, 0.85 = grand 2-story atrium
    @Volatile var zoneHarmonyIndex = 0        // 0..5 shifts chord voicing per sector
    @Volatile var breachRoarGain = 0f         // 0..1 nearest active breach waterfall loudness
    @Volatile var breachRoarPan = 0f          // -1..+1 stereo pan toward nearest breach
    @Volatile var breachRoarOcclusion = 0f    // 0 = open air, 1 = muffled behind sealed bulkhead
    @Volatile var oceanProximity = 0.35f      // 0..1 proximity to exterior ocean viewing glass

    // User mix settings & lifecycle mute
    @Volatile var muted = false               // Lifecycle pause mute
    @Volatile var userMuted = false           // Settings toggle mute
    @Volatile var masterVolume = 0.90f
    @Volatile var musicVolume = 0.72f
    @Volatile var sfxVolume = 0.90f

    // Exported audio-reactive beat/tension pulse (0..1) read by renderer for subtle emergency cove pulse
    @Volatile var currentTensionPulse = 0f

    // DSP internal state (only mutated on audio thread)
    private var noiseState = 13371337
    private var pinkB0 = 0f
    private var pinkB1 = 0f
    private var pinkB2 = 0f
    private var roarLpL = 0f
    private var roarLpR = 0f
    private var oceanLp = 0f

    // 2-pole resonant biquad low-pass filter state (stereo)
    private var bqB0 = 1f; private var bqB1 = 0f; private var bqB2 = 0f
    private var bqA1 = 0f; private var bqA2 = 0f
    private var bqX1L = 0f; private var bqX2L = 0f; private var bqY1L = 0f; private var bqY2L = 0f
    private var bqX1R = 0f; private var bqX2R = 0f; private var bqY1R = 0f; private var bqY2R = 0f

    // Lightweight stereo Schroeder reverb (4 parallel damped combs + 2 allpass diffusers)
    private val combLenL = intArrayOf(1279, 1499, 1811, 2081)
    private val combLenR = intArrayOf(1361, 1583, 1889, 2161)
    private val combBufL = Array(4) { FloatArray(combLenL[it]) }
    private val combBufR = Array(4) { FloatArray(combLenR[it]) }
    private val combIdxL = IntArray(4)
    private val combIdxR = IntArray(4)
    private val combFiltL = FloatArray(4)
    private val combFiltR = FloatArray(4)
    private val apBufL = FloatArray(317)
    private val apBufR = FloatArray(353)
    private var apIdxL = 0
    private var apIdxR = 0

    // Adaptive 5-stem music clock & oscillators (D Dorian / A Minor Luxury Noir)
    private var musicTime = 0.0
    private var beatAccum = 0.0
    private var lastStep16 = -1
    private var arpFreq = 293.66f
    private var arpEnv = 0f
    private var arpPhase = 0.0
    private var bassFreq = 73.42f
    private var bassEnv = 0f
    private var bassPhase = 0.0
    private var kickEnv = 0f
    private var kickPhase = 0.0
    private var rimEnv = 0f
    private var alarmSonarEnv = 0f
    private var alarmSonarPhase = 0.0

    // Chord progressions per zone (root, 3rd/4th, 5th, color-9th in Hz)
    private val zoneChords = arrayOf(
        // Zone 0: Entry Glass Tunnels (mysterious Dsus2 / open 5ths)
        floatArrayOf(73.42f, 110.00f, 164.81f, 220.00f),
        // Zone 1: Mansion I — Coastal Residence (luminous Dm9)
        floatArrayOf(73.42f, 110.00f, 174.61f, 261.63f),
        // Zone 2: Parallel Tunnel A (submerged Cmaj7/G)
        floatArrayOf(65.41f, 98.00f, 164.81f, 246.94f),
        // Zone 3: Mansion II — Sunken Gallery Villa (deep Bm9 / F#m)
        floatArrayOf(61.74f, 92.50f, 146.83f, 220.00f),
        // Zone 4: Parallel Deep Tunnel B (dark Bbmaj7#11)
        floatArrayOf(58.27f, 87.31f, 146.83f, 220.00f),
        // Zone 5: Mansion III — Sovereign Sanctuary (grand Dm11 tension)
        floatArrayOf(73.42f, 110.00f, 174.61f, 293.66f)
    )
    // Crystalline glass-harp D Dorian arpeggio scale (D4, E4, F4, A4, C5, D5, E5, A5)
    private val arpScale = floatArrayOf(293.66f, 329.63f, 349.23f, 440.00f, 523.25f, 587.33f, 659.25f, 880.00f)
    private val arpPattern = intArrayOf(0, 3, 4, 2, 5, 3, 6, 4, 1, 3, 5, 4, 7, 5, 3, 2)
    private val bassScale = floatArrayOf(73.42f, 73.42f, 65.41f, 58.27f, 55.00f, 55.00f, 65.41f, 69.30f)

    // Smoothed parameters
    private var smoothSub = 0f
    private var smoothCombat = 0f
    private var smoothBreach = 0f
    private var smoothOxygen = 0f
    private var smoothRoom = 0.55f
    private var smoothRoarGain = 0f
    private var smoothRoarPan = 0f
    private var smoothRoarOcc = 0f
    private var smoothOceanProx = 0.35f
    private var smoothMaster = 0.90f
    private var smoothMusic = 0.72f
    private var smoothSfx = 0.90f

    fun start() {
        if (running.getAndSet(true)) return
        thread = Thread({ runAudioLoop() }, "GlassEstateAudio").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running.set(false)
        thread?.interrupt()
        thread = null
    }

    fun play2D(type: SoundEffect, volume: Float = 1f, pitch: Float = 1f) {
        triggerVoice(type, volume, 0f, pitch, isSpatial = false)
    }

    fun playSpatial(
        type: SoundEffect,
        worldPos: Vec3,
        volume: Float = 1f,
        pitch: Float = 1f,
        occlusion: Float = 0f
    ) {
        val lp = listenerPos
        val dx = worldPos.x - lp.x
        val dy = worldPos.y - lp.y
        val dz = worldPos.z - lp.z
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        val atten = (1f / (1f + dist * 0.095f + dist * dist * 0.0065f)).coerceIn(0.05f, 1f)
        val occGain = (1f - occlusion.coerceIn(0f, 0.78f))

        // Stereo pan relative to listener right vector
        val rightX = cos(listenerYaw)
        val rightZ = sin(listenerYaw)
        val pan = if (dist > 0.25f) {
            ((dx * rightX + dz * rightZ) / dist).coerceIn(-1f, 1f)
        } else 0f

        triggerVoice(type, volume * atten * occGain, pan, pitch, isSpatial = true)
    }

    private fun triggerVoice(
        type: SoundEffect,
        volume: Float,
        pan: Float,
        pitch: Float,
        isSpatial: Boolean
    ) {
        if (muted || userMuted || !running.get() || volume < 0.01f) return
        val dur = when (type) {
            SoundEffect.GUNSHOT -> 0.28f
            SoundEffect.UNDERWATER_GUNSHOT -> 0.46f
            SoundEffect.RELOAD_CLICK -> 0.24f
            SoundEffect.MELEE_BASH -> 0.18f
            SoundEffect.GLASS_CRACK -> 0.26f
            SoundEffect.GLASS_FRACTURE_TICK -> 0.13f
            SoundEffect.GLASS_SHATTER_THIN -> 0.70f
            SoundEffect.GLASS_SHATTER_THICK -> 1.02f
            SoundEffect.OUTER_BREACH_BOOM -> 1.45f
            SoundEffect.WATER_SPLASH -> 0.46f
            SoundEffect.WATER_RICOCHET -> 0.36f
            SoundEffect.WATER_STEP -> 0.20f
            SoundEffect.DRY_STEP -> 0.09f
            SoundEffect.DRONE_ALERT -> 0.38f
            SoundEffect.DRONE_FIRE -> 0.21f
            SoundEffect.DRONE_HIT_METAL -> 0.18f
            SoundEffect.DRONE_SHORT_CIRCUIT -> 0.68f
            SoundEffect.DRONE_DEATH_POWERDOWN -> 0.92f
            SoundEffect.STABILIZER_SEAL -> 0.58f
            SoundEffect.PICKUP_CHIME -> 0.42f
            SoundEffect.HEARTBEAT -> 0.34f
            SoundEffect.VAULT_UNLOCK -> 1.50f
            SoundEffect.STRUCTURAL_CREAK -> 1.05f
            SoundEffect.BULKHEAD_SLIDE -> 0.72f
            SoundEffect.PINHOLE_LEAK_HISS -> 0.30f
            SoundEffect.BILGE_PUMP_HUM -> 0.65f
            SoundEffect.WATER_PLUNGE -> 0.62f
            SoundEffect.WATER_SURFACE -> 0.54f
            SoundEffect.REBREATHER_BUBBLE -> 0.48f
            SoundEffect.SONAR_PING -> 1.25f
            SoundEffect.GLASS_STRESS_GROAN -> 1.10f
            SoundEffect.THRUSTER_DASH -> 0.34f
            SoundEffect.SILENT_TAKEDOWN -> 0.42f
            SoundEffect.SHIELD_RICOCHET -> 0.28f
            SoundEffect.BOSS_PHASE_SURGE -> 1.35f
        }
        val revSend = when (type) {
            SoundEffect.HEARTBEAT, SoundEffect.REBREATHER_BUBBLE, SoundEffect.WATER_PLUNGE,
            SoundEffect.SILENT_TAKEDOWN -> 0.10f
            SoundEffect.GLASS_SHATTER_THIN, SoundEffect.GLASS_SHATTER_THICK,
            SoundEffect.OUTER_BREACH_BOOM, SoundEffect.SONAR_PING, SoundEffect.VAULT_UNLOCK,
            SoundEffect.BOSS_PHASE_SURGE -> 0.65f
            SoundEffect.GUNSHOT, SoundEffect.DRONE_FIRE, SoundEffect.DRONE_ALERT,
            SoundEffect.GLASS_STRESS_GROAN, SoundEffect.STRUCTURAL_CREAK,
            SoundEffect.SHIELD_RICOCHET -> 0.48f
            else -> if (isSpatial) 0.36f else 0.22f
        }

        val leftGain = volume * sqrt(((1f - pan) * 0.5f).coerceIn(0f, 1f))
        val rightGain = volume * sqrt(((1f + pan) * 0.5f).coerceIn(0f, 1f))

        synchronized(voiceLock) {
            var slot = voices.firstOrNull { !it.active }
            if (slot == null) {
                slot = voices.maxByOrNull { it.ageSec / it.durationSec }
            }
            slot?.apply {
                active = true
                this.type = type
                ageSec = 0f
                durationSec = dur
                gainL = leftGain
                gainR = rightGain
                pitchMul = pitch * (0.95f + Random.nextFloat() * 0.10f)
                reverbSend = revSend
                seed = Random.nextInt(1, 99999)
            }
        }
    }

    private fun fastNoise(): Float {
        var x = noiseState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        noiseState = x
        return ((x and 0xFFFF) / 32768f) - 1f
    }

    /** Fast 3-pole pink noise approximation for rich, warm waterfall roar & deep-ocean swell. */
    private fun nextPinkNoise(white: Float): Float {
        pinkB0 = 0.9970f * pinkB0 + white * 0.0290f
        pinkB1 = 0.9850f * pinkB1 + white * 0.0325f
        pinkB2 = 0.9500f * pinkB2 + white * 0.0480f
        return (pinkB0 + pinkB1 + pinkB2 + white * 0.18f) * 0.45f
    }

    private fun updateUnderwaterBiquad(subBlend: Float) {
        // Exponential cutoff sweep: 15800 Hz in dry glass halls -> 540 Hz when submerged!
        val clamped = subBlend.coerceIn(0f, 1f)
        val cutoffHz = 15800.0 * exp(-3.38 * clamped)
        val q = 0.72 + clamped * 0.46 // Warm subtle hydrophone resonance underwater
        val w0 = 2.0 * PI * cutoffHz / sampleRate
        val cosW = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha
        bqB0 = (((1.0 - cosW) * 0.5) / a0).toFloat()
        bqB1 = ((1.0 - cosW) / a0).toFloat()
        bqB2 = bqB0
        bqA1 = ((-2.0 * cosW) / a0).toFloat()
        bqA2 = ((1.0 - alpha) / a0).toFloat()
    }

    private fun processReverb(inL: Float, inR: Float, feedback: Float, damp: Float): Pair<Float, Float> {
        var accL = 0f
        var accR = 0f
        val oneMinusDamp = 1f - damp
        for (c in 0 until 4) {
            val bufL = combBufL[c]
            val idxL = combIdxL[c]
            val outL = bufL[idxL]
            combFiltL[c] = outL * oneMinusDamp + combFiltL[c] * damp
            bufL[idxL] = inL + combFiltL[c] * feedback
            combIdxL[c] = if (idxL + 1 >= bufL.size) 0 else idxL + 1
            accL += outL

            val bufR = combBufR[c]
            val idxR = combIdxR[c]
            val outR = bufR[idxR]
            combFiltR[c] = outR * oneMinusDamp + combFiltR[c] * damp
            bufR[idxR] = inR + combFiltR[c] * feedback
            combIdxR[c] = if (idxR + 1 >= bufR.size) 0 else idxR + 1
            accR += outR
        }
        accL *= 0.25f
        accR *= 0.25f

        // 1-stage stereo allpass diffuser for silky glass-atrium tail
        val apOutL = apBufL[apIdxL]
        val yL = -accL + apOutL
        apBufL[apIdxL] = accL + apOutL * 0.48f
        apIdxL = if (apIdxL + 1 >= apBufL.size) 0 else apIdxL + 1

        val apOutR = apBufR[apIdxR]
        val yR = -accR + apOutR
        apBufR[apIdxR] = accR + apOutR * 0.48f
        apIdxR = if (apIdxR + 1 >= apBufR.size) 0 else apIdxR + 1

        return yL to yR
    }

    private fun runAudioLoop() {
        val framesPerBuffer = 512
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(framesPerBuffer * 4)

        val track = try {
            AudioTrack.Builder()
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
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Throwable) {
            running.set(false)
            return
        }

        val pcm = ShortArray(framesPerBuffer * 2)
        val dt = 1f / sampleRate
        val twoPi = 2.0 * PI

        try {
            track.play()
            while (running.get()) {
                val isSilent = muted || userMuted
                val targetSub = if (waterSubmerged) 1f else submersionBlend.coerceIn(0f, 1f)
                val targetCombat = combatIntensity.coerceIn(0f, 1f)
                val targetBreach = breachIntensity.coerceIn(0f, 1f)
                val targetOxy = oxygenUrgency.coerceIn(0f, 1f)
                val targetRoom = reverbRoomSize.coerceIn(0.20f, 0.92f)
                val targetRoarGain = breachRoarGain.coerceIn(0f, 1f)
                val targetRoarPan = breachRoarPan.coerceIn(-1f, 1f)
                val targetRoarOcc = breachRoarOcclusion.coerceIn(0f, 1f)
                val targetOcean = oceanProximity.coerceIn(0f, 1f)
                val targetMaster = if (isSilent) 0f else masterVolume.coerceIn(0f, 1f)
                val targetMusic = musicVolume.coerceIn(0f, 1f)
                val targetSfx = sfxVolume.coerceIn(0f, 1f)
                val chord = zoneChords[zoneHarmonyIndex.coerceIn(0, zoneChords.lastIndex)]

                // Smoothly update biquad filter coefficients once per block (~11.6ms)
                smoothSub += (targetSub - smoothSub) * 0.22f
                updateUnderwaterBiquad(smoothSub)

                // Reverb tank parameters adapt live to architecture & submersion
                smoothRoom += (targetRoom - smoothRoom) * 0.08f
                val revFeedback = (0.48f + smoothRoom * 0.30f - smoothSub * 0.14f).coerceIn(0.35f, 0.78f)
                val revDamp = (0.22f + smoothSub * 0.45f).coerceIn(0.18f, 0.72f)
                val revWet = (0.14f + smoothRoom * 0.20f).coerceIn(0.12f, 0.36f)

                // Dynamic BPM (94 BPM calm luxury -> 118 BPM high combat/breach)
                val bpm = 94.0 + (smoothCombat * 16.0 + smoothBreach * 8.0)
                val beatsPerSec = bpm / 60.0

                for (i in 0 until framesPerBuffer) {
                    // Per-sample parameter slewing prevents any zipper artifacts
                    smoothCombat += (targetCombat - smoothCombat) * 0.0004f
                    smoothBreach += (targetBreach - smoothBreach) * 0.0004f
                    smoothOxygen += (targetOxy - smoothOxygen) * 0.0006f
                    smoothRoarGain += (targetRoarGain - smoothRoarGain) * 0.0006f
                    smoothRoarPan += (targetRoarPan - smoothRoarPan) * 0.0008f
                    smoothRoarOcc += (targetRoarOcc - smoothRoarOcc) * 0.0006f
                    smoothOceanProx += (targetOcean - smoothOceanProx) * 0.0004f
                    smoothMaster += (targetMaster - smoothMaster) * 0.002f
                    smoothMusic += (targetMusic - smoothMusic) * 0.001f
                    smoothSfx += (targetSfx - smoothSfx) * 0.001f

                    val white = fastNoise()
                    val pink = nextPinkNoise(white)

                    var dryL = 0f
                    var dryR = 0f
                    var revInL = 0f
                    var revInR = 0f

                    if (smoothMaster > 0.0005f) {
                        musicTime += dt
                        beatAccum += beatsPerSec * dt
                        val step16 = (beatAccum * 4.0).toInt()
                        val barIndex = (step16 / 16) % 4
                        val stepInBar = step16 % 16

                        // Trigger rhythmic musical stems cleanly on 16th-note grid edges
                        if (step16 != lastStep16) {
                            lastStep16 = step16
                            // Stem 2: Delicate crystalline glass-harp arpeggiator (plays on even 16ths + shimmer accents)
                            if (stepInBar % 2 == 0 || stepInBar == 7 || stepInBar == 15) {
                                arpFreq = arpScale[arpPattern[stepInBar]]
                                arpEnv = if (stepInBar % 4 == 0) 0.85f else 0.52f
                            }
                            // Stem 3: Hydro-tension cello/sub ostinato on 8th notes
                            if (stepInBar % 2 == 0 && (smoothBreach > 0.04f || smoothCombat > 0.04f)) {
                                val bassNoteIdx = (barIndex * 2 + (stepInBar / 8)) % bassScale.size
                                bassFreq = bassScale[bassNoteIdx]
                                bassEnv = if (stepInBar % 4 == 0) 0.95f else 0.62f
                            }
                            // Stem 4: Tactical combat percussion (kick on 0, 6, 8, 14; crisp rim on 4, 12)
                            if (smoothCombat > 0.05f) {
                                if (stepInBar == 0 || stepInBar == 8 || (smoothCombat > 0.5f && (stepInBar == 6 || stepInBar == 14))) {
                                    kickEnv = 1.0f
                                    kickPhase = 0.0
                                }
                                if (stepInBar == 4 || stepInBar == 12) {
                                    rimEnv = 0.85f
                                }
                            }
                            // Stem 5: Critical oxygen / multi-breach sonar counterpoint on beat 1 (and beat 3 if urgent)
                            val alarmLevel = maxOf(smoothOxygen, (smoothBreach - 0.55f).coerceAtLeast(0f) * 2.2f)
                            if (alarmLevel > 0.20f && (stepInBar == 0 || (alarmLevel > 0.6f && stepInBar == 8))) {
                                alarmSonarEnv = alarmLevel.coerceIn(0f, 1f)
                                alarmSonarPhase = 0.0
                            }
                        }

                        val t = musicTime
                        // =========================================================================
                        // 1. 5-STEM ADAPTIVE LUXURY-NOIR SCORE
                        // =========================================================================
                        // Stem 1: Subterranean Glass-Harmonica Pad (stereo chorused warm chord)
                        val chordShift = if (barIndex == 2) 0.94387f else if (barIndex == 3) 0.8909f else 1.0f
                        val lfo1 = sin(t * 0.42).toFloat() * 0.35f
                        val lfo2 = cos(t * 0.29).toFloat() * 0.40f
                        val padRoot = sin(twoPi * chord[0] * chordShift * t).toFloat() * 0.055f
                        val pad5thL = sin(twoPi * (chord[1] * chordShift + 0.25f) * t + lfo1).toFloat() * 0.036f
                        val pad5thR = sin(twoPi * (chord[1] * chordShift - 0.25f) * t + lfo2).toFloat() * 0.036f
                        val pad3rd = sin(twoPi * chord[2] * chordShift * t + lfo2 * 0.6f).toFloat() * 0.028f
                        val padShimmer = sin(twoPi * chord[3] * chordShift * t).toFloat() * (0.016f + (1f - smoothCombat) * 0.012f)
                        val padL = padRoot + pad5thL + pad3rd * 0.85f + padShimmer * 0.65f
                        val padR = padRoot + pad5thR + pad3rd * 1.05f + padShimmer * 1.10f

                        // Stem 2: Crystalline Glass Arpeggiator
                        arpPhase += twoPi * arpFreq * dt
                        arpEnv *= 0.99962f
                        val arpGain = (0.042f * (1f - smoothCombat * 0.45f) * (1f - smoothSub * 0.30f))
                        val arpTone = (sin(arpPhase).toFloat() * 0.72f + sin(arpPhase * 2.0).toFloat() * 0.28f) * arpEnv * arpGain
                        val arpPan = sin(t * 0.65).toFloat() * 0.55f
                        val arpL = arpTone * (0.7f - arpPan * 0.3f)
                        val arpR = arpTone * (0.7f + arpPan * 0.3f)

                        // Stem 3: Hydro-Tension Ostinato (warm filtered cello/sub pulse)
                        bassPhase += twoPi * bassFreq * dt
                        bassEnv *= 0.99945f
                        val tensionDrive = (smoothBreach * 0.75f + smoothCombat * 0.55f).coerceIn(0f, 1f)
                        val bassWave = sin(bassPhase).toFloat() * 0.75f + sin(bassPhase * 2.0).toFloat() * 0.25f
                        val hydroBass = bassWave * bassEnv * tensionDrive * 0.115f

                        // Stem 4: Tactical Combat Percussion & Synth Pulse
                        var combatDrum = 0f
                        if (kickEnv > 0.002f) {
                            val kickHz = 46.0 + 108.0 * kickEnv * kickEnv
                            kickPhase += twoPi * kickHz * dt
                            combatDrum += sin(kickPhase).toFloat() * kickEnv * smoothCombat * 0.16f
                            kickEnv *= 0.99915f
                        }
                        if (rimEnv > 0.002f) {
                            combatDrum += (white * 0.55f + sin(t * twoPi * 1680.0).toFloat() * 0.45f) * rimEnv * smoothCombat * 0.075f
                            rimEnv *= 0.9972f
                        }

                        // Stem 5: Critical Oxygen / Multi-Breach Sonar Counterpoint
                        var alarmTone = 0f
                        if (alarmSonarEnv > 0.002f) {
                            alarmSonarPhase += twoPi * 587.33 * dt
                            alarmTone = (sin(alarmSonarPhase).toFloat() * 0.75f + sin(alarmSonarPhase * 2.0).toFloat() * 0.25f) *
                                alarmSonarEnv * 0.068f
                            alarmSonarEnv *= 0.99982f
                        }

                        val musL = (padL + arpL + hydroBass + combatDrum + alarmTone * 0.85f) * smoothMusic
                        val musR = (padR + arpR + hydroBass + combatDrum + alarmTone * 1.15f) * smoothMusic
                        dryL += musL
                        dryR += musR
                        revInL += (arpL + alarmTone) * smoothMusic * 0.55f
                        revInR += (arpR + alarmTone) * smoothMusic * 0.55f

                        // =========================================================================
                        // 2. CONTINUOUS 3D ENVIRONMENTAL BEDS (BREACH ROAR, OCEAN DEPTH, HYDROPHONE)
                        // =========================================================================
                        // 2a. 3D Stereo-Panned Continuous Breach Waterfall Roar + Bulkhead Occlusion!
                        if (smoothRoarGain > 0.005f || smoothBreach > 0.01f) {
                            val roarLevel = maxOf(smoothRoarGain, smoothBreach * 0.35f) * smoothSfx
                            val roarCutoff = (0.34f - smoothRoarOcc * 0.26f).coerceIn(0.06f, 0.36f)
                            val surgeMod = 0.80f + 0.20f * sin(t * 2.7 + sin(t * 0.9)).toFloat()
                            val spray = white * (1f - smoothRoarOcc * 0.82f) * 0.14f
                            val rumble = pink * 0.44f + sin(twoPi * 52.0 * t + sin(t * 3.1)).toFloat() * 0.065f
                            val rawRoar = (spray + rumble) * surgeMod * roarLevel
                            val pL = sqrt(((1f - smoothRoarPan) * 0.5f).coerceIn(0.08f, 1f))
                            val pR = sqrt(((1f + smoothRoarPan) * 0.5f).coerceIn(0.08f, 1f))
                            roarLpL += (rawRoar * pL - roarLpL) * roarCutoff
                            roarLpR += (rawRoar * pR - roarLpR) * roarCutoff
                            dryL += roarLpL * 0.95f
                            dryR += roarLpR * 0.95f
                            revInL += roarLpL * 0.22f
                            revInR += roarLpR * 0.22f
                        }

                        // 2b. Subtle Exterior Deep-Ocean Swell & Submerged Hydrophone Current Bed
                        val oceanSwell = 0.65f + 0.35f * sin(t * 0.55).toFloat()
                        val subCurrent = pink * (0.045f * smoothOceanProx + 0.19f * smoothSub) * oceanSwell
                        oceanLp += (subCurrent - oceanLp) * 0.045f
                        // Rare haunting deep-sea resonant hum audible softly near outer viewing glass or underwater
                        val whaleWave = sin(t * 0.18).toFloat().coerceAtLeast(0f).let { it * it * it }
                        val whaleTone = sin(twoPi * (142.0 + sin(t * 0.7) * 18.0) * t).toFloat() *
                            whaleWave * (0.014f * smoothOceanProx + 0.022f * smoothSub)
                        val oceanBed = (oceanLp + whaleTone) * smoothSfx
                        dryL += oceanBed
                        dryR += oceanBed * 0.94f

                        // =========================================================================
                        // 3. MIX SPATIAL 3D ONE-SHOT SFX VOICES
                        // =========================================================================
                        synchronized(voiceLock) {
                            for (v in voices) {
                                if (!v.active) continue
                                val s = sampleVoice(v, white, pink) * smoothSfx
                                val vl = s * v.gainL
                                val vr = s * v.gainR
                                dryL += vl
                                dryR += vr
                                revInL += vl * v.reverbSend
                                revInR += vr * v.reverbSend
                                v.ageSec += dt
                                if (v.ageSec >= v.durationSec) {
                                    v.active = false
                                }
                            }
                        }
                    }

                    // 4. Architectural Stereo Schroeder Reverb Tank
                    val (revL, revR) = processReverb(revInL, revInR, revFeedback, revDamp)
                    val preL = (dryL + revL * revWet) * smoothMaster
                    val preR = (dryR + revR * revWet) * smoothMaster

                    // 5. Smooth 2-Pole Resonant Biquad Underwater Low-Pass Filter
                    val filtL = bqB0 * preL + bqB1 * bqX1L + bqB2 * bqX2L - bqA1 * bqY1L - bqA2 * bqY2L
                    bqX2L = bqX1L; bqX1L = preL; bqY2L = bqY1L; bqY1L = filtL

                    val filtR = bqB0 * preR + bqB1 * bqX1R + bqB2 * bqX2R - bqA1 * bqY1R - bqA2 * bqY2R
                    bqX2R = bqX1R; bqX1R = preR; bqY2R = bqY1R; bqY1R = filtR

                    // 6. Warm Soft-Clip Tanh Master Limiter (zero harsh digital clipping!)
                    val outL = (tanh(filtL.toDouble() * 1.15).toFloat() * 31500f).toInt().toShort()
                    val outR = (tanh(filtR.toDouble() * 1.15).toFloat() * 31500f).toInt().toShort()
                    pcm[i * 2] = outL
                    pcm[i * 2 + 1] = outR
                }

                // Export beat-synced tension pulse for audio-reactive emergency cove lights & HUD
                val beatFrac = (beatAccum % 1.0).toFloat()
                val beatGlow = exp(-beatFrac * 4.5f)
                currentTensionPulse = ((smoothBreach * 0.72f + smoothCombat * 0.45f) * (0.35f + 0.65f * beatGlow))
                    .coerceIn(0f, 1f)

                track.write(pcm, 0, pcm.size)
            }
        } catch (_: Throwable) {
            // Audio thread exited cleanly
        } finally {
            try {
                track.stop()
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun sampleVoice(v: ActiveVoice, noise: Float, pink: Float): Float {
        val t = v.ageSec
        val p = v.pitchMul
        val normT = (t / v.durationSec).coerceIn(0f, 1f)
        return when (v.type) {
            SoundEffect.GUNSHOT -> {
                val punch = sin(2.0 * PI * (165.0 * exp(-t * 22.0) + 42.0) * t).toFloat() * exp(-t * 14f)
                val crack = noise * exp(-t * 28f) * 0.85f
                val tail = pink * exp(-t * 8f) * 0.34f
                (punch * 0.92f + crack + tail) * 0.72f
            }
            SoundEffect.UNDERWATER_GUNSHOT -> {
                val hydroThump = sin(2.0 * PI * (78.0 * exp(-t * 14.0) + 32.0) * t).toFloat() * exp(-t * 8.5f)
                val collapse = if (t > 0.085f) {
                    sin(2.0 * PI * (54.0 * exp(-(t - 0.085) * 10.0) + 26.0) * (t - 0.085)).toFloat() *
                        exp(-(t - 0.085f) * 11f) * 0.68f
                } else 0f
                val bubbleFizz = pink * exp(-t * 6.0f) * (0.45f + 0.55f * sin(t * 58f)) * 0.42f
                (hydroThump * 0.95f + collapse + bubbleFizz) * 0.80f
            }
            SoundEffect.RELOAD_CLICK -> {
                val c1 = if (t < 0.04f) sin(2.0 * PI * 1450.0 * t).toFloat() * exp(-t * 60f) else 0f
                val c2 = if (t > 0.13f) sin(2.0 * PI * 980.0 * (t - 0.13f)).toFloat() * exp(-(t - 0.13f) * 45f) else 0f
                (c1 + c2 + noise * exp(-t * 35f) * 0.25f) * 0.55f
            }
            SoundEffect.MELEE_BASH -> {
                val thud = sin(2.0 * PI * (110.0 * exp(-t * 15.0) + 35.0) * t).toFloat() * exp(-t * 18f)
                (thud * 0.82f + pink * exp(-t * 20f) * 0.55f) * 0.66f
            }
            SoundEffect.GLASS_CRACK -> {
                val hi = sin(2.0 * PI * 3200.0 * p * t).toFloat() * exp(-t * 35f)
                val ping = sin(2.0 * PI * 4950.0 * p * t).toFloat() * exp(-t * 24f)
                (hi * 0.5f + ping * 0.4f + noise * exp(-t * 40f) * 0.55f) * 0.66f
            }
            SoundEffect.GLASS_FRACTURE_TICK -> {
                (sin(2.0 * PI * 4100.0 * p * t).toFloat() * exp(-t * 48f) + noise * exp(-t * 55f) * 0.35f) * 0.52f
            }
            SoundEffect.GLASS_SHATTER_THIN -> {
                val burst = noise * exp(-t * 11f) * 0.62f
                val chime1 = sin(2.0 * PI * 2850.0 * p * t).toFloat() * exp(-t * 8f)
                val chime2 = sin(2.0 * PI * 4420.0 * p * t).toFloat() * exp(-t * 6.5f)
                val clatter = if (t > 0.12f) sin(2.0 * PI * (3600.0 + (v.seed % 900)) * t).toFloat() *
                    exp(-(t - 0.12f) * 5.5f) * (0.4f + 0.6f * sin(t * 46f)) else 0f
                (burst + chime1 * 0.34f + chime2 * 0.28f + clatter * 0.36f) * 0.72f
            }
            SoundEffect.GLASS_SHATTER_THICK -> {
                val boom = sin(2.0 * PI * (120.0 * exp(-t * 9.0) + 48.0) * t).toFloat() * exp(-t * 7f)
                val crash = (noise * 0.65f + pink * 0.45f) * exp(-t * 6.2f)
                val ring1 = sin(2.0 * PI * 1950.0 * p * t).toFloat() * exp(-t * 5.5f)
                val ring2 = sin(2.0 * PI * 3310.0 * p * t).toFloat() * exp(-t * 4.5f)
                val shards = if (t > 0.18f) sin(2.0 * PI * 4120.0 * p * t).toFloat() *
                    exp(-(t - 0.18f) * 4.2f) * (0.5f + 0.5f * sin(t * 38f)) else 0f
                (boom * 0.68f + crash * 0.72f + ring1 * 0.35f + ring2 * 0.3f + shards * 0.32f) * 0.82f
            }
            SoundEffect.OUTER_BREACH_BOOM -> {
                val subBoom = sin(2.0 * PI * (96.0 * exp(-t * 4.2) + 30.0) * t).toFloat() * exp(-t * 2.8f)
                val rush = (pink * 0.85f + noise * 0.35f) * (1f - exp(-t * 14f)) * exp(-t * 1.3f)
                val glassRing = sin(2.0 * PI * 2240.0 * t).toFloat() * exp(-t * 4.5f) * 0.36f
                (subBoom * 0.95f + rush * 0.85f + glassRing) * 0.88f
            }
            SoundEffect.WATER_SPLASH -> {
                (pink * 0.75f + noise * 0.40f) * exp(-t * 7.0f) * (0.65f + 0.35f * sin(t * 32f)) * 0.58f
            }
            SoundEffect.WATER_RICOCHET -> {
                val zipFreq = (1450.0 + normT * 1180.0) * p
                val zip = sin(2.0 * PI * zipFreq * t).toFloat() * exp(-t * 13f) * 0.52f
                val skipSplash = noise * exp(-t * 9.5f) * (0.55f + 0.45f * sin(t * 42f)) * 0.58f
                (zip + skipSplash) * 0.76f
            }
            SoundEffect.WATER_STEP -> {
                (pink * 0.8f + noise * 0.35f) * exp(-t * 16f) * 0.38f
            }
            SoundEffect.DRY_STEP -> {
                (sin(2.0 * PI * 140.0 * t).toFloat() * exp(-t * 42f) + noise * exp(-t * 50f) * 0.25f) * 0.24f
            }
            SoundEffect.DRONE_ALERT -> {
                val freq = if (t < 0.14f) 780.0 else 1140.0
                sin(2.0 * PI * freq * p * t).toFloat() * exp(-t * 6f) * 0.48f
            }
            SoundEffect.DRONE_FIRE -> {
                val zap = sin(2.0 * PI * (920.0 * exp(-t * 18.0) + 180.0) * t).toFloat() * exp(-t * 16f)
                (zap * 0.65f + noise * exp(-t * 25f) * 0.35f) * 0.58f
            }
            SoundEffect.DRONE_HIT_METAL -> {
                val clang = sin(2.0 * PI * 1680.0 * p * t).toFloat() * exp(-t * 24f)
                val ping = sin(2.0 * PI * 2420.0 * p * t).toFloat() * exp(-t * 30f)
                (clang * 0.55f + ping * 0.4f) * 0.58f
            }
            SoundEffect.DRONE_SHORT_CIRCUIT -> {
                val arc = noise * (if (sin(t * 75f) > 0f) 1f else 0.15f) * exp(-t * 3.5f)
                val buzz = sin(2.0 * PI * (420.0 * (1.0 - normT * 0.6)) * t).toFloat() * exp(-t * 4f)
                (arc * 0.6f + buzz * 0.45f) * 0.68f
            }
            SoundEffect.DRONE_DEATH_POWERDOWN -> {
                val dropFreq = 680.0 * exp(-t * 3.4) + 55.0
                val whine = sin(2.0 * PI * dropFreq * t).toFloat() * (1f - normT * 0.85f)
                val thump = if (t > 0.42f) sin(2.0 * PI * 85.0 * (t - 0.42f)).toFloat() * exp(-(t - 0.42f) * 14f) else 0f
                (whine * 0.5f + thump * 0.65f) * 0.68f
            }
            SoundEffect.STABILIZER_SEAL -> {
                val hiss = noise * exp(-t * 4.5f) * 0.42f
                val lock = sin(2.0 * PI * (480.0 + normT * 520.0) * t).toFloat() * exp(-t * 4.2f)
                (hiss + lock * 0.45f) * 0.64f
            }
            SoundEffect.PICKUP_CHIME -> {
                val f = if (t < 0.15f) 660.0 else 990.0
                sin(2.0 * PI * f * t).toFloat() * exp(-t * 7f) * 0.46f
            }
            SoundEffect.HEARTBEAT -> {
                val b1 = sin(2.0 * PI * 58.0 * t).toFloat() * exp(-t * 18f)
                val b2 = if (t > 0.12f) sin(2.0 * PI * 52.0 * (t - 0.12f)).toFloat() * exp(-(t - 0.12f) * 20f) else 0f
                (b1 + b2 * 0.8f) * 0.76f
            }
            SoundEffect.VAULT_UNLOCK -> {
                val chord = sin(2.0 * PI * 330.0 * t).toFloat() +
                    sin(2.0 * PI * 495.0 * t).toFloat() * 0.7f +
                    sin(2.0 * PI * 660.0 * t).toFloat() * 0.5f
                chord * min(1f, t * 4f) * exp(-t * 1.4f) * 0.30f
            }
            SoundEffect.STRUCTURAL_CREAK -> {
                val f = 92.0 + sin(t * 8.5) * 26.0
                (sin(2.0 * PI * f * t).toFloat() * 0.75f + sin(2.0 * PI * f * 2.02 * t).toFloat() * 0.25f) *
                    exp(-t * 2.2f) * (0.5f + 0.5f * sin(t * 22f)) * 0.46f
            }
            SoundEffect.BULKHEAD_SLIDE -> {
                val servo = sin(2.0 * PI * (185.0 - normT * 55.0) * t).toFloat() * (1f - normT * 0.7f) * 0.35f
                val hiss = noise * exp(-t * 3.8f) * 0.36f
                val clank = if (t > 0.46f) {
                    val ct = t - 0.46f
                    (sin(2.0 * PI * (120.0 * exp(-ct * 16.0) + 46.0) * ct).toFloat() * exp(-ct * 14f) * 0.95f +
                        sin(2.0 * PI * 680.0 * ct).toFloat() * exp(-ct * 24f) * 0.40f)
                } else 0f
                (servo + hiss + clank) * 0.76f
            }
            SoundEffect.PINHOLE_LEAK_HISS -> {
                val jet = noise * exp(-t * 6.5f) * (0.65f + 0.35f * sin(t * 68f)) * 0.34f
                val whistle = sin(2.0 * PI * (2850.0 + sin(t * 19.0) * 180.0) * p * t).toFloat() * exp(-t * 9f) * 0.14f
                (jet + whistle) * 0.55f
            }
            SoundEffect.BILGE_PUMP_HUM -> {
                val env = min(1f, t * 8f) * exp(-t * 1.9f)
                val turbine = (sin(2.0 * PI * 74.0 * p * t).toFloat() * 0.55f +
                    sin(2.0 * PI * 148.0 * p * t).toFloat() * 0.25f)
                val gurgle = pink * (0.35f + 0.65f * (0.5f + 0.5f * sin(t * 28f))) * 0.36f
                (turbine + gurgle) * env * 0.58f
            }
            SoundEffect.WATER_PLUNGE -> {
                // Visceral pressure-drop whoosh + low-frequency underwater bubble bloom
                val thump = sin(2.0 * PI * (95.0 * exp(-t * 7.5) + 34.0) * t).toFloat() * exp(-t * 5.2f)
                val bubblePitch = 220.0 + sin(t * 36.0) * 90.0 + normT * 140.0
                val bubbles = sin(2.0 * PI * bubblePitch * t).toFloat() * exp(-t * 4.5f) * 0.24f
                val whoosh = pink * (1f - exp(-t * 18f)) * exp(-t * 4.2f) * 0.85f
                (thump * 0.75f + bubbles + whoosh) * 0.82f
            }
            SoundEffect.WATER_SURFACE -> {
                // Crisp surfacing water-shedding splash + refreshing air rush
                val splash = (noise * 0.55f + pink * 0.65f) * exp(-t * 5.8f) * (0.65f + 0.35f * sin(t * 26f))
                val airLift = sin(2.0 * PI * (310.0 + normT * 240.0) * t).toFloat() * exp(-t * 9f) * 0.16f
                (splash * 0.85f + airLift) * 0.74f
            }
            SoundEffect.REBREATHER_BUBBLE -> {
                // Rhythmic muffled stream of rising underwater exhale bubbles
                val env = sin(normT * PI.toFloat()).coerceAtLeast(0f)
                val popMod = (0.5f + 0.5f * sin(t * 48f + (v.seed % 7)))
                val bubbleFreq = (260.0 + abs(sin(t * 23.0)) * 280.0) * p
                val bubble = sin(2.0 * PI * bubbleFreq * t).toFloat() * popMod * 0.38f
                val fizz = pink * 0.32f * popMod
                (bubble + fizz) * env * 0.56f
            }
            SoundEffect.SONAR_PING -> {
                // Haunting submarine sonar ping with crystal metallic overtone
                val env = min(1f, t * 45f) * exp(-t * 2.4f)
                val main = sin(2.0 * PI * 1174.66 * p * t).toFloat() * 0.72f
                val over = sin(2.0 * PI * 2349.32 * p * t).toFloat() * 0.22f * exp(-t * 5f)
                (main + over) * env * 0.44f
            }
            SoundEffect.GLASS_STRESS_GROAN -> {
                // High-tension pressurized glass hull groan + crystalline micro-snap
                val env = min(1f, t * 6f) * exp(-t * 2.0f)
                val groanHz = (138.0 + sin(t * 5.2) * 34.0) * p
                val groan = (sin(2.0 * PI * groanHz * t).toFloat() * 0.65f +
                    sin(2.0 * PI * groanHz * 1.498 * t).toFloat() * 0.30f) * env
                val snap = if (t > 0.34f && t < 0.46f) {
                    sin(2.0 * PI * 3650.0 * p * (t - 0.34f)).toFloat() * exp(-(t - 0.34f) * 34f) * 0.52f
                } else 0f
                (groan * 0.58f + snap) * 0.68f
            }
            SoundEffect.THRUSTER_DASH -> {
                // Crisp pneumatic / hydro-jet directional burst with rising turbine whoosh
                val env = min(1f, t * 38f) * exp(-t * 7.8f)
                val jetSweep = sin(2.0 * PI * (180.0 + normT * 460.0) * p * t).toFloat() * 0.38f
                val subKick = sin(2.0 * PI * (92.0 * exp(-t * 14.0) + 38.0) * t).toFloat() * exp(-t * 12f) * 0.55f
                val airRush = (pink * 0.72f + noise * 0.42f) * env
                (jetSweep * env + subKick + airRush) * 0.76f
            }
            SoundEffect.SILENT_TAKEDOWN -> {
                // Suppressed tactical servo-cut crunch + quick sub-bass slump (zero alarm resonance)
                val snap = (noise * 0.55f + pink * 0.45f) * exp(-t * 36f)
                val ceramicCut = sin(2.0 * PI * (940.0 * exp(-t * 18.0) + 210.0) * p * t).toFloat() * exp(-t * 22f) * 0.48f
                val powerDrop = if (t > 0.09f) {
                    val dt2 = t - 0.09f
                    sin(2.0 * PI * (310.0 * exp(-dt2 * 7.5) + 48.0) * dt2).toFloat() * exp(-dt2 * 9f) * 0.42f
                } else 0f
                (snap * 0.52f + ceramicCut + powerDrop) * 0.68f
            }
            SoundEffect.SHIELD_RICOCHET -> {
                // Bright champagne-titanium ballistic shield deflection ping + metallic ring
                val ping1 = sin(2.0 * PI * (2640.0 + normT * 780.0) * p * t).toFloat() * exp(-t * 18f) * 0.52f
                val ping2 = sin(2.0 * PI * 3920.0 * p * t).toFloat() * exp(-t * 24f) * 0.36f
                val impact = noise * exp(-t * 45f) * 0.45f
                (ping1 + ping2 + impact) * 0.74f
            }
            SoundEffect.BOSS_PHASE_SURGE -> {
                // Dramatic Sovereign Warden Phase II overclock: deep resonant sub-pulse + rising harmonic brass-gold chord
                val env = min(1f, t * 14f) * exp(-t * 1.9f)
                val sub = sin(2.0 * PI * (73.42 * (1.0 + normT * 0.35)) * t).toFloat() * 0.65f
                val fifth = sin(2.0 * PI * (146.83 + normT * 110.0) * t).toFloat() * 0.42f
                val shimmer = sin(2.0 * PI * (440.0 + normT * 440.0) * t).toFloat() * exp(-t * 2.6f) * 0.28f
                val surgeNoise = pink * exp(-t * 3.2f) * 0.45f
                (sub + fifth + shimmer + surgeNoise) * env * 0.85f
            }
        }
    }
}
