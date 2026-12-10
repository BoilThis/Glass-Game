package com.example.glassestate.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.glassestate.model.GameSettings
import com.example.glassestate.model.HudSnapshot
import com.example.glassestate.model.InteractType
import com.example.glassestate.model.TouchInputState
import com.example.ui.theme.*
import kotlin.math.hypot

@Composable
fun TouchControlsOverlay(
    hud: HudSnapshot,
    settings: GameSettings,
    input: TouchInputState,
    modifier: Modifier = Modifier
) {
    val mirror = settings.leftHandedMirror
    val scale = settings.joystickScale.coerceIn(0.8f, 1.3f)
    val alpha = settings.controlsOpacity.coerceIn(0.35f, 1f)

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Background split touch zones: Move Floating Joystick half + Look Drag half
        Row(modifier = Modifier.fillMaxSize()) {
            if (!mirror) {
                FloatingJoystickZone(
                    input = input,
                    scale = scale,
                    alpha = alpha,
                    modifier = Modifier.weight(0.45f).fillMaxHeight()
                )
                LookDragZone(
                    input = input,
                    modifier = Modifier.weight(0.55f).fillMaxHeight()
                )
            } else {
                LookDragZone(
                    input = input,
                    modifier = Modifier.weight(0.55f).fillMaxHeight()
                )
                FloatingJoystickZone(
                    input = input,
                    scale = scale,
                    alpha = alpha,
                    modifier = Modifier.weight(0.45f).fillMaxHeight()
                )
            }
        }

        // 2. Contextual Action / Stabilizer Pill (reachable center-lower)
        val prompt = hud.contextualPrompt
        if (prompt != null) {
            val accent = when (hud.contextualActionType) {
                InteractType.SILENT_TAKEDOWN -> StabilizerMint
                InteractType.SEAL_BREACH, InteractType.REINFORCE_PANEL, InteractType.BRIDGE_GAP, InteractType.MEDKIT_PICKUP -> StabilizerMint
                InteractType.MEDICAL_VAULT -> if (prompt.contains("DEFEAT")) AlertCrimson else ChampagneGold
                InteractType.WATER_LOCK_TOGGLE -> if (prompt.contains("SURGE")) BreachAmber else ChampagneGold
                InteractType.BILGE_PUMP_TOGGLE -> if (prompt.contains("STRAINED")) BreachAmber else GlassCyan
                InteractType.EARLY_EXTRACT -> GlassCyan
                else -> SpecularIce
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = 86.dp)
            ) {
                ActionPillButton(
                    label = prompt,
                    accentColor = accent,
                    alpha = (alpha + 0.15f).coerceAtMost(1f),
                    contentDesc = stringResource(R.string.cd_interact),
                    tag = "interact_action_button",
                    onPress = { input.queueInteract() }
                )
            }
        }

        // 3. Persistent Combat & Mobility Button Cluster (right by default, mirrored if left-handed)
        val clusterAlignment = if (mirror) Alignment.BottomStart else Alignment.BottomEnd
        Box(
            modifier = Modifier
                .align(clusterAlignment)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .alpha(alpha)
        ) {
            Column(
                horizontalAlignment = if (mirror) Alignment.Start else Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Top utility row: Reload, Thruster Dash / Hydro-Jet, Crouch, Jump
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TacticalCircleButton(
                        icon = Icons.Filled.Refresh,
                        label = if (hud.isReloading) "${(hud.reloadProgress * 100).toInt()}%" else "RLD",
                        size = (50 * scale).dp,
                        active = hud.isReloading,
                        accent = ChampagneGold,
                        contentDesc = stringResource(R.string.cd_reload),
                        tag = "reload_button",
                        onPressDown = { input.queueReload() },
                        onRelease = {}
                    )
                    TacticalCircleButton(
                        icon = Icons.Filled.Bolt,
                        label = if (hud.waterDepth > 0.18f) "JET" else "DASH",
                        size = (50 * scale).dp,
                        active = hud.isDashing || hud.dashCharge >= 0.99f,
                        accent = GlassCyan,
                        contentDesc = stringResource(R.string.cd_dash),
                        tag = "dash_button",
                        progressRing = hud.dashCharge,
                        onPressDown = { input.queueDash() },
                        onRelease = {}
                    )
                    TacticalCircleButton(
                        icon = Icons.Filled.KeyboardArrowDown,
                        label = "CRCH",
                        size = (50 * scale).dp,
                        active = hud.isCrouching,
                        accent = GlassCyan,
                        contentDesc = stringResource(R.string.cd_crouch),
                        tag = "crouch_button",
                        onPressDown = {
                            if (settings.crouchToggle) input.queueToggleCrouch() else input.crouchHeld = true
                        },
                        onRelease = {
                            if (!settings.crouchToggle) input.crouchHeld = false
                        }
                    )
                    TacticalCircleButton(
                        icon = Icons.Filled.Height,
                        label = "JUMP",
                        size = (52 * scale).dp,
                        active = false,
                        accent = SpecularIce,
                        contentDesc = stringResource(R.string.cd_jump),
                        tag = "jump_button",
                        onPressDown = { input.queueJump() },
                        onRelease = {}
                    )
                }

                // Bottom combat row: Melee / Silent Takedown EXEC, ADS, Large FIRE button
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    TacticalCircleButton(
                        icon = Icons.Filled.SportsMma,
                        label = if (hud.canSilentTakedown) "EXEC" else "BASH",
                        size = (56 * scale).dp,
                        active = hud.canSilentTakedown,
                        accent = if (hud.canSilentTakedown) StabilizerMint else BreachAmber,
                        contentDesc = stringResource(
                            if (hud.canSilentTakedown) R.string.cd_stealth_takedown else R.string.cd_melee
                        ),
                        tag = "melee_button",
                        onPressDown = { input.queueMelee() },
                        onRelease = {}
                    )
                    TacticalCircleButton(
                        icon = Icons.Filled.CenterFocusStrong,
                        label = "ADS",
                        size = (60 * scale).dp,
                        active = hud.isAds,
                        accent = GlassCyan,
                        contentDesc = stringResource(R.string.cd_ads),
                        tag = "ads_button",
                        onPressDown = { input.queueToggleAds() },
                        onRelease = {}
                    )
                    // Primary Large Persistent Fire Button
                    TacticalCircleButton(
                        icon = Icons.Filled.GpsFixed,
                        label = "FIRE",
                        size = (78 * scale).dp,
                        active = input.firing,
                        accent = ChampagneGold,
                        isPrimaryFire = true,
                        contentDesc = stringResource(R.string.cd_fire),
                        tag = "fire_button",
                        onPressDown = { input.firing = true },
                        onRelease = { input.firing = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingJoystickZone(
    input: TouchInputState,
    scale: Float,
    alpha: Float,
    modifier: Modifier = Modifier
) {
    var activeOrigin by remember { mutableStateOf<Offset?>(null) }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isSprintZone by remember { mutableStateOf(false) }

    val maxRadiusPx = 115f * scale

    Box(
        modifier = modifier
            .testTag("movement_joystick_zone")
            .pointerInput(scale) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    activeOrigin = down.position
                    knobOffset = Offset.Zero
                    isSprintZone = false

                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            break
                        }
                        val delta = change.position - (activeOrigin ?: down.position)
                        val dist = hypot(delta.x, delta.y)
                        val clampedDist = dist.coerceAtMost(maxRadiusPx)
                        val angleX = if (dist > 1f) delta.x / dist else 0f
                        val angleY = if (dist > 1f) delta.y / dist else 0f
                        val normMag = (clampedDist / maxRadiusPx).coerceIn(0f, 1f)

                        knobOffset = Offset(angleX * clampedDist, angleY * clampedDist)
                        input.moveX = angleX * normMag
                        input.moveY = -angleY * normMag // up drag = forward (+1)
                        val sprint = normMag > 0.86f && input.moveY > 0.45f
                        isSprintZone = sprint
                        input.sprintRequested = sprint
                        change.consume()
                    }
                    activeOrigin = null
                    knobOffset = Offset.Zero
                    isSprintZone = false
                    input.moveX = 0f
                    input.moveY = 0f
                    input.sprintRequested = false
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().alpha(alpha)) {
            val origin = activeOrigin ?: Offset(size.width * 0.32f, size.height * 0.72f)
            val isPressed = activeOrigin != null
            val ringColor = if (isSprintZone) ChampagneGold else GlassCyan
            val ringAlpha = if (isPressed) 0.72f else 0.28f

            // Outer boundary ring
            drawCircle(
                color = DeepGlassSurface.copy(alpha = if (isPressed) 0.45f else 0.22f),
                radius = maxRadiusPx,
                center = origin
            )
            drawCircle(
                color = ringColor.copy(alpha = ringAlpha),
                radius = maxRadiusPx,
                center = origin,
                style = Stroke(width = if (isSprintZone) 4.5f else 2.5f)
            )
            // Sprint indicator outer tick
            if (isSprintZone) {
                drawCircle(
                    color = ChampagneGold.copy(alpha = 0.45f),
                    radius = maxRadiusPx + 10f,
                    center = origin,
                    style = Stroke(width = 2.5f)
                )
            }
            // Inner thumb knob
            drawCircle(
                color = ringColor.copy(alpha = if (isPressed) 0.85f else 0.42f),
                radius = 34f * scale,
                center = origin + knobOffset
            )
        }
    }
}

