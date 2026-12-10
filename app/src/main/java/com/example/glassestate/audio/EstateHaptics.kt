package com.example.glassestate.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class EstateHaptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile var enabled: Boolean = true

    fun pulseFire() = buzz(16L, 110)
    fun pulseMelee() = buzz(32L, 180)
    fun pulseGlassCrack() = buzz(22L, 130)
    fun pulseGlassShatter() = buzz(58L, 225)
    fun pulseOuterBreach() = buzz(95L, 255)
    fun pulsePlayerDamage() = buzz(55L, 210)
    fun pulseInteract() = buzz(28L, 145)

    private fun buzz(durationMs: Long, amplitude: Int) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        } catch (_: SecurityException) {
            // Safe fallback if vibration blocked by system policy
        }
    }
}
