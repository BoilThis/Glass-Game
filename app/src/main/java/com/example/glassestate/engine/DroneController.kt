package com.example.glassestate.engine

import com.example.glassestate.audio.EstateAudioEngine
import com.example.glassestate.audio.SoundEffect
import com.example.glassestate.model.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class DroneController(
    private val audio: EstateAudioEngine
) {
    fun alertDronesNear(
        drones: List<SecurityDrone>,
        soundPos: Vec3,
        radius: Float,
        provokePassive: Boolean,
        onDroneAlerted: ((Vec3) -> Unit)? = null
    ) {
        for (d in drones) {
            if (!d.isAlive) continue
            val dist = d.pos.horizontalDistTo(soundPos)
            if (dist <= radius) {
                if (d.passiveUntilProvoked && !d.provoked) {
                    if (provokePassive) {
                        d.provoked = true
                        d.state = DroneAnimState.INVESTIGATE
                        d.investigatePos = soundPos
                        audio.playSpatial(SoundEffect.DRONE_ALERT, d.pos, 0.9f)
                        onDroneAlerted?.invoke(d.pos)
                    }
                } else if (d.state == DroneAnimState.PATROL || d.state == DroneAnimState.IDLE) {
                    d.provoked = true
                    d.state = DroneAnimState.INVESTIGATE
                    d.investigatePos = soundPos
                    audio.playSpatial(SoundEffect.DRONE_ALERT, d.pos, 0.75f)
                    onDroneAlerted?.invoke(d.pos)
                }
            }
        }
    }

    fun applyDamageToDrone(
        drone: SecurityDrone,
        damage: Float,
        hitPoint: Vec3,
        shotDir: Vec3,
        isHeadshot: Boolean,
        isMelee: Boolean,
        isDebris: Boolean,
        zone: WaterZone?,
        spawnSparks: (Vec3, Float, Float, Float, Int) -> Unit,
        onDroneKilled: (SecurityDrone, DroneDeathVariant) -> Unit,
        isWeakSpot: Boolean = isHeadshot,
        isShieldHit: Boolean = false,
        isSilentTakedown: Boolean = false
    ) {
        if (!drone.isAlive) return

        // Silent stealth takedown: instant silent neutralization on standard units, massive backstab + stagger on Boss!
        if (isSilentTakedown) {
            drone.hitFlashTimer = 0.20f
            if (drone.archetype != DroneArchetype.VAULT_BOSS || drone.hp <= damage) {
                killDrone(drone, DroneDeathVariant.SILENT_TAKEDOWN, shotDir, spawnSparks, onDroneKilled)
                return
            } else {
                drone.provoked = true
                drone.hp = (drone.hp - damage).coerceAtLeast(1f)
                drone.staggerTimer = 1.45f
                drone.shieldStaggerTimer = 2.8f
                drone.state = DroneAnimState.STAGGER
                drone.vel = drone.vel + Vec3(shotDir.x * 3.8f, 0f, shotDir.z * 3.8f)
                audio.playSpatial(SoundEffect.SILENT_TAKEDOWN, hitPoint, 0.95f)
                spawnSparks(hitPoint, 0.25f, 0.95f, 0.85f, 16)
                return
            }
        }

        drone.provoked = true
        val shieldBlocking = isShieldHit && drone.shieldActive && drone.shieldStaggerTimer <= 0f
        val appliedDamage = if (shieldBlocking) damage * 0.34f else damage
        drone.hp -= appliedDamage
        drone.hitFlashTimer = if (shieldBlocking) 0.08f else 0.16f

        if (drone.hp > 0f) {
            if (shieldBlocking) {
                // Ballistic Aegis shield deflects frontal fire — flank or aim for optic / dorsal core!
                audio.playSpatial(SoundEffect.SHIELD_RICOCHET, hitPoint, 0.90f)
                spawnSparks(hitPoint, 1.0f, 0.92f, 0.65f, 10)
                return
            }
            val staggerDur = when {
                isMelee -> 0.56f
                isWeakSpot -> if (drone.archetype == DroneArchetype.VAULT_BOSS) 0.42f else 0.65f
                drone.archetype == DroneArchetype.AEGIS_HEAVY || drone.archetype == DroneArchetype.VAULT_BOSS -> 0.14f
                else -> 0.22f
            }
            if (isWeakSpot || isMelee) {
                drone.shieldStaggerTimer = maxOf(drone.shieldStaggerTimer, if (isMelee) 2.4f else 2.0f)
            }
            if (drone.archetype != DroneArchetype.VAULT_BOSS || isWeakSpot || isMelee) {
                drone.staggerTimer = maxOf(drone.staggerTimer, staggerDur)
                drone.state = DroneAnimState.STAGGER
            }
            val push = if (isMelee) 5.5f else if (drone.archetype.hasFrontalShield) 0.9f else 1.8f
            drone.vel = drone.vel + Vec3(shotDir.x * push, 0f, shotDir.z * push)
            audio.playSpatial(SoundEffect.DRONE_HIT_METAL, hitPoint, if (isWeakSpot) 0.95f else 0.82f, if (isWeakSpot) 1.22f else 1.0f)
            if (isWeakSpot) {
                spawnSparks(hitPoint, 0.35f, 0.98f, 1.0f, 14)
            } else {
                spawnSparks(hitPoint, 1.0f, 0.78f, 0.35f, 8)
            }
            return
        }

        // Choose context-sensitive death variant
        val waterDepth = ((zone?.waterLevel ?: -1f) - drone.pos.y).coerceAtLeast(0f)
        val hasBreachCurrent = (zone?.activeBreaches ?: 0) > 0 && waterDepth > 0.35f
        val variant = when {
            isDebris -> DroneDeathVariant.DEBRIS_PINNED
            isMelee -> DroneDeathVariant.MELEE_KNOCKBACK
            waterDepth > 0.95f -> DroneDeathVariant.WATER_SINK_FLOOD
            waterDepth > 0.28f && hasBreachCurrent -> DroneDeathVariant.BREACH_CURRENT_SWEPT
            waterDepth > 0.25f -> DroneDeathVariant.WATER_SHORT_CIRCUIT
            drone.state == DroneAnimState.FALLING -> DroneDeathVariant.FALL_THROUGH_GLASS
            isWeakSpot && Random.nextFloat() < 0.75f -> DroneDeathVariant.HEADSHOT_SNAP
            appliedDamage >= 42f -> DroneDeathVariant.CRITICAL_OVERLOAD
            else -> DroneDeathVariant.TORSO_BLOWBACK
        }
        killDrone(drone, variant, shotDir, spawnSparks, onDroneKilled)
    }

    fun killDrone(
        drone: SecurityDrone,
        variant: DroneDeathVariant,
        impulseDir: Vec3,
        spawnSparks: (Vec3, Float, Float, Float, Int) -> Unit,
        onDroneKilled: (SecurityDrone, DroneDeathVariant) -> Unit
    ) {
        if (!drone.isAlive) return
        drone.hp = 0f
        drone.shieldActive = false
        drone.state = DroneAnimState.DEAD_RAGDOLL
        drone.deathVariant = variant
        drone.ragdollTime = 0f

        when (variant) {
            DroneDeathVariant.SILENT_TAKEDOWN -> {
                drone.vel = Vec3(impulseDir.x * 1.4f, 0.2f, impulseDir.z * 1.4f)
                drone.bodyPitch = 1.42f
                spawnSparks(drone.pos + Vec3(0f, 1.2f * drone.archetype.scale, 0f), 0.25f, 0.95f, 0.85f, 10)
            }
            DroneDeathVariant.HEADSHOT_SNAP -> {
                drone.vel = Vec3(impulseDir.x * 2.4f, 1.4f, impulseDir.z * 2.4f)
                drone.bodyPitch = -1.35f
                spawnSparks(drone.pos + Vec3(0f, 1.55f * drone.archetype.scale, 0f), 0.3f, 0.9f, 1.0f, 14)
            }
            DroneDeathVariant.TORSO_BLOWBACK -> {
                drone.vel = Vec3(impulseDir.x * 4.2f, 2.0f, impulseDir.z * 4.2f)
                drone.bodyPitch = -1.45f
                spawnSparks(drone.pos + Vec3(0f, 1.05f * drone.archetype.scale, 0f), 1.0f, 0.65f, 0.25f, 12)
            }
            DroneDeathVariant.MELEE_KNOCKBACK -> {
                drone.vel = Vec3(impulseDir.x * 6.5f, 2.6f, impulseDir.z * 6.5f)
                drone.bodyRoll = 1.4f
                spawnSparks(drone.pos + Vec3(0f, 1.0f * drone.archetype.scale, 0f), 1.0f, 0.85f, 0.5f, 12)
            }
            DroneDeathVariant.FALL_THROUGH_GLASS -> {
                drone.vel = Vec3(drone.vel.x * 0.4f, -3.5f, drone.vel.z * 0.4f)
                drone.bodyRoll = 1.55f
                spawnSparks(drone.pos + Vec3(0f, 0.6f, 0f), 0.65f, 0.95f, 1.0f, 14)
            }
            DroneDeathVariant.WATER_SHORT_CIRCUIT, DroneDeathVariant.WATER_SINK_FLOOD -> {
                drone.vel = Vec3(0f, 0.6f, 0f)
                drone.bodyPitch = 1.25f
                audio.playSpatial(SoundEffect.DRONE_SHORT_CIRCUIT, drone.pos, 0.95f)
                spawnSparks(drone.pos + Vec3(0f, 0.9f, 0f), 0.35f, 0.95f, 1.0f, 20)
            }
            DroneDeathVariant.BREACH_CURRENT_SWEPT -> {
                drone.vel = Vec3(impulseDir.x * 5.0f, 1.2f, impulseDir.z * 5.0f)
                drone.bodyRoll = -1.5f
                spawnSparks(drone.pos + Vec3(0f, 0.8f, 0f), 0.5f, 0.95f, 1.0f, 16)
            }
            DroneDeathVariant.CRITICAL_OVERLOAD -> {
                drone.vel = Vec3(impulseDir.x * 3.0f, 3.2f, impulseDir.z * 3.0f)
                drone.bodyPitch = -1.5f
                drone.bodyRoll = 0.8f
                spawnSparks(drone.pos + Vec3(0f, 1.2f * drone.archetype.scale, 0f), 1.0f, 0.45f, 0.15f, 24)
            }
            else -> {
                drone.vel = Vec3(0f, 0.4f, 0f)
                drone.bodyPitch = 1.48f
            }
        }
        if (variant == DroneDeathVariant.SILENT_TAKEDOWN) {
            audio.playSpatial(SoundEffect.SILENT_TAKEDOWN, drone.pos, 0.92f)
        } else {
            audio.playSpatial(SoundEffect.DRONE_DEATH_POWERDOWN, drone.pos, 0.95f)
        }
        onDroneKilled(drone, variant)
    }

    fun updateDrones(
        dt: Float,
        drones: List<SecurityDrone>,
        playerPos: Vec3,
        playerEye: Vec3,
        zones: List<WaterZone>,
        panels: List<GlassPanel>,
        boxes: List<ArchitecturalBox>,
        bulkheads: List<WatertightBulkhead>,
        alertLevel: Int,
        isPlayerCrouching: Boolean = false,
        hasLineOfSight: (Vec3, Vec3) -> Boolean,
        floorHeightAt: (Float, Float, Float) -> Float,
        onDroneFire: (SecurityDrone, Vec3, Vec3) -> Unit,
        spawnSparks: (Vec3, Float, Float, Float, Int) -> Unit,
        onDroneKilled: (SecurityDrone, DroneDeathVariant) -> Unit,
        onBossPhaseShift: ((SecurityDrone) -> Unit)? = null
    ): Float {
        var maxCombatThreat = 0f

        for (d in drones) {
            d.animTime += dt
            if (d.hitFlashTimer > 0f) d.hitFlashTimer = (d.hitFlashTimer - dt).coerceAtLeast(0f)
            if (d.shieldStaggerTimer > 0f) d.shieldStaggerTimer = (d.shieldStaggerTimer - dt).coerceAtLeast(0f)

            val zone = zones.firstOrNull { it.zoneId == d.zoneId }
            val waterY = zone?.waterLevel ?: -1f
            d.waterDepth = (waterY - d.pos.y).coerceAtLeast(0f)

            // Persistent Ragdoll physics interacting with water flow & floor
            if (d.state == DroneAnimState.DEAD_RAGDOLL) {
                d.ragdollTime += dt
                val floorY = floorHeightAt(d.pos.x, d.pos.z, d.pos.y + 0.5f)
                var vx = d.vel.x
                var vy = d.vel.y - 11.5f * dt
                var vz = d.vel.z

                // Water buoyancy & breach current drift on persistent wreckage
                if (d.waterDepth > 0.15f && zone != null) {
                    vx *= (1f - dt * 2.5f)
                    vz *= (1f - dt * 2.5f)
                    if (zone.activeBreaches > 0) {
                        val away = (d.pos - zone.breachOrigin).normalized()
                        vx += away.x * 2.1f * dt
                        vz += away.z * 2.1f * dt
                    }
                    if (d.ragdollTime < 2.2f && d.deathVariant == DroneDeathVariant.WATER_SHORT_CIRCUIT && Random.nextFloat() < dt * 7f) {
                        spawnSparks(d.pos + Vec3(0f, 0.3f, 0f), 0.35f, 0.92f, 1.0f, 3)
                    }
                } else {
                    vx *= (1f - dt * 5.0f)
                    vz *= (1f - dt * 5.0f)
                }

                var nx = d.pos.x + vx * dt
                var ny = d.pos.y + vy * dt
                var nz = d.pos.z + vz * dt
                if (ny <= floorY) {
                    ny = floorY
                    vy = 0f
                }
                // Keep within zone bounds
                if (zone != null) {
                    nx = nx.coerceIn(zone.bounds.minX + 0.8f, zone.bounds.maxX - 0.8f)
                    nz = nz.coerceIn(zone.bounds.minZ + 0.8f, zone.bounds.maxZ - 0.8f)
                }
                d.pos = Vec3(nx, ny, nz)
                d.vel = Vec3(vx, vy, vz)
                continue
            }

            // Check floor beneath drone (can fall through shattered 2F or bridge glass floors!)
            val supportY = floorHeightAt(d.pos.x, d.pos.z, d.pos.y + 0.55f)
            if (d.pos.y - supportY > 0.35f) {
                d.state = DroneAnimState.FALLING
                d.vel = Vec3(d.vel.x * 0.96f, d.vel.y - 13.5f * dt, d.vel.z * 0.96f)
                val ny = d.pos.y + d.vel.y * dt
                if (ny <= supportY) {
                    d.pos = Vec3(d.pos.x, supportY, d.pos.z)
                    if (d.vel.y < -4.6f) {
                        killDrone(d, DroneDeathVariant.FALL_THROUGH_GLASS, Vec3(0f, -1f, 0f), spawnSparks, onDroneKilled)
                        continue
                    } else {
                        d.vel = Vec3(0f, 0f, 0f)
                        d.state = DroneAnimState.STAGGER
                        d.staggerTimer = 0.7f
                    }
                } else {
                    d.pos = Vec3(d.pos.x + d.vel.x * dt, ny, d.pos.z + d.vel.z * dt)
                    d.bodyRoll = sin(d.animTime * 9f) * 0.45f
                    continue
                }
            } else {
                d.pos = Vec3(d.pos.x, supportY, d.pos.z)
                d.bodyRoll *= (1f - dt * 6f)
                d.bodyPitch *= (1f - dt * 6f)
            }

            // Environmental reaction: standing on a cracked glass floor causes footing slip!
            val standingOnCrackedBridge = panels.any {
                it.type == GlassType.FLOOR_BRIDGE && it.state != GlassState.INTACT && it.isSolid &&
                    it.bounds.containsXZ(d.pos.x, d.pos.z, 0.3f) &&
                    kotlin.math.abs(it.bounds.maxY - d.pos.y) < 0.45f
            }
            if (standingOnCrackedBridge && d.state != DroneAnimState.STAGGER && Random.nextFloat() < dt * 0.85f) {
                d.state = DroneAnimState.FOOTING_SLIP
                d.staggerTimer = 0.48f
                d.bodyRoll = 0.32f
            }

            // Environmental reaction: rising water slows & short-circuits drones!
            if (d.waterDepth > 0.35f) {
                d.shortCircuitTimer += dt * (0.7f + d.waterDepth * 0.95f)
                if (d.shortCircuitTimer >= 1.05f) {
                    d.shortCircuitTimer = 0f
                    d.hp -= 18f + d.waterDepth * 15f
                    d.hitFlashTimer = 0.2f
                    audio.playSpatial(SoundEffect.DRONE_SHORT_CIRCUIT, d.pos, 0.75f)
                    spawnSparks(d.pos + Vec3(0f, 0.85f, 0f), 0.3f, 0.95f, 1.0f, 8)
                    if (d.hp <= 0f) {
                        val variant = if (d.waterDepth > 1.0f) DroneDeathVariant.WATER_SINK_FLOOD
                        else DroneDeathVariant.WATER_SHORT_CIRCUIT
                        killDrone(d, variant, Vec3(0f, 0f, 0f), spawnSparks, onDroneKilled)
                        continue
                    }
                }
            }

            // Sovereign Warden Boss Phase II Overclock transition at 50% HP!
            if (d.archetype == DroneArchetype.VAULT_BOSS && d.bossPhase == 1 && d.hp <= d.maxHp * 0.50f) {
                d.bossPhase = 2
                d.shieldStaggerTimer = 0f
                d.shieldActive = true
                d.fireCooldown = 0.85f
                d.burstRemaining = 4
                audio.playSpatial(SoundEffect.BOSS_PHASE_SURGE, d.pos, 1.0f)
                spawnSparks(d.pos + Vec3(0f, 1.65f, 0f), 1.0f, 0.35f, 0.18f, 26)
                onBossPhaseShift?.invoke(d)
            }

            // Distance, stealth crouch vision cone & visibility to player
            val sc = d.archetype.scale
            val distToPlayer = d.pos.horizontalDistTo(playerPos)
            val droneEye = d.pos + Vec3(0f, 1.48f * sc, 0f)
            val visionRange = when {
                d.provoked -> 25.0f
                isPlayerCrouching -> 13.5f
                else -> 22.5f
            }
            val inSightCone = if (d.provoked) {
                true
            } else {
                val safeLen = distToPlayer.coerceAtLeast(0.01f)
                val toPx = (playerPos.x - d.pos.x) / safeLen
                val toPz = (playerPos.z - d.pos.z) / safeLen
                val fwdX = sin(d.yaw)
                val fwdZ = cos(d.yaw)
                val frontDot = fwdX * toPx + fwdZ * toPz
                val closeSenseDist = if (isPlayerCrouching) 2.1f else 4.2f
                frontDot > -0.22f || distToPlayer < closeSenseDist
            }
            val canSee = distToPlayer < visionRange && inSightCone && hasLineOfSight(droneEye, playerEye)

            // Onboarding passive drone in Mansion I: stays visible & calm until provoked or close!
            if (d.passiveUntilProvoked && !d.provoked) {
                d.state = DroneAnimState.OBSERVE_PASSIVE
                val toPlayerX = playerPos.x - d.pos.x
                val toPlayerZ = playerPos.z - d.pos.z
                d.yaw = atan2(toPlayerX, toPlayerZ)
                d.headYawOffset = sin(d.animTime * 1.3f) * 0.25f
                if (distToPlayer < (if (isPlayerCrouching) 4.2f else 6.4f) && canSee) {
                    d.provoked = true
                    d.state = DroneAnimState.STRAFE_COMBAT
                    d.fireCooldown = 1.4f
                    audio.playSpatial(SoundEffect.DRONE_ALERT, d.pos, 0.95f)
                }
                continue
            }

            // Stagger / slip recovery
            if (d.staggerTimer > 0f) {
                d.staggerTimer -= dt
                d.pos = Vec3(d.pos.x + d.vel.x * dt, d.pos.y, d.pos.z + d.vel.z * dt)
                d.vel = d.vel * (1f - dt * 7f)
                if (d.staggerTimer <= 0f) {
                    d.state = DroneAnimState.STRAFE_COMBAT
                }
                continue
            }

            val waterSlow = (1f - (d.waterDepth * 0.45f).coerceIn(0f, 0.65f))
            val bossPhaseBoost = if (d.archetype == DroneArchetype.VAULT_BOSS && d.bossPhase >= 2) 1.24f else 1f
            val moveSpeed = (2.15f + alertLevel * 0.14f) * d.archetype.speedMul * bossPhaseBoost * waterSlow

            if (canSee) {
                if (!d.provoked) {
                    d.provoked = true
                    d.fireCooldown = if (d.archetype == DroneArchetype.STALKER) 0.85f else 1.15f
                    audio.playSpatial(SoundEffect.DRONE_ALERT, d.pos, 0.85f, if (d.archetype == DroneArchetype.VAULT_BOSS) 0.72f else 1f)
                }
                val bossThreatFloor = if (d.archetype == DroneArchetype.VAULT_BOSS) 0.72f else 0.32f
                maxCombatThreat = maxOf(maxCombatThreat, (1f - distToPlayer / 24f).coerceIn(bossThreatFloor, 1f))

                // Face player
                val dx = playerPos.x - d.pos.x
                val dz = playerPos.z - d.pos.z
                d.yaw = atan2(dx, dz)
                d.armRaise = (d.armRaise + dt * 4.5f).coerceAtMost(1f)

                val strafeFlipPeriod = when (d.archetype) {
                    DroneArchetype.STALKER -> 1.35f
                    DroneArchetype.AEGIS_HEAVY -> 3.1f
                    DroneArchetype.VAULT_BOSS -> if (d.bossPhase >= 2) 1.35f else 2.2f
                    DroneArchetype.SENTINEL -> 2.4f
                }
                d.stateTimer += dt
                if (d.stateTimer > strafeFlipPeriod) {
                    d.stateTimer = 0f
                    d.strafeDir = -d.strafeDir
                }

                // Move / strafe or brace in deep water
                if (d.waterDepth > 0.65f) {
                    d.state = DroneAnimState.WADE_BRACE
                } else {
                    d.state = if (d.burstRemaining > 0) DroneAnimState.AIM_FIRE else DroneAnimState.STRAFE_COMBAT
                }

                val dirLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
                val fx = dx / dirLen
                val fz = dz / dirLen
                val rx = fz * d.strafeDir
                val rz = -fx * d.strafeDir

                val (approach, strafeWeight) = when (d.archetype) {
                    DroneArchetype.STALKER -> (when {
                        distToPlayer > 9.5f -> 0.88f
                        distToPlayer < 4.5f -> -0.55f
                        else -> 0.15f
                    }) to 0.82f
                    DroneArchetype.AEGIS_HEAVY -> (when {
                        distToPlayer > 7.8f -> 0.72f
                        distToPlayer < 4.0f -> -0.25f
                        else -> 0.18f
                    }) to 0.38f
                    DroneArchetype.VAULT_BOSS -> (when {
                        distToPlayer > 9.0f -> 0.75f
                        distToPlayer < 4.8f -> -0.35f
                        else -> 0.10f
                    }) to (if (d.bossPhase >= 2) 0.78f else 0.56f)
                    DroneArchetype.SENTINEL -> (when {
                        distToPlayer > 13f -> 0.72f
                        distToPlayer < 6.0f -> -0.5f
                        else -> 0f
                    }) to 0.62f
                }
                val mx = (fx * approach + rx * strafeWeight) * moveSpeed
                val mz = (fz * approach + rz * strafeWeight) * moveSpeed
                tryMoveDrone(d, mx * dt, mz * dt, zone, boxes, panels, bulkheads)

                // Archetype-distinct combat bursts
                d.fireCooldown -= dt
                if (d.fireCooldown <= 0f) {
                    if (d.burstRemaining <= 0) {
                        d.burstRemaining = when (d.archetype) {
                            DroneArchetype.STALKER -> 3
                            DroneArchetype.AEGIS_HEAVY -> 2
                            DroneArchetype.VAULT_BOSS -> if (d.bossPhase >= 2) 4 else 3
                            DroneArchetype.SENTINEL -> if (alertLevel >= 3) 3 else 2
                        }
                    }
                    val muzzle = d.pos + Vec3(sin(d.yaw) * 0.48f * sc, 1.32f * sc, cos(d.yaw) * 0.48f * sc)
                    val aimVec = (playerEye - muzzle).normalized()
                    onDroneFire(d, muzzle, aimVec)
                    d.burstRemaining--
                    d.fireCooldown = if (d.burstRemaining > 0) {
                        when (d.archetype) {
                            DroneArchetype.STALKER -> 0.20f
                            DroneArchetype.AEGIS_HEAVY -> 0.38f
                            DroneArchetype.VAULT_BOSS -> if (d.bossPhase >= 2) 0.20f else 0.27f
                            DroneArchetype.SENTINEL -> 0.30f
                        }
                    } else {
                        when (d.archetype) {
                            DroneArchetype.STALKER -> (1.78f - alertLevel * 0.10f).coerceAtLeast(1.15f)
                            DroneArchetype.AEGIS_HEAVY -> (2.20f - alertLevel * 0.10f).coerceAtLeast(1.50f)
                            DroneArchetype.VAULT_BOSS -> if (d.bossPhase >= 2) 1.25f else 1.72f
                            DroneArchetype.SENTINEL -> (2.35f - alertLevel * 0.14f).coerceAtLeast(1.45f)
                        }
                    }
                }
            } else if (d.investigatePos != null) {
                d.state = DroneAnimState.INVESTIGATE
                d.armRaise = (d.armRaise - dt * 2f).coerceAtLeast(0.2f)
                val target = d.investigatePos!!
                val dx = target.x - d.pos.x
                val dz = target.z - d.pos.z
                val dist = sqrt(dx * dx + dz * dz)
                if (dist > 1.5f) {
                    d.yaw = atan2(dx, dz)
                    tryMoveDrone(d, (dx / dist) * moveSpeed * 0.75f * dt, (dz / dist) * moveSpeed * 0.75f * dt, zone, boxes, panels, bulkheads)
                } else {
                    d.investigatePos = null
                    d.state = DroneAnimState.PATROL
                }
            } else {
                // Patrol between homePos and patrolTarget
                d.state = DroneAnimState.PATROL
                d.armRaise = (d.armRaise - dt * 3f).coerceAtLeast(0f)
                d.stateTimer += dt
                val target = if (((d.stateTimer / 5.5f).toInt() % 2) == 0) d.patrolTarget else d.homePos
                val dx = target.x - d.pos.x
                val dz = target.z - d.pos.z
                val dist = sqrt(dx * dx + dz * dz)
                if (dist > 0.6f) {
                    d.yaw = atan2(dx, dz)
                    tryMoveDrone(d, (dx / dist) * moveSpeed * 0.55f * dt, (dz / dist) * moveSpeed * 0.55f * dt, zone, boxes, panels, bulkheads)
                }
            }

            // Apply breach inflow current push on living drones too!
            if (zone != null && zone.activeBreaches > 0 && d.waterDepth > 0.25f) {
                val away = (d.pos - zone.breachOrigin).normalized()
                tryMoveDrone(d, away.x * 1.4f * dt, away.z * 1.4f * dt, zone, boxes, panels, bulkheads)
            }
        }
        return maxCombatThreat
    }

    private fun tryMoveDrone(
        d: SecurityDrone,
        dx: Float,
        dz: Float,
        zone: WaterZone?,
        boxes: List<ArchitecturalBox>,
        panels: List<GlassPanel>,
        bulkheads: List<WatertightBulkhead>
    ) {
        val nx = d.pos.x + dx
        val nz = d.pos.z + dz
        val r = 0.55f
        if (zone != null) {
            if (nx < zone.bounds.minX + 0.9f || nx > zone.bounds.maxX - 0.9f ||
                nz < zone.bounds.minZ + 0.9f || nz > zone.bounds.maxZ - 0.9f
            ) return
        }
        for (b in boxes) {
            if (!b.solid || b.bounds.maxY <= d.pos.y + 0.42f || b.bounds.minY >= d.pos.y + 1.8f) continue
            if (b.bounds.containsXZ(nx, nz, r)) return
        }
        for (p in panels) {
            if (!p.isSolid || p.type == GlassType.FLOOR_BRIDGE || p.type == GlassType.GLASS_CEILING) continue
            if (p.bounds.maxY <= d.pos.y + 0.2f || p.bounds.minY >= d.pos.y + 1.8f) continue
            if (p.bounds.containsXZ(nx, nz, r)) return
        }
        for (bh in bulkheads) {
            if (!bh.isBlocking) continue
            if (bh.bounds.maxY <= d.pos.y + 0.2f || bh.bounds.minY >= d.pos.y + 1.8f) continue
            if (bh.bounds.containsXZ(nx, nz, r)) return
        }
        d.pos = Vec3(nx, d.pos.y, nz)
    }
}
