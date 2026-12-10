package com.example.glassestate.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.glassestate.audio.EstateAudioEngine
import com.example.glassestate.audio.EstateHaptics
import com.example.glassestate.data.EstatePreferencesRepository
import com.example.glassestate.engine.GameSimulation
import com.example.glassestate.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class GlassEstateViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = EstatePreferencesRepository(application)
    val audio = EstateAudioEngine()
    val haptics = EstateHaptics(application)
    val input = TouchInputState()

    private val _hudState = MutableStateFlow(HudSnapshot())
    val hudState: StateFlow<HudSnapshot> = _hudState.asStateFlow()

    private val _settings = MutableStateFlow(GameSettings())
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    private val _meta = MutableStateFlow(MetaProgress())
    val meta: StateFlow<MetaProgress> = _meta.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    val simulation = GameSimulation(
        audio = audio,
        haptics = haptics,
        input = input,
        onHudUpdated = { snapshot -> _hudState.value = snapshot },
        onRunFinished = { victory, earlyExtract, summary, checkpoint, upgrade ->
            viewModelScope.launch {
                repo.recordRunResult(victory, earlyExtract, summary, checkpoint, upgrade)
            }
        }
    )

    init {
        viewModelScope.launch {
            repo.settingsFlow.collect { s ->
                _settings.value = s
                simulation.settings = s
                haptics.enabled = s.hapticsEnabled
                applyAudioSettings(s)
            }
        }
        viewModelScope.launch {
            repo.metaFlow.collect { m ->
                _meta.value = m
                simulation.metaProgress = m
            }
        }
        audio.start()
    }

    private fun applyAudioSettings(s: GameSettings) {
        audio.masterVolume = s.masterVolume
        audio.musicVolume = s.musicVolume
        audio.sfxVolume = s.sfxVolume
        audio.userMuted = s.audioMuted
    }

    fun updateSettings(transform: (GameSettings) -> GameSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        simulation.settings = updated
        haptics.enabled = updated.hapticsEnabled
        applyAudioSettings(updated)
        viewModelScope.launch {
            repo.saveSettings(updated)
        }
    }

    fun openSettings() {
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    fun startNewRun() = simulation.startNewRun()
    fun restartCheckpoint() = simulation.restartFromCheckpoint()
    fun pauseGame() = simulation.pauseGame()
    fun resumeGame() = simulation.resumeGame()
    fun returnToTitle() = simulation.returnToTitle()
    fun selectUpgrade(upgrade: UpgradeType) = simulation.selectUpgrade(upgrade)

    fun onHostPause() {
        audio.muted = true
        input.clearAll()
        if (_hudState.value.phase == GamePhase.PLAYING) {
            simulation.pauseGame()
        }
    }

    fun onHostResume() {
        audio.muted = false
    }

    override fun onCleared() {
        super.onCleared()
        audio.stop()
    }
}
