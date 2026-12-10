package com.example.glassestate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.glassestate.model.*
import com.example.ui.theme.*

@Composable
fun TitleScreenOverlay(
    meta: MetaProgress,
    onEnterEstate: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        AbyssSlate.copy(alpha = 0.88f),
                        AbyssSlate.copy(alpha = 0.45f),
                        Color.Transparent
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 32.dp, vertical = 22.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .widthIn(max = 460.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.subtitle_tagline),
                style = MaterialTheme.typography.labelMedium,
                color = ChampagneGold
            )
            Text(
                text = "GLASS ESTATE",
                style = MaterialTheme.typography.displayLarge,
                color = SpecularIce
            )
            Text(
                text = "Explore three two-story all-glass underwater mansions linked by parallel glass tunnels. Shoot through glass dividers to flank security drones, breach outer panes carefully, and claim the Medical Vault on Mansion III's upper level.",
                style = MaterialTheme.typography.bodyLarge,
                color = MutedGlassText
            )

            // Meta persistence telemetry strip
            if (meta.totalRuns > 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(DeepGlassSurface.copy(alpha = 0.78f))
                        .border(1.dp, SlateOutline, RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    MetaStat("RUNS", "${meta.totalRuns}")
                    MetaStat("VAULT CLEARS", "${meta.vaultExtractions}")
                    MetaStat("BREACHES", "${meta.totalBreaches}")
                    MetaStat("UPGRADES", "${meta.unlockedUpgrades.size}/4")
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onEnterEstate,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlassCyan,
                        contentColor = AbyssSlate
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("enter_estate_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_enter_estate),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onOpenSettings,
                    border = androidx.compose.foundation.BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("title_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_settings),
                        style = MaterialTheme.typography.labelLarge,
                        color = ChampagneGold
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaStat(label: String, value: String) {
    Column {
        Text(text = value, style = MaterialTheme.typography.labelLarge, color = ChampagneGold)
        Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MutedGlassText)
    }
}

@Composable
fun PauseMenuOverlay(
    hud: HudSnapshot,
    onResume: () -> Unit,
    onRestartCheckpoint: () -> Unit,
    onOpenSettings: () -> Unit,
    onAbandon: () -> Unit
) {
    ModalBackdrop {
        Column(
            modifier = Modifier
                .widthIn(min = 340.dp, max = 420.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DeepGlassSurface.copy(alpha = 0.94f))
                .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.title_paused),
                style = MaterialTheme.typography.headlineMedium,
                color = SpecularIce
            )
            Text(
                text = "CHECKPOINT: ${hud.checkpoint.label.uppercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = ChampagneGold
            )

            Button(
                onClick = onResume,
                colors = ButtonDefaults.buttonColors(containerColor = GlassCyan, contentColor = AbyssSlate),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("resume_button")
            ) {
                Text(stringResource(R.string.btn_resume), style = MaterialTheme.typography.labelLarge)
            }

            OutlinedButton(
                onClick = onRestartCheckpoint,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("restart_checkpoint_button")
            ) {
                Icon(Icons.Filled.Replay, null, tint = SpecularIce, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.btn_restart_checkpoint), style = MaterialTheme.typography.labelLarge, color = SpecularIce)
            }

            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_settings_button")
            ) {
                Icon(Icons.Filled.Settings, null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.btn_settings), style = MaterialTheme.typography.labelLarge, color = ChampagneGold)
            }

            TextButton(
                onClick = onAbandon,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("abandon_run_button")
            ) {
                Text(stringResource(R.string.btn_abandon_run), style = MaterialTheme.typography.labelLarge, color = AlertCrimson)
            }
        }
    }
}

@Composable
fun UpgradeSelectionOverlay(
    choices: List<UpgradeType>,
    alertLevel: Int,
    onSelect: (UpgradeType) -> Unit
) {
    ModalBackdrop {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DeepGlassSurface.copy(alpha = 0.95f))
                .border(1.5.dp, ChampagneGold.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.title_upgrade),
                style = MaterialTheme.typography.headlineMedium,
                color = ChampagneGold
            )
            Text(
                text = "Installing an upgrade raises subterranean security to Alert ${alertLevel + 1}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedGlassText
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                choices.forEach { upgrade ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(FrostedPanelSurface)
                            .border(1.dp, GlassCyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .clickable { onSelect(upgrade) }
                            .padding(14.dp)
                            .testTag("upgrade_card_${upgrade.name.lowercase()}"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Shield, null, tint = GlassCyan, modifier = Modifier.size(22.dp))
                        Text(
                            text = upgrade.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = SpecularIce
                        )
                        Text(
                            text = upgrade.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = ChampagneGold
                        )
                        Text(
                            text = upgrade.effectSummary,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = MutedGlassText
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VaultSequenceOverlay(progress: Float) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AbyssSlate.copy(alpha = 0.35f)),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(bottom = 52.dp)
                .width(340.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(DeepGlassSurface.copy(alpha = 0.92f))
                .border(1.5.dp, ChampagneGold, RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "SECURING MATCHED ORGANS & GENOMIC KEY",
                style = MaterialTheme.typography.labelMedium,
                color = ChampagneGold
            )
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = StabilizerMint,
                trackColor = FrostedPanelSurface
            )
        }
    }
}

