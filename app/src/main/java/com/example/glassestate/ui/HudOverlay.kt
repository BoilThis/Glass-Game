package com.example.glassestate.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.glassestate.model.AcousticCueType
import com.example.glassestate.model.GameSettings
import com.example.glassestate.model.HudSnapshot
import com.example.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HudOverlay(
    hud: HudSnapshot,
    settings: GameSettings,
    onPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        // 1. Environmental Vignettes: Waterline Refraction, Low-Health Visor Cracks, Breach Pulse, Damage Indicators
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f

            // Waterline refraction & submerged teal distortion overlay
            if (hud.waterDepth > 0.75f || hud.isSubmerged) {
                val subAlpha = if (hud.isSubmerged) 0.42f else ((hud.waterDepth - 0.75f) * 0.35f).coerceIn(0f, 0.28f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, FloodTeal.copy(alpha = subAlpha)),
                        center = Offset(cx, cy),
                        radius = maxOf(w, h) * 0.7f
                    )
                )
                // Horizontal refraction shimmer bands when submerged
                if (hud.isSubmerged) {
                    for (i in 0..5) {
                        val y = h * (0.12f + i * 0.16f)
                        drawLine(
                            color = GlassCyan.copy(alpha = 0.14f),
                            start = Offset(0f, y),
                            end = Offset(w, y + 10f),
                            strokeWidth = 3f
                        )
                    }
                }
            }

            // Surfacing visor water droplets gliding softly down the outer helmet perimeter
            if (hud.visorWetness > 0.02f && !hud.isSubmerged) {
                val wet = hud.visorWetness.coerceIn(0f, 1f)
                val slide = (1f - wet)
                for (i in 0 until 14) {
                    val side = if (i % 2 == 0) 0.05f + (i * 0.017f) % 0.17f else 0.78f + (i * 0.019f) % 0.17f
                    val baseY = 0.08f + ((i * 37) % 68) * 0.01f
                    val dropSpeed = 0.12f + (i % 4) * 0.045f
                    val dx = w * side
                    val dy = h * (baseY + slide * dropSpeed).coerceAtMost(0.96f)
                    val r = (5.5f + (i % 4) * 2.8f) * (0.65f + wet * 0.35f)
                    val dropAlpha = (wet * 0.72f).coerceIn(0f, 0.72f)
                    // Translucent refractive teardrop body
                    drawOval(
                        color = GlassCyan.copy(alpha = dropAlpha * 0.28f),
                        topLeft = Offset(dx - r, dy - r * 1.25f),
                        size = Size(r * 2f, r * 2.5f)
                    )
                    // Crisp refractive glass rim
                    drawOval(
                        color = SpecularIce.copy(alpha = dropAlpha * 0.58f),
                        topLeft = Offset(dx - r, dy - r * 1.25f),
                        size = Size(r * 2f, r * 2.5f),
                        style = Stroke(width = 1.4f)
                    )
                    // Bright top-left specular catchlight
                    drawCircle(
                        color = SpecularIce.copy(alpha = dropAlpha * 0.88f),
                        radius = r * 0.28f,
                        center = Offset(dx - r * 0.30f, dy - r * 0.42f)
                    )
                }
            }

            // Contextual Outer Breach edge pulse (amber synced to adaptive score pulse)
            if (hud.activeBreaches > 0) {
                val breachAlpha = (0.19f + hud.audioTensionPulse * 0.13f).coerceIn(0.16f, 0.34f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, BreachAmber.copy(alpha = breachAlpha)),
                        center = Offset(cx, cy),
                        radius = maxOf(w, h) * 0.68f
                    )
                )
            }

            // Low-health crimson vignette + visor-crack overlay (<= 45 HP)
            val hpFrac = (hud.health / hud.maxHealth).coerceIn(0f, 1f)
            if (hpFrac < 0.45f || hud.damageFlashAlpha > 0.02f) {
                val redAlpha = maxOf((0.45f - hpFrac) * 0.85f, hud.damageFlashAlpha * 0.42f).coerceIn(0f, 0.55f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, AlertCrimson.copy(alpha = redAlpha)),
                        center = Offset(cx, cy),
                        radius = maxOf(w, h) * 0.65f
                    )
                )
                // Subtle visor hairline cracks at upper-left & lower-right edges on low HP
                if (hpFrac < 0.42f) {
                    val crackAlpha = ((0.42f - hpFrac) * 2.1f).coerceIn(0.15f, 0.75f)
                    val crackCol = SpecularIce.copy(alpha = crackAlpha)
                    val tl = Offset(0f, 0f)
                    drawLine(crackCol, tl, Offset(w * 0.14f, h * 0.19f), strokeWidth = 2f)
                    drawLine(crackCol, Offset(w * 0.07f, h * 0.10f), Offset(w * 0.18f, h * 0.08f), strokeWidth = 1.4f)
                    drawLine(crackCol, Offset(w * 0.14f, h * 0.19f), Offset(w * 0.11f, h * 0.30f), strokeWidth = 1.2f)

                    val br = Offset(w, h)
                    drawLine(crackCol, br, Offset(w * 0.86f, h * 0.79f), strokeWidth = 2f)
                    drawLine(crackCol, Offset(w * 0.91f, h * 0.86f), Offset(w * 0.81f, h * 0.90f), strokeWidth = 1.3f)
                }
            }

            // Directional Colorblind-Safe Damage Indicators (Shape + Position chevrons around reticle)
            val ringRadius = minOf(w, h) * 0.21f
            for (ind in hud.damageIndicators) {
                val a = ind.angleRad - (PI * 0.5).toFloat()
                val px = cx + cos(a) * ringRadius
                val py = cy + sin(a) * ringRadius
                val tipX = cx + cos(a) * (ringRadius + 24f)
                val tipY = cy + sin(a) * (ringRadius + 24f)
                val perpX = -sin(a) * 14f
                val perpY = cos(a) * 14f

                val path = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(px + perpX, py + perpY)
                    lineTo(px - perpX, py - perpY)
                    close()
                }
                val fillCol = if (ind.isHazard) BreachAmber else AlertCrimson
                drawPath(path, color = fillCol.copy(alpha = ind.alpha * 0.88f))
                drawPath(path, color = SpecularIce.copy(alpha = ind.alpha * 0.95f), style = Stroke(width = 2.2f))
            }

            // Minimalist Radial Acoustic Sonar Arcs (Breach Torrents, Pressurized Glass Stress, Hostile Pings)
            if (hud.acousticCues.isNotEmpty()) {
                val sonarRadius = minOf(w, h) * 0.258f
                val arcTopLeft = Offset(cx - sonarRadius, cy - sonarRadius)
                val arcSize = Size(sonarRadius * 2f, sonarRadius * 2f)
                for (cue in hud.acousticCues) {
                    val cueColor = when (cue.type) {
                        AcousticCueType.BREACH_TORRENT -> GlassCyan
                        AcousticCueType.GLASS_STRESS -> BreachAmber
                        AcousticCueType.HOSTILE_PING -> AlertCrimson
                    }
                    val centerDeg = (cue.angleRad * 180.0 / PI).toFloat() - 90f
                    val sweepDeg = when (cue.type) {
                        AcousticCueType.BREACH_TORRENT -> 34f
                        AcousticCueType.GLASS_STRESS -> 26f
                        AcousticCueType.HOSTILE_PING -> 20f
                    }
                    val alpha = cue.alpha.coerceIn(0f, 1f)
                    // Soft outer glow arc
                    drawArc(
                        color = cueColor.copy(alpha = alpha * 0.24f),
                        startAngle = centerDeg - sweepDeg * 0.5f,
                        sweepAngle = sweepDeg,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 9f, cap = StrokeCap.Round)
                    )
                    // Crisp inner acoustic arc
                    drawArc(
                        color = cueColor.copy(alpha = alpha * 0.88f),
                        startAngle = centerDeg - sweepDeg * 0.5f,
                        sweepAngle = sweepDeg,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                    )
                }
            }

            // Dynamic Center Crosshair with crisp dark outline for high contrast over bright glass architecture
            val spreadPx = if (settings.dynamicCrosshair) (10f + hud.crosshairSpread * 52f) else 14f
            val armLen = if (hud.isAds) 7f else 11f
            val crossCol = when {
                hud.targetLocked -> ChampagneGold
                hud.isAds -> GlassCyan
                else -> SpecularIce.copy(alpha = 0.95f)
            }
            val outlineCol = AbyssSlate.copy(alpha = 0.72f)
            val strokeW = if (hud.isAds) 2.2f else 2.6f

            drawCircle(color = outlineCol, radius = if (hud.targetLocked) 5.2f else 4.0f, center = Offset(cx, cy))
            drawCircle(color = crossCol, radius = if (hud.targetLocked) 3.2f else 2.4f, center = Offset(cx, cy))
            if (!hud.isAds) {
                drawLine(outlineCol, Offset(cx - spreadPx - armLen, cy), Offset(cx - spreadPx, cy), strokeW + 2.4f, StrokeCap.Round)
                drawLine(outlineCol, Offset(cx + spreadPx, cy), Offset(cx + spreadPx + armLen, cy), strokeW + 2.4f, StrokeCap.Round)
                drawLine(outlineCol, Offset(cx, cy - spreadPx - armLen), Offset(cx, cy - spreadPx), strokeW + 2.4f, StrokeCap.Round)
                drawLine(outlineCol, Offset(cx, cy + spreadPx), Offset(cx, cy + spreadPx + armLen), strokeW + 2.4f, StrokeCap.Round)

                drawLine(crossCol, Offset(cx - spreadPx - armLen, cy), Offset(cx - spreadPx, cy), strokeW, StrokeCap.Round)
                drawLine(crossCol, Offset(cx + spreadPx, cy), Offset(cx + spreadPx + armLen, cy), strokeW, StrokeCap.Round)
                drawLine(crossCol, Offset(cx, cy - spreadPx - armLen), Offset(cx, cy - spreadPx), strokeW, StrokeCap.Round)
                drawLine(crossCol, Offset(cx, cy + spreadPx), Offset(cx, cy + spreadPx + armLen), strokeW, StrokeCap.Round)
            }

            // Crisp Hitmarker X
            if (hud.hitMarkerAlpha > 0.02f) {
                val hmCol = (if (hud.hitMarkerCritical) ChampagneGold else SpecularIce).copy(alpha = hud.hitMarkerAlpha)
                val d1 = 7f
                val d2 = 18f
                drawLine(hmCol, Offset(cx - d2, cy - d2), Offset(cx - d1, cy - d1), 3f, StrokeCap.Round)
                drawLine(hmCol, Offset(cx + d1, cy - d1), Offset(cx + d2, cy - d2), 3f, StrokeCap.Round)
                drawLine(hmCol, Offset(cx - d2, cy + d2), Offset(cx - d1, cy + d1), 3f, StrokeCap.Round)
                drawLine(hmCol, Offset(cx + d1, cy + d1), Offset(cx + d2, cy + d2), 3f, StrokeCap.Round)
            }
        }

        // 2. Top Safe-Area HUD Bar: Zone/Room/Floor + Objective + Alert + Pause Button
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            // Zone, Room/Floor Signage & Objective Card
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(AbyssSlate.copy(alpha = 0.72f))
                    .border(1.dp, SlateOutline.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .widthIn(max = 385.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = hud.currentZoneName.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = ChampagneGold
                    )
                    if (hud.dronesRemainingInZone > 0) {
                        Text(
                            text = "HOSTILES: ${hud.dronesRemainingInZone}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AlertCrimson
                        )
                    }
                }
                if (hud.currentRoomLabel.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = hud.currentRoomLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GlassCyan
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = hud.objectiveText,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 12.sp, lineHeight = 15.sp),
                    color = SpecularIce
                )
            }

            // Center-top Sovereign Warden Boss Bar, Breach Warning & Subtitles
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
            ) {
                AnimatedVisibility(
                    visible = hud.bossActive,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    val phase2 = hud.bossPhase >= 2
                    val barAccent = if (phase2) AlertCrimson else ChampagneGold
                    val phaseLabel = if (phase2) {
                        stringResource(R.string.label_boss_phase_2)
                    } else {
                        stringResource(R.string.label_boss_phase_1)
                    }
                    Column(
                        modifier = Modifier
                            .widthIn(min = 210.dp, max = 360.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AbyssSlate.copy(alpha = 0.84f))
                            .border(1.2.dp, barAccent.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("boss_health_bar")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = hud.bossName.ifEmpty { "SOVEREIGN WARDEN" },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = barAccent
                            )
                            Text(
                                text = phaseLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = if (phase2) AlertCrimson else GlassCyan
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(DeepGlassSurface)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(hud.bossHpFrac.coerceIn(0f, 1f))
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = if (phase2) {
                                                listOf(AlertCrimson, BreachAmber)
                                            } else {
                                                listOf(ChampagneGold, SpecularIce)
                                            }
                                        )
                                    )
                            )
                            // Crisp 50% Phase II transition divider pip
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(AbyssSlate.copy(alpha = 0.9f))
                            )
                        }
                    }
                }
                if (hud.activeBreaches > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(BreachAmber.copy(alpha = 0.22f))
                            .border(1.dp, BreachAmber, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.Warning, null, tint = BreachAmber, modifier = Modifier.size(14.dp))
                        Text(
                            text = "${stringResource(R.string.status_breach_warning)} (${hud.activeBreaches})",
                            style = MaterialTheme.typography.labelSmall,
                            color = BreachAmber
                        )
                    }
                }
                if (hud.underwaterBallisticsLabel.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(FloodTeal.copy(alpha = 0.26f))
                            .border(1.dp, GlassCyan.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Icon(Icons.Filled.WaterDrop, null, tint = GlassCyan, modifier = Modifier.size(13.dp))
                        Text(
                            text = hud.underwaterBallisticsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = GlassCyan
                        )
                    }
                }
                if (settings.subtitlesEnabled && hud.activeSubtitles.isNotEmpty()) {
                    val latest = hud.activeSubtitles.last()
                    Text(
                        text = latest.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                        color = if (latest.isAlert) BreachAmber else SpecularIce,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AbyssSlate.copy(alpha = 0.78f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Pause button (48.dp touch target)
            IconButton(
                onClick = onPauseClick,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(AbyssSlate.copy(alpha = 0.72f))
                    .border(1.dp, SlateOutline, CircleShape)
                    .testTag("pause_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Pause,
                    contentDescription = stringResource(R.string.cd_pause),
                    tint = SpecularIce
                )
            }
        }

        // 3. Mansion Entry Banner (briefly fades in on entering new estate section)
        if (hud.zoneBannerAlpha > 0.04f && hud.zoneBannerText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 84.dp)
                    .alpha(hud.zoneBannerAlpha)
            ) {
                Text(
                    text = hud.zoneBannerText,
                    style = MaterialTheme.typography.headlineMedium,
                    color = ChampagneGold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(AbyssSlate.copy(alpha = 0.65f))
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                )
            }
        }

        // 4. Ghosted Onboarding Control Hints (only shown during opening moments)
        AnimatedVisibility(
            visible = hud.onboardingHintStep < 3,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 112.dp)
        ) {
            val hint = when (hud.onboardingHintStep) {
                0 -> stringResource(R.string.hint_move)
                1 -> stringResource(R.string.hint_look)
                else -> stringResource(R.string.hint_interact)
            }
            Text(
                text = hint,
                style = MaterialTheme.typography.labelMedium,
                color = GlassCyan.copy(alpha = 0.9f),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AbyssSlate.copy(alpha = 0.6f))
                    .border(1.dp, GlassCyan.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        // 5. Bottom-Center Compact Telemetry Strip (Health, Oxygen/Depth, Ammo, Stabilizers)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AbyssSlate.copy(alpha = 0.78f))
                .border(1.dp, SlateOutline.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            // Integrity (Health) + Stamina
            Column(modifier = Modifier.width(126.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.label_health),
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedGlassText
                    )
                    Text(
                        text = "${hud.health.toInt()}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (hud.health <= 38f) AlertCrimson else SpecularIce
                    )
                }
                Spacer(Modifier.height(3.dp))
                LinearProgressIndicator(
                    progress = { (hud.health / hud.maxHealth).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = if (hud.health <= 38f) AlertCrimson else GlassCyan,
                    trackColor = FrostedPanelSurface
                )
                Spacer(Modifier.height(3.dp))
                LinearProgressIndicator(
                    progress = { hud.stamina.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.5.dp).clip(RoundedCornerShape(2.dp)),
                    color = ChampagneGold.copy(alpha = 0.85f),
                    trackColor = FrostedPanelSurface
                )
            }

            // Water Depth / Oxygen Meter (shown whenever water is present or submerged)
            if (hud.waterDepth > 0.1f || hud.isSubmerged) {
                Column(modifier = Modifier.width(88.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.WaterDrop,
                            null,
                            tint = if (hud.isSubmerged) AlertCrimson else GlassCyan,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (hud.isSubmerged) "O2 ${"%.1f".format(hud.oxygenRemaining)}s" else "${"%.1f".format(hud.waterDepth)}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hud.isSubmerged) AlertCrimson else GlassCyan
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (hud.isSubmerged) (hud.oxygenRemaining / hud.maxOxygen).coerceIn(0f, 1f)
                            else (hud.waterDepth / 2.2f).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.dp)),
                        color = if (hud.isSubmerged) AlertCrimson else FloodTeal,
                        trackColor = FrostedPanelSurface
                    )
                }
            }

            // Stabilizer Charges
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Filled.Shield, null, tint = StabilizerMint, modifier = Modifier.size(16.dp))
                Text(
                    text = "${hud.stabilizers}",
                    style = MaterialTheme.typography.labelLarge,
                    color = StabilizerMint
                )
            }

            // Compact 3-bar Acoustic Noise Stealth Meter
            val noise = hud.acousticNoiseLevel.coerceIn(0f, 1f)
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                modifier = Modifier.height(18.dp).padding(bottom = 1.dp)
            ) {
                val barThresholds = floatArrayOf(0.15f, 0.45f, 0.78f)
                val barHeights = arrayOf(6.dp, 11.dp, 16.dp)
                for (i in 0..2) {
                    val lit = noise >= barThresholds[i]
                    val col = when {
                        !lit -> FrostedPanelSurface
                        i == 2 -> AlertCrimson
                        i == 1 -> BreachAmber
                        else -> GlassCyan
                    }
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(barHeights[i])
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(col)
                    )
                }
            }

            // Ammo Readout
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (hud.isReloading) "RELOADING" else "${hud.ammoInMag} / ${hud.reserveAmmo}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (hud.ammoInMag <= 3) BreachAmber else ChampagneGold
                )
                Text(
                    text = stringResource(R.string.label_ammo),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MutedGlassText
                )
            }
        }
    }
}
