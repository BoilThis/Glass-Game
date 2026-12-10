package com.example.glassestate.engine

import com.example.glassestate.model.AABB
import com.example.glassestate.model.ActiveWaterfall
import com.example.glassestate.model.ArchitecturalBox
import com.example.glassestate.model.GlassPanel
import com.example.glassestate.model.GlassType
import com.example.glassestate.model.PropShape
import com.example.glassestate.model.SculptedProp
import com.example.glassestate.model.Vec3
import com.example.glassestate.model.WaterFlowMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * High-resolution (~0.48m cell) Bathymetric 2D Shallow-Water Fluid Solver per zone & story:
 * - Bakes stationary walls, columns, couches, tables, counters, bathtubs, and individual stair treads
 *   into per-cell bathymetric obstacle height `bedHeight[i]`
 * - Drives flow by true free-surface elevation `eta = bedHeight + depth`:
 *   - Low water physically splits and curves around couches, tables, walls, and pillars via tangential slip deflection
 *   - Rising water laps step-by-step up staircases and smoothly crests & submerges furniture once `eta > bedHeight`
 *   - Full-height structural walls, columns, and intact glass partitions remain solid barriers at all depths
 * - Generates obstacle contact meniscus foam rings, impact splash cues, and wake advection trails
 * - Supports 2F upper-deck grids with live cutout/shattered-floor drainage feeding 1F waterfalls below
 */
