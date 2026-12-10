package com.example.glassestate.engine

import com.example.glassestate.audio.EstateAudioEngine
import com.example.glassestate.audio.EstateHaptics
import com.example.glassestate.audio.SoundEffect
import com.example.glassestate.level.EstateLevelBuilder
import com.example.glassestate.model.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class GameSimulation(
    val audio: EstateAudioEngine,
    val haptics: EstateHaptics,
    val input: TouchInputState,
    private val onHudUpdated: (HudSnapshot) -> Unit,
    private val onRunFinished: (Boolean, Boolean, RunSummary, CheckpointId, UpgradeType?) -> Unit
) {
    private val droneController = DroneController(audio)
    private val stateLock = Any()

    // World entities (read by EstateRenderer on GL thread)
    var zones: List<WaterZone> = emptyList()
    var rooms: List<RoomRegion> = emptyList()
    var boxes: List<ArchitecturalBox> = emptyList()
    var sculptedProps: List<SculptedProp> = emptyList()
    var panels: List<GlassPanel> = emptyList()
    var drones: List<SecurityDrone> = emptyList()
    var interactables: List<WorldInteractable> = emptyList()
    var bulkheads: List<WatertightBulkhead> = emptyList()
    var bilgePumps: List<BilgePump> = emptyList()
    var marineCreatures: List<MarineCreature> = emptyList()
    var buoyantProps: List<BuoyantProp> = emptyList()
    var stairCascades: List<StairCascadeZone> = emptyList()
    var pointLights: List<Pair<Vec3, Vec3>> = emptyList()

    // Pooled 3D glass shards (budget: 140 pieces across 4 silhouettes) & particles & bullet tracers
    val shards = Array(140) { GlassShard() }
    val particles = Array(240) { EffectParticle() }
    val tracers = Array(16) { BulletTracer() }

    // Real-time 2D bathymetric shallow-water fluid grids (1F + 2F upper decks), 12-slot ripple ring & active 3D waterfalls
    val fluidGrids = HashMap<Int, WaterFluidGrid>()
    val upperFluidGrids = HashMap<Int, WaterFluidGrid>()
    val waterRipples = Array(12) { WaterRipple() }
    private var nextRippleSlot = 0
    val activeWaterfalls = mutableListOf<ActiveWaterfall>()
    @Volatile var nearestActiveOuterBreach: Vec3? = null
    var isWeaponSubmerged = false
    private var playerWakeRippleTimer = 0f
    private var droneWakeTimer = 0f
    private val dronePrevPos = HashMap<Int, Vec3>()

    // Settings & Meta
    @Volatile var settings = GameSettings()
    @Volatile var metaProgress = MetaProgress()

    // Core simulation state
    var phase = GamePhase.TITLE
    var failureReason = FailureReason.NONE
    var checkpoint = CheckpointId.ENTRY_TUNNEL
    var activeUpgrades = mutableSetOf<UpgradeType>()

    // Player physics & combat state
    var playerPos = Vec3(0f, 0f, 2.0f)
    var playerVel = Vec3(0f, 0f, 0f)
    var playerYaw = 0f // 0 = looking toward -Z
    var playerPitch = 0f
    var isGrounded = true
    var isCrouching = false
    var isSprinting = false
    var isAds = false
    var adsBlend = 0f // 0..1 smooth weapon ADS transition
    var health = 120f
    val maxHealth = 120f
    var timeSinceLastDamage = 10f
    var targetLockedOnDrone = false
    var stamina = 1f
    var oxygen = 18f
    var maxOxygen = 18f
    var peakFallY = 0f
    // Thruster Dash / Underwater Hydro-Jet state
    var dashTimer = 0f
    var dashCooldown = 0f
    var dashMaxCooldown = 2.2f
    var dashDirX = 0f
    var dashDirZ = -1f
    var dashFovKick = 0f

    // Weapon state
    var magCapacity = 14
    var ammoInMag = 14
    var reserveAmmo = 84
    var stabilizers = 3
    var fireCooldown = 0f
    var isReloading = false
    var reloadTimer = 0f
    var reloadDuration = 1.35f
    var weaponRecoil = 0f
    var muzzleFlashTimer = 0f
    var meleeAnimTimer = 0f
    var stabilizerAnimTimer = 0f
    var viewBobPhase = 0f
    var stepTimer = 0f
    var heartbeatTimer = 0f
    var creakTimer = 4f
    var worldTime = 0f

    // Progression & HUD feedback
    var alertLevel = 1
    var mansion1Cleared = false
    var mansion2Cleared = false
    var mansion3Cleared = false
    var pendingUpgradeChoices: List<UpgradeType> = emptyList()
    var vaultSequenceTimer = 0f
    var onboardingHintStep = 0
    var movedDistance = 0f
    var shotsFired = 0

    var currentZoneId = 0
    var zoneBannerText = ""
    var zoneBannerAlpha = 0f
    var hitMarkerAlpha = 0f
    var hitMarkerCritical = false
    var damageFlashAlpha = 0f
    val damageIndicators = mutableListOf<DamageIndicator>()
    val acousticCues = mutableListOf<AcousticCue>()
    val subtitles = mutableListOf<SubtitleCue>()
    private var nextIndicatorId = 1L

    // Dynamic underwater acoustics & stealth state
    var visorWetness = 0f
    var acousticNoiseLevel = 0f
    private var wasSubmerged = false
    private var rebreatherTimer = 1.8f
    private var stressGroanTimer = 3.2f
    private var breachCueTimer = 0f

    var runElapsedSec = 0f
    var dronesNeutralized = 0
    var panelsShattered = 0
    var outerBreaches = 0
    var stabilizersUsed = 0
    var lastDeathVariantName = ""

    private var hudPushAccumulator = 0f
    private var titleOrbitAngle = 0f

    init {
        buildFreshWorld(CheckpointId.ENTRY_TUNNEL, resetUpgrades = true)
        phase = GamePhase.TITLE
    }

    fun startNewRun() = synchronized(stateLock) {
        activeUpgrades.clear()
        // Carry over permanent unlocked upgrades? Keep one starter or let meta unlock increase replay power
        activeUpgrades.addAll(metaProgress.unlockedUpgrades.take(1))
        buildFreshWorld(CheckpointId.ENTRY_TUNNEL, resetUpgrades = false)
        phase = GamePhase.PLAYING
        onboardingHintStep = 0
        zoneBannerText = "ENTRY TUNNEL"
        zoneBannerAlpha = 1f
        addSubtitle("[GLASS ESTATE] Reach the Medical Vault in Mansion III.", false)
        pushHudSnapshot()
    }

    fun restartFromCheckpoint() = synchronized(stateLock) {
        buildFreshWorld(checkpoint, resetUpgrades = false)
        phase = GamePhase.PLAYING
        zoneBannerText = checkpoint.label.uppercase()
        zoneBannerAlpha = 1f
        addSubtitle("[CHECKPOINT] Resuming at ${checkpoint.label}.", false)
        pushHudSnapshot()
    }

    fun pauseGame() = synchronized(stateLock) {
        if (phase == GamePhase.PLAYING) {
            phase = GamePhase.PAUSED
            input.clearAll()
            pushHudSnapshot()
        }
    }

    fun resumeGame() = synchronized(stateLock) {
        if (phase == GamePhase.PAUSED) {
            phase = GamePhase.PLAYING
            pushHudSnapshot()
        }
    }

    fun returnToTitle() = synchronized(stateLock) {
        input.clearAll()
        phase = GamePhase.TITLE
        pushHudSnapshot()
    }

    fun selectUpgrade(upgrade: UpgradeType) = synchronized(stateLock) {
        activeUpgrades.add(upgrade)
        applyUpgradeStats(upgrade)
        alertLevel++
        // Slightly reinforce remaining drones to match GDD escalation rule
        for (d in drones) {
            if (d.isAlive) {
                d.maxHp *= 1.12f
                d.hp = (d.hp * 1.12f).coerceAtMost(d.maxHp)
            }
        }
        addSubtitle("[UPGRADE] ${upgrade.title} online. Security alert escalated.", false)
        haptics.pulseInteract()
        audio.play2D(SoundEffect.PICKUP_CHIME, 0.9f)
        phase = GamePhase.PLAYING
        pushHudSnapshot()
    }

    private fun applyUpgradeStats(upgrade: UpgradeType) {
        when (upgrade) {
            UpgradeType.EXTENDED_MAG -> {
                magCapacity = 20
                ammoInMag = magCapacity
                reloadDuration = 1.15f
            }
            UpgradeType.HYDRO_THRUSTERS -> {
                maxOxygen = 24f
                oxygen = maxOxygen
            }
            UpgradeType.FOAM_RESERVE -> {
                stabilizers += 2
            }
            UpgradeType.BREACH_ROUNDS -> {
                // Applied dynamically in raycast damage calculation
            }
        }
    }

    private fun buildFreshWorld(spawnCheckpoint: CheckpointId, resetUpgrades: Boolean) {
        if (resetUpgrades) activeUpgrades.clear()
        val built = EstateLevelBuilder.build(metaProgress, activeUpgrades)
        zones = built.zones
        rooms = built.rooms
        boxes = built.boxes
        sculptedProps = built.sculptedProps
        panels = built.glassPanels
        drones = built.drones
        interactables = built.interactables
        bulkheads = built.bulkheads
        bilgePumps = built.bilgePumps
        marineCreatures = built.marineCreatures
        buoyantProps = built.buoyantProps
        stairCascades = built.stairCascades
        pointLights = built.pointLights
        dronePrevPos.clear()

        for (s in shards) s.active = false
        for (p in particles) p.active = false
        for (t in tracers) t.active = false
        for (r in waterRipples) r.active = false
        activeWaterfalls.clear()
        nearestActiveOuterBreach = null
        isWeaponSubmerged = false
        updateMarineLife(0.016f)

        // Initialize per-zone 1F + optional 2F bathymetric shallow-water grids with baked furniture, wall & stair obstacles!
        fluidGrids.clear()
        upperFluidGrids.clear()
        for (z in zones) {
            val grid1F = WaterFluidGrid(
                zoneId = z.zoneId,
                bounds = z.bounds,
                floorY = z.floorY,
                maxDepth = (z.maxFloodY - z.floorY).coerceAtLeast(1.2f),
                isUpperDeck = false
            )
            grid1F.bakeObstaclesAndBarriers(boxes, sculptedProps, panels)
            fluidGrids[z.zoneId] = grid1F

            val upY = z.upperFloorY
            if (upY != null) {
                val grid2F = WaterFluidGrid(
                    zoneId = z.zoneId,
                    bounds = z.bounds,
                    floorY = upY,
                    maxDepth = (z.bounds.maxY - upY - 0.35f).coerceAtLeast(2.4f),
                    isUpperDeck = true
                )
                grid2F.bakeObstaclesAndBarriers(boxes, sculptedProps, panels, z.upperFloorCutouts)
                upperFluidGrids[z.zoneId] = grid2F
            }
        }

        checkpoint = spawnCheckpoint
        playerPos = spawnCheckpoint.spawnPos
        playerVel = Vec3()
        playerYaw = spawnCheckpoint.spawnYaw
        playerPitch = 0f
        isGrounded = true
        isCrouching = false
        isAds = false
        adsBlend = 0f
        health = maxHealth
        timeSinceLastDamage = 10f
        targetLockedOnDrone = false
        stamina = 1f
        magCapacity = if (UpgradeType.EXTENDED_MAG in activeUpgrades) 20 else 14
        reloadDuration = if (UpgradeType.EXTENDED_MAG in activeUpgrades) 1.05f else 1.35f
        maxOxygen = if (UpgradeType.HYDRO_THRUSTERS in activeUpgrades) 24f else 18f
        oxygen = maxOxygen
        dashMaxCooldown = if (UpgradeType.HYDRO_THRUSTERS in activeUpgrades) 1.5f else 2.2f
        dashTimer = 0f
        dashCooldown = 0f
        dashFovKick = 0f
        ammoInMag = magCapacity
        reserveAmmo = 84
        stabilizers = 3 + if (UpgradeType.FOAM_RESERVE in activeUpgrades) 2 else 0
        isReloading = false
        reloadTimer = 0f
        fireCooldown = 0f
        weaponRecoil = 0f
        muzzleFlashTimer = 0f
        meleeAnimTimer = 0f
        stabilizerAnimTimer = 0f
        failureReason = FailureReason.NONE
        vaultSequenceTimer = 0f
        damageIndicators.clear()
        acousticCues.clear()
        subtitles.clear()
        visorWetness = 0f
        acousticNoiseLevel = 0f
        wasSubmerged = false
        rebreatherTimer = 1.8f
        stressGroanTimer = 3.2f
        breachCueTimer = 0f
        audio.submersionBlend = 0f
        audio.breachRoarGain = 0f
        audio.breachRoarOcclusion = 0f
        audio.oxygenUrgency = 0f
        damageFlashAlpha = 0f
        hitMarkerAlpha = 0f
        alertLevel = 1 + activeUpgrades.size
        mansion1Cleared = spawnCheckpoint.index > 1
        mansion2Cleared = spawnCheckpoint.index > 2
        mansion3Cleared = false
        runElapsedSec = 0f
        dronesNeutralized = 0
        panelsShattered = 0
        outerBreaches = 0
        stabilizersUsed = 0
        input.clearAll()

        // If respawning at a later checkpoint, remove earlier zone drones
        if (spawnCheckpoint.index >= 2) {
            drones.filter { it.zoneId == 1 }.forEach { it.state = DroneAnimState.DEAD_RAGDOLL; it.hp = 0f }
        }
        if (spawnCheckpoint.index >= 3) {
            drones.filter { it.zoneId == 3 }.forEach { it.state = DroneAnimState.DEAD_RAGDOLL; it.hp = 0f }
        }
    }

    fun getEyePosition(): Vec3 {
        if (phase == GamePhase.TITLE) {
            // Sweeping luxury architectural preview inside our 2-story Mansion I Coastal Glass Residence
            val cx = sin(titleOrbitAngle) * 7.8f
            val cz = -40.5f + cos(titleOrbitAngle) * 7.2f
            return Vec3(cx, 3.2f + sin(titleOrbitAngle * 0.7f) * 0.85f, cz)
        }
        val eyeHeight = if (isCrouching) 1.02f else 1.62f
        val bob = if (settings.cameraBobEnabled && isGrounded && (abs(playerVel.x) + abs(playerVel.z)) > 0.3f) {
            sin(viewBobPhase) * (if (isSprinting) 0.042f else 0.022f)
        } else 0f
        val base = Vec3(playerPos.x, playerPos.y + eyeHeight + bob, playerPos.z)
        // Camera collision check against intact vertical glass panels & closed bulkheads
        val lookDir = getLookDirection()
        val probe = base + lookDir * 0.24f
        for (p in panels) {
            if (!p.isSolid || p.type == GlassType.FLOOR_BRIDGE || p.type == GlassType.GLASS_CEILING) continue
            if (p.bounds.containsXZ(probe.x, probe.z, 0.08f) && probe.y in p.bounds.minY..p.bounds.maxY) {
                return base - lookDir * 0.14f
            }
        }
        for (bh in bulkheads) {
            if (!bh.isBlocking) continue
            if (bh.bounds.containsXZ(probe.x, probe.z, 0.08f) && probe.y in bh.bounds.minY..bh.bounds.maxY) {
                return base - lookDir * 0.14f
            }
        }
        return base
    }

    fun getLookDirection(): Vec3 {
        if (phase == GamePhase.TITLE) {
            val eye = getEyePosition()
            return (Vec3(0f, 2.3f, -40.5f) - eye).normalized()
        }
        val cp = cos(playerPitch)
        return Vec3(
            sin(playerYaw) * cp,
            sin(playerPitch),
            -cos(playerYaw) * cp
        ).normalized()
    }

    fun step(dtRaw: Float) = synchronized(stateLock) {
        val dt = dtRaw.coerceIn(0.001f, 0.045f)
        worldTime += dt

        if (phase == GamePhase.TITLE) {
            titleOrbitAngle += dt * 0.22f
            updateMarineLife(dt)
            audio.combatIntensity = 0f
            audio.breachIntensity = 0f
            audio.waterSubmerged = false
            return
        }

        if (phase == GamePhase.VAULT_SEQUENCE) {
            vaultSequenceTimer += dt
            if (vaultSequenceTimer >= 2.2f) {
                phase = GamePhase.VICTORY_VAULT
                val summary = buildSummary()
                val reward = UpgradeType.entries.firstOrNull { it !in activeUpgrades } ?: UpgradeType.BREACH_ROUNDS
                onRunFinished(true, false, summary, checkpoint, reward)
                pushHudSnapshot()
            } else {
                hudPushAccumulator += dt
                if (hudPushAccumulator >= 0.05f) {
                    hudPushAccumulator = 0f
                    pushHudSnapshot()
                }
            }
            return
        }

        if (phase != GamePhase.PLAYING) {
            audio.combatIntensity *= 0.94f
            return
        }

        runElapsedSec += dt

        // Decay visual/HUD timers
        if (fireCooldown > 0f) fireCooldown = (fireCooldown - dt).coerceAtLeast(0f)
        if (muzzleFlashTimer > 0f) muzzleFlashTimer = (muzzleFlashTimer - dt).coerceAtLeast(0f)
        if (meleeAnimTimer > 0f) meleeAnimTimer = (meleeAnimTimer - dt).coerceAtLeast(0f)
        if (stabilizerAnimTimer > 0f) stabilizerAnimTimer = (stabilizerAnimTimer - dt).coerceAtLeast(0f)
        weaponRecoil = (weaponRecoil - dt * 5.8f).coerceAtLeast(0f)
        hitMarkerAlpha = (hitMarkerAlpha - dt * 3.8f).coerceAtLeast(0f)
        damageFlashAlpha = (damageFlashAlpha - dt * 2.4f).coerceAtLeast(0f)
        zoneBannerAlpha = (zoneBannerAlpha - dt * 0.38f).coerceAtLeast(0f)
        for (p in panels) {
            if (p.flashTimer > 0f) p.flashTimer = (p.flashTimer - dt).coerceAtLeast(0f)
        }
        damageIndicators.removeAll { it.alpha <= 0.02f }
        for (i in damageIndicators.indices) {
            val ind = damageIndicators[i]
            damageIndicators[i] = ind.copy(alpha = (ind.alpha - dt * 0.9f).coerceAtLeast(0f))
        }
        acousticCues.removeAll { it.alpha <= 0.02f }
        for (i in acousticCues.indices) {
            val cue = acousticCues[i]
            acousticCues[i] = cue.copy(alpha = (cue.alpha - dt * 0.68f).coerceAtLeast(0f))
        }
        if (visorWetness > 0f) visorWetness = (visorWetness - dt * 0.24f).coerceAtLeast(0f)
        if (acousticNoiseLevel > 0f) acousticNoiseLevel = (acousticNoiseLevel - dt * 1.45f).coerceAtLeast(0f)
        subtitles.removeAll { it.remainingSec <= 0f }
        for (i in subtitles.indices) {
            val s = subtitles[i]
            subtitles[i] = s.copy(remainingSec = s.remainingSec - dt)
        }

        // 1. Update player look, ADS, crouch, movement, auto-vault, water drag
        val zone = updatePlayer(dt)

        // 2. Update weapon actions (fire, reload, melee, contextual interact / stabilizer)
        updateActions(dt, zone)

        // 3. Update water rising, spillover, breach inflow jets, drowning
        val totalBreaches = updateWaterPhysics(dt, zone)

        // 4. Update security drones & AI
        val combatThreat = droneController.updateDrones(
            dt = dt,
            drones = drones,
            playerPos = playerPos,
            playerEye = getEyePosition(),
            zones = zones,
            panels = panels,
            boxes = boxes,
            bulkheads = bulkheads,
            alertLevel = alertLevel,
            isPlayerCrouching = isCrouching,
            hasLineOfSight = ::hasLineOfSight,
            floorHeightAt = ::floorHeightAt,
            onDroneFire = ::handleDroneFire,
            spawnSparks = ::spawnParticles,
            onDroneKilled = ::handleDroneKilled,
            onBossPhaseShift = ::handleBossPhaseShift
        )

        // 5. Update buoyant floating props, drone water wakes, shards, particles & living reef life
        updateDroneWakes(dt)
        updateBuoyantProps(dt)
        updateShardsAndEffects(dt)
        updateMarineLife(dt)

        // 6. Checkpoints, mansion clears, onboarding steps, ambient creaks, heartbeat
        updateProgressionAndAmbience(dt, zone, totalBreaches, combatThreat)

        // Push HUD snapshot at ~24Hz for smooth Compose reactivity without GC churn
        hudPushAccumulator += dt
        if (hudPushAccumulator >= 0.042f) {
            hudPushAccumulator = 0f
            pushHudSnapshot()
        }
    }

    private fun updatePlayer(dt: Float): WaterZone {
        val currentZone = findZoneAt(playerPos)
        currentZoneId = currentZone.zoneId

        // Look input
        val (lookDx, lookDy) = input.consumeLookDelta()
        val adsSensMul = if (isAds) 0.56f else 1f
        val sens = 0.0046f * settings.lookSensitivity * adsSensMul
        playerYaw += lookDx * sens
        playerPitch = (playerPitch - lookDy * sens).coerceIn(-1.28f, 1.28f)

        // Subtle water aiming sway when chest-deep (sampled from exact local fluid heightfield)
        val localWaterY = waterHeightAt(playerPos.x, playerPos.z, currentZone)
        val waterDepth = (localWaterY - playerPos.y).coerceAtLeast(0f)
        if (waterDepth > 0.95f) {
            playerPitch += sin(worldTime * 2.1f) * 0.0014f
            playerYaw += cos(worldTime * 1.7f) * 0.0014f
        }

        // Gentle out-of-combat health recovery (up to 75% max HP after 5 seconds safe)
        timeSinceLastDamage += dt
        if (timeSinceLastDamage > 5.0f && health < maxHealth * 0.75f && health > 0f) {
            health = (health + dt * 6.5f).coerceAtMost(maxHealth * 0.75f)
        }

        // Responsive magnetic touch aim assist + target lock check for Smart Auto-Fire
        targetLockedOnDrone = false
        if (settings.aimAssistStrength > 0.05f || settings.autoFireEnabled) {
            applyTouchAimAssist(dt)
        }

        // Toggle ADS / Crouch
        if (input.consumeToggleAds()) {
            isAds = !isAds
        }
        val targetAds = if (isAds || input.adsHeld) 1f else 0f
        adsBlend += (targetAds - adsBlend) * min(1f, dt * 11f)

        if (settings.crouchToggle) {
            if (input.consumeToggleCrouch()) isCrouching = !isCrouching
        } else {
            isCrouching = input.crouchHeld
        }

        // Movement vector
        val forwardX = sin(playerYaw)
        val forwardZ = -cos(playerYaw)
        val rightX = cos(playerYaw)
        val rightZ = sin(playerYaw)

        val rawX = input.moveX.coerceIn(-1f, 1f)
        val rawY = input.moveY.coerceIn(-1f, 1f)
        val mag = sqrt(rawX * rawX + rawY * rawY).coerceAtMost(1f)

        val wantsSprint = (input.sprintRequested || mag > 0.88f) && rawY > 0.45f && !isCrouching && !isAds && waterDepth < 0.7f
        if (wantsSprint && stamina > 0.08f) {
            isSprinting = true
            stamina = (stamina - dt * 0.24f).coerceAtLeast(0f)
        } else {
            isSprinting = false
            stamina = (stamina + dt * 0.28f).coerceAtMost(1f)
        }

        // Thruster Dash / Underwater Hydro-Jet burst
        dashMaxCooldown = if (UpgradeType.HYDRO_THRUSTERS in activeUpgrades) 1.5f else 2.2f
        if (dashCooldown > 0f) dashCooldown = (dashCooldown - dt).coerceAtLeast(0f)
        if (dashTimer > 0f) dashTimer = (dashTimer - dt).coerceAtLeast(0f)
        if (dashFovKick > 0f) dashFovKick = (dashFovKick - dt * 20f).coerceAtLeast(0f)

        if (input.consumeDash() && dashCooldown <= 0f && dashTimer <= 0f) {
            val moveDirX = forwardX * rawY + rightX * rawX
            val moveDirZ = forwardZ * rawY + rightZ * rawX
            val moveLen = sqrt(moveDirX * moveDirX + moveDirZ * moveDirZ)
            if (moveLen > 0.12f) {
                dashDirX = moveDirX / moveLen
                dashDirZ = moveDirZ / moveLen
            } else {
                dashDirX = forwardX
                dashDirZ = forwardZ
            }
            dashTimer = 0.24f
            dashCooldown = dashMaxCooldown
            dashFovKick = 7.5f
            isCrouching = false
            val isHydroJet = waterDepth > 0.18f
            audio.play2D(SoundEffect.THRUSTER_DASH, 0.88f, if (isHydroJet) 0.80f else 1.06f)
            haptics.pulseInteract()
            if (isHydroJet) {
                spawnWaterRipple(playerPos.x, playerPos.z, strength = 1.45f, maxRadius = 4.6f)
                spawnParticles(playerPos + Vec3(0f, min(waterDepth, 1.1f), 0f), 0.72f, 0.96f, 1.0f, 12)
            }
        }

        val hydroBonus = if (UpgradeType.HYDRO_THRUSTERS in activeUpgrades) 1.3f else 1f
        val waterSlow = (1f - (waterDepth * 0.26f / hydroBonus).coerceIn(0f, 0.44f))
        val baseSpeed = when {
            isCrouching -> 3.15f
            isAds -> 3.45f
            isSprinting -> 7.65f
            else -> 5.35f
        } * waterSlow

        var vx = (forwardX * rawY + rightX * rawX) * baseSpeed
        var vz = (forwardZ * rawY + rightZ * rawX) * baseSpeed
        if (dashTimer > 0f) {
            val dashSpeed = if (waterDepth > 0.22f) 13.8f * hydroBonus.coerceAtMost(1.15f) else 15.6f
            vx = dashDirX * dashSpeed
            vz = dashDirZ * dashSpeed
            if (waterDepth > 0.18f && Random.nextFloat() < dt * 38f) {
                spawnParticles(playerPos + Vec3(-dashDirX * 0.4f, min(waterDepth, 0.9f), -dashDirZ * 0.4f), 0.76f, 0.97f, 1.0f, 2)
            }
        }

        // Real shallow-water hydrodynamic current push from active breaches, stair cascades & surges
        if (waterDepth > 0.14f) {
            val activeGrid = activeGridForElevation(currentZone.zoneId, playerPos.y)
            val (curX, curZ) = activeGrid?.flowVelocityAt(playerPos.x, playerPos.z) ?: (0f to 0f)
            val pushGain = (0.36f + waterDepth * 0.22f).coerceAtMost(0.78f)
            vx += curX * pushGain
            vz += curZ * pushGain
        }

        // Jump (generous boost if climbing back up from a shattered 1F glass floor!)
        var vy = playerVel.y
        if (input.consumeJump()) {
            if (isGrounded) {
                vy = if (playerPos.y < -0.25f) 6.6f else if (waterDepth > 0.7f) 4.8f else 5.8f
                isGrounded = false
                peakFallY = playerPos.y
            } else if (waterDepth > 0.9f || playerPos.y < -0.15f) {
                vy = 6.2f
            }
        }

        // Gravity (reduced in water)
        val gravity = if (waterDepth > 0.9f) 6.8f else 16.5f
        vy -= gravity * dt

        // Move X & Z with smooth staircase step-up & auto-vault on low furniture
        val radius = 0.40f
        val prevPos = playerPos
        var nx = playerPos.x + vx * dt
        var ny = playerPos.y + vy * dt
        var nz = playerPos.z + vz * dt

        // X collision & auto-vault
        val colX = findHorizontalCollision(nx, playerPos.y, playerPos.z, radius)
        if (colX != null) {
            if (colX.vaultable && colX.bounds.maxY - playerPos.y <= 0.95f && mag > 0.22f) {
                ny = max(ny, colX.bounds.maxY + 0.04f)
                vy = max(vy, 2.2f)
            } else {
                nx = playerPos.x
                vx = 0f
            }
        }
        // Z collision & auto-vault
        val colZ = findHorizontalCollision(nx, playerPos.y, nz, radius)
        if (colZ != null) {
            if (colZ.vaultable && colZ.bounds.maxY - playerPos.y <= 0.95f && mag > 0.22f) {
                ny = max(ny, colZ.bounds.maxY + 0.04f)
                vy = max(vy, 2.2f)
            } else {
                nz = playerPos.z
                vz = 0f
            }
        }

        // Vertical floor collision (smoothly climbs 0.34m staircase steps & drops cleanly through shattered glass floors!)
        val floorY = floorHeightAt(nx, nz, playerPos.y + 0.56f)
        if (!isGrounded && ny > peakFallY) peakFallY = ny
        if (ny <= floorY) {
            val fallDist = peakFallY - floorY
            if (!isGrounded) {
                val landWaterY = waterHeightAt(nx, nz, currentZone)
                val landDepth = (landWaterY - floorY).coerceAtLeast(0f)
                if (landDepth > 0.08f) {
                    val splashStrength = (0.72f + fallDist * 0.32f).coerceIn(0.65f, 1.75f)
                    spawnWaterRipple(nx, nz, strength = splashStrength, maxRadius = 4.2f)
                    audio.play2D(SoundEffect.WATER_SPLASH, (0.45f + fallDist * 0.15f).coerceAtMost(0.95f))
                    spawnParticles(Vec3(nx, landWaterY + 0.05f, nz), 0.78f, 0.96f, 0.99f, 9)
                }
                if (fallDist > 5.0f && landDepth < 0.8f) {
                    applyPlayerDamage((fallDist - 4.5f) * 12f, null, isHazard = true)
                    addSubtitle("[IMPACT] Heavy fall damage.", true)
                }
            }
            ny = floorY
            vy = 0f
            isGrounded = true
            peakFallY = ny
        } else {
            isGrounded = false
        }

        // Hard safety bounds covering all 3 two-story mansions & long parallel glass tunnels!
        nx = nx.coerceIn(-17.6f, 17.6f)
        nz = nz.coerceIn(-189.4f, 3.6f)
        playerPos = Vec3(nx, ny, nz)
        playerVel = Vec3(vx, vy, vz)

        // Track onboarding distance, footsteps & interactive water wake ripples
        val moved = playerPos.horizontalDistTo(prevPos)
        movedDistance += moved
        if (onboardingHintStep == 0 && movedDistance > 2.2f) onboardingHintStep = 1

        val newWaterY = waterHeightAt(playerPos.x, playerPos.y, playerPos.z, currentZone)
        val newDepth = (newWaterY - playerPos.y).coerceAtLeast(0f)
        if (newDepth > 0.05f && moved > 0.006f) {
            val wakeGrid = activeGridForElevation(currentZone.zoneId, playerPos.y)
            wakeGrid?.injectWake(
                worldX = playerPos.x,
                worldZ = playerPos.z,
                moveVx = vx,
                moveVz = vz,
                strength = if (isSprinting) 1.40f else 0.95f,
                dt = dt
            )
            playerWakeRippleTimer -= dt
            if (playerWakeRippleTimer <= 0f) {
                playerWakeRippleTimer = if (isSprinting) 0.22f else 0.34f
                spawnWaterRipple(
                    playerPos.x - vx * 0.06f,
                    playerPos.z - vz * 0.06f,
                    strength = if (isSprinting) 0.78f else 0.46f,
                    maxRadius = 2.8f,
                    elevationY = playerPos.y
                )
            }
        }
        if (isGrounded && moved > 0.005f) {
            viewBobPhase += dt * (if (isSprinting) 12.5f else 8.2f)
            stepTimer += moved
            if (stepTimer >= (if (isSprinting) 1.75f else 1.45f)) {
                stepTimer = 0f
                val stepNoise = when {
                    isCrouching -> if (newDepth > 0.10f) 0.18f else 0.10f
                    isSprinting -> if (newDepth > 0.10f) 0.85f else 0.65f
                    else -> if (newDepth > 0.10f) 0.42f else 0.28f
                }
                acousticNoiseLevel = max(acousticNoiseLevel, stepNoise)
                if (newDepth > 0.10f) {
                    val stepVol = when {
                        isCrouching -> 0.22f
                        isSprinting -> (0.50f + newDepth * 0.38f).coerceAtMost(0.92f)
                        else -> (0.32f + newDepth * 0.30f).coerceAtMost(0.74f)
                    }
                    audio.play2D(SoundEffect.WATER_STEP, stepVol)
                    spawnWaterRipple(playerPos.x, playerPos.z, strength = if (isSprinting) 0.72f else 0.44f, maxRadius = 2.7f, elevationY = playerPos.y)
                    spawnParticles(Vec3(playerPos.x, newWaterY + 0.04f, playerPos.z), 0.74f, 0.95f, 0.98f, 4)
                    if (isSprinting) {
                        droneController.alertDronesNear(
                            drones, playerPos, 10.2f, provokePassive = false,
                            onDroneAlerted = { addAcousticCue(it, AcousticCueType.HOSTILE_PING, 0.90f) }
                        )
                    } else if (!isCrouching && newDepth > 0.35f) {
                        droneController.alertDronesNear(
                            drones, playerPos, 5.8f, provokePassive = false,
                            onDroneAlerted = { addAcousticCue(it, AcousticCueType.HOSTILE_PING, 0.80f) }
                        )
                    }
                } else {
                    audio.play2D(SoundEffect.DRY_STEP, if (isCrouching) 0.15f else if (isSprinting) 0.46f else 0.30f)
                    if (isSprinting) {
                        droneController.alertDronesNear(
                            drones, playerPos, 7.2f, provokePassive = false,
                            onDroneAlerted = { addAcousticCue(it, AcousticCueType.HOSTILE_PING, 0.85f) }
                        )
                    }
                }
            }
        }

        val eyeNow = getEyePosition()
        isWeaponSubmerged = waterHeightAt(eyeNow.x, eyeNow.y, eyeNow.z, currentZone) > eyeNow.y - 0.14f
        audio.listenerPos = eyeNow
        audio.listenerYaw = playerYaw
        return currentZone
    }

    private fun applyTouchAimAssist(dt: Float) {
        val eye = getEyePosition()
        val look = getLookDirection()
        var bestDrone: SecurityDrone? = null
        var bestDot = 0.935f // Generous ~20 degree mobile touch magnetism cone
        for (d in drones) {
            if (!d.isAlive) continue
            val target = d.pos + Vec3(0f, 1.25f, 0f)
            val toTarget = target - eye
            if (toTarget.length() > 28f) continue
            val dot = look.dot(toTarget.normalized())
            if (dot > bestDot && hasLineOfSight(eye, target)) {
                bestDot = dot
                bestDrone = d
            }
        }
        val d = bestDrone ?: return
        if (bestDot > 0.985f) {
            targetLockedOnDrone = true
        }
        if (settings.aimAssistStrength <= 0.05f) return
        val toT = (d.pos + Vec3(0f, 1.25f, 0f) - eye).normalized()
        val desiredYaw = atan2(toT.x, -toT.z)
        val desiredPitch = atan2(toT.y, sqrt(toT.x * toT.x + toT.z * toT.z))
        var dyaw = desiredYaw - playerYaw
        while (dyaw > PI) dyaw -= (2.0 * PI).toFloat()
        while (dyaw < -PI) dyaw += (2.0 * PI).toFloat()
        val activeBoost = if (isAds || input.firing) 6.5f else 3.8f
        val strength = settings.aimAssistStrength * dt * activeBoost
        playerYaw += dyaw * strength.coerceAtMost(0.32f)
        playerPitch += (desiredPitch - playerPitch) * strength.coerceAtMost(0.32f)
    }

    private fun updateActions(dt: Float, zone: WaterZone) {
        // Reload
        if (isReloading) {
            reloadTimer -= dt
            if (reloadTimer <= 0f) {
                isReloading = false
                val needed = magCapacity - ammoInMag
                val load = min(needed, reserveAmmo)
                ammoInMag += load
                reserveAmmo -= load
                audio.play2D(SoundEffect.RELOAD_CLICK, 0.7f, 1.15f)
            }
        } else if (input.consumeReload() && ammoInMag < magCapacity && reserveAmmo > 0) {
            startReload()
        }

        // Fire weapon (manual Fire button OR Smart Auto-Fire when crosshair locks onto a visible drone!)
        val wantsFire = input.firing || (settings.autoFireEnabled && targetLockedOnDrone)
        if (wantsFire && !isReloading && fireCooldown <= 0f) {
            if (ammoInMag > 0) {
                fireWeapon(zone)
            } else if (reserveAmmo > 0) {
                startReload()
            } else {
                fireCooldown = 0.25f
                audio.play2D(SoundEffect.RELOAD_CLICK, 0.45f, 0.75f)
            }
        }

        // Melee bash (cracks/shatters interior glass & knocks back drones!)
        if (input.consumeMelee() && meleeAnimTimer <= 0.05f) {
            performMeleeBash(zone)
        }

        // Contextual Interact / Stabilizer
        if (input.consumeInteract()) {
            performContextualInteract(zone)
        }
    }

    private fun startReload() {
        isReloading = true
        reloadTimer = reloadDuration
        audio.play2D(SoundEffect.RELOAD_CLICK, 0.75f, 0.9f)
    }

    private fun fireWeapon(zone: WaterZone) {
        ammoInMag--
        shotsFired++
        if (onboardingHintStep == 1 && shotsFired >= 1) onboardingHintStep = 2

        val eye = getEyePosition()
        val look = getLookDirection()
        val submergedFire = waterHeightAt(eye.x, eye.z, zone) > eye.y - 0.14f
        isWeaponSubmerged = submergedFire
        val hasSupercav = UpgradeType.BREACH_ROUNDS in activeUpgrades

        // Hydraulic bolt resistance slows underwater cyclic rate by ~35% and blooms an expanding gas bubble!
        fireCooldown = if (submergedFire) 0.27f else 0.20f
        muzzleFlashTimer = if (submergedFire) 0.14f else 0.055f
        weaponRecoil = (weaponRecoil + if (isAds) 0.42f else 0.75f).coerceAtMost(1.25f)
        playerPitch = (playerPitch + if (isAds) 0.012f else 0.024f).coerceAtMost(1.25f)

        if (submergedFire) {
            audio.play2D(SoundEffect.UNDERWATER_GUNSHOT, 0.94f)
        } else {
            audio.play2D(SoundEffect.GUNSHOT, 0.92f)
        }
        haptics.pulseFire()

        val spread = (if (isAds) 0.008f else 0.026f) * (if (submergedFire && !hasSupercav) 1.45f else 1f)
        val dir = Vec3(
            look.x + (Random.nextFloat() - 0.5f) * spread,
            look.y + (Random.nextFloat() - 0.5f) * spread,
            look.z + (Random.nextFloat() - 0.5f) * spread
        ).normalized()

        // Underwater shots are acoustically damped to nearby drones!
        acousticNoiseLevel = max(acousticNoiseLevel, if (submergedFire) 0.42f else 1.0f)
        droneController.alertDronesNear(
            drones,
            playerPos,
            if (submergedFire) 9.5f else 22f,
            provokePassive = true,
            onDroneAlerted = { addAcousticCue(it, AcousticCueType.HOSTILE_PING, 0.94f) }
        )

        val damageMul = if (hasSupercav) 1.35f else 1f
        val muzzleStart = eye + look * 0.42f + Vec3(cos(playerYaw) * 0.14f, -0.11f, sin(playerYaw) * 0.14f)

        if (submergedFire) {
            // Expanding pressurized gas bubbles rising from the submerged muzzle
            repeat(6) {
                val bVel = dir * (1.2f + Random.nextFloat() * 1.4f) +
                    Vec3((Random.nextFloat() - 0.5f) * 0.9f, 1.3f + Random.nextFloat() * 1.6f, (Random.nextFloat() - 0.5f) * 0.9f)
                spawnSingleParticle(muzzleStart, bVel, 0.80f, 0.97f, 1.0f, 0.85f, 0.055f + Random.nextFloat() * 0.04f, 0.55f, -1.8f)
            }
        }

        fireBallisticRay(
            origin = eye,
            muzzleVisualStart = muzzleStart,
            dir = dir,
            maxAirDist = 48f,
            baseDamage = 32f * damageMul,
            isEnemy = false,
            hasSupercav = hasSupercav
        )
    }

    /**
     * Medium-aware terminal ballistics + fluid dynamics:
     * - Grazing air-to-water shots (< 11 deg, |dir.y| < 0.19) RICOCHET off the water with rooster-tail spray & ripple!
     * - Steeper air-to-water entry triggers a Worthington splash plume + exponential hydrodynamic drag & cavitation wake.
     * - Submerged firing loses lethal velocity exponentially (~2m full punch, ~8m tapered, dead past 9.5m) unless
     *   upgraded with Supercavitating Hydro-Darts (22m underwater range + low drag)!
     */
    private fun fireBallisticRay(
        origin: Vec3,
        muzzleVisualStart: Vec3,
        dir: Vec3,
        maxAirDist: Float,
        baseDamage: Float,
        isEnemy: Boolean,
        hasSupercav: Boolean
    ): Vec3 {
        val originZone = findZoneAt(origin)
        val originWaterY = waterHeightAt(origin.x, origin.z, originZone)
        val startSubmerged = originWaterY > origin.y

        val maxWaterRange = if (hasSupercav) 22.0f else 9.5f
        val dragK = if (hasSupercav) 0.045f else 0.22f

        if (startSubmerged) {
            // Case 1: Fired underwater — check if angled steeply upward to exit water before stopping
            val tExit = if (dir.y > 0.04f) (originWaterY - origin.y) / dir.y else Float.MAX_VALUE
            val waterSegMax = min(maxWaterRange, min(maxAirDist, tExit))
            val res = performBulletRaycast(origin, dir, waterSegMax, baseDamage, isEnemy, waterDragK = dragK)
            spawnTracer(muzzleVisualStart, res.hitPoint, isEnemy = isEnemy, isUnderwater = true, isSupercavitating = hasSupercav)
            spawnBubbleWake(muzzleVisualStart, res.hitPoint, hasSupercav)

            // If bullet broke cleanly out of water into air without hitting anything underwater, continue in air!
            if (!res.hitAnything && tExit < maxWaterRange && tExit < maxAirDist) {
                val exitPos = res.hitPoint
                val residualDmg = baseDamage * exp(-tExit * dragK)
                spawnWaterRipple(exitPos.x, exitPos.z, 0.85f, 3.2f)
                spawnParticles(exitPos, 0.80f, 0.97f, 1.0f, 6)
                if (residualDmg > 4f) {
                    val airRes = performBulletRaycast(exitPos + dir * 0.04f, dir, (maxAirDist - tExit).coerceAtLeast(1f), residualDmg, isEnemy)
                    spawnTracer(exitPos, airRes.hitPoint, isEnemy = isEnemy, isUnderwater = false, isSupercavitating = false)
                    return airRes.hitPoint
                }
            }
            return res.hitPoint
        }

        // Case 2: Fired in air — check whether ray crosses downward into local floodwater before hitting solid geometry
        val probeZone = originZone
        var waterCrossT: Float? = null
        var crossPos = origin
        if (dir.y < -0.025f && probeZone.waterLevel > probeZone.floorY + 0.05f && origin.y > probeZone.waterLevel) {
            val estT = (probeZone.waterLevel - origin.y) / dir.y
            if (estT in 0.1f..maxAirDist) {
                val cand = origin + dir * estT
                val exactY = waterHeightAt(cand.x, cand.z, findZoneAt(cand))
                if (exactY > cand.y - 0.32f && exactY < origin.y - 0.05f) {
                    val refinedT = ((exactY - origin.y) / dir.y).coerceIn(0.08f, maxAirDist)
                    waterCrossT = refinedT
                    crossPos = origin + dir * refinedT
                }
            }
        }

        if (waterCrossT == null) {
            // Pure air trajectory
            val airRes = performBulletRaycast(origin, dir, maxAirDist, baseDamage, isEnemy)
            spawnTracer(muzzleVisualStart, airRes.hitPoint, isEnemy = isEnemy)
            return airRes.hitPoint
        }

        // Check if bullet hits a solid obstacle/drone BEFORE reaching the water surface
        val preWaterRes = performBulletRaycast(origin, dir, waterCrossT, baseDamage, isEnemy)
        if (preWaterRes.hitAnything) {
            spawnTracer(muzzleVisualStart, preWaterRes.hitPoint, isEnemy = isEnemy)
            return preWaterRes.hitPoint
        }

        // Bullet strikes the water surface at crossPos!
        spawnTracer(muzzleVisualStart, crossPos, isEnemy = isEnemy)

        val grazingAngle = abs(dir.y) < 0.19f // < ~11 degrees incidence -> WATER RICOCHET!
        if (grazingAngle && !hasSupercav) {
            spawnWaterRipple(crossPos.x, crossPos.z, strength = 0.98f, maxRadius = 3.8f)
            audio.playSpatial(SoundEffect.WATER_RICOCHET, crossPos, 0.85f)
            // Rooster-tail spray kicked forward & upward along skip vector
            repeat(9) {
                val sprayVel = Vec3(
                    dir.x * (2.8f + Random.nextFloat() * 3.2f) + (Random.nextFloat() - 0.5f) * 1.4f,
                    1.6f + Random.nextFloat() * 2.6f,
                    dir.z * (2.8f + Random.nextFloat() * 3.2f) + (Random.nextFloat() - 0.5f) * 1.4f
                )
                spawnSingleParticle(crossPos + Vec3(0f, 0.04f, 0f), sprayVel, 0.84f, 0.97f, 1.0f, 0.92f, 0.08f, 0.42f, 8.8f)
            }
            val ricochetDir = Vec3(dir.x, abs(dir.y) * 0.72f + 0.08f, dir.z).normalized()
            val remainDist = (maxAirDist - waterCrossT).coerceAtLeast(4f).coerceAtMost(24f)
            val skipRes = performBulletRaycast(crossPos + Vec3(0f, 0.06f, 0f), ricochetDir, remainDist, baseDamage * 0.62f, isEnemy)
            spawnTracer(crossPos, skipRes.hitPoint, isEnemy = isEnemy)
            return skipRes.hitPoint
        }

        // Steep air-to-water entry (>= 11 deg): Worthington vertical splash plume + ripple + underwater cavitation wake!
        spawnWaterRipple(crossPos.x, crossPos.z, strength = 1.25f, maxRadius = 4.6f)
        audio.playSpatial(SoundEffect.WATER_SPLASH, crossPos, 0.78f)
        repeat(10) {
            val crownVel = Vec3(
                (Random.nextFloat() - 0.5f) * 2.2f,
                2.6f + Random.nextFloat() * 3.4f,
                (Random.nextFloat() - 0.5f) * 2.2f
            )
            spawnSingleParticle(crossPos + Vec3(0f, 0.04f, 0f), crownVel, 0.82f, 0.97f, 1.0f, 0.94f, 0.09f, 0.48f, 9.8f)
        }

        val uwRes = performBulletRaycast(
            origin = crossPos + dir * 0.03f,
            dir = dir,
            maxDist = min(maxWaterRange, (maxAirDist - waterCrossT).coerceAtLeast(0.5f)),
            damage = baseDamage,
            isEnemy = isEnemy,
            waterDragK = dragK
        )
        spawnTracer(crossPos, uwRes.hitPoint, isEnemy = isEnemy, isUnderwater = true, isSupercavitating = hasSupercav)
        spawnBubbleWake(crossPos, uwRes.hitPoint, hasSupercav)
        return uwRes.hitPoint
    }

    private fun findSilentTakedownTarget(): SecurityDrone? {
        var best: SecurityDrone? = null
        var bestDist = 2.65f
        for (d in drones) {
            if (!d.isAlive) continue
            if (abs(d.pos.y - playerPos.y) > 1.35f) continue
            val dist = d.pos.horizontalDistTo(playerPos)
            if (dist > bestDist) continue
            val toPx = (playerPos.x - d.pos.x) / dist.coerceAtLeast(0.01f)
            val toPz = (playerPos.z - d.pos.z) / dist.coerceAtLeast(0.01f)
            val fwdX = sin(d.yaw)
            val fwdZ = cos(d.yaw)
            val rearDot = fwdX * toPx + fwdZ * toPz // < 0 means player is behind the drone
            val isStaggered = d.state == DroneAnimState.STAGGER || d.state == DroneAnimState.FOOTING_SLIP
            val isStealthEligible = !d.provoked || isStaggered || isCrouching
            if (rearDot < 0.22f && isStealthEligible) {
                bestDist = dist
                best = d
            }
        }
        return best
    }

    private fun executeSilentTakedown(target: SecurityDrone, zone: WaterZone) {
        meleeAnimTimer = 0.36f
        haptics.pulseMelee()
        val dir = getLookDirection()
        val hitPos = target.pos + Vec3(0f, 1.18f * target.archetype.scale, 0f)
        val dmg = if (target.archetype == DroneArchetype.VAULT_BOSS) 130f else target.maxHp + 50f
        droneController.applyDamageToDrone(
            drone = target,
            damage = dmg,
            hitPoint = hitPos,
            shotDir = dir,
            isHeadshot = true,
            isMelee = true,
            isDebris = false,
            zone = zone,
            spawnSparks = ::spawnParticles,
            onDroneKilled = ::handleDroneKilled,
            isWeakSpot = true,
            isShieldHit = false,
            isSilentTakedown = true
        )
        hitMarkerAlpha = 1f
        hitMarkerCritical = true
        if (target.isAlive && target.archetype == DroneArchetype.VAULT_BOSS) {
            addSubtitle("[STEALTH STRIKE] Sovereign Warden cryo-core pierced — shield offline!", false)
        }
    }

    private fun performMeleeBash(zone: WaterZone) {
        // Priority: rear-cone Silent Takedown if positioned behind an enemy!
        val stealthTarget = findSilentTakedownTarget()
        if (stealthTarget != null) {
            executeSilentTakedown(stealthTarget, zone)
            return
        }

        meleeAnimTimer = 0.34f
        audio.play2D(SoundEffect.MELEE_BASH, 0.85f)
        haptics.pulseMelee()

        val eye = getEyePosition()
        val dir = getLookDirection()

        // Check close drone hit (2.6m)
        for (d in drones) {
            if (!d.isAlive) continue
            val sc = d.archetype.scale
            val center = d.pos + Vec3(0f, 1.1f * sc, 0f)
            val toD = center - eye
            if (toD.length() < 2.65f && dir.dot(toD.normalized()) > 0.55f) {
                droneController.applyDamageToDrone(
                    drone = d,
                    damage = 46f,
                    hitPoint = center,
                    shotDir = dir,
                    isHeadshot = false,
                    isMelee = true,
                    isDebris = false,
                    zone = zone,
                    spawnSparks = ::spawnParticles,
                    onDroneKilled = ::handleDroneKilled,
                    isWeakSpot = false,
                    isShieldHit = false
                )
                hitMarkerAlpha = 1f
                hitMarkerCritical = true
                return
            }
        }

        // Check close glass panel hit (2.5m) with exact point-in-hexagon test!
        var hitPanel: GlassPanel? = null
        var bestT = 2.6f
        var hitPos = eye + dir * 2.0f
        for (p in panels) {
            if (!p.isSolid) continue
            val t = rayIntersectsAabb(eye, dir, p.bounds)
            if (t != null && t < bestT) {
                val cand = eye + dir * t
                if (!isPointInsideHexPanel(p, cand)) continue
                bestT = t
                hitPanel = p
                hitPos = cand
            }
        }
        if (hitPanel != null) {
            damageGlassPanel(hitPanel, 55f, hitPos, dir)
            hitMarkerAlpha = 0.9f
            hitMarkerCritical = false
        }
    }

    private data class RaycastResult(val hitPoint: Vec3, val hitAnything: Boolean, val travelDist: Float)

    private fun performBulletRaycast(
        origin: Vec3,
        dir: Vec3,
        maxDist: Float,
        damage: Float,
        isEnemy: Boolean,
        waterDragK: Float = 0f
    ): RaycastResult {
        var bestT = maxDist
        var hitWall = false
        var hitPanel: GlassPanel? = null
        var hitDrone: SecurityDrone? = null
        var hitSwitchBulkhead: WatertightBulkhead? = null
        var hitClosedBulkhead = false
        var hitHead = false

        // 1. Solid architectural boxes
        for (b in boxes) {
            if (!b.solid) continue
            val t = rayIntersectsAabb(origin, dir, b.bounds)
            if (t != null && t in 0.05f..bestT) {
                bestT = t
                hitWall = true
            }
        }

        // 2. Closed watertight bulkhead armored doors & shootable remote override switch pads
        for (bh in bulkheads) {
            if (bh.isBlocking) {
                val tDoor = rayIntersectsAabb(origin, dir, bh.bounds)
                if (tDoor != null && tDoor in 0.05f..bestT) {
                    bestT = tDoor
                    hitClosedBulkhead = true
                    hitWall = false
                    hitSwitchBulkhead = null
                }
            }
            if (!isEnemy) {
                val tSouth = rayIntersectsAabb(origin, dir, bh.switchBoundsSouth)
                if (tSouth != null && tSouth in 0.05f..bestT) {
                    bestT = tSouth
                    hitSwitchBulkhead = bh
                    hitClosedBulkhead = false
                    hitWall = false
                }
                val tNorth = rayIntersectsAabb(origin, dir, bh.switchBoundsNorth)
                if (tNorth != null && tNorth in 0.05f..bestT) {
                    bestT = tNorth
                    hitSwitchBulkhead = bh
                    hitClosedBulkhead = false
                    hitWall = false
                }
            }
        }

        // 3. Intact / cracked glass panels (exact point-in-hexagon test for geodesic hex tiles!)
        for (p in panels) {
            if (!p.isSolid) continue
            val t = rayIntersectsAabb(origin, dir, p.bounds)
            if (t != null && t in 0.05f..bestT) {
                val cand = origin + dir * t
                if (!isPointInsideHexPanel(p, cand)) continue
                bestT = t
                hitPanel = p
                hitWall = false
                hitClosedBulkhead = false
                hitSwitchBulkhead = null
            }
        }

        // 4. Drones (player bullets only) — scaled silhouettes, optical head weak spot, glowing dorsal core & Aegis frontal shield!
        var hitDorsalCore = false
        if (!isEnemy) {
            for (d in drones) {
                if (!d.isAlive) continue
                val sc = d.archetype.scale
                val bodyW = 0.52f * sc
                val bodyBox = AABB(d.pos.x - bodyW, d.pos.y + 0.1f, d.pos.z - bodyW, d.pos.x + bodyW, d.pos.y + 1.45f * sc, d.pos.z + bodyW)
                val headW = 0.32f * sc
                val headBox = AABB(d.pos.x - headW, d.pos.y + 1.42f * sc, d.pos.z - headW, d.pos.x + headW, d.pos.y + 1.90f * sc, d.pos.z + headW)
                // Glowing dorsal cryo-core weak spot mounted on the drone's back!
                val backX = d.pos.x - sin(d.yaw) * (0.34f * sc)
                val backZ = d.pos.z - cos(d.yaw) * (0.34f * sc)
                val coreR = 0.28f * sc
                val coreBox = AABB(backX - coreR, d.pos.y + 0.90f * sc, backZ - coreR, backX + coreR, d.pos.y + 1.44f * sc, backZ + coreR)

                val tHead = rayIntersectsAabb(origin, dir, headBox)
                if (tHead != null && tHead in 0.05f..bestT) {
                    bestT = tHead
                    hitDrone = d
                    hitHead = true
                    hitDorsalCore = false
                    hitPanel = null
                    hitWall = false
                    hitClosedBulkhead = false
                    hitSwitchBulkhead = null
                }
                val tCore = rayIntersectsAabb(origin, dir, coreBox)
                if (tCore != null && tCore in 0.05f..bestT) {
                    bestT = tCore
                    hitDrone = d
                    hitHead = false
                    hitDorsalCore = true
                    hitPanel = null
                    hitWall = false
                    hitClosedBulkhead = false
                    hitSwitchBulkhead = null
                }
                val tBody = rayIntersectsAabb(origin, dir, bodyBox)
                if (tBody != null && tBody in 0.05f..bestT) {
                    bestT = tBody
                    hitDrone = d
                    hitHead = false
                    hitDorsalCore = false
                    hitPanel = null
                    hitWall = false
                    hitClosedBulkhead = false
                    hitSwitchBulkhead = null
                }
            }
        }

        val hitPoint = origin + dir * bestT
        // Exponential hydrodynamic drag attenuation underwater (full punch within 2m, tapering rapidly past 3-8m)
        val dragFactor = if (waterDragK > 0f) {
            val effectiveD = (bestT - 1.6f).coerceAtLeast(0f)
            exp(-effectiveD * waterDragK).coerceIn(0.12f, 1.0f)
        } else 1f
        val effectiveDamage = damage * dragFactor

        var hitAny = false
        when {
            hitDrone != null -> {
                hitAny = true
                val isWeakSpot = hitHead || hitDorsalCore
                val frontFacingDot = sin(hitDrone.yaw) * (-dir.x) + cos(hitDrone.yaw) * (-dir.z)
                val isShieldHit = hitDrone.shieldActive && hitDrone.shieldStaggerTimer <= 0f && !isWeakSpot && frontFacingDot > 0.42f
                val finalDmg = if (isWeakSpot) effectiveDamage * hitDrone.archetype.weakSpotMul else effectiveDamage
                val z = zones.firstOrNull { it.zoneId == hitDrone.zoneId }
                droneController.applyDamageToDrone(
                    drone = hitDrone,
                    damage = finalDmg,
                    hitPoint = hitPoint,
                    shotDir = dir,
                    isHeadshot = hitHead,
                    isMelee = false,
                    isDebris = false,
                    zone = z,
                    spawnSparks = ::spawnParticles,
                    onDroneKilled = ::handleDroneKilled,
                    isWeakSpot = isWeakSpot,
                    isShieldHit = isShieldHit
                )
                hitMarkerAlpha = if (isShieldHit) 0.55f else 1f
                hitMarkerCritical = isWeakSpot
            }
            hitSwitchBulkhead != null -> {
                hitAny = true
                toggleBulkhead(hitSwitchBulkhead, triggeredByShot = true)
                spawnParticles(hitPoint, 0.35f, 0.98f, 0.95f, 10)
                hitMarkerAlpha = 1f
                hitMarkerCritical = true
            }
            hitPanel != null -> {
                hitAny = true
                damageGlassPanel(hitPanel, effectiveDamage, hitPoint, dir)
                if (!isEnemy) {
                    hitMarkerAlpha = 0.72f
                    hitMarkerCritical = false
                }
            }
            hitClosedBulkhead -> {
                hitAny = true
                spawnParticles(hitPoint, 0.55f, 0.92f, 1.0f, 6)
                audio.playSpatial(SoundEffect.DRONE_HIT_METAL, hitPoint, 0.55f, 1.25f)
            }
            hitWall -> {
                hitAny = true
                spawnParticles(hitPoint, 0.95f, 0.86f, 0.65f, 5)
            }
        }
        return RaycastResult(hitPoint, hitAny, bestT)
    }

    /** Exact point-in-flat-top-hexagon test so adjacent geodesic hex tiles never have false square-corner hits. */
    private fun isPointInsideHexPanel(p: GlassPanel, hit: Vec3): Boolean {
        if (p.shape != GlassShape.HEXAGONAL) return true
        val b = p.bounds
        val (uNorm, vNorm) = when (p.normalAxis) {
            0 -> ((hit.z - b.centerZ) / max(0.01f, b.sizeZ * 0.5f)) to ((hit.y - b.centerY) / max(0.01f, b.sizeY * 0.5f))
            1 -> ((hit.x - b.centerX) / max(0.01f, b.sizeX * 0.5f)) to ((hit.z - b.centerZ) / max(0.01f, b.sizeZ * 0.5f))
            else -> ((hit.x - b.centerX) / max(0.01f, b.sizeX * 0.5f)) to ((hit.y - b.centerY) / max(0.01f, b.sizeY * 0.5f))
        }
        val qx = abs(uNorm)
        val qy = abs(vNorm) * 0.8660254f
        return max(qy, qx * 0.8660254f + qy * 0.5f) <= 0.885f
    }

    private fun toggleBulkhead(bh: WatertightBulkhead, triggeredByShot: Boolean) {
        bh.isClosed = !bh.isClosed
        bh.switchFlashTimer = 0.42f
        audio.playSpatial(SoundEffect.BULKHEAD_SLIDE, bh.portalCenter, 0.95f, if (bh.isClosed) 0.94f else 1.08f)
        haptics.pulseInteract()
        val tag = if (triggeredByShot) "[REMOTE OVERRIDE]" else "[WATER LOCK]"
        if (bh.isClosed) {
            addSubtitle("$tag ${bh.label} sealed watertight.", false)
        } else if (abs(bh.pressureDelta) > 0.18f) {
            audio.playSpatial(SoundEffect.WATER_SPLASH, bh.portalCenter, 1.0f, 0.82f)
            haptics.pulseOuterBreach()
            addSubtitle("[FLOOD SURGE] ${bh.label} opened — trapped floodwater rushing through!", true)
        } else {
            addSubtitle("$tag ${bh.label} opened.", false)
        }
    }

    private fun damageGlassPanel(panel: GlassPanel, rawDamage: Float, hitPos: Vec3, dir: Vec3) {
        if (panel.state == GlassState.SHATTERED) return
        val effectiveDmg = if (panel.stabilized) rawDamage * 0.42f else rawDamage
        panel.hp -= effectiveDmg
        panel.flashTimer = 0.14f

        // Compute UV coordinates on the glass panel for localized shader crack center!
        val b = panel.bounds
        val (u, v) = when (panel.normalAxis) {
            0 -> ((hitPos.z - b.minZ) / max(0.01f, b.sizeZ)) to ((hitPos.y - b.minY) / max(0.01f, b.sizeY))
            1 -> ((hitPos.x - b.minX) / max(0.01f, b.sizeX)) to ((hitPos.z - b.minZ) / max(0.01f, b.sizeZ))
            else -> ((hitPos.x - b.minX) / max(0.01f, b.sizeX)) to ((hitPos.y - b.minY) / max(0.01f, b.sizeY))
        }
        if (panel.cracks.size < 4) {
            panel.cracks += CrackHit(u.coerceIn(0.08f, 0.92f), v.coerceIn(0.08f, 0.92f), (effectiveDmg / 36f).coerceIn(0.65f, 1.35f))
        } else {
            val idx = Random.nextInt(4)
            panel.cracks[idx] = CrackHit(u.coerceIn(0.08f, 0.92f), v.coerceIn(0.08f, 0.92f), 1.3f)
        }

        spawnParticles(hitPos, 0.78f, 0.96f, 1.0f, 8)
        // Fine sparkling crystal glass dust puff at impact crater
        repeat(5) {
            val dustVel = Vec3(
                (Random.nextFloat() - 0.5f) * 2.2f - dir.x * 1.1f,
                0.4f + Random.nextFloat() * 1.6f,
                (Random.nextFloat() - 0.5f) * 2.2f - dir.z * 1.1f
            )
            spawnSingleParticle(hitPos, dustVel, 0.90f, 0.98f, 1.0f, 0.92f, 0.032f, 0.36f, 5.2f)
        }

        val frac = panel.damageFraction()
        if (panel.hp <= 0f) {
            shatterGlassPanel(panel, hitPos, dir)
        } else if (frac >= 0.55f && panel.state != GlassState.FRACTURED) {
            panel.state = GlassState.FRACTURED
            audio.playSpatial(SoundEffect.GLASS_FRACTURE_TICK, hitPos, 0.9f)
            haptics.pulseGlassCrack()
            if (panel.leaksWaterOnShatter) {
                addSubtitle("[WARNING] Outer glass section fracturing under ocean pressure!", true)
            }
        } else if (panel.state == GlassState.INTACT) {
            panel.state = GlassState.CRACKED
            audio.playSpatial(SoundEffect.GLASS_CRACK, hitPos, 0.85f)
            haptics.pulseGlassCrack()
            if (panel.leaksWaterOnShatter) {
                addSubtitle("[CAUTION] Outer glass section cracked — water pressure rising.", true)
            }
        } else {
            audio.playSpatial(SoundEffect.GLASS_FRACTURE_TICK, hitPos, 0.7f)
        }
    }

    private fun shatterGlassPanel(panel: GlassPanel, hitPos: Vec3, dir: Vec3) {
        panel.hp = 0f
        panel.state = GlassState.SHATTERED
        panelsShattered++

        val isThick = panel.leaksWaterOnShatter ||
            panel.type == GlassType.MANSION_INTERIOR ||
            panel.type == GlassType.TUNNEL_DIVIDER
        val shardCount = if (panel.leaksWaterOnShatter) 24 else 20
        val b = panel.bounds
        val burstDir = if (panel.leaksWaterOnShatter) panel.inflowNormal else dir

        // Spawn pooled physics-driven 3D shards across all 4 beveled silhouettes (blade, polygon, tempered cube, wedge)
        var spawned = 0
        for (i in shards.indices) {
            if (spawned >= shardCount) break
            val slot = shards[i]
            if (!slot.active || spawned < 10) {
                slot.active = true
                slot.pos = Vec3(
                    b.minX + Random.nextFloat() * b.sizeX,
                    b.minY + Random.nextFloat() * b.sizeY,
                    b.minZ + Random.nextFloat() * b.sizeZ
                )
                val speedMul = if (panel.leaksWaterOnShatter) 4.4f else 3.1f
                slot.vel = Vec3(
                    burstDir.x * (speedMul + Random.nextFloat() * 4.2f) + (Random.nextFloat() - 0.5f) * 3.1f,
                    (if (burstDir.y < -0.5f) -1.8f else 0.9f) + Random.nextFloat() * 2.8f,
                    burstDir.z * (speedMul + Random.nextFloat() * 4.2f) + (Random.nextFloat() - 0.5f) * 3.1f
                )
                slot.rotX = Random.nextFloat() * 6.28f
                slot.rotY = Random.nextFloat() * 6.28f
                slot.rotZ = Random.nextFloat() * 6.28f
                slot.rotSpeedX = (Random.nextFloat() - 0.5f) * 14f
                slot.rotSpeedY = (Random.nextFloat() - 0.5f) * 14f
                slot.rotSpeedZ = (Random.nextFloat() - 0.5f) * 13f
                val variant = Random.nextInt(4)
                slot.shapeVariant = variant
                val baseScale = when (variant) {
                    2 -> 0.13f + Random.nextFloat() * 0.11f // Smaller tempered glass dice cubes
                    3 -> 0.22f + Random.nextFloat() * 0.18f // Heavy curved bevel wedges
                    else -> if (isThick) (0.24f + Random.nextFloat() * 0.22f) else (0.15f + Random.nextFloat() * 0.14f)
                }
                slot.scale = baseScale
                slot.life = 10.5f
                slot.isThick = isThick
                slot.zoneId = panel.zoneId
                spawned++
            }
        }

        // Sparkling pulverized glass-dust mist cloud bursting out of the shattered frame!
        repeat(14) {
            val gPos = Vec3(
                b.minX + Random.nextFloat() * b.sizeX,
                b.minY + Random.nextFloat() * b.sizeY,
                b.minZ + Random.nextFloat() * b.sizeZ
            )
            val gVel = burstDir * (2.2f + Random.nextFloat() * 3.6f) +
                Vec3((Random.nextFloat() - 0.5f) * 2.8f, 0.5f + Random.nextFloat() * 2.0f, (Random.nextFloat() - 0.5f) * 2.8f)
            spawnSingleParticle(gPos, gVel, 0.90f, 0.98f, 1.0f, 0.90f, 0.036f + Random.nextFloat() * 0.02f, 0.52f, 4.6f)
        }

        // Alert nearby drones & startle exterior tropical reef fish schools!
        droneController.alertDronesNear(drones, hitPos, 18f, provokePassive = true)
        scareMarineLifeNear(hitPos, 17f)

        // Heavy debris check: shattering thick overhead/adjacent glass can pin or damage nearby drones
        if (isThick) {
            val center = Vec3(b.centerX, b.centerY, b.centerZ)
            for (d in drones) {
                if (d.isAlive && d.pos.horizontalDistTo(center) < 2.2f) {
                    val z = zones.firstOrNull { it.zoneId == d.zoneId }
                    droneController.applyDamageToDrone(
                        d, 48f, d.pos + Vec3(0f, 1f, 0f), dir,
                        isHeadshot = false, isMelee = false, isDebris = true,
                        zone = z, spawnSparks = ::spawnParticles, onDroneKilled = ::handleDroneKilled
                    )
                }
            }
        }

        // Immediately update the zone's 1F & 2F shallow-water barrier & floor-cutout drain masks!
        val zoneObj = zones.firstOrNull { it.zoneId == panel.zoneId }
        val grid = fluidGrids[panel.zoneId]
        if (grid != null) {
            val hadWater = grid.hasWater
            grid.rebuildBarriers(panels)
            if (hadWater && (panel.type == GlassType.TUNNEL_DIVIDER || panel.type == GlassType.MANSION_INTERIOR)) {
                spawnWaterRipple(b.centerX, b.centerZ, strength = 1.45f, maxRadius = 5.2f)
                spawnParticles(Vec3(b.centerX, max(b.minY + 0.4f, grid.meanWaterLevel), b.centerZ), 0.80f, 0.96f, 1.0f, 12)
                audio.playSpatial(SoundEffect.WATER_SPLASH, hitPos, 0.9f)
            }
        }
        val upperGrid = upperFluidGrids[panel.zoneId]
        if (upperGrid != null && zoneObj != null) {
            val hadUpperWater = upperGrid.hasWater
            upperGrid.rebuildBarriers(panels, zoneObj.upperFloorCutouts)
            if (hadUpperWater && panel.type == GlassType.FLOOR_BRIDGE && abs(b.centerY - upperGrid.floorY) < 0.45f) {
                spawnWaterRipple(b.centerX, b.centerZ, strength = 1.35f, maxRadius = 4.6f, elevationY = upperGrid.floorY)
                spawnParticles(Vec3(b.centerX, upperGrid.floorY, b.centerZ), 0.80f, 0.97f, 1.0f, 14)
                addSubtitle("[CASCADE] 2F glass floor shattered — water pouring onto 1F below!", false)
            }
        }

        if (panel.leaksWaterOnShatter) {
            outerBreaches++
            val occ = computeBulkheadOcclusion(playerPos.z, hitPos.z)
            audio.playSpatial(SoundEffect.OUTER_BREACH_BOOM, hitPos, 1.0f, occlusion = occ)
            addAcousticCue(hitPos, AcousticCueType.BREACH_TORRENT, 1.0f)
            droneController.alertDronesNear(
                drones, hitPos, 18f, provokePassive = false,
                onDroneAlerted = { addAcousticCue(it, AcousticCueType.HOSTILE_PING, 0.85f) }
            )
            haptics.pulseOuterBreach()
            val zone = zones.firstOrNull { it.zoneId == panel.zoneId }
            if (zone != null) {
                zone.breachOrigin = Vec3(b.centerX, min(b.centerY, 2.2f), b.centerZ)
            }
            spawnWaterRipple(b.centerX + panel.inflowNormal.x * 1.4f, b.centerZ + panel.inflowNormal.z * 1.4f, 1.6f, 5.5f)
            when (panel.type) {
                GlassType.FLOOR_BRIDGE -> addSubtitle("[BREACH] 1F ocean glass floor shattered! Upwelling geyser erupting!", true)
                GlassType.GLASS_CEILING -> addSubtitle("[BREACH] Hex skylight shattered! Ocean pouring from above — seal with Stabilizer!", true)
                else -> addSubtitle("[BREACH] Outer hex tile shattered! Ocean pouring in — seal or close a Water Lock!", true)
            }
        } else {
            val sfx = if (isThick) SoundEffect.GLASS_SHATTER_THICK else SoundEffect.GLASS_SHATTER_THIN
            val occ = computeBulkheadOcclusion(playerPos.z, hitPos.z)
            audio.playSpatial(sfx, hitPos, 0.95f, occlusion = occ)
            addAcousticCue(hitPos, AcousticCueType.GLASS_STRESS, 0.72f)
            droneController.alertDronesNear(
                drones, hitPos, 14f, provokePassive = false,
                onDroneAlerted = { addAcousticCue(it, AcousticCueType.HOSTILE_PING, 0.82f) }
            )
            haptics.pulseGlassShatter()
            if (panel.type == GlassType.TUNNEL_DIVIDER) {
                addSubtitle("[ROUTE OPEN] Parallel glass tunnel divider shattered — cross freely!", false)
            }
            if (panel.zoneId == 0 && onboardingHintStep < 2) {
                onboardingHintStep = 2
                addSubtitle("[TIP] Glass shattered! Cross between parallel tunnels or advance to Mansion I.", false)
            }
        }
    }

    private fun updateWaterPhysics(dt: Float, playerZone: WaterZone): Int {
        var totalBreaches = 0
        activeWaterfalls.clear()

        // 0. Count active breaches per zone & update Emergency Bilge Pumps
        for (z in zones) {
            z.activeBreaches = panels.count { it.zoneId == z.zoneId && it.isBreaching }
            totalBreaches += z.activeBreaches
        }

        for (pump in bilgePumps) {
            val z = zones.firstOrNull { it.zoneId == pump.zoneId } ?: continue
            val grid = fluidGrids[pump.zoneId] ?: continue
            if (!pump.isDraining) {
                pump.isStrained = false
                continue
            }
            pump.isStrained = z.activeBreaches > 0
            pump.humTimer -= dt
            if (!pump.isStrained) {
                val waterLeft = grid.drainUniform(ratePerSec = 0.34f, sumpX = pump.sumpPos.x, sumpZ = pump.sumpPos.z, dt = dt)
                if (Random.nextFloat() < dt * 2.4f && waterLeft) {
                    spawnWaterRipple(pump.sumpPos.x, pump.sumpPos.z, strength = 0.55f, maxRadius = 2.6f)
                }
                if (pump.humTimer <= 0f) {
                    pump.humTimer = 0.82f
                    audio.playSpatial(SoundEffect.BILGE_PUMP_HUM, pump.sumpPos, 0.72f, 1.0f)
                }
                if (!waterLeft) {
                    pump.isDraining = false
                    pump.isStrained = false
                    audio.playSpatial(SoundEffect.PICKUP_CHIME, pump.consolePos, 0.75f, 1.08f)
                    addSubtitle("[BILGE PUMP] ${pump.label} drained dry.", false)
                }
            } else {
                // Active breach open: pump strains in amber and cuts inflow rate in half!
                if (pump.humTimer <= 0f) {
                    pump.humTimer = 1.02f
                    audio.playSpatial(SoundEffect.BILGE_PUMP_HUM, pump.sumpPos, 0.65f, 0.74f)
                }
            }
        }

        // 1. Cracked outer hex pressurized pinhole spray + Torricelli breach inflows (wall, ceiling & 1F floor geysers)
        for (p in panels) {
            if (!p.isPinholeLeaking) continue
            val grid = fluidGrids[p.zoneId] ?: continue
            val b = p.bounds
            val cr = p.cracks.firstOrNull()
            val leakPos = if (cr != null) {
                when (p.normalAxis) {
                    0 -> Vec3(b.centerX, b.minY + cr.v * b.sizeY, b.minZ + cr.u * b.sizeZ)
                    1 -> Vec3(b.minX + cr.u * b.sizeX, b.minY, b.minZ + cr.v * b.sizeZ)
                    else -> Vec3(b.minX + cr.u * b.sizeX, b.minY + cr.v * b.sizeY, b.centerZ)
                }
            } else {
                Vec3(b.centerX, b.centerY, b.centerZ)
            }
            if (Random.nextFloat() < dt * 11f) {
                val jetVel = p.inflowNormal * (3.6f + Random.nextFloat() * 1.8f) +
                    Vec3((Random.nextFloat() - 0.5f) * 0.45f, -0.35f + Random.nextFloat() * 0.5f, (Random.nextFloat() - 0.5f) * 0.45f)
                spawnSingleParticle(
                    pos = leakPos + p.inflowNormal * 0.08f,
                    vel = jetVel,
                    r = 0.74f, g = 0.96f, b = 1.0f, a = 0.80f,
                    size = 0.055f, life = 0.34f, gravity = 7.4f
                )
            }
            grid.injectPinholeTrickle(
                worldX = (leakPos.x + p.inflowNormal.x * 0.6f).coerceIn(grid.bounds.minX + 0.2f, grid.bounds.maxX - 0.2f),
                worldZ = (leakPos.z + p.inflowNormal.z * 0.6f).coerceIn(grid.bounds.minZ + 0.2f, grid.bounds.maxZ - 0.2f),
                amount = 0.008f * dt,
                pushX = p.inflowNormal.x * 0.35f * dt,
                pushZ = p.inflowNormal.z * 0.35f * dt
            )
            if (Random.nextFloat() < dt * 0.85f && leakPos.horizontalDistTo(playerPos) < 10.5f) {
                audio.playSpatial(SoundEffect.PINHOLE_LEAK_HISS, leakPos, 0.42f, 1.05f)
            }
        }

        var closestBreach: Vec3? = null
        var closestBreachDistSq = Float.MAX_VALUE

        for (z in zones) {
            val grid = fluidGrids[z.zoneId] ?: continue
            val upperGrid = upperFluidGrids[z.zoneId]
            val hasStrainedPump = bilgePumps.any { it.zoneId == z.zoneId && it.isDraining && it.isStrained }
            val strainFactor = if (hasStrainedPump) 0.50f else 1.0f
            val breachingPanels = panels.filter { it.zoneId == z.zoneId && it.isBreaching }
            val wallStreamById = HashMap<Int, ActiveWaterfall>()

            for (bp in breachingPanels) {
                // Count co-planar neighboring shattered outer hexes & compute wall-local merge pull direction!
                val bCenter = Vec3(bp.bounds.centerX, bp.bounds.centerY, bp.bounds.centerZ)
                var adjCount = 0
                var sumLocalX = 0f
                var sumLocalY = 0f
                for (other in breachingPanels) {
                    if (other.id == bp.id) continue
                    val oc = Vec3(other.bounds.centerX, other.bounds.centerY, other.bounds.centerZ)
                    val diff = oc - bCenter
                    if (diff.lengthSq() < 3.6f) {
                        adjCount++
                        if (other.normalAxis == bp.normalAxis && bp.inflowNormal.dot(other.inflowNormal) > 0.85f) {
                            // Project world neighbor delta onto wall-local X (+right under rotateY(yaw)) & Y (+up)
                            sumLocalX += diff.x * bp.inflowNormal.z - diff.z * bp.inflowNormal.x
                            sumLocalY += diff.y
                        }
                    }
                }
                val clusterBoost = (1f + adjCount * 0.20f).coerceAtMost(1.60f)
                val mergeLen = sqrt(sumLocalX * sumLocalX + sumLocalY * sumLocalY)
                val mergeDirX = if (mergeLen > 0.05f) sumLocalX / mergeLen else 0f
                val mergeDirY = if (mergeLen > 0.05f) sumLocalY / mergeLen else 0f
                val mergeStrength = if (mergeLen > 0.05f) (0.65f + adjCount * 0.18f).coerceAtMost(1.0f) else 0f

                // Route 2F outer wall breaches (and ceiling skylights over solid 2F glass floors) into the 2F upper deck!
                val targetGrid = if (upperGrid != null && bp.bounds.centerY >= upperGrid.floorY - 0.15f) {
                    val overCutout = bp.type == GlassType.GLASS_CEILING && z.upperFloorCutouts.any {
                        it.containsXZ(bp.bounds.centerX, bp.bounds.centerZ, 0.1f)
                    }
                    if (overCutout) grid else upperGrid
                } else {
                    grid
                }

                val wf = targetGrid.injectBreach(
                    panel = bp,
                    oceanSurfaceY = 14.5f,
                    alertLevel = alertLevel,
                    dt = dt,
                    pumpStrainFactor = strainFactor,
                    clusterBoost = clusterBoost,
                    mergeDirX = mergeDirX,
                    mergeDirY = mergeDirY,
                    mergeStrength = mergeStrength
                )
                activeWaterfalls += wf
                if (wf.mode == WaterFlowMode.WALL_HEX_STREAM) {
                    wallStreamById[bp.id] = wf
                }

                if (wf.mode == WaterFlowMode.WALL_HEX_STREAM || wf.mode == WaterFlowMode.CEILING_HEX_CASCADE) {
                    val dSq = (wf.origin - playerPos).lengthSq()
                    if (dSq < closestBreachDistSq) {
                        closestBreachDistSq = dSq
                        closestBreach = wf.origin
                    }
                }

                if (wf.mode == WaterFlowMode.FLOOR_UPWELLING_GEYSER) {
                    // Upwelling geyser fountain droplets & rising effervescent micro-bubbles
                    if (Random.nextFloat() < dt * 22f) {
                        val gPos = wf.origin + Vec3((Random.nextFloat() - 0.5f) * wf.width * 0.55f, 0.15f, (Random.nextFloat() - 0.5f) * wf.width * 0.55f)
                        val gVel = Vec3((Random.nextFloat() - 0.5f) * 1.9f, 3.2f + Random.nextFloat() * 2.4f, (Random.nextFloat() - 0.5f) * 1.9f)
                        spawnSingleParticle(gPos, gVel, 0.80f, 0.97f, 1.0f, 0.88f, 0.10f, 0.58f, 8.6f)
                    }
                    if (Random.nextFloat() < dt * 3.2f) {
                        spawnWaterRipple(wf.impactPos.x, wf.impactPos.z, strength = 1.05f, maxRadius = 4.4f)
                    }
                    // Short-circuit any drone caught right on top of a shattered 1F ocean floor geyser!
                    for (d in drones) {
                        if (d.isAlive && d.zoneId == z.zoneId && d.pos.horizontalDistTo(wf.origin) < 2.15f && d.pos.y < 1.2f) {
                            droneController.applyDamageToDrone(
                                drone = d, damage = 26f * dt * 2.5f, hitPoint = d.pos + Vec3(0f, 0.8f, 0f),
                                shotDir = Vec3(0f, 1f, 0f), isHeadshot = false, isMelee = false, isDebris = false,
                                zone = z, spawnSparks = ::spawnParticles, onDroneKilled = ::handleDroneKilled
                            )
                        }
                    }
                } else {
                    // 1. Exterior ocean suction bubbles & swirling foam streaks accelerating INWARD into the broken hex!
                    if (Random.nextFloat() < dt * 24f && abs(wf.origin.z - playerPos.z) < 34f) {
                        val extDist = 1.15f + Random.nextFloat() * 1.55f
                        val ang = Random.nextFloat() * 6.283f
                        val rad = 0.25f + extDist * 0.42f
                        val (tx, ty, tz) = if (wf.isCeiling) {
                            Triple(cos(ang) * rad, 0f, sin(ang) * rad)
                        } else if (abs(wf.inflowNormal.x) > 0.5f) {
                            Triple(0f, sin(ang) * rad, cos(ang) * rad)
                        } else {
                            Triple(cos(ang) * rad, sin(ang) * rad, 0f)
                        }
                        val extStart = wf.origin - wf.inflowNormal * extDist + Vec3(tx, ty, tz)
                        // Pull straight into the hex throat with subtle helical tangential swirl!
                        val toThroat = (wf.origin - extStart).normalized()
                        val pullSpeed = 4.2f + Random.nextFloat() * 2.8f
                        val swirlVel = Vec3(-tz * 0.75f, ty * 0.45f, tx * 0.75f)
                        val lifeSec = (extDist / pullSpeed).coerceIn(0.24f, 0.62f)
                        spawnSingleParticle(
                            pos = extStart,
                            vel = toThroat * pullSpeed + swirlVel,
                            r = 0.72f, g = 0.96f, b = 1.0f, a = 0.88f,
                            size = 0.085f + Random.nextFloat() * 0.045f,
                            life = lifeSec,
                            gravity = 0f
                        )
                    }

                    // 2. Interior rim spray & plunge-pool mist
                    if (Random.nextFloat() < dt * 22f) {
                        if (wf.submergedFraction > 0.58f) {
                            val bPos = wf.origin + wf.inflowNormal * (0.35f + Random.nextFloat() * 0.8f) +
                                Vec3((Random.nextFloat() - 0.5f) * wf.width * 0.6f, (Random.nextFloat() - 0.4f) * 0.6f, (Random.nextFloat() - 0.5f) * wf.width * 0.6f)
                            val bVel = wf.inflowNormal * 1.4f + Vec3((Random.nextFloat() - 0.5f) * 0.9f, 1.5f + Random.nextFloat() * 1.8f, (Random.nextFloat() - 0.5f) * 0.9f)
                            spawnSingleParticle(bPos, bVel, 0.78f, 0.97f, 1.0f, 0.84f, 0.085f, 0.62f, -1.6f)
                        } else {
                            val mistPos = wf.impactPos + Vec3((Random.nextFloat() - 0.5f) * wf.width * 0.75f, 0.08f, (Random.nextFloat() - 0.5f) * wf.width * 0.75f)
                            val mistVel = wf.inflowNormal * (1.4f + Random.nextFloat() * 2.0f) +
                                Vec3((Random.nextFloat() - 0.5f) * 2.3f, 1.9f + Random.nextFloat() * 2.3f, (Random.nextFloat() - 0.5f) * 2.3f)
                            spawnSingleParticle(mistPos, mistVel, 0.82f, 0.97f, 1.0f, 0.88f, 0.12f, 0.50f, 8.2f)
                        }
                    }
                    if (Random.nextFloat() < dt * 2.9f) {
                        spawnWaterRipple(wf.impactPos.x, wf.impactPos.z, strength = 0.84f * wf.clusterBoost, maxRadius = 4.0f)
                    }
                }
            }

            // Fuse co-planar adjacent shattered outer wall hexes into one wider unified rushing wall of water
            // starting just inside the broken frames so each hex rim stays razor-locked at the glass plane!
            if (wallStreamById.size >= 2) {
                for (i in breachingPanels.indices) {
                    val bp = breachingPanels[i]
                    val wfA = wallStreamById[bp.id] ?: continue
                    for (j in i + 1 until breachingPanels.size) {
                        val other = breachingPanels[j]
                        val wfB = wallStreamById[other.id] ?: continue
                        if (bp.normalAxis != other.normalAxis || bp.inflowNormal.dot(other.inflowNormal) <= 0.85f) continue
                        val diff = wfB.origin - wfA.origin
                        if (diff.lengthSq() > 2.25f) continue

                        val sepX = abs(diff.x * wfA.inflowNormal.z - diff.z * wfA.inflowNormal.x)
                        val sepY = abs(diff.y)
                        val bridgeW = ((wfA.apertureWidth + wfB.apertureWidth) * 0.42f + sepX * 0.56f)
                            .coerceAtMost((wfA.apertureWidth + wfB.apertureWidth) * 0.72f)
                        val bridgeH = ((wfA.apertureHeight + wfB.apertureHeight) * 0.42f + sepY * 0.50f)
                            .coerceAtMost((wfA.apertureHeight + wfB.apertureHeight) * 0.72f)
                        val midOrigin = (wfA.origin + wfB.origin) * 0.5f + wfA.inflowNormal * 0.16f
                        val midImpact = (wfA.impactPos + wfB.impactPos) * 0.5f

                        activeWaterfalls += ActiveWaterfall(
                            panelId = -1,
                            zoneId = z.zoneId,
                            origin = midOrigin,
                            inflowNormal = wfA.inflowNormal,
                            impactPos = midImpact,
                            width = max(bridgeW, bridgeH),
                            jetSpeed = (wfA.jetSpeed + wfB.jetSpeed) * 0.5f,
                            submergedFraction = min(wfA.submergedFraction, wfB.submergedFraction),
                            isCeiling = false,
                            mode = WaterFlowMode.WALL_HEX_BRIDGE,
                            clusterBoost = 1.0f,
                            apertureWidth = bridgeW,
                            apertureHeight = bridgeH
                        )
                    }
                }
            }
        }
        nearestActiveOuterBreach = closestBreach

        // 2. Watertight Bulkhead door animation & mass-conserving Ritter dam-break flood surges!
        for (bh in bulkheads) {
            val targetClose = if (bh.isClosed) 1f else 0f
            val slideStep = dt / 0.52f
            bh.closeProgress = when {
                bh.closeProgress < targetClose -> min(targetClose, bh.closeProgress + slideStep)
                bh.closeProgress > targetClose -> max(targetClose, bh.closeProgress - slideStep)
                else -> targetClose
            }
            if (bh.switchFlashTimer > 0f) bh.switchFlashTimer = (bh.switchFlashTimer - dt).coerceAtLeast(0f)

            val zA = zones.firstOrNull { it.zoneId == bh.zoneA } ?: continue
            val zB = zones.firstOrNull { it.zoneId == bh.zoneB } ?: continue
            val gA = fluidGrids[bh.zoneA] ?: continue
            val gB = fluidGrids[bh.zoneB] ?: continue

            val probeSouthZ = (bh.portalCenter.z + 0.72f).coerceIn(zA.bounds.minZ + 0.25f, zA.bounds.maxZ - 0.25f)
            val probeNorthZ = (bh.portalCenter.z - 0.72f).coerceIn(zB.bounds.minZ + 0.25f, zB.bounds.maxZ - 0.25f)
            val hA = (gA.waterHeightAt(bh.portalCenter.x, probeSouthZ) - zA.floorY).coerceAtLeast(0f)
            val hB = (gB.waterHeightAt(bh.portalCenter.x, probeNorthZ) - zB.floorY).coerceAtLeast(0f)
            bh.pressureDelta = hA - hB

            if (bh.isBlocking) {
                // Sealed watertight bulkhead holds floodwater cleanly on the flooded side!
                bh.surgeIntensity = (bh.surgeIntensity - dt * 2.6f).coerceAtLeast(0f)
                continue
            }

            val diff = abs(bh.pressureDelta)
            if (diff > 0.08f) {
                val fromSouthToNorth = bh.pressureDelta > 0f
                val dirZ = if (fromSouthToNorth) -1f else 1f
                val srcGrid = if (fromSouthToNorth) gA else gB
                val dstGrid = if (fromSouthToNorth) gB else gA
                val srcZ = if (fromSouthToNorth) probeSouthZ else probeNorthZ
                val dstZ = if (fromSouthToNorth) probeNorthZ else probeSouthZ

                val reqDepth = (diff * 0.78f * dt).coerceAtMost(0.30f)
                val removedDepth = srcGrid.extractSpillAt(bh.portalCenter.x, srcZ, reqDepth, 0f, dirZ * 1.45f)
                if (removedDepth > 0.0005f) {
                    val srcCellArea = srcGrid.cellSizeX * srcGrid.cellSizeZ
                    val dstCellArea = dstGrid.cellSizeX * dstGrid.cellSizeZ
                    val areaRatio = (srcCellArea / max(0.25f, dstCellArea)).coerceIn(0.45f, 2.2f)
                    val pushZ = dirZ * (2.3f + diff * 1.65f)
                    dstGrid.injectSpillAt(
                        worldX = bh.portalCenter.x,
                        worldZ = dstZ,
                        amount = removedDepth * areaRatio,
                        pushX = 0f,
                        pushZ = pushZ,
                        foamBoost = (0.28f + diff * 0.36f).coerceAtMost(0.95f)
                    )
                }

                if (diff > 0.15f) {
                    bh.surgeDirZ = dirZ
                    bh.surgeIntensity = (bh.surgeIntensity + dt * 4.0f).coerceAtMost(min(1.45f, diff * 1.25f))
                    val surgeOrigin = Vec3(bh.portalCenter.x, max(zA.floorY, zB.floorY) + 0.06f, bh.portalCenter.z)
                    val surgeImpact = Vec3(bh.portalCenter.x, max(zA.floorY, zB.floorY) + 0.06f, bh.portalCenter.z + dirZ * (1.8f + diff * 1.4f))
                    activeWaterfalls += ActiveWaterfall(
                        panelId = -1000 - bh.id,
                        zoneId = if (fromSouthToNorth) bh.zoneB else bh.zoneA,
                        origin = surgeOrigin,
                        inflowNormal = Vec3(0f, 0f, dirZ),
                        width = bh.portalWidth,
                        jetSpeed = 2.8f + diff * 2.2f,
                        impactPos = surgeImpact,
                        isCeiling = false,
                        submergedFraction = (min(hA, hB) / max(0.3f, max(hA, hB))).coerceIn(0f, 0.85f),
                        mode = WaterFlowMode.DOORWAY_FLOOD_SURGE
                    )
                    if (Random.nextFloat() < dt * 14f) {
                        val spPos = surgeOrigin + Vec3((Random.nextFloat() - 0.5f) * bh.portalWidth * 0.7f, 0.35f, dirZ * Random.nextFloat() * 1.4f)
                        val spVel = Vec3((Random.nextFloat() - 0.5f) * 1.6f, 1.4f + Random.nextFloat() * 1.6f, dirZ * (3.2f + diff * 1.8f))
                        spawnSingleParticle(spPos, spVel, 0.82f, 0.97f, 1.0f, 0.88f, 0.11f, 0.45f, 8.2f)
                    }
                    if (Random.nextFloat() < dt * 3.0f) {
                        spawnWaterRipple(surgeImpact.x, surgeImpact.z, strength = 1.15f, maxRadius = 4.6f)
                    }
                    // Tactical payoff: rushing bulkhead flood surge knocks back & short-circuits nearby drones!
                    val dstZone = if (fromSouthToNorth) zB else zA
                    for (d in drones) {
                        if (!d.isAlive || d.pos.y > 1.2f) continue
                        val dz = (d.pos.z - bh.portalCenter.z) * dirZ
                        if (dz in -0.5f..4.6f && abs(d.pos.x - bh.portalCenter.x) < bh.portalWidth * 0.78f) {
                            d.vel = d.vel + Vec3(0f, 0f, dirZ * (4.5f + diff * 2.5f) * dt)
                            droneController.applyDamageToDrone(
                                drone = d, damage = (22f + diff * 18f) * dt * 2.2f,
                                hitPoint = d.pos + Vec3(0f, 0.85f, 0f),
                                shotDir = Vec3(0f, 0f, dirZ), isHeadshot = false, isMelee = false, isDebris = false,
                                zone = dstZone, spawnSparks = ::spawnParticles, onDroneKilled = ::handleDroneKilled
                            )
                        }
                    }
                }
            } else {
                bh.surgeIntensity = (bh.surgeIntensity - dt * 2.2f).coerceAtLeast(0f)
            }
        }

        // 3. Step 1F & 2F bathymetric shallow-water grids, route 2F-to-1F stair/cutout cascades & spawn obstacle impact splashes!
        for (z in zones) {
            val grid = fluidGrids[z.zoneId] ?: continue
            val upperGrid = upperFluidGrids[z.zoneId]

            if (upperGrid != null) {
                upperGrid.step(dt)
                emitObstacleSplashMist(upperGrid, dt)

                if (upperGrid.lastDrainEvents.isNotEmpty()) {
                    val zoneStairs = stairCascades.filter { it.zoneId == z.zoneId && it.endY >= upperGrid.floorY - 0.35f }
                    val stairFlowVol = FloatArray(zoneStairs.size)
                    var cutoutVolSum = 0f
                    var cutoutSumX = 0f
                    var cutoutSumZ = 0f

                    for (ev in upperGrid.lastDrainEvents) {
                        var matchedStairIdx = -1
                        for (si in zoneStairs.indices) {
                            val st = zoneStairs[si]
                            if (ev.x in (st.xMin - 0.65f)..(st.xMax + 0.65f) && ev.z in (st.zTop - 0.75f)..(st.zBottom + 0.75f)) {
                                matchedStairIdx = si
                                break
                            }
                        }
                        if (matchedStairIdx >= 0) {
                            stairFlowVol[matchedStairIdx] += ev.volume
                            val st = zoneStairs[matchedStairIdx]
                            // Feed water down the staircase onto the lower steps & 1F foyer!
                            val landZ = st.zBottom + 0.65f
                            grid.injectSpillAt(ev.x, landZ, ev.volume * 1.12f, ev.vx * 0.4f, 2.4f, foamBoost = 0.42f)
                        } else {
                            // Atrium overlook or shattered 2F floor glass opening -> pours directly onto 1F below!
                            grid.injectSpillAt(ev.x, ev.z, ev.volume * 1.15f, ev.vx * 0.5f, ev.vz * 0.5f, foamBoost = 0.45f)
                            cutoutVolSum += ev.volume
                            cutoutSumX += ev.x * ev.volume
                            cutoutSumZ += ev.z * ev.volume
                        }
                    }

                    // Emit multi-step tumbling 3D waterfalls down every staircase carrying 2F runoff!
                    for (si in zoneStairs.indices) {
                        val vol = stairFlowVol[si]
                        if (vol < 0.002f) continue
                        val st = zoneStairs[si]
                        val stairMidX = (st.xMin + st.xMax) * 0.5f
                        val stairW = (st.xMax - st.xMin) * 0.86f
                        val tiers = 3
                        for (t in 0 until tiers) {
                            val f0 = t.toFloat() / tiers
                            val f1 = (t + 1).toFloat() / tiers
                            val origZ = st.zTop + (st.zBottom - st.zTop) * f0
                            val impZ = st.zTop + (st.zBottom - st.zTop) * f1
                            val origY = st.endY + (st.startY - st.endY) * f0
                            val impY = max(st.endY + (st.startY - st.endY) * f1, grid.waterHeightAt(stairMidX, impZ))
                            activeWaterfalls += ActiveWaterfall(
                                panelId = -2000 - z.zoneId * 16 - si * 4 - t,
                                zoneId = z.zoneId,
                                origin = Vec3(stairMidX, origY, origZ),
                                inflowNormal = Vec3(0f, 0f, 1f),
                                width = stairW,
                                jetSpeed = (2.6f + vol * 18f).coerceIn(2.6f, 6.2f),
                                impactPos = Vec3(stairMidX, impY, impZ),
                                isCeiling = false,
                                submergedFraction = 0f,
                                mode = WaterFlowMode.STAIR_CASCADE,
                                apertureWidth = stairW,
                                apertureHeight = 0.34f
                            )
                        }
                        if (Random.nextFloat() < dt * 16f) {
                            val spF = Random.nextFloat()
                            val spPos = Vec3(
                                stairMidX + (Random.nextFloat() - 0.5f) * stairW,
                                st.endY + (st.startY - st.endY) * spF + 0.12f,
                                st.zTop + (st.zBottom - st.zTop) * spF
                            )
                            val spVel = Vec3((Random.nextFloat() - 0.5f) * 1.1f, 0.9f + Random.nextFloat() * 1.1f, 2.2f + Random.nextFloat() * 1.6f)
                            spawnSingleParticle(spPos, spVel, 0.82f, 0.97f, 1.0f, 0.85f, 0.09f, 0.45f, 8.6f)
                        }
                        if (Random.nextFloat() < dt * 3.0f) {
                            spawnWaterRipple(stairMidX, st.zBottom + 0.45f, strength = 0.95f, maxRadius = 3.8f)
                        }
                    }

                    // Emit vertical waterfall curtain through atrium overlook / shattered 2F floor tiles!
                    if (cutoutVolSum > 0.003f) {
                        val cx = cutoutSumX / cutoutVolSum
                        val cz = cutoutSumZ / cutoutVolSum
                        val landY = max(grid.floorY, grid.waterHeightAt(cx, cz))
                        val w = (0.95f + cutoutVolSum * 12f).coerceIn(0.95f, 2.4f)
                        activeWaterfalls += ActiveWaterfall(
                            panelId = -3000 - z.zoneId,
                            zoneId = z.zoneId,
                            origin = Vec3(cx, upperGrid.floorY, cz),
                            inflowNormal = Vec3(0f, -1f, 0f),
                            width = w,
                            jetSpeed = (3.4f + cutoutVolSum * 20f).coerceIn(3.4f, 6.8f),
                            impactPos = Vec3(cx, landY, cz),
                            isCeiling = true,
                            submergedFraction = 0f,
                            mode = WaterFlowMode.CEILING_HEX_CASCADE,
                            apertureWidth = w,
                            apertureHeight = w
                        )
                        if (Random.nextFloat() < dt * 2.8f) {
                            spawnWaterRipple(cx, cz, strength = 0.90f, maxRadius = 3.8f)
                        }
                    }
                }
            }

            grid.step(dt)
            emitObstacleSplashMist(grid, dt)
            z.waterLevel = grid.maxWaterLevel
        }

        // 4. Expire finished interactive ripple rings
        for (r in waterRipples) {
            if (r.active && (worldTime - r.startTime) > 3.6f) {
                r.active = false
            }
        }

        // 5. Exact local-cell player submersion, smooth underwater filter blend, plunge/surface & rebreather exhales
        val eye = getEyePosition()
        val localEyeWaterY = waterHeightAt(eye.x, eye.y, eye.z, playerZone)
        val submersionBlend = ((localEyeWaterY - (eye.y - 0.34f)) / 0.38f).coerceIn(0f, 1f)
        val submerged = localEyeWaterY > eye.y - 0.04f
        audio.waterSubmerged = submerged
        audio.submersionBlend = submersionBlend

        if (submerged && !wasSubmerged) {
            audio.play2D(SoundEffect.WATER_PLUNGE, 0.92f)
            rebreatherTimer = 1.15f
        } else if (!submerged && wasSubmerged) {
            audio.play2D(SoundEffect.WATER_SURFACE, 0.88f)
            visorWetness = 1.0f
        }
        wasSubmerged = submerged

        if (submerged) {
            oxygen = (oxygen - dt).coerceAtLeast(0f)
            rebreatherTimer -= dt
            if (rebreatherTimer <= 0f) {
                val lowO2 = oxygen < maxOxygen * 0.45f
                rebreatherTimer = if (lowO2) 1.55f else 2.45f
                audio.play2D(SoundEffect.REBREATHER_BUBBLE, if (lowO2) 0.78f else 0.58f)
                val look = getLookDirection()
                val exhaleOrigin = eye + look * 0.42f + Vec3(0f, -0.18f, 0f)
                repeat(4) {
                    spawnSingleParticle(
                        pos = exhaleOrigin + Vec3((Random.nextFloat() - 0.5f) * 0.16f, 0f, (Random.nextFloat() - 0.5f) * 0.16f),
                        vel = Vec3((Random.nextFloat() - 0.5f) * 0.35f, 0.95f + Random.nextFloat() * 0.85f, (Random.nextFloat() - 0.5f) * 0.35f),
                        r = 0.82f, g = 0.97f, b = 1.0f, a = 0.78f,
                        size = 0.036f + Random.nextFloat() * 0.025f, life = 0.72f, gravity = -1.6f
                    )
                }
            }
            if (oxygen <= 0f) {
                triggerFailure(FailureReason.DROWNED)
            }
        } else {
            oxygen = (oxygen + dt * 3.6f).coerceAtMost(maxOxygen)
        }

        return totalBreaches
    }

    private fun emitObstacleSplashMist(grid: WaterFluidGrid, dt: Float) {
        for (sp in grid.lastObstacleSplashes) {
            if (Random.nextFloat() < dt * 32f && abs(sp.z - playerPos.z) < 32f) {
                spawnSingleParticle(
                    pos = Vec3(sp.x, sp.y + 0.08f, sp.z),
                    vel = Vec3(sp.vx + (Random.nextFloat() - 0.5f) * 1.1f, 1.0f + Random.nextFloat() * 1.3f, sp.vz + (Random.nextFloat() - 0.5f) * 1.1f),
                    r = 0.84f, g = 0.97f, b = 1.0f, a = 0.78f,
                    size = 0.075f, life = 0.36f, gravity = 8.4f
                )
            }
        }
    }

    /** Injects dynamic trailing wakes and low-hover thruster downwash ripples for every active drone. */
    private fun updateDroneWakes(dt: Float) {
        droneWakeTimer -= dt
        val emitRipples = droneWakeTimer <= 0f
        if (emitRipples) droneWakeTimer = 0.30f

        for (d in drones) {
            val prev = dronePrevPos[d.id]
            dronePrevPos[d.id] = d.pos
            if (!d.isAlive || prev == null) continue
            val grid = activeGridForElevation(d.zoneId, d.pos.y) ?: continue
            if (!grid.hasWater) continue
            val waterY = grid.waterHeightAt(d.pos.x, d.pos.z)
            if (waterY < grid.floorY + 0.03f) continue

            val heightAboveWater = d.pos.y - waterY
            val moveVx = (d.pos.x - prev.x) / dt
            val moveVz = (d.pos.z - prev.z) / dt
            val speed = sqrt(moveVx * moveVx + moveVz * moveVz)

            if (heightAboveWater <= 0.15f && speed > 0.25f) {
                // Wading drone leaves a strong V-shaped Kelvin wake + splash ripples!
                grid.injectWake(d.pos.x, d.pos.z, moveVx, moveVz, strength = 1.15f, dt = dt)
                if (emitRipples && abs(d.pos.z - playerPos.z) < 36f) {
                    spawnWaterRipple(d.pos.x, d.pos.z, strength = 0.65f, maxRadius = 3.0f, elevationY = d.pos.y)
                }
            } else if (heightAboveWater in 0.15f..1.45f) {
                // Low-hovering drone kicks up circular downwash ripples & spray mist beneath its chassis!
                val downwash = (1f - (heightAboveWater / 1.45f)).coerceIn(0.15f, 1.0f)
                grid.disturbAt(d.pos.x, d.pos.z, foamBoost = 0.10f * downwash * dt * 8f, radialImpulse = 0.45f * downwash)
                if (speed > 0.35f) {
                    grid.injectWake(d.pos.x, d.pos.z, moveVx, moveVz, strength = 0.55f * downwash, dt = dt)
                }
                if (emitRipples && abs(d.pos.z - playerPos.z) < 34f) {
                    spawnWaterRipple(d.pos.x, d.pos.z, strength = 0.42f * downwash, maxRadius = 2.4f, elevationY = d.pos.y)
                }
            }
        }
    }

    /**
     * Simulates Archimedes buoyancy, wave-slope pitch/roll tilt, hydrodynamic current drift,
     * and wall/furniture/bulkhead collision for lightweight residential props (pillows, throws,
     * accent chairs, ceramic vases, bath caddies & tabletop decor).
     */
    private fun updateBuoyantProps(dt: Float) {
        for (bp in buoyantProps) {
            val z = zones.firstOrNull { it.zoneId == bp.zoneId } ?: continue
            val grid = activeGridForElevation(bp.zoneId, bp.pos.y) ?: continue
            if (!bp.detached && !grid.hasWater) continue

            val waterY = waterHeightAt(bp.pos.x, bp.pos.y, bp.pos.z, z)
            val restBottomY = bp.restPos.y - bp.baseYOffset

            if (!bp.detached) {
                if (waterY > restBottomY + 0.045f) {
                    bp.detached = true
                } else {
                    continue
                }
            }

            val floorY = floorHeightAt(bp.pos.x, bp.pos.z, bp.pos.y + 0.35f)
            val waterDepthHere = waterY - floorY
            val isFloating = waterDepthHere > 0.055f && waterY > (bp.pos.y - bp.baseYOffset) - 0.14f

            if (isFloating) {
                val bob = sin(worldTime * 2.5f + bp.restPos.x * 1.7f + bp.restPos.z * 1.3f) * 0.024f
                val targetY = max(floorY + bp.baseYOffset, waterY - bp.draft + bp.baseYOffset + bob)
                val vySpring = (targetY - bp.pos.y) * 7.5f
                val newVy = bp.vel.y * (1f - dt * 5.2f).coerceIn(0.4f, 0.98f) + vySpring * dt

                // Sample live curving current from the bathymetric shallow-water grid!
                val (curX, curZ) = grid.flowVelocityAt(bp.pos.x, bp.pos.z)
                val driftGain = (dt * 2.8f).coerceAtMost(0.45f)
                var vx = bp.vel.x + (curX * 0.84f - bp.vel.x) * driftGain
                var vz = bp.vel.z + (curZ * 0.84f - bp.vel.z) * driftGain

                var nx = (bp.pos.x + vx * dt).coerceIn(z.bounds.minX + bp.radius + 0.25f, z.bounds.maxX - bp.radius - 0.25f)
                var nz = (bp.pos.z + vz * dt).coerceIn(z.bounds.minZ + bp.radius + 0.25f, z.bounds.maxZ - bp.radius - 0.25f)

                // Bounce cleanly off walls, heavy couches/tables taller than water, intact glass walls & closed bulkheads!
                if (grid.isSolidAtElevation(nx, bp.pos.z, waterY) || hitsVerticalBarrier(nx, bp.pos.y, bp.pos.z, bp.radius, z.zoneId)) {
                    nx = bp.pos.x
                    vx *= -0.35f
                }
                if (grid.isSolidAtElevation(nx, nz, waterY) || hitsVerticalBarrier(nx, bp.pos.y, nz, bp.radius, z.zoneId)) {
                    nz = bp.pos.z
                    vz *= -0.35f
                }

                bp.pos = Vec3(nx, (bp.pos.y + newVy * dt).coerceAtLeast(floorY + bp.baseYOffset), nz)
                bp.vel = Vec3(vx, newVy, vz)

                // Tilt smoothly along local surface wave slope + gentle current-induced yaw drift!
                val hPx = waterHeightAt(nx + 0.35f, bp.pos.y, nz, z)
                val hNx = waterHeightAt(nx - 0.35f, bp.pos.y, nz, z)
                val hPz = waterHeightAt(nx, bp.pos.y, nz + 0.35f, z)
                val hNz = waterHeightAt(nx, bp.pos.y, nz - 0.35f, z)
                val slopeX = ((hPx - hNx) * 26f).coerceIn(-16f, 16f)
                val slopeZ = ((hPz - hNz) * 26f).coerceIn(-16f, 16f)
                val wobbleX = sin(worldTime * 2.1f + bp.restPos.z) * 4.5f
                val wobbleZ = cos(worldTime * 1.9f + bp.restPos.x) * 4.5f
                bp.rotXDeg += ((bp.restRotXDeg + slopeZ + wobbleX) - bp.rotXDeg) * (dt * 4.5f).coerceAtMost(0.5f)
                bp.rotZDeg += ((-slopeX + wobbleZ) - bp.rotZDeg) * (dt * 4.5f).coerceAtMost(0.5f)
                bp.rotYDeg += (curX * 14f - curZ * 10f) * dt

                bp.rippleCooldown -= dt
                val speed = sqrt(vx * vx + vz * vz)
                if (bp.rippleCooldown <= 0f && speed > 0.30f) {
                    bp.rippleCooldown = 0.55f
                    grid.disturbAt(nx, nz, foamBoost = 0.14f, radialImpulse = 0.22f)
                }
            } else {
                // Bilge pump drained room: settle gently onto floor/furniture surface
                val restFloorY = floorY + bp.baseYOffset
                val nextY = max(restFloorY, bp.pos.y - 2.4f * dt)
                bp.pos = Vec3(bp.pos.x, nextY, bp.pos.z)
                bp.vel = bp.vel * (1f - dt * 5f).coerceIn(0.4f, 0.95f)
                bp.rotXDeg += (bp.restRotXDeg - bp.rotXDeg) * (dt * 3.5f).coerceAtMost(0.4f)
                bp.rotZDeg *= (1f - dt * 3.5f).coerceIn(0.5f, 0.96f)
            }
        }
    }

    private fun hitsVerticalBarrier(x: Float, y: Float, z: Float, radius: Float, zoneId: Int): Boolean {
        for (p in panels) {
            if (p.zoneId != zoneId || !p.isSolid || p.type == GlassType.FLOOR_BRIDGE || p.type == GlassType.GLASS_CEILING) continue
            if (y + 0.35f < p.bounds.minY || y - 0.35f > p.bounds.maxY) continue
            if (p.bounds.containsXZ(x, z, radius)) return true
        }
        for (bh in bulkheads) {
            if (!bh.isBlocking) continue
            if (y < bh.bounds.maxY && bh.bounds.containsXZ(x, z, radius)) return true
        }
        return false
    }

    private fun updateShardsAndEffects(dt: Float) {
        for (s in shards) {
            if (!s.active) continue
            s.life -= dt
            if (s.life <= 0f) {
                s.active = false
                continue
            }
            val z = zones.firstOrNull { it.zoneId == s.zoneId }
            val waterY = if (z != null) waterHeightAt(s.pos.x, s.pos.z, z) else -1f
            val wasInWater = s.pos.y < waterY
            val floorY = floorHeightAt(s.pos.x, s.pos.z, s.pos.y + 0.3f)

            var vx = s.vel.x
            var vy = s.vel.y - (if (wasInWater) 3.4f else 12.8f) * dt
            var vz = s.vel.z

            if (wasInWater && z != null) {
                vx *= (1f - dt * 2.4f)
                vz *= (1f - dt * 2.4f)
                val (curX, curZ) = fluidGrids[z.zoneId]?.flowVelocityAt(s.pos.x, s.pos.z) ?: (0f to 0f)
                vx += curX * 2.2f * dt
                vz += curZ * 2.2f * dt
            }

            var nx = s.pos.x + vx * dt
            var ny = s.pos.y + vy * dt
            var nz = s.pos.z + vz * dt

            // Detect air-to-water entry splash for falling glass shards!
            if (!wasInWater && ny < waterY && z != null && waterY > floorY + 0.05f) {
                spawnWaterRipple(nx, nz, strength = if (s.isThick) 0.72f else 0.42f, maxRadius = 2.6f)
                spawnParticles(Vec3(nx, waterY + 0.03f, nz), 0.78f, 0.96f, 0.99f, 3)
                vy *= 0.42f
            }

            if (ny <= floorY + 0.05f) {
                ny = floorY + 0.05f
                if (abs(vy) > 1.2f) {
                    vy = -vy * 0.32f
                    vx *= 0.65f
                    vz *= 0.65f
                } else {
                    vy = 0f
                    vx *= (1f - dt * 6f)
                    vz *= (1f - dt * 6f)
                    s.rotSpeedX *= 0.8f
                    s.rotSpeedY *= 0.8f
                    s.rotSpeedZ *= 0.8f
                }
            }
            s.pos = Vec3(nx, ny, nz)
            s.vel = Vec3(vx, vy, vz)
            s.rotX += s.rotSpeedX * dt
            s.rotY += s.rotSpeedY * dt
            s.rotZ += s.rotSpeedZ * dt
        }

        for (p in particles) {
            if (!p.active) continue
            p.life -= dt
            if (p.life <= 0f) {
                p.active = false
                continue
            }
            p.vel = Vec3(p.vel.x, p.vel.y - p.gravity * dt, p.vel.z)
            p.pos = p.pos + p.vel * dt
        }

        for (t in tracers) {
            if (!t.active) continue
            t.life -= dt
            if (t.life <= 0f) t.active = false
        }
    }

    /** Advances exterior schools of tropical reef fish and gliding overhead manta rays with smooth banking & startle scatter. */
    private fun updateMarineLife(dt: Float) {
        val t = worldTime
        for (c in marineCreatures) {
            val angle = t * c.orbitSpeed + c.phase
            val cosA = cos(angle)
            val sinA = sin(angle)
            val baseX = c.orbitCenter.x + cosA * c.orbitRadiusX
            val baseZ = c.orbitCenter.z + sinA * c.orbitRadiusZ
            val baseY = c.orbitCenter.y + sin(angle * 1.65f + c.phase) * c.verticalAmp

            // Orbit tangent velocity
            val tvx = -sinA * c.orbitRadiusX * c.orbitSpeed
            val tvz = cosA * c.orbitRadiusZ * c.orbitSpeed
            val tvy = cos(angle * 1.65f + c.phase) * c.verticalAmp * c.orbitSpeed * 1.65f

            // Decay startled darting scatter velocity & spring back to reef school
            val damp = (1f - dt * 1.85f).coerceIn(0.6f, 0.99f)
            c.scatterVel = c.scatterVel * damp
            c.scatterOffset = (c.scatterOffset + c.scatterVel * dt) * (1f - dt * 0.65f).coerceIn(0.75f, 0.995f)

            val prevPos = c.pos
            val newPos = Vec3(baseX, baseY, baseZ) + c.scatterOffset
            c.pos = newPos

            val vx = tvx + c.scatterVel.x
            val vy = tvy + c.scatterVel.y
            val vz = tvz + c.scatterVel.z
            val hSpeed = sqrt(vx * vx + vz * vz).coerceAtLeast(0.05f)
            c.yaw = (atan2(vx, vz) * 180.0 / PI).toFloat()
            c.pitch = (-atan2(vy, hSpeed) * 180.0 / PI).toFloat().coerceIn(-28f, 28f)
            c.bankRoll = when (c.species) {
                MarineSpecies.MANTA_RAY -> (sin(angle) * 14f).coerceIn(-18f, 18f)
                MarineSpecies.SEA_TURTLE -> (sin(angle) * 9f).coerceIn(-12f, 12f)
                else -> {
                    val scatterSpd = c.scatterVel.length()
                    (sin(angle * 2f) * 8f + scatterSpd * 3f).coerceIn(-22f, 22f)
                }
            }
            c.swimPhase += dt * when (c.species) {
                MarineSpecies.MANTA_RAY -> 1.0f
                MarineSpecies.SEA_TURTLE -> 1.0f + c.scatterVel.length() * 0.24f
                else -> 1.0f + c.scatterVel.length() * 0.45f
            }
            @Suppress("UNUSED_VARIABLE")
            val _moved = prevPos
        }
    }

    /** Startles nearby exterior reef fish schools so they dart rapidly outward when a window shatters! */
    private fun scareMarineLifeNear(origin: Vec3, radius: Float) {
        val rSq = radius * radius
        for (c in marineCreatures) {
            val delta = c.pos - origin
            val dSq = delta.lengthSq()
            if (dSq < rSq && dSq > 0.01f) {
                val away = delta.normalized()
                val burst = when (c.species) {
                    MarineSpecies.MANTA_RAY -> 2.2f
                    MarineSpecies.SEA_TURTLE -> 2.6f
                    else -> 5.8f
                }
                c.scatterVel = c.scatterVel + Vec3(
                    away.x * burst + (Random.nextFloat() - 0.5f) * 1.4f,
                    (Random.nextFloat() - 0.25f) * 1.8f,
                    away.z * burst + (Random.nextFloat() - 0.5f) * 1.4f
                )
            }
        }
    }

    private fun updateProgressionAndAmbience(dt: Float, zone: WaterZone, totalBreaches: Int, combatThreat: Float) {
        // Checkpoints upon entering each two-story Glass Mansion
        if (zone.zoneId == 1 && checkpoint.index < 1) {
            checkpoint = CheckpointId.MANSION_I
            zoneBannerText = "MANSION I — COASTAL RESIDENCE"
            zoneBannerAlpha = 1.2f
            addSubtitle("[CHECKPOINT] Mansion I reached. Explore 1F kitchen & living rooms or climb to 2F suites.", false)
        } else if (zone.zoneId == 3 && checkpoint.index < 2) {
            checkpoint = CheckpointId.MANSION_II
            zoneBannerText = "MANSION II — SUNKEN GALLERY VILLA"
            zoneBannerAlpha = 1.2f
            addSubtitle("[CHECKPOINT] Mansion II reached. Clear 1F & 2F security units.", false)
        } else if (zone.zoneId == 5 && checkpoint.index < 3) {
            checkpoint = CheckpointId.MANSION_III
            zoneBannerText = "MANSION III — SOVEREIGN SANCTUARY"
            zoneBannerAlpha = 1.2f
            addSubtitle("[CHECKPOINT] Final Two-Story Sanctuary. Reach the 2F Private Medical Vault.", false)
        }

        // Mansion clears trigger upgrade choice!
        if (!mansion1Cleared && drones.filter { it.zoneId == 1 }.all { !it.isAlive }) {
            mansion1Cleared = true
            offerUpgrade("Mansion I cleared! Choose a permanent rig upgrade.")
        }
        if (!mansion2Cleared && drones.filter { it.zoneId == 3 }.all { !it.isAlive }) {
            mansion2Cleared = true
            // Unlock Early Extraction Pod!
            interactables.firstOrNull { it.type == InteractType.EARLY_EXTRACT }?.let {
                it.unlocked = true
            }
            offerUpgrade("Mansion II cleared! Early Extraction Pod unlocked — or advance to Mansion III.")
        }
        if (!mansion3Cleared && drones.filter { it.zoneId == 5 }.all { !it.isAlive }) {
            mansion3Cleared = true
            addSubtitle("[SANCTUARY CLEAR] Climb the glass stairs to the 2F Medical Vault to extract.", false)
        }

        // Dynamic underwater acoustics & adaptive score parameters
        audio.combatIntensity = combatThreat
        audio.breachIntensity = (totalBreaches * 0.45f).coerceIn(0f, 1f)
        audio.zoneHarmonyIndex = zone.zoneId
        audio.oxygenUrgency = if (oxygen < maxOxygen * 0.55f) {
            (1f - oxygen / (maxOxygen * 0.55f)).coerceIn(0f, 1f)
        } else 0f

        // Architectural Schroeder reverb adapts between tight glass tunnels & cavernous 2-story atriums
        val isTunnelZone = zone.zoneId == 0 || zone.zoneId == 2 || zone.zoneId == 4
        audio.reverbRoomSize = when {
            isTunnelZone -> 0.30f
            playerPos.y > 2.4f -> 0.86f
            else -> 0.70f
        }

        // Continuous 3D stereo-panned + bulkhead-occluded breach waterfall roar
        var strongestRoarGain = 0f
        var strongestRoarPan = 0f
        var strongestRoarOcc = 0f
        var strongestWfOrigin: Vec3? = null
        val rightX = cos(playerYaw)
        val rightZ = sin(playerYaw)
        for (wf in activeWaterfalls) {
            val dx = wf.origin.x - playerPos.x
            val dy = wf.origin.y - (playerPos.y + 1.2f)
            val dz = wf.origin.z - playerPos.z
            val dist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.5f)
            val occ = computeBulkheadOcclusion(playerPos.z, wf.origin.z)
            val rawGain = (1f / (1f + dist * 0.14f)).coerceIn(0f, 1f) * (1f - occ * 0.55f)
            if (rawGain > strongestRoarGain) {
                strongestRoarGain = rawGain
                strongestRoarPan = ((dx * rightX + dz * rightZ) / dist).coerceIn(-1f, 1f)
                strongestRoarOcc = occ
                strongestWfOrigin = wf.origin
            }
        }
        audio.breachRoarGain = strongestRoarGain
        audio.breachRoarPan = strongestRoarPan
        audio.breachRoarOcclusion = strongestRoarOcc

        breachCueTimer -= dt
        if (strongestWfOrigin != null && strongestRoarGain > 0.22f && breachCueTimer <= 0f) {
            breachCueTimer = 1.65f
            addAcousticCue(strongestWfOrigin, AcousticCueType.BREACH_TORRENT, (0.45f + strongestRoarGain * 0.45f).coerceAtMost(0.88f))
        }

        // Proximity to outer ocean glass viewing walls drives the deep subterranean ocean swell bed
        var minOuterDist = 12f
        for (p in panels) {
            if (p.zoneId == zone.zoneId && p.type == GlassType.OUTER_VIEWING_WALL) {
                val dx = p.bounds.centerX - playerPos.x
                val dz = p.bounds.centerZ - playerPos.z
                val d = sqrt(dx * dx + dz * dz)
                if (d < minOuterDist) minOuterDist = d
            }
        }
        audio.oceanProximity = (1f - minOuterDist / 10.5f).coerceIn(0.20f, 1f)

        // Pressurized cracked-glass stress groans & micro-mist puffs on damaged outer ocean glass!
        stressGroanTimer -= dt
        if (stressGroanTimer <= 0f) {
            stressGroanTimer = 3.2f + Random.nextFloat() * 3.4f
            val stressed = panels.firstOrNull { p ->
                p.leaksWaterOnShatter &&
                    p.state != GlassState.INTACT &&
                    p.state != GlassState.SHATTERED &&
                    abs(p.bounds.centerZ - playerPos.z) < 20f
            }
            if (stressed != null) {
                val pos = Vec3(stressed.bounds.centerX, stressed.bounds.centerY, stressed.bounds.centerZ)
                val occ = computeBulkheadOcclusion(playerPos.z, pos.z)
                audio.playSpatial(SoundEffect.GLASS_STRESS_GROAN, pos, 0.82f, occlusion = occ)
                addAcousticCue(pos, AcousticCueType.GLASS_STRESS, 0.84f)
                // Pressurized mist puff venting from the hairline crack!
                repeat(5) {
                    spawnSingleParticle(
                        pos = pos + stressed.inflowNormal * 0.14f,
                        vel = stressed.inflowNormal * (1.4f + Random.nextFloat() * 1.4f) +
                            Vec3((Random.nextFloat() - 0.5f) * 0.7f, (Random.nextFloat() - 0.3f) * 0.8f, (Random.nextFloat() - 0.5f) * 0.7f),
                        r = 0.84f, g = 0.97f, b = 1.0f, a = 0.75f,
                        size = 0.07f + Random.nextFloat() * 0.04f, life = 0.45f, gravity = 1.6f
                    )
                }
            }
        }

        // Low-health heartbeat
        if (health <= 38f) {
            heartbeatTimer -= dt
            if (heartbeatTimer <= 0f) {
                heartbeatTimer = (0.55f + (health / 38f) * 0.45f).coerceIn(0.55f, 1.0f)
                audio.play2D(SoundEffect.HEARTBEAT, 0.85f)
            }
        }

        // Ambient structural creaks under deep subterranean water pressure
        creakTimer -= dt
        if (creakTimer <= 0f) {
            creakTimer = 7.5f + Random.nextFloat() * 7.5f
            val creakPos = playerPos + Vec3((Random.nextFloat() - 0.5f) * 14f, 2f, (Random.nextFloat() - 0.5f) * 14f)
            audio.playSpatial(SoundEffect.STRUCTURAL_CREAK, creakPos, 0.48f + totalBreaches * 0.15f)
        }
    }

    /** Returns acoustic occlusion (0 = open path, 0.78 = sealed watertight bulkhead door between listener and source). */
    private fun computeBulkheadOcclusion(listenerZ: Float, sourceZ: Float): Float {
        val lo = min(listenerZ, sourceZ)
        val hi = max(listenerZ, sourceZ)
        for (bh in bulkheads) {
            if (bh.isBlocking && bh.portalCenter.z > lo && bh.portalCenter.z < hi) {
                return 0.78f
            }
        }
        return 0f
    }

    /** Adds or refreshes a sleek radial acoustic sonar cue relative to the player's current facing yaw. */
    private fun addAcousticCue(sourcePos: Vec3, type: AcousticCueType, initialAlpha: Float) {
        val dx = sourcePos.x - playerPos.x
        val dz = sourcePos.z - playerPos.z
        if (dx * dx + dz * dz < 0.25f) return
        val worldAngle = atan2(dx, -dz)
        var rel = worldAngle - playerYaw
        while (rel > PI) rel -= (2.0 * PI).toFloat()
        while (rel < -PI) rel += (2.0 * PI).toFloat()

        // Deduplicate same-type cues within ~28 degrees so the reticle ring stays clean and legible
        val existingIdx = acousticCues.indexOfFirst { it.type == type && abs(it.angleRad - rel) < 0.48f }
        if (existingIdx >= 0) {
            val prev = acousticCues[existingIdx]
            acousticCues[existingIdx] = prev.copy(angleRad = rel, alpha = max(prev.alpha, initialAlpha))
        } else {
            if (acousticCues.size >= 6) acousticCues.removeAt(0)
            acousticCues += AcousticCue(nextIndicatorId++, rel, initialAlpha, type)
        }
    }

    private fun offerUpgrade(cueText: String) {
        val available = UpgradeType.entries.filter { it !in activeUpgrades }.take(3)
        if (available.isNotEmpty()) {
            pendingUpgradeChoices = available
            phase = GamePhase.UPGRADE_SELECT
            input.clearAll()
            addSubtitle(cueText, false)
            pushHudSnapshot()
        }
    }

    private fun isVaultBossAlive(): Boolean =
        drones.any { it.archetype == DroneArchetype.VAULT_BOSS && it.isAlive }

    private fun findContextualAction(zone: WaterZone): Pair<String, Pair<InteractType, Any>>? {
        // 0. Priority: Rear-cone Silent Takedown!
        val takedownTarget = findSilentTakedownTarget()
        if (takedownTarget != null) {
            val prompt = if (takedownTarget.archetype == DroneArchetype.VAULT_BOSS) {
                "CORE BACKSTAB — ${takedownTarget.archetype.displayName}"
            } else {
                "SILENT TAKEDOWN — ${takedownTarget.archetype.displayName}"
            }
            return prompt to (InteractType.SILENT_TAKEDOWN to takedownTarget)
        }

        // 1. World interactables (Vault, Early Extract, Medkits, Stabilizers, Ammo) filtered to same floor
        var bestInteract: WorldInteractable? = null
        var bestDist = 3.2f
        for (item in interactables) {
            if (item.used) continue
            if (abs(item.pos.y - (playerPos.y + 0.85f)) > 2.15f) continue
            val d = item.pos.horizontalDistTo(playerPos)
            if (d < bestDist) {
                bestDist = d
                bestInteract = item
            }
        }
        if (bestInteract != null) {
            val label = when {
                bestInteract.type == InteractType.EARLY_EXTRACT && !bestInteract.unlocked ->
                    "CLEAR MANSION II TO UNLOCK EXTRACTION POD"
                bestInteract.type == InteractType.EARLY_EXTRACT -> "EARLY EXTRACT NOW"
                bestInteract.type == InteractType.MEDICAL_VAULT && isVaultBossAlive() ->
                    "DEFEAT SOVEREIGN WARDEN TO UNLOCK VAULT"
                else -> bestInteract.label
            }
            return label to (bestInteract.type to bestInteract)
        }

        // 2. Interactive Watertight Bulkhead Locks (1F tunnel-mansion portals)
        if (abs(playerPos.y) < 1.85f) {
            var bestBh: WatertightBulkhead? = null
            var bestBhDist = 3.15f
            for (bh in bulkheads) {
                val d = bh.portalCenter.horizontalDistTo(playerPos)
                if (d < bestBhDist) {
                    bestBhDist = d
                    bestBh = bh
                }
            }
            if (bestBh != null) {
                val prompt = when {
                    !bestBh.isClosed -> "CLOSE ${bestBh.label}"
                    abs(bestBh.pressureDelta) > 0.18f -> "OPEN ${bestBh.label} — FLOOD SURGE!"
                    else -> "OPEN ${bestBh.label}"
                }
                return prompt to (InteractType.WATER_LOCK_TOGGLE to bestBh)
            }

            // 3. Emergency Bilge Pump Drain Consoles
            var bestPump: BilgePump? = null
            var bestPumpDist = 2.85f
            for (pump in bilgePumps) {
                val d = pump.consolePos.horizontalDistTo(playerPos)
                if (d < bestPumpDist) {
                    bestPumpDist = d
                    bestPump = pump
                }
            }
            if (bestPump != null) {
                val prompt = when {
                    !bestPump.isDraining -> "ACTIVATE ${bestPump.label}"
                    bestPump.isStrained -> "STOP ${bestPump.label} (STRAINED — SEAL BREACH)"
                    else -> "STOP ${bestPump.label} (DRAINING)"
                }
                return prompt to (InteractType.BILGE_PUMP_TOGGLE to bestPump)
            }
        }

        // 4. Stabilizer actions on nearby glass panels on the same floor
        if (stabilizers > 0) {
            var bestPanel: GlassPanel? = null
            var bestType: InteractType? = null
            var bestPanelDist = 3.8f
            for (p in panels) {
                val center = Vec3(p.bounds.centerX, p.bounds.centerY, p.bounds.centerZ)
                if (abs(center.y - (playerPos.y + 1.1f)) > 2.8f) continue
                val dist = center.horizontalDistTo(playerPos)
                if (dist > bestPanelDist) continue
                when {
                    p.isBreaching -> {
                        bestPanelDist = dist
                        bestPanel = p
                        bestType = InteractType.SEAL_BREACH
                    }
                    p.type == GlassType.FLOOR_BRIDGE && p.state == GlassState.SHATTERED && !p.stabilized -> {
                        bestPanelDist = dist
                        bestPanel = p
                        bestType = InteractType.BRIDGE_GAP
                    }
                    p.leaksWaterOnShatter && p.state != GlassState.SHATTERED && !p.stabilized && p.state != GlassState.INTACT -> {
                        bestPanelDist = dist
                        bestPanel = p
                        bestType = InteractType.REINFORCE_PANEL
                    }
                }
            }
            if (bestPanel != null && bestType != null) {
                val prompt = when (bestType) {
                    InteractType.SEAL_BREACH -> "SEAL BREACH (1 STABILIZER)"
                    InteractType.BRIDGE_GAP -> "DEPLOY FOAM FLOOR (1 STABILIZER)"
                    InteractType.REINFORCE_PANEL -> "REINFORCE OUTER GLASS (1 STABILIZER)"
                    else -> "USE STABILIZER"
                }
                return prompt to (bestType to bestPanel)
            }
        }
        return null
    }

    private fun performContextualInteract(zone: WaterZone) {
        val action = findContextualAction(zone) ?: return
        val (type, target) = action.second
        when (type) {
            InteractType.STABILIZER_PICKUP -> {
                val item = target as WorldInteractable
                item.used = true
                stabilizers++
                onboardingHintStep = 3
                audio.play2D(SoundEffect.PICKUP_CHIME, 0.85f)
                haptics.pulseInteract()
                addSubtitle("[GEAR] Stabilizer charge acquired ($stabilizers held).", false)
            }
            InteractType.AMMO_CACHE -> {
                val item = target as WorldInteractable
                item.used = true
                reserveAmmo += 28
                audio.play2D(SoundEffect.PICKUP_CHIME, 0.85f, 0.88f)
                haptics.pulseInteract()
                addSubtitle("[SUPPLY] Tactical ammunition replenished (+28).", false)
            }
            InteractType.MEDKIT_PICKUP -> {
                val item = target as WorldInteractable
                if (health >= maxHealth - 0.5f) {
                    addSubtitle("[MEDKIT] Health already full — saved for later.", false)
                    return
                }
                item.used = true
                health = (health + 40f).coerceAtMost(maxHealth)
                audio.play2D(SoundEffect.PICKUP_CHIME, 0.90f, 1.12f)
                haptics.pulseInteract()
                addSubtitle("[MEDKIT] +40 HP restored.", false)
            }
            InteractType.SEAL_BREACH -> {
                val p = target as GlassPanel
                if (stabilizers > 0) {
                    stabilizers--
                    stabilizersUsed++
                    p.breachSealed = true
                    p.stabilized = true
                    stabilizerAnimTimer = 0.55f
                    audio.play2D(SoundEffect.STABILIZER_SEAL, 0.95f)
                    haptics.pulseInteract()
                    addSubtitle("[SEALED] Breach foam deployed — water inflow halted.", false)
                }
            }
            InteractType.REINFORCE_PANEL -> {
                val p = target as GlassPanel
                if (stabilizers > 0) {
                    stabilizers--
                    stabilizersUsed++
                    p.stabilized = true
                    p.hp = p.maxHp * 1.35f
                    stabilizerAnimTimer = 0.55f
                    audio.play2D(SoundEffect.STABILIZER_SEAL, 0.9f)
                    haptics.pulseInteract()
                    addSubtitle("[REINFORCED] Outer panel stabilized against pressure.", false)
                }
            }
            InteractType.BRIDGE_GAP -> {
                val p = target as GlassPanel
                if (stabilizers > 0) {
                    stabilizers--
                    stabilizersUsed++
                    p.stabilized = true
                    stabilizerAnimTimer = 0.55f
                    audio.play2D(SoundEffect.STABILIZER_SEAL, 0.9f)
                    haptics.pulseInteract()
                    addSubtitle("[BRIDGED] Hardened sealant walkway deployed across basin.", false)
                }
            }
            InteractType.EARLY_EXTRACT -> {
                val item = target as WorldInteractable
                if (!item.unlocked) {
                    addSubtitle("[LOCKED] Neutralize Mansion II drones to activate Extraction Pod.", true)
                    return
                }
                phase = GamePhase.VICTORY_EARLY_EXTRACT
                audio.play2D(SoundEffect.VAULT_UNLOCK, 0.9f)
                haptics.pulseInteract()
                onRunFinished(true, true, buildSummary(), checkpoint, null)
                pushHudSnapshot()
            }
            InteractType.WATER_LOCK_TOGGLE -> {
                val bh = target as WatertightBulkhead
                toggleBulkhead(bh, triggeredByShot = false)
            }
            InteractType.BILGE_PUMP_TOGGLE -> {
                val pump = target as BilgePump
                val z = zones.firstOrNull { it.zoneId == pump.zoneId }
                val grid = fluidGrids[pump.zoneId]
                if (!pump.isDraining) {
                    if (grid == null || !grid.hasWater) {
                        addSubtitle("[BILGE PUMP] ${pump.label} compartment is already dry.", false)
                        audio.play2D(SoundEffect.RELOAD_CLICK, 0.55f, 1.15f)
                        return
                    }
                    pump.isDraining = true
                    pump.isStrained = (z?.activeBreaches ?: 0) > 0
                    pump.humTimer = 0f
                    haptics.pulseInteract()
                    audio.playSpatial(SoundEffect.BILGE_PUMP_HUM, pump.sumpPos, 0.85f, if (pump.isStrained) 0.78f else 1.0f)
                    if (pump.isStrained) {
                        addSubtitle("[BILGE PUMP] ${pump.label} strained — slowing flood 50%. Seal breach to drain!", true)
                    } else {
                        addSubtitle("[BILGE PUMP] ${pump.label} engaged — draining sealed compartment!", false)
                    }
                } else {
                    pump.isDraining = false
                    pump.isStrained = false
                    haptics.pulseInteract()
                    audio.play2D(SoundEffect.RELOAD_CLICK, 0.6f, 0.85f)
                    addSubtitle("[BILGE PUMP] ${pump.label} shut down.", false)
                }
            }
            InteractType.SILENT_TAKEDOWN -> {
                val drone = target as SecurityDrone
                executeSilentTakedown(drone, zone)
            }
            InteractType.MEDICAL_VAULT -> {
                if (isVaultBossAlive()) {
                    addSubtitle("[VAULT LOCKED] Defeat the Sovereign Warden guarding 2F to unlock the Medical Vault!", true)
                    audio.play2D(SoundEffect.RELOAD_CLICK, 0.7f, 0.72f)
                    return
                }
                phase = GamePhase.VAULT_SEQUENCE
                vaultSequenceTimer = 0f
                input.clearAll()
                audio.play2D(SoundEffect.VAULT_UNLOCK, 1.0f)
                haptics.pulseOuterBreach()
                addSubtitle("[VAULT] Unlocking cryogenic organ case & genomic key...", false)
                pushHudSnapshot()
            }
        }
    }

    private fun handleDroneFire(drone: SecurityDrone, muzzle: Vec3, aimDir: Vec3) {
        val muzzleWaterY = waterHeightAt(muzzle.x, muzzle.z)
        val droneSubmerged = muzzleWaterY > muzzle.y
        val occ = computeBulkheadOcclusion(playerPos.z, muzzle.z)
        audio.playSpatial(if (droneSubmerged) SoundEffect.UNDERWATER_GUNSHOT else SoundEffect.DRONE_FIRE, muzzle, 0.85f, occlusion = occ)
        addAcousticCue(muzzle, AcousticCueType.HOSTILE_PING, 0.80f)
        val spread = 0.095f
        val shotDir = Vec3(
            aimDir.x + (Random.nextFloat() - 0.5f) * spread,
            aimDir.y + (Random.nextFloat() - 0.5f) * spread,
            aimDir.z + (Random.nextFloat() - 0.5f) * spread
        ).normalized()

        val playerEye = getEyePosition()
        val distToPlayer = (playerEye - muzzle).length()

        // Symmetrical air/water ballistics on enemy drone shots (water acts as tactical ballistic cover!)
        val hitEnd = fireBallisticRay(
            origin = muzzle,
            muzzleVisualStart = muzzle,
            dir = shotDir,
            maxAirDist = distToPlayer + 1.5f,
            baseDamage = 14f,
            isEnemy = true,
            hasSupercav = false
        )

        val distToHit = (hitEnd - muzzle).length()
        if (distToHit >= distToPlayer - 0.65f) {
            val toPlayer = playerEye - muzzle
            val proj = toPlayer.dot(shotDir)
            if (proj > 0f) {
                val closest = muzzle + shotDir * proj
                if ((closest - playerEye).length() < 0.62f) {
                    // Check if player is protected by deep floodwater along the shot path
                    val playerWaterY = waterHeightAt(playerEye.x, playerEye.z)
                    val waterCoverDepth = (playerWaterY - playerEye.y).coerceAtLeast(0f)
                    // Shallow grazing shot into water over a submerged player ricochets away safely!
                    val skipped = !droneSubmerged && waterCoverDepth > 0.04f && abs(shotDir.y) < 0.19f
                    if (!skipped) {
                        val waterDragCover = if (waterCoverDepth > 0.05f || droneSubmerged) {
                            val subTravel = if (droneSubmerged) distToPlayer else (waterCoverDepth / max(0.18f, abs(shotDir.y)))
                            exp(-subTravel * 0.24f).coerceIn(0.18f, 1.0f)
                        } else 1.0f
                        applyPlayerDamage((5.5f + alertLevel * 0.7f) * waterDragCover, drone.pos, isHazard = false)
                    }
                }
            }
        }
    }

    private fun handleBossPhaseShift(boss: SecurityDrone) {
        haptics.pulseOuterBreach()
        addSubtitle("[SOVEREIGN WARDEN] PHASE II — AEGIS OVERCLOCK! Target its optic or dorsal cryo-core!", true)
    }

    private fun handleDroneKilled(drone: SecurityDrone, variant: DroneDeathVariant) {
        dronesNeutralized++
        lastDeathVariantName = variant.name.replace('_', ' ')
        if (drone.archetype == DroneArchetype.VAULT_BOSS) {
            audio.play2D(SoundEffect.VAULT_UNLOCK, 0.85f, 1.08f)
            haptics.pulseOuterBreach()
            addSubtitle("[VAULT UNLOCKED] Sovereign Warden neutralized — secure the Medical Vault!", false)
            return
        }
        val tag = drone.archetype.displayName
        val desc = when (variant) {
            DroneDeathVariant.SILENT_TAKEDOWN -> "[STEALTH] Silent takedown — $tag neutralized."
            DroneDeathVariant.FALL_THROUGH_GLASS -> "[$tag DOWN] Shattered 2F glass drop!"
            DroneDeathVariant.WATER_SHORT_CIRCUIT -> "[$tag DOWN] Short-circuited in floodwater!"
            DroneDeathVariant.WATER_SINK_FLOOD -> "[$tag DOWN] Submerged & flooded!"
            DroneDeathVariant.HEADSHOT_SNAP -> "[$tag DOWN] Weak-spot precision kill!"
            DroneDeathVariant.MELEE_KNOCKBACK -> "[$tag DOWN] Melee bash neutralization."
            DroneDeathVariant.DEBRIS_PINNED -> "[$tag DOWN] Crushed by structural glass."
            DroneDeathVariant.BREACH_CURRENT_SWEPT -> "[$tag DOWN] Swept by breach current!"
            DroneDeathVariant.CRITICAL_OVERLOAD -> "[$tag DOWN] Core critical overload."
            else -> "[$tag DOWN] Security unit neutralized."
        }
        addSubtitle(desc, false)
    }

    private fun applyPlayerDamage(amount: Float, sourcePos: Vec3?, isHazard: Boolean) {
        health = (health - amount).coerceAtLeast(0f)
        timeSinceLastDamage = 0f
        damageFlashAlpha = 0.78f
        haptics.pulsePlayerDamage()

        if (sourcePos != null) {
            val dx = sourcePos.x - playerPos.x
            val dz = sourcePos.z - playerPos.z
            val worldAngle = atan2(dx, -dz)
            var rel = worldAngle - playerYaw
            while (rel > PI) rel -= (2.0 * PI).toFloat()
            while (rel < -PI) rel += (2.0 * PI).toFloat()
            damageIndicators += DamageIndicator(nextIndicatorId++, rel, 1f, isHazard)
        } else {
            damageIndicators += DamageIndicator(nextIndicatorId++, 0f, 1f, isHazard = true)
        }

        if (health <= 0f) {
            triggerFailure(FailureReason.ELIMINATED)
        }
    }

    private fun triggerFailure(reason: FailureReason) {
        if (phase == GamePhase.FAILED) return
        phase = GamePhase.FAILED
        failureReason = reason
        input.clearAll()
        onRunFinished(false, false, buildSummary(), checkpoint, null)
        pushHudSnapshot()
    }

    private fun buildSummary() = RunSummary(
        elapsedSec = runElapsedSec,
        dronesNeutralized = dronesNeutralized,
        panelsShattered = panelsShattered,
        outerBreaches = outerBreaches,
        stabilizersUsed = stabilizersUsed,
        mansionsCleared = listOf(mansion1Cleared, mansion2Cleared, mansion3Cleared).count { it },
        deathVariantLast = lastDeathVariantName
    )

    private fun addSubtitle(text: String, isAlert: Boolean) {
        if (subtitles.size >= 3) subtitles.removeAt(0)
        subtitles += SubtitleCue(text = text, isAlert = isAlert, remainingSec = 3.2f)
    }

    private fun spawnTracer(
        start: Vec3,
        end: Vec3,
        isEnemy: Boolean,
        isUnderwater: Boolean = false,
        isSupercavitating: Boolean = false
    ) {
        val slot = tracers.firstOrNull { !it.active } ?: tracers[0]
        slot.active = true
        slot.start = start
        slot.end = end
        val duration = if (isUnderwater) (if (isSupercavitating) 0.85f else 0.72f) else 0.13f
        slot.life = duration
        slot.maxLife = duration
        slot.isEnemy = isEnemy
        slot.isUnderwater = isUnderwater
        slot.isSupercavitating = isSupercavitating
    }

    private fun spawnBubbleWake(start: Vec3, end: Vec3, isSupercavitating: Boolean) {
        val len = (end - start).length()
        val steps = (len * 1.4f).toInt().coerceIn(3, 9)
        for (i in 1..steps) {
            val t = i.toFloat() / (steps + 1f)
            val p = start + (end - start) * t
            val vel = Vec3(
                (Random.nextFloat() - 0.5f) * 0.35f,
                0.75f + Random.nextFloat() * 0.95f,
                (Random.nextFloat() - 0.5f) * 0.35f
            )
            spawnSingleParticle(
                pos = p,
                vel = vel,
                r = if (isSupercavitating) 0.55f else 0.86f,
                g = 0.97f,
                b = 1.0f,
                a = 0.82f,
                size = if (isSupercavitating) 0.055f else 0.072f,
                life = 0.75f,
                gravity = -1.2f
            )
        }
    }

    fun activeGridForElevation(zoneId: Int, y: Float): WaterFluidGrid? {
        val up = upperFluidGrids[zoneId]
        if (up != null && y >= up.floorY - 0.32f) {
            return up
        }
        return fluidGrids[zoneId]
    }

    fun waterHeightAt(x: Float, z: Float, zone: WaterZone = findZoneAt(Vec3(x, 0f, z))): Float {
        return fluidGrids[zone.zoneId]?.waterHeightAt(x, z) ?: zone.waterLevel
    }

    fun waterHeightAt(x: Float, y: Float, z: Float, zone: WaterZone = findZoneAt(Vec3(x, y, z))): Float {
        val up = upperFluidGrids[zone.zoneId]
        if (up != null && y >= up.floorY - 0.35f) {
            val upH = up.waterHeightAt(x, z)
            if (upH >= up.floorY) return upH
        }
        return fluidGrids[zone.zoneId]?.waterHeightAt(x, z) ?: zone.waterLevel
    }

    fun spawnWaterRipple(x: Float, z: Float, strength: Float = 1f, maxRadius: Float = 4.5f, elevationY: Float = 0f) {
        val r = waterRipples[nextRippleSlot]
        nextRippleSlot = (nextRippleSlot + 1) % waterRipples.size
        r.active = true
        r.x = x
        r.z = z
        r.startTime = worldTime
        r.strength = strength.coerceIn(0.25f, 2.0f)
        r.maxRadius = maxRadius.coerceIn(1.5f, 7.0f)

        val zObj = findZoneAt(Vec3(x, elevationY, z))
        val grid = activeGridForElevation(zObj.zoneId, elevationY)
        grid?.disturbAt(
            worldX = x,
            worldZ = z,
            foamBoost = (strength * 0.20f).coerceAtMost(0.45f),
            radialImpulse = (strength * 0.42f).coerceAtMost(0.95f)
        )
    }

    private fun spawnParticles(origin: Vec3, r: Float, g: Float, b: Float, count: Int) {
        repeat(count) {
            val vel = Vec3(
                (Random.nextFloat() - 0.5f) * 4.5f,
                1.0f + Random.nextFloat() * 3.2f,
                (Random.nextFloat() - 0.5f) * 4.5f
            )
            spawnSingleParticle(origin, vel, r, g, b, 0.95f, 0.06f + Random.nextFloat() * 0.05f, 0.38f, 9.8f)
        }
    }

    private fun spawnSingleParticle(
        pos: Vec3, vel: Vec3, r: Float, g: Float, b: Float, a: Float, size: Float, life: Float, gravity: Float
    ) {
        val slot = particles.firstOrNull { !it.active } ?: particles[Random.nextInt(particles.size)]
        slot.active = true
        slot.pos = pos
        slot.vel = vel
        slot.r = r
        slot.g = g
        slot.b = b
        slot.a = a
        slot.size = size
        slot.life = life
        slot.maxLife = life
        slot.gravity = gravity
    }

    fun findZoneAt(pos: Vec3): WaterZone {
        return zones.firstOrNull { it.bounds.containsXZ(pos.x, pos.z, 0.1f) }
            ?: zones.minByOrNull { abs(it.bounds.centerZ - pos.z) }
            ?: zones.first()
    }

    private fun findHorizontalCollision(x: Float, y: Float, z: Float, radius: Float): ArchitecturalBox? {
        for (b in boxes) {
            if (!b.solid) continue
            if (b.bounds.maxY <= y + 0.46f || b.bounds.minY >= y + 1.72f) continue
            if (b.bounds.containsXZ(x, z, radius)) return b
        }
        for (p in panels) {
            if (!p.isSolid || p.type == GlassType.FLOOR_BRIDGE || p.type == GlassType.GLASS_CEILING) continue
            if (p.bounds.maxY <= y + 0.46f || p.bounds.minY >= y + 1.72f) continue
            if (p.bounds.containsXZ(x, z, radius)) {
                return ArchitecturalBox(p.bounds, PropMaterial.DARK_SLATE, solid = true, vaultable = false, zoneId = p.zoneId)
            }
        }
        for (bh in bulkheads) {
            if (!bh.isBlocking) continue
            if (bh.bounds.maxY <= y + 0.46f || bh.bounds.minY >= y + 1.72f) continue
            if (bh.bounds.containsXZ(x, z, radius)) {
                return ArchitecturalBox(bh.bounds, PropMaterial.MATTE_OBSIDIAN, solid = true, vaultable = false, zoneId = bh.zoneA)
            }
        }
        return null
    }

    fun floorHeightAt(x: Float, z: Float, feetProbeY: Float): Float {
        var best = -3.0f
        for (b in boxes) {
            if (!b.solid) continue
            if (b.bounds.containsXZ(x, z, 0.18f) && b.bounds.maxY <= feetProbeY) {
                best = max(best, b.bounds.maxY)
            }
        }
        for (p in panels) {
            if (p.type == GlassType.FLOOR_BRIDGE && p.isSolid) {
                if (p.bounds.containsXZ(x, z, 0.12f) && p.bounds.maxY <= feetProbeY) {
                    best = max(best, p.bounds.maxY)
                }
            }
        }
        return if (best < -2.9f) -1.10f else best
    }

    fun hasLineOfSight(from: Vec3, to: Vec3): Boolean {
        val delta = to - from
        val dist = delta.length()
        if (dist < 0.1f) return true
        val dir = delta / dist
        for (b in boxes) {
            if (!b.solid) continue
            val t = rayIntersectsAabb(from, dir, b.bounds)
            if (t != null && t in 0.05f..(dist - 0.15f)) return false
        }
        return true
    }

    private fun rayIntersectsAabb(origin: Vec3, dir: Vec3, box: AABB): Float? {
        var tmin = 0f
        var tmax = 1000f

        fun slab(o: Float, d: Float, mn: Float, mx: Float): Boolean {
            if (abs(d) < 1e-6f) {
                return o in mn..mx
            }
            var t1 = (mn - o) / d
            var t2 = (mx - o) / d
            if (t1 > t2) {
                val tmp = t1; t1 = t2; t2 = tmp
            }
            tmin = max(tmin, t1)
            tmax = min(tmax, t2)
            return tmin <= tmax
        }

        if (!slab(origin.x, dir.x, box.minX, box.maxX)) return null
        if (!slab(origin.y, dir.y, box.minY, box.maxY)) return null
        if (!slab(origin.z, dir.z, box.minZ, box.maxZ)) return null
        return if (tmin >= 0f) tmin else null
    }

    private fun currentObjectiveText(): String {
        return when (currentZoneId) {
            0 -> "Travel down the parallel glass tunnels. Shoot divider glass to cross sides and enter Mansion I."
            1 -> if (!mansion1Cleared) {
                "Explore Mansion I (Kitchen, Living Room, 2F Bedroom & Bath) and clear the security drones."
            } else {
                "Proceed through the 36m Parallel Glass Tunnel A toward Mansion II."
            }
            2 -> "Traverse Parallel Glass Tunnel A. Shoot the glass divider or check the Supply Pod."
            3 -> if (!mansion2Cleared) {
                "Clear Mansion II (2F Sky Gallery, Suites & Kitchen). Shoot 2F glass floors under drones!"
            } else {
                "Early Extraction Pod ready — or push through Parallel Tunnel B to Mansion III."
            }
            4 -> "Traverse Parallel Deep Glass Tunnel B — check the Medical Alcove before Mansion III."
            else -> if (isVaultBossAlive()) {
                "Ascend to 2F and defeat the Sovereign Warden guarding the Private Medical Vault."
            } else {
                "Vault unlocked! Secure the cryogenic package & genomic key at the 2F Medical Vault."
            }
        }
    }

    fun pushHudSnapshot() {
        val zone = findZoneAt(playerPos)
        val localWaterY = waterHeightAt(playerPos.x, playerPos.z, zone)
        val depth = (localWaterY - playerPos.y).coerceAtLeast(0f)
        val eye = getEyePosition()
        val localEyeWaterY = waterHeightAt(eye.x, eye.z, zone)
        val submergedNow = localEyeWaterY > eye.y - 0.04f
        val action = if (phase == GamePhase.PLAYING) findContextualAction(zone) else null
        val totalBreaches = zones.sumOf { it.activeBreaches }
        val dronesInZone = drones.count { it.zoneId == zone.zoneId && it.isAlive }
        val roomLabel = rooms.firstOrNull { r ->
            r.bounds.containsXZ(playerPos.x, playerPos.z, 0.05f) &&
                (playerPos.y + 0.5f) in r.bounds.minY..r.bounds.maxY
        }?.name ?: zone.name
        val hydroLabel = when {
            isWeaponSubmerged && UpgradeType.BREACH_ROUNDS in activeUpgrades -> "SUPERCAVITATING DARTS"
            isWeaponSubmerged -> "HYDRO BALLISTICS — SHORT RANGE"
            else -> ""
        }
        val activeBoss = drones.firstOrNull {
            it.archetype == DroneArchetype.VAULT_BOSS && it.isAlive &&
                (zone.zoneId == it.zoneId || it.provoked)
        }
        val dashChargeFrac = if (dashMaxCooldown > 0f) {
            (1f - dashCooldown / dashMaxCooldown).coerceIn(0f, 1f)
        } else 1f
        val canTakedown = phase == GamePhase.PLAYING && findSilentTakedownTarget() != null

        onHudUpdated(
            HudSnapshot(
                phase = phase,
                failureReason = failureReason,
                health = health,
                maxHealth = maxHealth,
                ammoInMag = ammoInMag,
                magCapacity = magCapacity,
                reserveAmmo = reserveAmmo,
                isReloading = isReloading,
                reloadProgress = if (isReloading) 1f - (reloadTimer / reloadDuration).coerceIn(0f, 1f) else 0f,
                stabilizers = stabilizers,
                stamina = stamina,
                isAds = isAds || input.adsHeld,
                isCrouching = isCrouching,
                isSprinting = isSprinting,
                waterDepth = depth,
                isSubmerged = submergedNow,
                oxygenRemaining = oxygen,
                maxOxygen = maxOxygen,
                activeBreaches = totalBreaches,
                currentZoneName = zone.name,
                currentRoomLabel = roomLabel,
                objectiveText = currentObjectiveText(),
                zoneBannerText = zoneBannerText,
                zoneBannerAlpha = zoneBannerAlpha.coerceIn(0f, 1f),
                contextualPrompt = action?.first,
                contextualActionType = action?.second?.first,
                crosshairSpread = ((if (isAds) 0.04f else 0.16f) + weaponRecoil * 0.25f + if (isSprinting) 0.12f else 0f).coerceIn(0.03f, 0.6f),
                hitMarkerAlpha = hitMarkerAlpha,
                hitMarkerCritical = hitMarkerCritical,
                targetLocked = targetLockedOnDrone,
                damageFlashAlpha = damageFlashAlpha,
                damageIndicators = damageIndicators.toList(),
                acousticCues = acousticCues.toList(),
                visorWetness = visorWetness,
                acousticNoiseLevel = acousticNoiseLevel,
                audioTensionPulse = audio.currentTensionPulse,
                activeSubtitles = subtitles.toList(),
                onboardingHintStep = onboardingHintStep,
                checkpoint = checkpoint,
                vaultSequenceProgress = (vaultSequenceTimer / 2.2f).coerceIn(0f, 1f),
                upgradeChoices = pendingUpgradeChoices,
                activeUpgrades = activeUpgrades.toSet(),
                runSummary = buildSummary(),
                alertLevel = alertLevel,
                dronesRemainingInZone = dronesInZone,
                earlyExtractAvailable = mansion2Cleared,
                underwaterBallisticsLabel = hydroLabel,
                dashCharge = dashChargeFrac,
                isDashing = dashTimer > 0f,
                canSilentTakedown = canTakedown,
                bossActive = activeBoss != null,
                bossName = activeBoss?.archetype?.displayName ?: "",
                bossHpFrac = if (activeBoss != null) (activeBoss.hp / activeBoss.maxHp).coerceIn(0f, 1f) else 0f,
                bossPhase = activeBoss?.bossPhase ?: 1
            )
        )
    }
}