@Composable
fun EndRunOverlay(
    hud: HudSnapshot,
    onRestartCheckpoint: () -> Unit,
    onNewRun: () -> Unit,
    onReturnTitle: () -> Unit
) {
    val isVictory = hud.phase == GamePhase.VICTORY_VAULT || hud.phase == GamePhase.VICTORY_EARLY_EXTRACT
    val title = when (hud.phase) {
        GamePhase.VICTORY_VAULT -> stringResource(R.string.title_vault_secured)
        GamePhase.VICTORY_EARLY_EXTRACT -> stringResource(R.string.title_early_extract)
        else -> when (hud.failureReason) {
            FailureReason.DROWNED -> stringResource(R.string.title_failed_drowned)
            FailureReason.PATH_FLOODED -> stringResource(R.string.title_failed_collapsed)
            else -> stringResource(R.string.title_failed_eliminated)
        }
    }
    val accent = if (isVictory) StabilizerMint else AlertCrimson
    val s = hud.runSummary

    ModalBackdrop {
        Column(
            modifier = Modifier
                .widthIn(min = 380.dp, max = 520.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DeepGlassSurface.copy(alpha = 0.95f))
                .border(1.5.dp, accent, RoundedCornerShape(14.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isVictory) {
                Icon(Icons.Filled.Verified, null, tint = accent, modifier = Modifier.size(34.dp))
            }
            Text(text = title, style = MaterialTheme.typography.headlineMedium, color = accent)
            Text(
                text = when (hud.phase) {
                    GamePhase.VICTORY_VAULT -> "Organ case & genomic activation key delivered. Permanent upgrade unlocked for future runs."
                    GamePhase.VICTORY_EARLY_EXTRACT -> "Extracted safely from Mansion II with recovered intel before deep-sector flooding."
                    else -> "Subterranean structural telemetry archived. Resume from your last mansion checkpoint or abandon."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MutedGlassText
            )

            // Run Summary Grid
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(FrostedPanelSurface)
                    .padding(vertical = 10.dp, horizontal = 12.dp)
            ) {
                MetaStat("TIME", "${s.elapsedSec.toInt()}s")
                MetaStat("DRONES", "${s.dronesNeutralized}")
                MetaStat("SHATTERED", "${s.panelsShattered}")
                MetaStat("BREACHES", "${s.outerBreaches}")
                MetaStat("SEALANTS", "${s.stabilizersUsed}")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (!isVictory) {
                    Button(
                        onClick = onRestartCheckpoint,
                        colors = ButtonDefaults.buttonColors(containerColor = GlassCyan, contentColor = AbyssSlate),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("end_restart_checkpoint_button")
                    ) {
                        Text(stringResource(R.string.btn_restart_checkpoint), style = MaterialTheme.typography.labelLarge)
                    }
                }
                Button(
                    onClick = onNewRun,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isVictory) ChampagneGold else FrostedPanelSurface,
                        contentColor = if (isVictory) AbyssSlate else SpecularIce
                    ),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("end_new_run_button")
                ) {
                    Text(stringResource(R.string.btn_new_run), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onReturnTitle,
                    modifier = Modifier.height(48.dp).testTag("end_title_button")
                ) {
                    Text("TITLE", style = MaterialTheme.typography.labelLarge, color = SpecularIce)
                }
            }
        }
    }
}