class WaterFluidGrid(
    val zoneId: Int,
    val bounds: AABB,
    val floorY: Float,
    val maxDepth: Float,
    val isUpperDeck: Boolean = false
) {
    val cols: Int = (bounds.sizeX / 0.48f).toInt().coerceIn(10, 62)
    val rows: Int = (bounds.sizeZ / 0.48f).toInt().coerceIn(12, 64)
    val cellSizeX: Float = bounds.sizeX / cols
    val cellSizeZ: Float = bounds.sizeZ / rows
    val floorArea: Float = (bounds.sizeX * bounds.sizeZ).coerceAtLeast(16f)

    private val count = cols * rows
    private val depth = FloatArray(count)
    private val nextDepth = FloatArray(count)
    private val velX = FloatArray(count)
    private val velZ = FloatArray(count)
    private val nextVelX = FloatArray(count)
    private val nextVelZ = FloatArray(count)
    private val foam = FloatArray(count)
    private val nextFoam = FloatArray(count)

    // Bathymetry & obstacle topology (rebuilt on level load + glass shatter)
    private val bedHeight = FloatArray(count)
    private val obstacleProx = FloatArray(count)
    private val drainMask = BooleanArray(count)
    private val blockPosX = BooleanArray(count)
    private val blockPosZ = BooleanArray(count)

    // Dual RGBA8 GPU streaming textures:
    // rgbaBuffer     -> uFluidMap: R = renderEta/maxDepth, G = velX, B = velZ, A = localDepth/maxDepth
    // auxRgbaBuffer  -> uFoamBedMap: R = foam, G = obstacleProx, B = bedHeight/maxDepth, A = drainMask
    val rgbaBuffer: ByteArray = ByteArray(count * 4)
    val auxRgbaBuffer: ByteArray = ByteArray(count * 4)

    // Drained 2F outflow samples accumulated during step() for feeding 1F below & emitting stair/cutout cascades
    data class DrainEvent(val x: Float, val z: Float, val volume: Float, val vx: Float, val vz: Float)
    val lastDrainEvents = ArrayList<DrainEvent>(24)

    // High-energy obstacle splash cues emitted when fast currents slam into furniture/walls
    data class ObstacleSplash(val x: Float, val y: Float, val z: Float, val vx: Float, val vz: Float)
    val lastObstacleSplashes = ArrayList<ObstacleSplash>(12)

    @Volatile var maxWaterLevel: Float = floorY - 0.35f
        private set
    @Volatile var meanWaterLevel: Float = floorY - 0.35f
        private set
    @Volatile var hasWater: Boolean = false
        private set

    fun clear() {
        depth.fill(0f)
        nextDepth.fill(0f)
        velX.fill(0f)
        velZ.fill(0f)
        nextVelX.fill(0f)
        nextVelZ.fill(0f)
        foam.fill(0f)
        nextFoam.fill(0f)
        lastDrainEvents.clear()
        lastObstacleSplashes.clear()
        maxWaterLevel = floorY - 0.35f
        meanWaterLevel = floorY - 0.35f
        hasWater = false
    }

    /**
     * Bakes stationary architecture (walls, pillars, couches, tables, beds, islands, bathtubs,
     * and individual staircase treads) into `bedHeight`, builds glass-divider directional barriers,
     * marks 2F floor cutouts & shattered 2F glass tiles as drain cells, and computes `obstacleProx`
     * for razor-sharp GPU meniscus foam rings!
     */
    fun bakeObstaclesAndBarriers(
        boxes: List<ArchitecturalBox>,
        sculptedProps: List<SculptedProp>,
        panels: List<GlassPanel>,
        cutouts: List<AABB> = emptyList()
    ) {
        bedHeight.fill(0f)
        obstacleProx.fill(0f)
        drainMask.fill(false)

        val solidBarrierH = maxDepth + 2.5f
        val maxRelevantY = floorY + (if (isUpperDeck) 3.85f else 3.92f)

        // 1. Rasterize stationary architectural boxes (walls, couches, tables, counters, beds, stair treads!)
        for (box in boxes) {
            if (box.zoneId != zoneId) continue
            val b = box.bounds
            // Ignore boxes outside this story's vertical envelope
            if (b.maxY <= floorY + 0.085f) continue // Skip thin area rugs & sub-floor slabs
            if (b.minY >= maxRelevantY) continue    // Skip 2F furniture on 1F grid or roof beams
            if (!isUpperDeck && b.minY > floorY + 3.85f) continue

            // Skip wall-mounted overhead fixtures (floating TVs, vanity mirrors, transom headers) that water flows under!
            val isStairOrLow = box.vaultable || (b.minY <= floorY + 0.62f)
            if (!isStairOrLow) continue
            // Skip purely decorative ultra-thin trim strips unless they are solid furniture/walls/stairs
            if (!box.solid && !box.vaultable && (b.sizeX < 0.14f || b.sizeZ < 0.14f)) continue

            val relTop = (b.maxY - floorY).coerceAtLeast(0f)
            val obstacleH = if (relTop >= 2.25f && !box.vaultable) solidBarrierH else relTop.coerceAtMost(maxDepth - 0.05f)

            val c0 = worldXToCol(b.minX + 0.02f)
            val c1 = worldXToCol(b.maxX - 0.02f)
            val r0 = worldZToRow(b.minZ + 0.02f)
            val r1 = worldZToRow(b.maxZ - 0.02f)
            for (r in r0..r1) {
                val rowOff = r * cols
                for (c in c0..c1) {
                    val idx = rowOff + c
                    if (obstacleH > bedHeight[idx]) {
                        bedHeight[idx] = obstacleH
                    }
                }
            }
        }

        // 2. Rasterize heavy stationary sculpted props inside this zone (fluted columns, freestanding tubs, indoor planters)
        for (p in sculptedProps) {
            if (p.zoneId != zoneId) continue
            val isHeavyObstacle = p.shape == PropShape.FLUTED_COLUMN ||
                p.shape == PropShape.OVAL_BASIN ||
                p.shape == PropShape.PLANTER_TREE
            if (!isHeavyObstacle) continue
            if (p.pos.y < floorY - 0.5f || p.pos.y > floorY + 2.6f) continue
            if (p.pos.x < bounds.minX || p.pos.x > bounds.maxX || p.pos.z < bounds.minZ || p.pos.z > bounds.maxZ) continue

            val halfX: Float
            val halfZ: Float
            val obsH: Float
            when (p.shape) {
                PropShape.FLUTED_COLUMN -> {
                    halfX = p.scale.x * 0.45f
                    halfZ = p.scale.z * 0.45f
                    obsH = solidBarrierH
                }
                PropShape.OVAL_BASIN -> {
                    // Only floor-standing bathtubs (skip small vanity sink bowls high off floor)
                    if (p.pos.y > floorY + 0.85f) continue
                    halfX = p.scale.x * 0.46f
                    halfZ = p.scale.z * 0.46f
                    obsH = (p.pos.y + p.scale.y * 0.5f - floorY).coerceIn(0.45f, 0.95f)
                }
                else -> {
                    // Indoor planter tub base
                    halfX = p.scale.x * 0.34f
                    halfZ = p.scale.z * 0.34f
                    obsH = 0.72f
                }
            }

            val c0 = worldXToCol(p.pos.x - halfX)
            val c1 = worldXToCol(p.pos.x + halfX)
            val r0 = worldZToRow(p.pos.z - halfZ)
            val r1 = worldZToRow(p.pos.z + halfZ)
            for (r in r0..r1) {
                val rowOff = r * cols
                for (c in c0..c1) {
                    val idx = rowOff + c
                    if (obsH > bedHeight[idx]) bedHeight[idx] = obsH
                }
            }
        }

        // 3. Mark 2F floor cutouts (stairwells & double-height atrium overlooks) as open drain chutes!
        if (isUpperDeck) {
            for (cut in cutouts) {
                val c0 = worldXToCol(cut.minX + 0.04f)
                val c1 = worldXToCol(cut.maxX - 0.04f)
                val r0 = worldZToRow(cut.minZ + 0.04f)
                val r1 = worldZToRow(cut.maxZ - 0.04f)
                for (r in r0..r1) {
                    val rowOff = r * cols
                    for (c in c0..c1) {
                        drainMask[rowOff + c] = true
                        bedHeight[rowOff + c] = 0f
                    }
                }
            }
        }

        // 4. Rebuild live glass-panel barriers & shattered-2F-floor drains
        rebuildBarriers(panels, cutouts)
    }

    /**
     * Rebuilds the directional glass barrier mask (and on 2F decks, marks any newly shattered 2F glass
     * floor panes as open drain holes so upstairs water immediately starts pouring through!).
     */
    fun rebuildBarriers(panels: List<GlassPanel>, cutouts: List<AABB> = emptyList()) {
        blockPosX.fill(false)
        blockPosZ.fill(false)

        if (isUpperDeck && cutouts.isNotEmpty()) {
            drainMask.fill(false)
            for (cut in cutouts) {
                val c0 = worldXToCol(cut.minX + 0.04f)
                val c1 = worldXToCol(cut.maxX - 0.04f)
                val r0 = worldZToRow(cut.minZ + 0.04f)
                val r1 = worldZToRow(cut.maxZ - 0.04f)
                for (r in r0..r1) {
                    val rowOff = r * cols
                    for (c in c0..c1) drainMask[rowOff + c] = true
                }
            }
        }

        for (p in panels) {
            if (p.zoneId != zoneId) continue
            val b = p.bounds

            // Shattered 2F glass floor panes become live vertical waterfalls down into 1F!
            if (isUpperDeck && p.type == GlassType.FLOOR_BRIDGE && !p.isSolid && abs(b.centerY - floorY) < 0.45f) {
                val c0 = worldXToCol(b.minX + 0.08f)
                val c1 = worldXToCol(b.maxX - 0.08f)
                val r0 = worldZToRow(b.minZ + 0.08f)
                val r1 = worldZToRow(b.maxZ - 0.08f)
                for (r in r0..r1) {
                    val rowOff = r * cols
                    for (c in c0..c1) {
                        drainMask[rowOff + c] = true
                        bedHeight[rowOff + c] = 0f
                    }
                }
                continue
            }

            if (!p.isSolid) continue
            // Only vertical interior dividers / walls block horizontal floor water flow
            if (p.type != GlassType.TUNNEL_DIVIDER &&
                p.type != GlassType.MANSION_INTERIOR &&
                p.type != GlassType.TUNNEL_INTERIOR
            ) continue
            // Match story level strictly (1F partitions vs 2F partitions)
            if (b.minY > floorY + 2.2f || b.maxY < floorY + 0.35f) continue

            if (p.normalAxis == 0) {
                val edgeCol = floor((b.centerX - bounds.minX) / cellSizeX - 0.5f).toInt().coerceIn(0, cols - 2)
                val r0 = worldZToRow(b.minZ)
                val r1 = worldZToRow(b.maxZ)
                for (r in r0..r1) {
                    blockPosX[r * cols + edgeCol] = true
                }
            } else if (p.normalAxis == 2) {
                val edgeRow = floor((b.centerZ - bounds.minZ) / cellSizeZ - 0.5f).toInt().coerceIn(0, rows - 2)
                val c0 = worldXToCol(b.minX)
                val c1 = worldXToCol(b.maxX)
                for (c in c0..c1) {
                    blockPosZ[edgeRow * cols + c] = true
                }
            }
        }

        recomputeObstacleProximity()
    }

    /** Computes per-cell proximity [0..1] to walls, furniture edges, stair risers & glass dividers for crisp contact foam. */
    private fun recomputeObstacleProximity() {
        obstacleProx.fill(0f)
        for (r in 0 until rows) {
            val rowOff = r * cols
            for (c in 0 until cols) {
                val i = rowOff + c
                var prox = 0f
                if (c == 0 || c == cols - 1 || r == 0 || r == rows - 1) prox = 0.85f
                if (c < cols - 1 && blockPosX[i]) prox = max(prox, 1.0f)
                if (c > 0 && blockPosX[i - 1]) prox = max(prox, 1.0f)
                if (r < rows - 1 && blockPosZ[i]) prox = max(prox, 1.0f)
                if (r > 0 && blockPosZ[i - cols]) prox = max(prox, 1.0f)

                val bi = bedHeight[i]
                if (c < cols - 1 && abs(bi - bedHeight[i + 1]) > 0.14f) prox = max(prox, 1.0f)
                if (c > 0 && abs(bi - bedHeight[i - 1]) > 0.14f) prox = max(prox, 1.0f)
                if (r < rows - 1 && abs(bi - bedHeight[i + cols]) > 0.14f) prox = max(prox, 1.0f)
                if (r > 0 && abs(bi - bedHeight[i - cols]) > 0.14f) prox = max(prox, 1.0f)

                if (drainMask[i]) prox = max(prox, 0.90f)
                obstacleProx[i] = prox
            }
        }
        // Soft 1-ring halo so shoreline foam feathers organically 1 cell around obstacles
        val copy = obstacleProx.copyOf()
        for (r in 1 until rows - 1) {
            val rowOff = r * cols
            for (c in 1 until cols - 1) {
                val i = rowOff + c
                val nbr = max(
                    max(copy[i - 1], copy[i + 1]),
                    max(copy[i - cols], copy[i + cols])
                )
                obstacleProx[i] = max(copy[i], nbr * 0.42f)
            }
        }
    }

    /**
     * Injects Torricelli hydrostatic inflow volume, directional momentum, and plunge-pool foam
     * from a shattered outer ocean hex wall, skylight hex ceiling, or 1F ocean floor bridge.
     */
    fun injectBreach(
        panel: GlassPanel,
        oceanSurfaceY: Float,
        alertLevel: Int,
        dt: Float,
        pumpStrainFactor: Float = 1f,
        clusterBoost: Float = 1f,
        mergeDirX: Float = 0f,
        mergeDirY: Float = 0f,
        mergeStrength: Float = 0f
    ): ActiveWaterfall {
        val b = panel.bounds
        val isFloorGeyser = panel.type == GlassType.FLOOR_BRIDGE && panel.inflowNormal.y > 0.5f
        val isCeiling = !isFloorGeyser && (panel.type == GlassType.GLASS_CEILING || panel.inflowNormal.y < -0.5f)
        val breachOrigin = when {
            isFloorGeyser -> Vec3(b.centerX, floorY, b.centerZ)
            else -> Vec3(b.centerX, b.centerY, b.centerZ)
        }

        val (apertureW, apertureH) = when {
            isFloorGeyser -> b.sizeX to b.sizeZ
            isCeiling -> b.sizeX to b.sizeZ
            panel.normalAxis == 0 -> b.sizeZ to b.sizeY
            else -> b.sizeX to b.sizeY
        }

        val probeX = (breachOrigin.x + panel.inflowNormal.x * 0.85f).coerceIn(bounds.minX + 0.2f, bounds.maxX - 0.2f)
        val probeZ = (breachOrigin.z + panel.inflowNormal.z * 0.85f).coerceIn(bounds.minZ + 0.2f, bounds.maxZ - 0.2f)
        val localWaterY = waterHeightAt(probeX, probeZ)

        val effectiveBackY = max(breachOrigin.y, localWaterY)
        val headHeight = (oceanSurfaceY - effectiveBackY).coerceAtLeast(0.85f)
        val submergedFrac = when {
            isFloorGeyser -> ((localWaterY - floorY) / 1.85f).coerceIn(0f, 1f)
            else -> ((localWaterY - b.minY) / max(0.65f, b.sizeY)).coerceIn(0f, 1f)
        }
        val clusterVelGain = (1f + (clusterBoost - 1f) * 0.24f).coerceIn(1f, 1.28f)
        val jetSpeed = (sqrt(2f * 9.81f * headHeight) * 0.62f * 0.82f * clusterVelGain * (1f - submergedFrac * 0.50f)).coerceIn(2.0f, 8.2f)

        val targetY = max(floorY, localWaterY)
        val impactPos = if (isFloorGeyser || isCeiling) {
            Vec3(
                breachOrigin.x.coerceIn(bounds.minX + 0.35f, bounds.maxX - 0.35f),
                targetY,
                breachOrigin.z.coerceIn(bounds.minZ + 0.35f, bounds.maxZ - 0.35f)
            )
        } else {
            val dropH = (breachOrigin.y - targetY).coerceAtLeast(0.18f)
            val fallTime = sqrt(2f * dropH / 9.81f)
            val horizTravel = (jetSpeed * fallTime * (1f - submergedFrac * 0.65f)).coerceIn(0.68f, 4.3f)
            Vec3(
                (breachOrigin.x + panel.inflowNormal.x * horizTravel).coerceIn(bounds.minX + 0.35f, bounds.maxX - 0.35f),
                targetY,
                (breachOrigin.z + panel.inflowNormal.z * horizTravel).coerceIn(bounds.minZ + 0.35f, bounds.maxZ - 0.35f)
            )
        }

        // Physical volume conservation scaled cleanly to cell area (~0.48m cells)
        val cCenter = worldXToCol(impactPos.x)
        val rCenter = worldZToRow(impactPos.z)
        val cellArea = (cellSizeX * cellSizeZ).coerceAtLeast(0.15f)
        val modeBoost = if (isFloorGeyser) 1.22f else 0.96f
        val clusterVolGain = (1f + (clusterBoost - 1f) * 0.28f).coerceIn(1f, 1.32f)
        val physicalVolPerSec = (0.044f + alertLevel * 0.0042f) * floorArea * 0.185f * modeBoost * clusterVolGain * pumpStrainFactor * (1f - submergedFrac * 0.28f)
        val addH = ((physicalVolPerSec / cellArea) * dt).coerceAtMost(0.55f)

        for (dr in -1..1) {
            val r = rCenter + dr
            if (r !in 0 until rows) continue
            for (dc in -1..1) {
                val c = cCenter + dc
                if (c !in 0 until cols) continue
                val idx = r * cols + c
                if (bedHeight[idx] > maxDepth + 0.5f) continue // Never inject inside a solid full-height wall!
                val w = if (dc == 0 && dr == 0) 0.40f else if (dc == 0 || dr == 0) 0.11f else 0.04f
                val maxLocalDepth = (maxDepth - bedHeight[idx]).coerceAtLeast(0f)
                depth[idx] = (depth[idx] + addH * w).coerceAtMost(maxLocalDepth)
                if (isCeiling || isFloorGeyser) {
                    val rx = (c - cCenter).toFloat()
                    val rz = (r - rCenter).toFloat()
                    val rl = sqrt(rx * rx + rz * rz).coerceAtLeast(0.5f)
                    val radialSpeed = if (isFloorGeyser) 3.4f else 2.85f
                    velX[idx] = (velX[idx] + (rx / rl) * radialSpeed * dt).coerceIn(-4.4f, 4.4f)
                    velZ[idx] = (velZ[idx] + (rz / rl) * radialSpeed * dt).coerceIn(-4.4f, 4.4f)
                } else {
                    velX[idx] = (velX[idx] + panel.inflowNormal.x * jetSpeed * 1.30f * dt).coerceIn(-4.6f, 4.6f)
                    velZ[idx] = (velZ[idx] + panel.inflowNormal.z * jetSpeed * 1.30f * dt).coerceIn(-4.6f, 4.6f)
                }
                val foamMul = if (isFloorGeyser) 4.8f else 4.2f
                foam[idx] = (foam[idx] + (1.35f * w + 0.38f) * dt * foamMul).coerceAtMost(1.0f)
            }
        }

        val flowMode = when {
            isFloorGeyser -> WaterFlowMode.FLOOR_UPWELLING_GEYSER
            isCeiling -> WaterFlowMode.CEILING_HEX_CASCADE
            else -> WaterFlowMode.WALL_HEX_STREAM
        }

        return ActiveWaterfall(
            panelId = panel.id,
            zoneId = zoneId,
            origin = breachOrigin,
            inflowNormal = panel.inflowNormal,
            width = min(apertureW, apertureH).coerceIn(0.65f, 2.8f),
            jetSpeed = jetSpeed,
            impactPos = impactPos,
            isCeiling = isCeiling,
            submergedFraction = submergedFrac,
            mode = flowMode,
            clusterBoost = clusterBoost,
            apertureWidth = apertureW.coerceAtLeast(0.35f),
            apertureHeight = apertureH.coerceAtLeast(0.35f),
            mergeDirX = mergeDirX,
            mergeDirY = mergeDirY,
            mergeStrength = mergeStrength
        )
    }

    /** Injects a tiny pressurized warning puddle beneath a cracked (not yet shattered) outer hex panel. */
    fun injectPinholeTrickle(worldX: Float, worldZ: Float, amount: Float, pushX: Float, pushZ: Float) {
        val c = worldXToCol(worldX)
        val r = worldZToRow(worldZ)
        val idx = r * cols + c
        if (bedHeight[idx] > maxDepth + 0.5f) return
        depth[idx] = (depth[idx] + amount).coerceAtMost(0.18f)
        velX[idx] = (velX[idx] + pushX).coerceIn(-1.4f, 1.4f)
        velZ[idx] = (velZ[idx] + pushZ).coerceIn(-1.4f, 1.4f)
        foam[idx] = (foam[idx] + 0.08f).coerceAtMost(0.55f)
    }

    /** Injects spillover / dam-break surge / 2F-to-1F cascade water at (worldX, worldZ). */
    fun injectSpillAt(worldX: Float, worldZ: Float, amount: Float, pushX: Float, pushZ: Float, foamBoost: Float = 0.22f) {
        val c = worldXToCol(worldX)
        val r = worldZToRow(worldZ)
        for (dc in -1..1) {
            val cc = (c + dc).coerceIn(0, cols - 1)
            val idx = r * cols + cc
            if (bedHeight[idx] > maxDepth + 0.5f) continue
            val maxLocal = (maxDepth - bedHeight[idx]).coerceAtLeast(0f)
            depth[idx] = (depth[idx] + amount * (if (dc == 0) 0.50f else 0.25f)).coerceAtMost(maxLocal)
            velX[idx] = (velX[idx] + pushX).coerceIn(-4.4f, 4.4f)
            velZ[idx] = (velZ[idx] + pushZ).coerceIn(-4.4f, 4.4f)
            foam[idx] = (foam[idx] + foamBoost).coerceAtMost(1f)
        }
    }

    /** Extracts water from upstream cells near a bulkhead portal so dam-break surges conserve volume. */
    fun extractSpillAt(worldX: Float, worldZ: Float, requestedAmount: Float, pullX: Float, pullZ: Float): Float {
        if (!hasWater || requestedAmount <= 0f) return 0f
        val c = worldXToCol(worldX)
        val r = worldZToRow(worldZ)
        var removed = 0f
        for (dc in -1..1) {
            val cc = (c + dc).coerceIn(0, cols - 1)
            val idx = r * cols + cc
            val w = if (dc == 0) 0.50f else 0.25f
            val want = requestedAmount * w
            val take = min(depth[idx], want)
            depth[idx] -= take
            removed += take
            if (take > 0.0005f) {
                velX[idx] = (velX[idx] + pullX).coerceIn(-4.2f, 4.2f)
                velZ[idx] = (velZ[idx] + pullZ).coerceIn(-4.2f, 4.2f)
                foam[idx] = (foam[idx] + 0.14f).coerceAtMost(1f)
            }
        }
        return removed
    }

    /** Emergency bilge pump drainage with inward vortex suction around the brass sump. */
    fun drainUniform(ratePerSec: Float, sumpX: Float, sumpZ: Float, dt: Float): Boolean {
        if (!hasWater) return false
        val drop = ratePerSec * dt
        var anyLeft = false
        for (r in 0 until rows) {
            val cellZ = bounds.minZ + (r + 0.5f) * cellSizeZ
            val rowOff = r * cols
            for (c in 0 until cols) {
                val i = rowOff + c
                val d = depth[i]
                if (d <= 0.004f) {
                    depth[i] = 0f
                    continue
                }
                val nd = (d - drop).coerceAtLeast(0f)
                depth[i] = nd
                if (nd > 0.008f) {
                    anyLeft = true
                    val cellX = bounds.minX + (c + 0.5f) * cellSizeX
                    val dx = sumpX - cellX
                    val dz = sumpZ - cellZ
                    val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.45f)
                    val pull = (2.2f / (1f + dist * 0.28f)) * dt
                    val invD = 1f / dist
                    val swirl = if (dist < 3.6f) 0.65f else 0.15f
                    velX[i] = (velX[i] + (dx * invD - dz * invD * swirl) * pull).coerceIn(-3.6f, 3.6f)
                    velZ[i] = (velZ[i] + (dz * invD + dx * invD * swirl) * pull).coerceIn(-3.6f, 3.6f)
                    if (dist < 2.2f) {
                        foam[i] = (foam[i] + 0.45f * dt).coerceAtMost(0.88f)
                    }
                }
            }
        }
        return anyLeft
    }

    /** Injects a directional V-shaped Kelvin wake behind a wading player, drone, or floating object. */
    fun injectWake(worldX: Float, worldZ: Float, moveVx: Float, moveVz: Float, strength: Float = 1.0f, dt: Float = 0.016f) {
        if (!hasWater) return
        val c = worldXToCol(worldX)
        val r = worldZToRow(worldZ)
        val idx = r * cols + c
        if (depth[idx] <= 0.02f) return

        val speed = sqrt(moveVx * moveVx + moveVz * moveVz)
        if (speed < 0.22f) return
        val dirX = moveVx / speed
        val dirZ = moveVz / speed
        val perpX = -dirZ
        val perpZ = dirX

        val wakePower = (speed * 0.55f * strength).coerceAtMost(2.8f)
        // Center bow foam & forward push
        foam[idx] = (foam[idx] + wakePower * 0.55f * dt * 6f).coerceAtMost(1f)
        velX[idx] = (velX[idx] + dirX * wakePower * 0.45f).coerceIn(-4.2f, 4.2f)
        velZ[idx] = (velZ[idx] + dirZ * wakePower * 0.45f).coerceIn(-4.2f, 4.2f)

        // Splayed V-wake shoulders pushing outward perpendicular to travel direction!
        for (side in floatArrayOf(-1f, 1f)) {
            val sx = worldX - dirX * 0.36f + perpX * side * 0.42f
            val sz = worldZ - dirZ * 0.36f + perpZ * side * 0.42f
            val sc = worldXToCol(sx)
            val sr = worldZToRow(sz)
            val sIdx = sr * cols + sc
            if (depth[sIdx] > 0.02f) {
                velX[sIdx] = (velX[sIdx] + (perpX * side * 0.85f + dirX * 0.22f) * wakePower * 0.52f).coerceIn(-4.2f, 4.2f)
                velZ[sIdx] = (velZ[sIdx] + (perpZ * side * 0.85f + dirZ * 0.22f) * wakePower * 0.52f).coerceIn(-4.2f, 4.2f)
                foam[sIdx] = (foam[sIdx] + wakePower * 0.38f * dt * 6f).coerceAtMost(1f)
            }
        }
    }

    /** Adds localized foam & slight radial ripple velocity from footsteps, bullets, drone downwash, or splashes. */
    fun disturbAt(worldX: Float, worldZ: Float, foamBoost: Float, radialImpulse: Float) {
        if (!hasWater) return
        val c = worldXToCol(worldX)
        val r = worldZToRow(worldZ)
        val idx = r * cols + c
        if (depth[idx] <= 0.02f) return
        foam[idx] = (foam[idx] + foamBoost).coerceAtMost(1f)
        if (c > 0) velX[idx - 1] = (velX[idx - 1] - radialImpulse).coerceIn(-4f, 4f)
        if (c < cols - 1) velX[idx + 1] = (velX[idx + 1] + radialImpulse).coerceIn(-4f, 4f)
        if (r > 0) velZ[idx - cols] = (velZ[idx - cols] - radialImpulse).coerceIn(-4f, 4f)
        if (r < rows - 1) velZ[idx + cols] = (velZ[idx + cols] + radialImpulse).coerceIn(-4f, 4f)
    }

    /**
     * Advances bathymetric free-surface shallow-water flow:
     * 1. Free-surface elevation gradient (`eta = bedHeight + depth`) with wet/dry obstacle blocking
     * 2. Tangential slip-boundary deflection so currents visibly split & curve around couches, tables, walls & pillars
     * 3. Obstacle contact foam & high-speed impact splash detection
     * 4. Semi-Lagrangian velocity & foam advection
     * 5. 2F cutout/shattered-floor drainage into 1F cascade events
     */
    fun step(dt: Float) {
        val subDt = dt.coerceAtMost(0.030f)
        lastDrainEvents.clear()
        lastObstacleSplashes.clear()

        var anyWet = false
        for (i in 0 until count) {
            if (depth[i] > 0.004f) {
                anyWet = true
                break
            }
        }
        if (!anyWet) {
            hasWater = false
            maxWaterLevel = floorY - 0.35f
            meanWaterLevel = floorY - 0.35f
            return
        }
        hasWater = true

        // Two micro-substeps keep ~0.48m cells crisp, responsive, and unconditionally stable
        val steps = 2
        val hDt = subDt / steps
        val flowRate = (hDt * 12.8f).coerceAtMost(0.22f)
        val velAccel = hDt * 13.5f
        val damping = (1f - hDt * 1.35f).coerceIn(0.72f, 0.995f)

        for (sub in 0 until steps) {
            System.arraycopy(depth, 0, nextDepth, 0, count)

            for (r in 0 until rows) {
                val rowOff = r * cols
                for (c in 0 until cols) {
                    val i = rowOff + c
                    val dI = depth[i]
                    val bI = bedHeight[i]
                    val etaI = bI + dI

                    // ---------------------------------------------------------
                    // +X edge interaction (cell i <-> cell j = i + 1)
                    // ---------------------------------------------------------
                    if (c < cols - 1) {
                        val j = i + 1
                        val dJ = depth[j]
                        val bJ = bedHeight[j]
                        val etaJ = bJ + dJ

                        if (blockPosX[i]) {
                            // Intact glass wall: reflect normal velocity & deflect tangentially along Z!
                            if (dI > 0.03f && velX[i] > 0.18f) {
                                val slipSign = tangentialSlipSignZ(r, c, i)
                                velZ[i] = (velZ[i] + velX[i] * 0.58f * slipSign).coerceIn(-4.2f, 4.2f)
                                foam[i] = (foam[i] + velX[i] * 0.22f * hDt).coerceAtMost(1f)
                                velX[i] *= -0.22f
                            }
                            if (dJ > 0.03f && velX[j] < -0.18f) {
                                val slipSign = tangentialSlipSignZ(r, c + 1, j)
                                velZ[j] = (velZ[j] + abs(velX[j]) * 0.58f * slipSign).coerceIn(-4.2f, 4.2f)
                                foam[j] = (foam[j] + abs(velX[j]) * 0.22f * hDt).coerceAtMost(1f)
                                velX[j] *= -0.22f
                            }
                        } else if (dI > 0.004f || dJ > 0.004f) {
                            val iBlockedByJ = dI > 0.004f && dJ <= 0.004f && etaI <= bJ + 0.008f
                            val jBlockedByI = dJ > 0.004f && dI <= 0.004f && etaJ <= bI + 0.008f

                            if (iBlockedByJ) {
                                // Water in i hits obstacle face of j (couch, table, wall, or higher stair step!)
                                val impactVx = velX[i]
                                if (impactVx > 0.12f) {
                                    val slipSign = tangentialSlipSignZ(r, c, i)
                                    velZ[i] = (velZ[i] + impactVx * 0.72f * slipSign).coerceIn(-4.4f, 4.4f)
                                    foam[i] = (foam[i] + impactVx * 0.42f * hDt).coerceAtMost(1f)
                                    if (sub == 0 && impactVx > 1.55f && lastObstacleSplashes.size < 10) {
                                        lastObstacleSplashes += ObstacleSplash(
                                            bounds.minX + (c + 0.95f) * cellSizeX,
                                            floorY + etaI,
                                            bounds.minZ + (r + 0.5f) * cellSizeZ,
                                            -impactVx * 0.35f, velZ[i] * 0.6f
                                        )
                                    }
                                    velX[i] = -impactVx * 0.18f
                                } else if (dI > 0.04f) {
                                    foam[i] = (foam[i] + 0.08f * hDt).coerceAtMost(0.75f)
                                }
                            } else if (jBlockedByI) {
                                // Water in j hits obstacle face of i
                                val impactVx = -velX[j]
                                if (impactVx > 0.12f) {
                                    val slipSign = tangentialSlipSignZ(r, c + 1, j)
                                    velZ[j] = (velZ[j] + impactVx * 0.72f * slipSign).coerceIn(-4.4f, 4.4f)
                                    foam[j] = (foam[j] + impactVx * 0.42f * hDt).coerceAtMost(1f)
                                    if (sub == 0 && impactVx > 1.55f && lastObstacleSplashes.size < 10) {
                                        lastObstacleSplashes += ObstacleSplash(
                                            bounds.minX + (c + 1.05f) * cellSizeX,
                                            floorY + etaJ,
                                            bounds.minZ + (r + 0.5f) * cellSizeZ,
                                            impactVx * 0.35f, velZ[j] * 0.6f
                                        )
                                    }
                                    velX[j] = impactVx * 0.18f
                                } else if (dJ > 0.04f) {
                                    foam[j] = (foam[j] + 0.08f * hDt).coerceAtMost(0.75f)
                                }
                            } else {
                                // Open flow or water cresting OVER furniture/stair tread!
                                val diff = when {
                                    dJ <= 0.004f -> etaI - bJ
                                    dI <= 0.004f -> -(etaJ - bI)
                                    else -> etaI - etaJ
                                }
                                if (abs(diff) > 0.0012f) {
                                    val submergedDrag = if (bI > 0.15f || bJ > 0.15f) 0.78f else 1.0f
                                    val rawFlux = diff * flowRate * submergedDrag
                                    val flux = rawFlux.coerceIn(-dJ * 0.24f, dI * 0.24f)
                                    nextDepth[i] -= flux
                                    nextDepth[j] += flux
                                    val dv = diff * velAccel * submergedDrag
                                    velX[i] += dv
                                    velX[j] += dv
                                    if (abs(diff) > 0.065f || abs(bI - bJ) > 0.18f) {
                                        val boreFoam = (abs(diff) * 0.95f * hDt).coerceAtMost(0.28f)
                                        foam[i] = (foam[i] + boreFoam).coerceAtMost(1f)
                                        foam[j] = (foam[j] + boreFoam).coerceAtMost(1f)
                                    }
                                }
                            }
                        }
                    }

                    // ---------------------------------------------------------
                    // +Z edge interaction (cell i <-> cell j = i + cols)
                    // ---------------------------------------------------------
                    if (r < rows - 1) {
                        val j = i + cols
                        val dJ = depth[j]
                        val bJ = bedHeight[j]
                        val etaJ = bJ + dJ

                        if (blockPosZ[i]) {
                            if (dI > 0.03f && velZ[i] > 0.18f) {
                                val slipSign = tangentialSlipSignX(r, c, i)
                                velX[i] = (velX[i] + velZ[i] * 0.58f * slipSign).coerceIn(-4.2f, 4.2f)
                                foam[i] = (foam[i] + velZ[i] * 0.22f * hDt).coerceAtMost(1f)
                                velZ[i] *= -0.22f
                            }
                            if (dJ > 0.03f && velZ[j] < -0.18f) {
                                val slipSign = tangentialSlipSignX(r + 1, c, j)
                                velX[j] = (velX[j] + abs(velZ[j]) * 0.58f * slipSign).coerceIn(-4.2f, 4.2f)
                                foam[j] = (foam[j] + abs(velZ[j]) * 0.22f * hDt).coerceAtMost(1f)
                                velZ[j] *= -0.22f
                            }
                        } else if (dI > 0.004f || dJ > 0.004f) {
                            val iBlockedByJ = dI > 0.004f && dJ <= 0.004f && etaI <= bJ + 0.008f
                            val jBlockedByI = dJ > 0.004f && dI <= 0.004f && etaJ <= bI + 0.008f

                            if (iBlockedByJ) {
                                val impactVz = velZ[i]
                                if (impactVz > 0.12f) {
                                    val slipSign = tangentialSlipSignX(r, c, i)
                                    velX[i] = (velX[i] + impactVz * 0.72f * slipSign).coerceIn(-4.4f, 4.4f)
                                    foam[i] = (foam[i] + impactVz * 0.42f * hDt).coerceAtMost(1f)
                                    if (sub == 0 && impactVz > 1.55f && lastObstacleSplashes.size < 10) {
                                        lastObstacleSplashes += ObstacleSplash(
                                            bounds.minX + (c + 0.5f) * cellSizeX,
                                            floorY + etaI,
                                            bounds.minZ + (r + 0.95f) * cellSizeZ,
                                            velX[i] * 0.6f, -impactVz * 0.35f
                                        )
                                    }
                                    velZ[i] = -impactVz * 0.18f
                                } else if (dI > 0.04f) {
                                    foam[i] = (foam[i] + 0.08f * hDt).coerceAtMost(0.75f)
                                }
                            } else if (jBlockedByI) {
                                val impactVz = -velZ[j]
                                if (impactVz > 0.12f) {
                                    val slipSign = tangentialSlipSignX(r + 1, c, j)
                                    velX[j] = (velX[j] + impactVz * 0.72f * slipSign).coerceIn(-4.4f, 4.4f)
                                    foam[j] = (foam[j] + impactVz * 0.42f * hDt).coerceAtMost(1f)
                                    if (sub == 0 && impactVz > 1.55f && lastObstacleSplashes.size < 10) {
                                        lastObstacleSplashes += ObstacleSplash(
                                            bounds.minX + (c + 0.5f) * cellSizeX,
                                            floorY + etaJ,
                                            bounds.minZ + (r + 1.05f) * cellSizeZ,
                                            velX[j] * 0.6f, impactVz * 0.35f
                                        )
                                    }
                                    velZ[j] = impactVz * 0.18f
                                } else if (dJ > 0.04f) {
                                    foam[j] = (foam[j] + 0.08f * hDt).coerceAtMost(0.75f)
                                }
                            } else {
                                val diff = when {
                                    dJ <= 0.004f -> etaI - bJ
                                    dI <= 0.004f -> -(etaJ - bI)
                                    else -> etaI - etaJ
                                }
                                if (abs(diff) > 0.0012f) {
                                    val submergedDrag = if (bI > 0.15f || bJ > 0.15f) 0.78f else 1.0f
                                    val rawFlux = diff * flowRate * submergedDrag
                                    val flux = rawFlux.coerceIn(-dJ * 0.24f, dI * 0.24f)
                                    nextDepth[i] -= flux
                                    nextDepth[j] += flux
                                    val dv = diff * velAccel * submergedDrag
                                    velZ[i] += dv
                                    velZ[j] += dv
                                    if (abs(diff) > 0.065f || abs(bI - bJ) > 0.18f) {
                                        val boreFoam = (abs(diff) * 0.95f * hDt).coerceAtMost(0.28f)
                                        foam[i] = (foam[i] + boreFoam).coerceAtMost(1f)
                                        foam[j] = (foam[j] + boreFoam).coerceAtMost(1f)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Commit depths & apply damping + 2F open cutout/shattered-floor drainage
            for (r in 0 until rows) {
                val rowOff = r * cols
                for (c in 0 until cols) {
                    val i = rowOff + c
                    val maxLocal = (maxDepth - bedHeight[i]).coerceAtLeast(0f)
                    var nh = nextDepth[i].coerceIn(0f, maxLocal)

                    if (isUpperDeck && drainMask[i] && nh > 0.003f) {
                        val drained = nh * (hDt * 9.5f).coerceAtMost(0.75f)
                        nh = (nh - drained).coerceAtLeast(0f)
                        if (drained > 0.0015f) {
                            lastDrainEvents += DrainEvent(
                                x = bounds.minX + (c + 0.5f) * cellSizeX,
                                z = bounds.minZ + (r + 0.5f) * cellSizeZ,
                                volume = drained,
                                vx = velX[i],
                                vz = velZ[i]
                            )
                        }
                    }

                    depth[i] = nh
                    val localDrag = if (bedHeight[i] > 0.15f && nh < 0.25f) damping * 0.94f else damping
                    velX[i] = if (nh > 0.006f) (velX[i] * localDrag).coerceIn(-4.4f, 4.4f) else 0f
                    velZ[i] = if (nh > 0.006f) (velZ[i] * localDrag).coerceIn(-4.4f, 4.4f) else 0f
                }
            }
        }

        // 2. Semi-Lagrangian velocity + foam advection so currents visibly curl & carry wakes downstream!
        var maxEta = 0f
        var sumEta = 0f
        var wetCells = 0
        val foamDecay = (1f - subDt * 0.34f).coerceIn(0.8f, 0.995f)

        for (r in 0 until rows) {
            val rowOff = r * cols
            for (c in 0 until cols) {
                val i = rowOff + c
                val d = depth[i]
                if (d > 0.005f) {
                    val eta = bedHeight[i] + d
                    if (eta > maxEta) maxEta = eta
                    sumEta += eta
                    wetCells++

                    val srcC = (c - velX[i] * subDt / cellSizeX).coerceIn(0f, (cols - 1).toFloat())
                    val srcR = (r - velZ[i] * subDt / cellSizeZ).coerceIn(0f, (rows - 1).toFloat())
                    val c0 = srcC.toInt().coerceIn(0, cols - 1)
                    val r0 = srcR.toInt().coerceIn(0, rows - 1)
                    val srcIdx = r0 * cols + c0
                    val advFoam = foam[srcIdx]
                    nextFoam[i] = (advFoam * foamDecay).coerceIn(0f, 1f)
                    // Gentle velocity advection preserves curving vortex inertia around couches & pillars
                    nextVelX[i] = velX[i] * 0.72f + velX[srcIdx] * 0.28f
                    nextVelZ[i] = velZ[i] * 0.72f + velZ[srcIdx] * 0.28f
                } else {
                    nextFoam[i] = 0f
                    nextVelX[i] = 0f
                    nextVelZ[i] = 0f
                }
            }
        }
        System.arraycopy(nextFoam, 0, foam, 0, count)
        System.arraycopy(nextVelX, 0, velX, 0, count)
        System.arraycopy(nextVelZ, 0, velZ, 0, count)

        maxWaterLevel = if (maxEta > 0.005f) floorY + maxEta else floorY - 0.35f
        meanWaterLevel = if (wetCells > 0) floorY + (sumEta / wetCells) else floorY - 0.35f

        // 3. Pack Dual RGBA8 GPU Textures:
        //    rgbaBuffer    = (renderEta/maxDepth, velX, velZ, depth/maxDepth)
        //    auxRgbaBuffer = (foam, obstacleProx, bedHeight/maxDepth, drainMask)
        //    Note: dry obstacle cells adjacent to wet cells inherit their wet neighbor's eta so the
        //    water mesh meets every couch, wall, pillar & stair riser dead-level with zero upward ramp!
        val invMax = 1f / maxDepth.coerceAtLeast(0.5f)
        for (r in 0 until rows) {
            val rowOff = r * cols
            for (c in 0 until cols) {
                val i = rowOff + c
                val d = depth[i]
                val renderEta = if (d > 0.005f) {
                    bedHeight[i] + d
                } else {
                    var nbrEta = 0f
                    if (c > 0 && depth[i - 1] > 0.005f) nbrEta = max(nbrEta, bedHeight[i - 1] + depth[i - 1])
                    if (c < cols - 1 && depth[i + 1] > 0.005f) nbrEta = max(nbrEta, bedHeight[i + 1] + depth[i + 1])
                    if (r > 0 && depth[i - cols] > 0.005f) nbrEta = max(nbrEta, bedHeight[i - cols] + depth[i - cols])
                    if (r < rows - 1 && depth[i + cols] > 0.005f) nbrEta = max(nbrEta, bedHeight[i + cols] + depth[i + cols])
                    nbrEta
                }

                val p = i * 4
                rgbaBuffer[p] = ((renderEta * invMax).coerceIn(0f, 1f) * 255f).toInt().toByte()
                rgbaBuffer[p + 1] = (((velX[i] / 4.4f) * 0.5f + 0.5f).coerceIn(0f, 1f) * 255f).toInt().toByte()
                rgbaBuffer[p + 2] = (((velZ[i] / 4.4f) * 0.5f + 0.5f).coerceIn(0f, 1f) * 255f).toInt().toByte()
                rgbaBuffer[p + 3] = ((d * invMax).coerceIn(0f, 1f) * 255f).toInt().toByte()

                auxRgbaBuffer[p] = (foam[i].coerceIn(0f, 1f) * 255f).toInt().toByte()
                auxRgbaBuffer[p + 1] = (obstacleProx[i].coerceIn(0f, 1f) * 255f).toInt().toByte()
                auxRgbaBuffer[p + 2] = ((bedHeight[i] * invMax).coerceIn(0f, 1f) * 255f).toInt().toByte()
                auxRgbaBuffer[p + 3] = if (drainMask[i]) (-1).toByte() else 0
            }
        }
    }

    /** Chooses tangential slip direction along Z (+/-1) steering smoothly around an X-facing obstacle toward open/lower water! */
    private fun tangentialSlipSignZ(r: Int, c: Int, i: Int): Float {
        if (abs(velZ[i]) > 0.14f) return if (velZ[i] >= 0f) 1f else -1f
        val etaNeg = if (r > 0 && !blockPosZ[i - cols]) bedHeight[i - cols] + depth[i - cols] else 99f
        val etaPos = if (r < rows - 1 && !blockPosZ[i]) bedHeight[i + cols] + depth[i + cols] else 99f
        return when {
            etaPos < etaNeg - 0.02f -> 1f
            etaNeg < etaPos - 0.02f -> -1f
            else -> if (((r + c) and 1) == 0) 1f else -1f
        }
    }

    /** Chooses tangential slip direction along X (+/-1) steering smoothly around a Z-facing obstacle toward open/lower water! */
    private fun tangentialSlipSignX(r: Int, c: Int, i: Int): Float {
        if (abs(velX[i]) > 0.14f) return if (velX[i] >= 0f) 1f else -1f
        val etaNeg = if (c > 0 && !blockPosX[i - 1]) bedHeight[i - 1] + depth[i - 1] else 99f
        val etaPos = if (c < cols - 1 && !blockPosX[i]) bedHeight[i + 1] + depth[i + 1] else 99f
        return when {
            etaPos < etaNeg - 0.02f -> 1f
            etaNeg < etaPos - 0.02f -> -1f
            else -> if (((r + c) and 1) == 0) 1f else -1f
        }
    }

    /** Bilinear-interpolated exact world water surface Y at (x, z), or floorY - 0.35 if dry. */
    fun waterHeightAt(worldX: Float, worldZ: Float): Float {
        if (!hasWater) return floorY - 0.35f
        val fx = ((worldX - bounds.minX) / cellSizeX - 0.5f).coerceIn(0f, (cols - 1).toFloat())
        val fz = ((worldZ - bounds.minZ) / cellSizeZ - 0.5f).coerceIn(0f, (rows - 1).toFloat())
        val c0 = fx.toInt().coerceIn(0, cols - 1)
        val r0 = fz.toInt().coerceIn(0, rows - 1)
        val c1 = (c0 + 1).coerceAtMost(cols - 1)
        val r1 = (r0 + 1).coerceAtMost(rows - 1)
        val tx = fx - c0
        val tz = fz - r0

        val i00 = r0 * cols + c0
        val i10 = r0 * cols + c1
        val i01 = r1 * cols + c0
        val i11 = r1 * cols + c1

        val d00 = depth[i00]; val d10 = depth[i10]; val d01 = depth[i01]; val d11 = depth[i11]
        val dAvg = (d00 + (d10 - d00) * tx) * (1f - tz) + (d01 + (d11 - d01) * tx) * tz
        if (dAvg <= 0.008f) return floorY - 0.35f

        val e00 = if (d00 > 0.004f) bedHeight[i00] + d00 else 0f
        val e10 = if (d10 > 0.004f) bedHeight[i10] + d10 else 0f
        val e01 = if (d01 > 0.004f) bedHeight[i01] + d01 else 0f
        val e11 = if (d11 > 0.004f) bedHeight[i11] + d11 else 0f
        val w00 = if (d00 > 0.004f) (1f - tx) * (1f - tz) else 0f
        val w10 = if (d10 > 0.004f) tx * (1f - tz) else 0f
        val w01 = if (d01 > 0.004f) (1f - tx) * tz else 0f
        val w11 = if (d11 > 0.004f) tx * tz else 0f
        val wSum = (w00 + w10 + w01 + w11).coerceAtLeast(1e-4f)
        val eta = (e00 * w00 + e10 * w10 + e01 * w01 + e11 * w11) / wSum
        return floorY + eta
    }

    /** Samples horizontal water flow current (vx, vz) in m/s at (worldX, worldZ). */
    fun flowVelocityAt(worldX: Float, worldZ: Float): Pair<Float, Float> {
        if (!hasWater) return 0f to 0f
        val c = worldXToCol(worldX)
        val r = worldZToRow(worldZ)
        val idx = r * cols + c
        return if (depth[idx] > 0.025f) velX[idx] to velZ[idx] else 0f to 0f
    }

    /** Returns true if cell (worldX, worldZ) has an obstacle taller than `surfaceY` (used by buoyant prop collision). */
    fun isSolidAtElevation(worldX: Float, worldZ: Float, surfaceY: Float): Boolean {
        val c = worldXToCol(worldX)
        val r = worldZToRow(worldZ)
        val idx = r * cols + c
        return (floorY + bedHeight[idx]) > surfaceY + 0.06f
    }

    private fun worldXToCol(x: Float): Int =
        floor((x - bounds.minX) / cellSizeX).toInt().coerceIn(0, cols - 1)

    private fun worldZToRow(z: Float): Int =
        floor((z - bounds.minZ) / cellSizeZ).toInt().coerceIn(0, rows - 1)
}
