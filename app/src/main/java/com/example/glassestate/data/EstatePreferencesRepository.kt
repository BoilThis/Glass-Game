package com.example.glassestate.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.glassestate.model.CheckpointId
import com.example.glassestate.model.GameSettings
import com.example.glassestate.model.GraphicsQuality
import com.example.glassestate.model.MetaProgress
import com.example.glassestate.model.RunSummary
import com.example.glassestate.model.UpgradeType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.estateDataStore: DataStore<Preferences> by preferencesDataStore(name = "glass_estate_prefs")

class EstatePreferencesRepository(private val context: Context) {

    private object Keys {
        val LOOK_SENS = floatPreferencesKey("look_sens")
        val FOV = floatPreferencesKey("fov")
        val AIM_ASSIST = floatPreferencesKey("aim_assist")
        val AUTO_FIRE = booleanPreferencesKey("auto_fire")
        val CAMERA_BOB = booleanPreferencesKey("camera_bob")
        val LEFT_HANDED = booleanPreferencesKey("left_handed")
        val JOYSTICK_SCALE = floatPreferencesKey("joystick_scale")
        val CONTROLS_OPACITY = floatPreferencesKey("controls_opacity")
        val SUBTITLES = booleanPreferencesKey("subtitles")
        val HAPTICS = booleanPreferencesKey("haptics")
        val CROUCH_TOGGLE = booleanPreferencesKey("crouch_toggle")
        val DYNAMIC_CROSSHAIR = booleanPreferencesKey("dynamic_crosshair")
        val GRAPHICS_QUALITY = stringPreferencesKey("graphics_quality")
        val MASTER_VOLUME = floatPreferencesKey("master_volume")
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val SFX_VOLUME = floatPreferencesKey("sfx_volume")
        val AUDIO_MUTED = booleanPreferencesKey("audio_muted")

        val TOTAL_RUNS = intPreferencesKey("total_runs")
        val VAULT_EXTRACTIONS = intPreferencesKey("vault_extractions")
        val EARLY_EXTRACTIONS = intPreferencesKey("early_extractions")
        val TOTAL_BREACHES = intPreferencesKey("total_breaches")
        val TOTAL_STABILIZERS = intPreferencesKey("total_stabilizers")
        val BEST_CHECKPOINT = intPreferencesKey("best_checkpoint")
        val UNLOCKED_UPGRADES = stringSetPreferencesKey("unlocked_upgrades")
        val RESIDUAL_WATER_BIAS = floatPreferencesKey("residual_water_bias")
    }

    val settingsFlow: Flow<GameSettings> = context.estateDataStore.data.map { p ->
        GameSettings(
            lookSensitivity = p[Keys.LOOK_SENS] ?: 1.0f,
            fovDegrees = p[Keys.FOV] ?: 74f,
            aimAssistStrength = p[Keys.AIM_ASSIST] ?: 0.85f,
            autoFireEnabled = p[Keys.AUTO_FIRE] ?: true,
            cameraBobEnabled = p[Keys.CAMERA_BOB] ?: true,
            leftHandedMirror = p[Keys.LEFT_HANDED] ?: false,
            joystickScale = p[Keys.JOYSTICK_SCALE] ?: 1.0f,
            controlsOpacity = p[Keys.CONTROLS_OPACITY] ?: 0.78f,
            subtitlesEnabled = p[Keys.SUBTITLES] ?: true,
            hapticsEnabled = p[Keys.HAPTICS] ?: true,
            crouchToggle = p[Keys.CROUCH_TOGGLE] ?: true,
            dynamicCrosshair = p[Keys.DYNAMIC_CROSSHAIR] ?: true,
            graphicsQuality = p[Keys.GRAPHICS_QUALITY]?.let { name ->
                GraphicsQuality.entries.firstOrNull { it.name == name }
            } ?: GraphicsQuality.ULTRA_RICH,
            masterVolume = p[Keys.MASTER_VOLUME] ?: 0.90f,
            musicVolume = p[Keys.MUSIC_VOLUME] ?: 0.72f,
            sfxVolume = p[Keys.SFX_VOLUME] ?: 0.90f,
            audioMuted = p[Keys.AUDIO_MUTED] ?: false
        )
    }