@Composable
private fun LookDragZone(
    input: TouchInputState,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .testTag("camera_look_zone")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    var lastPos = down.position
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) break
                        val delta = change.position - lastPos
                        lastPos = change.position
                        if (delta.x != 0f || delta.y != 0f) {
                            input.addLookDelta(delta.x, delta.y)
                        }
                        change.consume()
                    }
                }
            }
    )
}

@Composable
private fun TacticalCircleButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    active: Boolean,
    accent: Color,
    contentDesc: String,
    tag: String,
    isPrimaryFire: Boolean = false,
    progressRing: Float? = null,
    onPressDown: () -> Unit,
    onRelease: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val clampedSize = size.coerceAtLeast(48.dp)
    val bgColor = when {
        pressed -> accent.copy(alpha = 0.46f)
        active -> accent.copy(alpha = 0.30f)
        isPrimaryFire -> DeepGlassSurface.copy(alpha = 0.78f)
        else -> DeepGlassSurface.copy(alpha = 0.65f)
    }
    val borderColor = if (pressed || active || isPrimaryFire) accent else SlateOutline

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(clampedSize)
            .clip(CircleShape)
            .background(bgColor)
            .border(width = if (isPrimaryFire || pressed) 2.dp else 1.2.dp, color = borderColor, shape = CircleShape)
            .testTag(tag)
            .semantics { contentDescription = contentDesc }
            .pointerInput(onPressDown, onRelease) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onPressDown()
                    down.consume()
                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) break
                        change.consume()
                    }
                    pressed = false
                    onRelease()
                }
            }
    ) {
        if (progressRing != null) {
            Canvas(modifier = Modifier.fillMaxSize().padding(2.dp)) {
                val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                drawArc(
                    color = accent.copy(alpha = 0.20f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                    size = Size(this.size.width - 3.dp.toPx(), this.size.height - 3.dp.toPx()),
                    style = stroke
                )
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * progressRing.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                    size = Size(this.size.width - 3.dp.toPx(), this.size.height - 3.dp.toPx()),
                    style = stroke
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (pressed || active || isPrimaryFire) accent else SpecularIce,
                modifier = Modifier.size(if (isPrimaryFire) 28.dp else 20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (isPrimaryFire) 10.sp else 9.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = if (pressed || active || isPrimaryFire) accent else MutedGlassText
            )
        }
    }
}

@Composable
private fun ActionPillButton(
    label: String,
    accentColor: Color,
    alpha: Float,
    contentDesc: String,
    tag: String,
    onPress: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .alpha(alpha)
            .defaultMinSize(minWidth = 148.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) accentColor.copy(alpha = 0.35f) else DeepGlassSurface.copy(alpha = 0.88f))
            .border(1.5.dp, accentColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(tag)
            .semantics { contentDescription = contentDesc }
            .pointerInput(onPress) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onPress()
                    down.consume()
                    val pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) break
                    }
                    pressed = false
                }
            }
    ) {
        Icon(
            imageVector = Icons.Filled.Build,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = accentColor
        )
    }
}