@Composable
fun SettingsOverlay(
    settings: GameSettings,
    onUpdate: ((GameSettings) -> GameSettings) -> Unit,
    onClose: () -> Unit
) {
    ModalBackdrop {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(14.dp))
                .background(DeepGlassSurface.copy(alpha = 0.97f))
                .border(1.dp, SlateOutline, RoundedCornerShape(14.dp))
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.title_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = ChampagneGold
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp).testTag("close_settings_button")
                ) {
                    Icon(Icons.Filled.Close, stringResource(R.string.cd_close), tint = SpecularIce)
                }
            }

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Graphics Quality Selector (Ultra Rich 30 FPS vs Performance 60 FPS)
                Text("Graphics Fidelity", style = MaterialTheme.typography.bodyLarge, color = SpecularIce)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                ) {
                    GraphicsQuality.entries.forEach { preset ->
                        val selected = settings.graphicsQuality == preset
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) GlassCyan.copy(alpha = 0.24f) else FrostedPanelSurface)
                                .border(1.2.dp, if (selected) GlassCyan else SlateOutline, RoundedCornerShape(8.dp))
                                .clickable { onUpdate { it.copy(graphicsQuality = preset) } }
                                .testTag("quality_${preset.name.lowercase()}")
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) GlassCyan else MutedGlassText
                            )
                        }
                    }
                }

                // Audio & Underwater Acoustics Mixer
                HorizontalDivider(color = SlateOutline, modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "AUDIO & UNDERWATER ACOUSTICS",
                    style = MaterialTheme.typography.labelMedium,
                    color = ChampagneGold
                )
                SettingToggle("Mute All Audio", settings.audioMuted, tag = "toggle_audio_mute") { v ->
                    onUpdate { it.copy(audioMuted = v) }
                }
                SettingSlider("Master Volume", settings.masterVolume, 0f..1f, "${(settings.masterVolume * 100).toInt()}%", tag = "slider_master_volume") { v ->
                    onUpdate { it.copy(masterVolume = v, audioMuted = if (v > 0.01f) false else it.audioMuted) }
                }
                SettingSlider("Adaptive Music", settings.musicVolume, 0f..1f, "${(settings.musicVolume * 100).toInt()}%", tag = "slider_music_volume") { v ->
                    onUpdate { it.copy(musicVolume = v) }
                }
                SettingSlider("SFX & Ambience", settings.sfxVolume, 0f..1f, "${(settings.sfxVolume * 100).toInt()}%", tag = "slider_sfx_volume") { v ->
                    onUpdate { it.copy(sfxVolume = v) }
                }

                HorizontalDivider(color = SlateOutline, modifier = Modifier.padding(vertical = 4.dp))

                SettingSlider("Look Sensitivity", settings.lookSensitivity, 0.4f..2.2f, "${"%.1f".format(settings.lookSensitivity)}x") { v ->
                    onUpdate { it.copy(lookSensitivity = v) }
                }
                SettingSlider("Field of View (FOV)", settings.fovDegrees, 58f..92f, "${settings.fovDegrees.toInt()}°") { v ->
                    onUpdate { it.copy(fovDegrees = v) }
                }
                SettingSlider("Aim Assist Strength", settings.aimAssistStrength, 0f..1f, "${(settings.aimAssistStrength * 100).toInt()}%") { v ->
                    onUpdate { it.copy(aimAssistStrength = v) }
                }
                SettingSlider("Controls Scale", settings.joystickScale, 0.8f..1.3f, "${(settings.joystickScale * 100).toInt()}%") { v ->
                    onUpdate { it.copy(joystickScale = v) }
                }
                SettingSlider("Controls Opacity", settings.controlsOpacity, 0.35f..1f, "${(settings.controlsOpacity * 100).toInt()}%") { v ->
                    onUpdate { it.copy(controlsOpacity = v) }
                }

                HorizontalDivider(color = SlateOutline, modifier = Modifier.padding(vertical = 4.dp))

                SettingToggle("Smart Auto-Fire on Target", settings.autoFireEnabled) { v ->
                    onUpdate { it.copy(autoFireEnabled = v) }
                }
                SettingToggle("Left-Handed Mirror Layout", settings.leftHandedMirror) { v ->
                    onUpdate { it.copy(leftHandedMirror = v) }
                }
                SettingToggle("Audio Subtitles", settings.subtitlesEnabled) { v ->
                    onUpdate { it.copy(subtitlesEnabled = v) }
                }
                SettingToggle("Haptic Feedback", settings.hapticsEnabled) { v ->
                    onUpdate { it.copy(hapticsEnabled = v) }
                }
                SettingToggle("Camera Head-Bob", settings.cameraBobEnabled) { v ->
                    onUpdate { it.copy(cameraBobEnabled = v) }
                }
                SettingToggle("Crouch Toggle Mode", settings.crouchToggle) { v ->
                    onUpdate { it.copy(crouchToggle = v) }
                }
                SettingToggle("Dynamic Crosshair", settings.dynamicCrosshair) { v ->
                    onUpdate { it.copy(dynamicCrosshair = v) }
                }
            }
        }
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    tag: String? = null,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = SpecularIce)
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = GlassCyan)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
            colors = SliderDefaults.colors(
                thumbColor = GlassCyan,
                activeTrackColor = GlassCyan,
                inactiveTrackColor = FrostedPanelSurface
            )
        )
    }
}

@Composable
private fun SettingToggle(
    label: String,
    checked: Boolean,
    tag: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = SpecularIce)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (tag != null) Modifier.testTag(tag) else Modifier,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AbyssSlate,
                checkedTrackColor = GlassCyan
            )
        )
    }
}

@Composable
private fun ModalBackdrop(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AbyssSlate.copy(alpha = 0.68f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
        content = content
    )
}