    val metaFlow: Flow<MetaProgress> = context.estateDataStore.data.map { p ->
        val upgradeNames = p[Keys.UNLOCKED_UPGRADES] ?: emptySet()
        val upgrades = upgradeNames.mapNotNull { name ->
            UpgradeType.entries.firstOrNull { it.name == name }
        }.toSet()
        MetaProgress(
            totalRuns = p[Keys.TOTAL_RUNS] ?: 0,
            vaultExtractions = p[Keys.VAULT_EXTRACTIONS] ?: 0,
            earlyExtractions = p[Keys.EARLY_EXTRACTIONS] ?: 0,
            totalBreaches = p[Keys.TOTAL_BREACHES] ?: 0,
            totalStabilizersUsed = p[Keys.TOTAL_STABILIZERS] ?: 0,
            bestCheckpointIndex = p[Keys.BEST_CHECKPOINT] ?: 0,
            unlockedUpgrades = upgrades,
            residualWaterBias = p[Keys.RESIDUAL_WATER_BIAS] ?: 0f
        )
    }

    suspend fun saveSettings(settings: GameSettings) {
        context.estateDataStore.edit { p ->
            p[Keys.LOOK_SENS] = settings.lookSensitivity
            p[Keys.FOV] = settings.fovDegrees
            p[Keys.AIM_ASSIST] = settings.aimAssistStrength
            p[Keys.AUTO_FIRE] = settings.autoFireEnabled
            p[Keys.CAMERA_BOB] = settings.cameraBobEnabled
            p[Keys.LEFT_HANDED] = settings.leftHandedMirror
            p[Keys.JOYSTICK_SCALE] = settings.joystickScale
            p[Keys.CONTROLS_OPACITY] = settings.controlsOpacity
            p[Keys.SUBTITLES] = settings.subtitlesEnabled
            p[Keys.HAPTICS] = settings.hapticsEnabled
            p[Keys.CROUCH_TOGGLE] = settings.crouchToggle
            p[Keys.DYNAMIC_CROSSHAIR] = settings.dynamicCrosshair
            p[Keys.GRAPHICS_QUALITY] = settings.graphicsQuality.name
            p[Keys.MASTER_VOLUME] = settings.masterVolume
            p[Keys.MUSIC_VOLUME] = settings.musicVolume
            p[Keys.SFX_VOLUME] = settings.sfxVolume
            p[Keys.AUDIO_MUTED] = settings.audioMuted
        }
    }

    suspend fun recordRunResult(
        victory: Boolean,
        earlyExtract: Boolean,
        summary: RunSummary,
        checkpoint: CheckpointId,
        unlockedUpgrade: UpgradeType?
    ) {
        context.estateDataStore.edit { p ->
            p[Keys.TOTAL_RUNS] = (p[Keys.TOTAL_RUNS] ?: 0) + 1
            if (victory && !earlyExtract) {
                p[Keys.VAULT_EXTRACTIONS] = (p[Keys.VAULT_EXTRACTIONS] ?: 0) + 1
            } else if (victory) {
                p[Keys.EARLY_EXTRACTIONS] = (p[Keys.EARLY_EXTRACTIONS] ?: 0) + 1
            }
            p[Keys.TOTAL_BREACHES] = (p[Keys.TOTAL_BREACHES] ?: 0) + summary.outerBreaches
            p[Keys.TOTAL_STABILIZERS] = (p[Keys.TOTAL_STABILIZERS] ?: 0) + summary.stabilizersUsed
            p[Keys.BEST_CHECKPOINT] = maxOf(p[Keys.BEST_CHECKPOINT] ?: 0, checkpoint.index)
            if (unlockedUpgrade != null) {
                val current = p[Keys.UNLOCKED_UPGRADES] ?: emptySet()
                p[Keys.UNLOCKED_UPGRADES] = current + unlockedUpgrade.name
            }
            // Light meta persistence between runs: breaches leave residual subterranean dampness
            val prevWater = p[Keys.RESIDUAL_WATER_BIAS] ?: 0f
            val nextWater = if (summary.outerBreaches > 0) {
                (prevWater + 0.06f).coerceAtMost(0.24f)
            } else {
                (prevWater * 0.7f).coerceAtLeast(0f)
            }
            p[Keys.RESIDUAL_WATER_BIAS] = nextWater
        }
    }
}
