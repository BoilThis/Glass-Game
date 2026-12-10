package com.example.glassestate.level

import com.example.glassestate.model.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Modular architectural DSL for Glass Estate's all-glass underwater mansions & parallel tunnels.
 * Every wall, ceiling, and floor is assembled from individually damageable & shatterable glass panes
 * framed by dark-titanium mullions, paired with sculpted luxury residential rooms and walkable stairs.
 */
class LevelBuilderDsl {
    val zones = mutableListOf<WaterZone>()
    val rooms = mutableListOf<RoomRegion>()
    val boxes = mutableListOf<ArchitecturalBox>()
    val props = mutableListOf<SculptedProp>()
    val panels = mutableListOf<GlassPanel>()
    val bulkheads = mutableListOf<WatertightBulkhead>()
    val bilgePumps = mutableListOf<BilgePump>()
    val drones = mutableListOf<SecurityDrone>()
    val interactables = mutableListOf<WorldInteractable>()
    val lights = mutableListOf<Pair<Vec3, Vec3>>()
    val marineCreatures = mutableListOf<MarineCreature>()
    val buoyantProps = mutableListOf<BuoyantProp>()
    val stairCascades = mutableListOf<StairCascadeZone>()

    private var nextPanelId = 1
    private var nextBulkheadId = 1
    private var nextPumpId = 1
    private var nextDroneId = 1
    private var nextInteractId = 1

    fun addRoom(name: String, floorNumber: Int, minX: Float, minY: Float, minZ: Float, maxX: Float, maxY: Float, maxZ: Float, zoneId: Int) {
        rooms += RoomRegion(name, floorNumber, AABB(minX, minY, minZ, maxX, maxY, maxZ), zoneId)
    }

    fun addBox(
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float,
        mat: PropMaterial,
        solid: Boolean = true,
        vaultable: Boolean = false,
        zoneId: Int = 0
    ) {
        boxes += ArchitecturalBox(
            bounds = AABB(minX, minY, minZ, maxX, maxY, maxZ),
            material = mat,
            solid = solid,
            vaultable = vaultable,
            zoneId = zoneId
        )
    }

    fun addProp(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        shape: PropShape,
        mat: PropMaterial,
        zoneId: Int,
        rotY: Float = 0f,
        rotX: Float = 0f,
        spin: Float = 0f
    ) {
        props += SculptedProp(
            pos = Vec3(x, y, z),
            scale = Vec3(sx, sy, sz),
            rotYDeg = rotY,
            rotXDeg = rotX,
            shape = shape,
            material = mat,
            zoneId = zoneId,
            spinSpeed = spin
        )
    }

    /** Registers a lightweight box item (pillow, art book, towel, bath caddy) that floats & drifts on rising floodwater. */
    fun addBuoyantBox(
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float,
        mat: PropMaterial,
        zoneId: Int,
        draft: Float = 0.055f
    ) {
        val sx = maxX - minX
        val sy = maxY - minY
        val sz = maxZ - minZ
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        buoyantProps += BuoyantProp(
            zoneId = zoneId,
            restPos = Vec3(cx, cy, cz),
            scale = Vec3(sx, sy, sz),
            restRotYDeg = 0f,
            restRotXDeg = 0f,
            material = mat,
            shape = null,
            radius = (max(sx, sz) * 0.45f).coerceIn(0.14f, 0.55f),
            draft = draft.coerceAtMost(sy * 0.72f),
            baseYOffset = sy * 0.5f
        )
    }

    /** Registers a lightweight sculpted prop (lounge/dining chair, ceramic vase, candle, bolster) that floats & drifts. */
    fun addBuoyantProp(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        shape: PropShape,
        mat: PropMaterial,
        zoneId: Int,
        rotY: Float = 0f,
        rotX: Float = 0f,
        draft: Float = 0.16f,
        centeredY: Boolean = false
    ) {
        val baseOff = if (centeredY) sy * 0.5f else 0f
        buoyantProps += BuoyantProp(
            zoneId = zoneId,
            restPos = Vec3(x, y, z),
            scale = Vec3(sx, sy, sz),
            restRotYDeg = rotY,
            restRotXDeg = rotX,
            material = mat,
            shape = shape,
            radius = (max(sx, sz) * 0.34f).coerceIn(0.16f, 0.52f),
            draft = draft,
            baseYOffset = baseOff
        )
    }

    fun addPanel(
        zoneId: Int,
        type: GlassType,
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float,
        normalAxis: Int,
        inflowNormal: Vec3 = Vec3(0f, 0f, 0f),
        preCracked: Boolean = false,
        leaksWater: Boolean = (type == GlassType.OUTER_VIEWING_WALL || type == GlassType.GLASS_CEILING),
        shape: GlassShape = GlassShape.RECTANGULAR,
        hexRadius: Float = 0f
    ): GlassPanel {
        val hp = when {
            type == GlassType.FLOOR_BRIDGE && leaksWater -> 135f
            type == GlassType.TUNNEL_INTERIOR -> 26f
            type == GlassType.TUNNEL_DIVIDER -> 34f
            type == GlassType.MANSION_INTERIOR -> 52f
            type == GlassType.FLOOR_BRIDGE -> 64f
            type == GlassType.GLASS_CEILING -> 92f
            else -> 108f
        }
        val panel = GlassPanel(
            id = nextPanelId++,
            zoneId = zoneId,
            type = type,
            bounds = AABB(minX, minY, minZ, maxX, maxY, maxZ),
            normalAxis = normalAxis,
            inflowNormal = inflowNormal,
            maxHp = hp,
            hp = if (preCracked) hp * 0.42f else hp,
            state = if (preCracked) GlassState.CRACKED else GlassState.INTACT,
            leaksWaterOnShatter = leaksWater,
            shape = shape,
            hexRadius = hexRadius
        )
        if (preCracked) {
            panel.cracks += CrackHit(0.46f, 0.54f, 0.92f)
            panel.cracks += CrackHit(0.58f, 0.44f, 0.68f)
        }
        panels += panel
        return panel
    }

    /**
     * Adds an interactive Watertight Bulkhead Lock between zoneA (South/+Z) and zoneB (North/-Z).
     * Starts OPEN by default; features dual-sided shootable override switches and solid titanium framing.
     */
    fun addWatertightBulkhead(
        zoneA: Int,
        zoneB: Int,
        centerX: Float,
        portalZ: Float,
        width: Float,
        height: Float,
        label: String
    ) {
        val halfW = width * 0.5f
        val doorBounds = AABB(
            minX = centerX - halfW,
            minY = 0f,
            minZ = portalZ - 0.24f,
            maxX = centerX + halfW,
            maxY = height,
            maxZ = portalZ + 0.24f
        )
        val swX = centerX + halfW - 0.22f
        val switchSouth = AABB(swX - 0.28f, 1.15f, portalZ + 0.22f, swX + 0.28f, 1.75f, portalZ + 0.54f)
        val switchNorth = AABB(swX - 0.28f, 1.15f, portalZ - 0.54f, swX + 0.28f, 1.75f, portalZ - 0.22f)
        bulkheads += WatertightBulkhead(
            id = nextBulkheadId++,
            zoneA = zoneA,
            zoneB = zoneB,
            portalCenter = Vec3(centerX, 0f, portalZ),
            portalWidth = width,
            portalHeight = height,
            label = label,
            bounds = doorBounds,
            switchBoundsSouth = switchSouth,
            switchBoundsNorth = switchNorth,
            isClosed = false,
            closeProgress = 0f
        )
    }

    /** Adds an Emergency Bilge Pump console and paired brass floor sump grate for draining a compartment. */
    fun addBilgePump(
        zoneId: Int,
        consolePos: Vec3,
        sumpPos: Vec3,
        label: String = "EMERGENCY BILGE PUMP"
    ) {
        bilgePumps += BilgePump(
            id = nextPumpId++,
            zoneId = zoneId,
            consolePos = consolePos,
            sumpPos = sumpPos,
            label = label
        )
    }

    fun addDrone(
        zoneId: Int,
        home: Vec3,
        patrol: Vec3,
        hp: Float,
        passive: Boolean = false,
        archetype: DroneArchetype = DroneArchetype.SENTINEL
    ) {
        drones += SecurityDrone(
            id = nextDroneId++,
            zoneId = zoneId,
            homePos = home,
            patrolTarget = patrol,
            maxHp = hp,
            hp = hp,
            state = if (passive) DroneAnimState.OBSERVE_PASSIVE else DroneAnimState.PATROL,
            passiveUntilProvoked = passive,
            archetype = archetype,
            shieldActive = archetype.hasFrontalShield
        )
    }

    fun addInteractable(
        zoneId: Int,
        type: InteractType,
        pos: Vec3,
        label: String,
        unlocked: Boolean = true
    ) {
        interactables += WorldInteractable(
            id = nextInteractId++,
            zoneId = zoneId,
            type = type,
            pos = pos,
            label = label,
            unlocked = unlocked
        )
    }

    // =========================================================================
    // MODULAR SMALL-SECTION ALL-GLASS STRUCTURAL SHELL BUILDERS
    // =========================================================================

    /**
     * Builds an interlocking geodesic hexagonal outer ocean wall along Z (at fixed x).
     * Each regular flat-top hexagon (~1.55m–2.0m flat-to-flat) locks flush against its 6 neighbors.
     * Shooting a single hex cracks and pops ONLY that hexagon out of the honeycomb lattice!
     */
    fun addModularOuterWallZ(
        zoneId: Int,
        x: Float,
        yMin: Float,
        yMax: Float,
        zStart: Float,
        zEnd: Float,
        inflowX: Float,
        paneWidth: Float = 2.0f,
        paneHeight: Float = 1.65f,
        preCrackIndex: Int = -1,
        interiorDividerZRange: Pair<Float, Float>? = null
    ) {
        val z0 = min(zStart, zEnd)
        val z1 = max(zStart, zEnd)
        val halfT = 0.085f

        // Sleek perimeter champagne-bronze sill & titanium top tie-beam framing the tight hexagonal honeycomb
        // Deepened sill (0.22m) and header (0.18m) hide any partial edge seams cleanly!
        addBox(x - 0.15f, yMin, z0, x + 0.15f, yMin + 0.22f, z1, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = zoneId)
        addBox(x - 0.15f, yMax - 0.18f, z0, x + 0.15f, yMax, z1, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addBox(x - 0.14f, yMin, z0 - 0.11f, x + 0.14f, yMax, z0 + 0.11f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addBox(x - 0.14f, yMin, z1 - 0.11f, x + 0.14f, yMax, z1 + 0.11f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)

        // If an interior supply alcove opens off this wall, place crisp rectangular divider panes across that bay
        val alcMin = interiorDividerZRange?.let { min(it.first, it.second) }
        val alcMax = interiorDividerZRange?.let { max(it.first, it.second) }
        if (alcMin != null && alcMax != null) {
            val midAlc = (alcMin + alcMax) * 0.5f
            addPanel(zoneId, GlassType.TUNNEL_DIVIDER, x - 0.07f, yMin + 0.08f, alcMin + 0.06f, x + 0.07f, yMax - 0.08f, midAlc - 0.05f, 0, preCracked = true, leaksWater = false)
            addPanel(zoneId, GlassType.TUNNEL_DIVIDER, x - 0.07f, yMin + 0.08f, midAlc + 0.05f, x + 0.07f, yMax - 0.08f, alcMax - 0.06f, 0, preCracked = true, leaksWater = false)
            addBox(x - 0.11f, yMin, alcMin - 0.07f, x + 0.11f, yMax, alcMin + 0.07f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
            addBox(x - 0.11f, yMin, alcMax - 0.07f, x + 0.11f, yMax, alcMax + 0.07f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        }

        // Tight interlocking flat-top geodesic hexagon mosaic: ~0.96m (3-4 rows high) in tunnels, ~1.28m on tall 2-story mansions!
        val wallH = yMax - yMin
        val targetFlat = if (wallH > 5.0f) 1.28f else 0.96f
        val rHex = targetFlat / 1.7320508f // circumradius R
        val inRad = targetFlat * 0.5f      // inradius r = R * sqrt(3)/2
        val colStep = 1.5f * rHex
        val rowStep = targetFlat

        var idx = 0
        var col = 0
        var cz = z0 + rHex * 0.72f
        while (cz <= z1 - rHex * 0.18f) {
            val yOffset = if ((col and 1) == 1) inRad else 0f
            var cy = yMin + inRad + 0.10f + yOffset
            while (cy <= yMax - inRad * 0.52f) {
                val overlapsAlcove = alcMin != null && alcMax != null && cz > alcMin - 0.15f && cz < alcMax + 0.15f
                if (!overlapsAlcove && cz >= z0 + rHex * 0.18f && cz <= z1 - rHex * 0.18f) {
                    addPanel(
                        zoneId = zoneId,
                        type = GlassType.OUTER_VIEWING_WALL,
                        minX = x - halfT,
                        minY = cy - inRad,
                        minZ = cz - rHex,
                        maxX = x + halfT,
                        maxY = cy + inRad,
                        maxZ = cz + rHex,
                        normalAxis = 0,
                        inflowNormal = Vec3(inflowX, 0f, 0f),
                        preCracked = (idx == preCrackIndex),
                        leaksWater = true,
                        shape = GlassShape.HEXAGONAL,
                        hexRadius = rHex
                    )
                    idx++
                }
                cy += rowStep
            }
            // Architectural champagne-titanium connector hub along exterior sill every 4 columns
            if (col % 4 == 0 && (alcMin == null || alcMax == null || cz < alcMin || cz > alcMax)) {
                addProp(x, yMin + 0.18f, cz, 0.24f, 0.24f, 0.24f, PropShape.HEX_HUB_NODE, PropMaterial.MATTE_OBSIDIAN, zoneId, rotX = 90f)
                addProp(x, yMax - 0.14f, cz, 0.24f, 0.24f, 0.24f, PropShape.HEX_HUB_NODE, PropMaterial.CHAMPAGNE_METAL, zoneId, rotX = 90f)
            }
            cz += colStep
            col++
        }
    }

    /** Interlocking geodesic hexagonal outer ocean wall along X (at fixed z) with clean doorway gap. */
    fun addModularOuterWallX(
        zoneId: Int,
        z: Float,
        yMin: Float,
        yMax: Float,
        xStart: Float,
        xEnd: Float,
        inflowZ: Float,
        paneWidth: Float = 2.0f,
        paneHeight: Float = 1.65f,
        gapMinX: Float? = null,
        gapMaxX: Float? = null,
        gapMaxY: Float = 3.6f
    ) {
        val x0 = min(xStart, xEnd)
        val x1 = max(xStart, xEnd)
        val halfT = 0.085f
        val wallH = yMax - yMin
        val targetFlat = if (wallH > 5.0f) 1.28f else 0.96f
        val rHex = targetFlat / 1.7320508f
        val inRad = targetFlat * 0.5f
        val colStep = 1.5f * rHex
        val rowStep = targetFlat

        // Deepened flush top tie-beam & bronze floor sill
        addBox(x0, yMax - 0.18f, z - 0.15f, x1, yMax, z + 0.15f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        if (gapMinX == null || gapMaxX == null) {
            addBox(x0, yMin, z - 0.15f, x1, yMin + 0.22f, z + 0.15f, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = zoneId)
        } else {
            if (gapMinX - x0 > 0.3f) {
                addBox(x0, yMin, z - 0.15f, gapMinX, yMin + 0.22f, z + 0.15f, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = zoneId)
            }
            if (x1 - gapMaxX > 0.3f) {
                addBox(gapMaxX, yMin, z - 0.15f, x1, yMin + 0.22f, z + 0.15f, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = zoneId)
            }
        }

        var col = 0
        var cx = x0 + rHex * 0.72f
        while (cx <= x1 - rHex * 0.18f) {
            val yOffset = if ((col and 1) == 1) inRad else 0f
            var cy = yMin + inRad + 0.10f + yOffset
            while (cy <= yMax - inRad * 0.52f) {
                val insideGap = gapMinX != null && gapMaxX != null &&
                    cx > gapMinX - rHex * 0.28f && cx < gapMaxX + rHex * 0.28f &&
                    cy < gapMaxY + inRad * 0.32f
                if (!insideGap && cx >= x0 + rHex * 0.18f && cx <= x1 - rHex * 0.18f) {
                    addPanel(
                        zoneId = zoneId,
                        type = GlassType.OUTER_VIEWING_WALL,
                        minX = cx - rHex,
                        minY = cy - inRad,
                        minZ = z - halfT,
                        maxX = cx + rHex,
                        maxY = cy + inRad,
                        maxZ = z + halfT,
                        normalAxis = 2,
                        inflowNormal = Vec3(0f, 0f, inflowZ),
                        leaksWater = true,
                        shape = GlassShape.HEXAGONAL,
                        hexRadius = rHex
                    )
                }
                cy += rowStep
            }
            cx += colStep
            col++
        }
    }

    /** Interlocking tight geodesic hexagonal skylight glass ceiling — sunlit ocean, rays & Snell's window overhead! */
    fun addModularGlassCeiling(
        zoneId: Int,
        y: Float,
        xMin: Float, xMax: Float,
        zMin: Float, zMax: Float,
        tileX: Float = 4.6f,
        tileZ: Float = 4.6f
    ) {
        val spanX = xMax - xMin
        val targetFlat = if (spanX > 8.0f) 1.38f else 0.96f
        val rHex = targetFlat / 1.7320508f
        val inRad = targetFlat * 0.5f
        val colStep = 1.5f * rHex
        val rowStep = targetFlat

        var col = 0
        var cx = xMin + rHex * 0.70f
        while (cx <= xMax - rHex * 0.15f) {
            val zOffset = if ((col and 1) == 1) inRad else 0f
            var cz = zMin + inRad * 0.85f + zOffset
            while (cz <= zMax - inRad * 0.15f) {
                if (cx >= xMin + rHex * 0.15f && cx <= xMax - rHex * 0.15f && cz >= zMin + inRad * 0.15f && cz <= zMax - inRad * 0.15f) {
                    addPanel(
                        zoneId = zoneId,
                        type = GlassType.GLASS_CEILING,
                        minX = cx - rHex,
                        minY = y - 0.075f,
                        minZ = cz - inRad,
                        maxX = cx + rHex,
                        maxY = y + 0.075f,
                        maxZ = cz + inRad,
                        normalAxis = 1,
                        inflowNormal = Vec3(0f, -1f, 0f),
                        leaksWater = true,
                        shape = GlassShape.HEXAGONAL,
                        hexRadius = rHex
                    )
                }
                cz += rowStep
            }
            cx += colStep
            col++
        }
    }

    /**
     * Modular shatterable glass floor grid (used on EVERY tunnel floor, 1F mansion floor, and 2F mansion floor!).
     * Optional cutout rectangles allow stairwell openings or Mansion II's reflection pool.
     */
    fun addModularGlassFloor(
        zoneId: Int,
        y: Float,
        xMin: Float, xMax: Float,
        zMin: Float, zMax: Float,
        tileX: Float = 4.4f,
        tileZ: Float = 4.4f,
        leaksWater: Boolean = false,
        cutouts: List<AABB> = emptyList()
    ) {
        val cxCount = max(1, ceil((xMax - xMin) / tileX).toInt())
        val czCount = max(1, ceil((zMax - zMin) / tileZ).toInt())
        val dx = (xMax - xMin) / cxCount
        val dz = (zMax - zMin) / czCount

        // Slim decorative structural bronze/titanium floor perimeter runner
        addBox(xMin, y - 0.14f, zMin, xMax, y - 0.07f, zMin + 0.14f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addBox(xMin, y - 0.14f, zMax - 0.14f, xMax, y - 0.07f, zMax, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)

        for (ix in 0 until cxCount) {
            val px0 = xMin + ix * dx + 0.04f
            val px1 = xMin + (ix + 1) * dx - 0.04f
            val mx = (px0 + px1) * 0.5f
            for (iz in 0 until czCount) {
                val pz0 = zMin + iz * dz + 0.04f
                val pz1 = zMin + (iz + 1) * dz - 0.04f
                val mz = (pz0 + pz1) * 0.5f
                if (cutouts.any { mx > it.minX && mx < it.maxX && mz > it.minZ && mz < it.maxZ }) continue
                addPanel(
                    zoneId = zoneId,
                    type = GlassType.FLOOR_BRIDGE,
                    minX = px0, minY = y - 0.12f, minZ = pz0,
                    maxX = px1, maxY = y + 0.01f, maxZ = pz1,
                    normalAxis = 1,
                    inflowNormal = Vec3(0f, 1f, 0f),
                    leaksWater = leaksWater
                )
            }
        }
    }

    /**
     * Builds a long parallel all-glass underwater tunnel pair (two side-by-side all-glass tubes)
     * separated by individually shatterable TUNNEL_DIVIDER glass panes so the player can shoot
     * through the glass wall at any point to cross between parallel tunnels!
     */
    fun addParallelGlassTunnels(
        zoneId: Int,
        westTubeCenterX: Float,
        eastTubeCenterX: Float,
        tubeHalfWidth: Float,
        zStart: Float, // Closer to 0 (south)
        zEnd: Float,   // Deeper negative Z (north)
        height: Float,
        westLabel: String,
        eastLabel: String,
        preCrackOuterIndex: Int = -1,
        preCrackDividerIndex: Int = -1,
        westAlcoveZRange: Pair<Float, Float>? = null,
        eastAlcoveZRange: Pair<Float, Float>? = null
    ) {
        val xWestOuter = westTubeCenterX - tubeHalfWidth
        val xEastOuter = eastTubeCenterX + tubeHalfWidth
        val dividerX = (westTubeCenterX + eastTubeCenterX) * 0.5f

        addRoom(westLabel, 0, xWestOuter, -0.5f, zEnd, dividerX, height, zStart, zoneId)
        addRoom(eastLabel, 0, dividerX, -0.5f, zEnd, xEastOuter, height, zStart, zoneId)

        // Modular shatterable 1F ocean-facing glass floors (upwelling geysers if shattered!) & geodesic hex ceilings!
        addModularGlassFloor(zoneId, 0f, xWestOuter, dividerX - 0.06f, zEnd, zStart, tileX = tubeHalfWidth * 2f, tileZ = 4.2f, leaksWater = true)
        addModularGlassFloor(zoneId, 0f, dividerX + 0.06f, xEastOuter, zEnd, zStart, tileX = tubeHalfWidth * 2f, tileZ = 4.2f, leaksWater = true)
        addModularGlassCeiling(zoneId, height, xWestOuter, dividerX - 0.06f, zEnd, zStart, tileX = tubeHalfWidth * 2f, tileZ = 4.2f)
        addModularGlassCeiling(zoneId, height, dividerX + 0.06f, xEastOuter, zEnd, zStart, tileX = tubeHalfWidth * 2f, tileZ = 4.2f)

        // Small-section modular outer ocean glass walls on West & East sides
        addModularOuterWallZ(zoneId, xWestOuter, 0f, height, zStart, zEnd, inflowX = 1f, paneWidth = 3.2f, paneHeight = height * 0.52f, preCrackIndex = preCrackOuterIndex, interiorDividerZRange = westAlcoveZRange)
        addModularOuterWallZ(zoneId, xEastOuter, 0f, height, zStart, zEnd, inflowX = -1f, paneWidth = 3.2f, paneHeight = height * 0.52f, interiorDividerZRange = eastAlcoveZRange)

        // Central shatterable TUNNEL_DIVIDER glass wall separating West & East parallel tubes!
        // Leaves a 3.4m open transfer bay near each end, and modular breakable glass all along the middle!
        val divZStart = zStart - 2.6f
        val divZEnd = zEnd + 2.6f
        val segs = max(1, ceil(abs(divZStart - divZEnd) / 3.8f).toInt())
        val dz = (divZStart - divZEnd) / segs
        for (i in 0 until segs) {
            val pz1 = divZStart - i * dz
            val pz0 = pz1 - dz
            addBox(dividerX - 0.08f, 0f, pz1 - 0.07f, dividerX + 0.08f, height, pz1 + 0.07f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
            addPanel(
                zoneId = zoneId,
                type = GlassType.TUNNEL_DIVIDER,
                minX = dividerX - 0.07f, minY = 0.04f, minZ = pz0 + 0.07f,
                maxX = dividerX + 0.07f, maxY = height - 0.08f, maxZ = pz1 - 0.07f,
                normalAxis = 0,
                preCracked = (i == preCrackDividerIndex),
                leaksWater = false
            )
        }

        // Sleek architectural bronze arch ribs, warm cove lights & cyan floor guide strips down both tubes
        var zRib = zStart - 3.0f
        var ribIdx = 0
        while (zRib > zEnd + 1.5f) {
            for (cx in listOf(westTubeCenterX, eastTubeCenterX)) {
                addProp(cx, height - 1.05f, zRib, tubeHalfWidth * 1.96f, 2.0f, 0.22f, PropShape.ARCH_RIB, PropMaterial.CHAMPAGNE_METAL, zoneId)
                addBox(cx - 0.95f, height - 0.14f, zRib - 0.08f, cx + 0.95f, height - 0.05f, zRib + 0.08f, PropMaterial.WARM_LIGHT_STRIP, solid = false, zoneId = zoneId)
            }
            if (ribIdx % 2 == 0) {
                lights += Vec3(eastTubeCenterX, height - 0.45f, zRib) to Vec3(1.10f, 1.00f, 0.86f)
                lights += Vec3(westTubeCenterX, height - 0.45f, zRib) to Vec3(0.68f, 0.96f, 1.08f)
            }
            zRib -= 5.8f
            ribIdx++
        }
        // Glowing floor guide strips along both parallel tunnels
        addBox(eastTubeCenterX - 0.06f, 0.01f, zEnd + 0.4f, eastTubeCenterX + 0.06f, 0.025f, zStart - 0.4f, PropMaterial.COOL_COVE_LIGHT, solid = false, zoneId = zoneId)
        addBox(westTubeCenterX - 0.06f, 0.01f, zEnd + 0.4f, westTubeCenterX + 0.06f, 0.025f, zStart - 0.4f, PropMaterial.WARM_LIGHT_STRIP, solid = false, zoneId = zoneId)

        // Sunlit underwater reef cliffs & volumetric ocean sun shafts flanking both sides of the parallel tunnels!
        val backdropZs = mutableListOf<Float>()
        var bz = zStart - 4f
        while (bz > zEnd + 2f) {
            backdropZs += bz
            bz -= 8.5f
        }
        addOceanBackdrop(xWestOuter - 4.8f, backdropZs, height + 2.4f, zoneId)
        addOceanBackdrop(xEastOuter + 4.8f, backdropZs, height + 2.4f, zoneId)
    }

    /**
     * Walkable floating glass-and-bronze grand staircase climbing smoothly from startY to endY along -Z.
     * Steps have ~0.34m rise so the player walks right up effortlessly.
     */
    fun addGrandGlassStaircase(
        zoneId: Int,
        xMin: Float,
        xMax: Float,
        zBottom: Float, // South entry (closer to 0)
        zTop: Float,    // North landing (more negative Z)
        startY: Float,
        endY: Float,
        steps: Int = 12
    ) {
        val stepRise = (endY - startY) / steps
        val stepDepth = (zBottom - zTop) / steps
        for (i in 0 until steps) {
            val yTop = startY + (i + 1) * stepRise
            val yBot = yTop - 0.14f
            val zs = zBottom - i * stepDepth
            val ze = zs - stepDepth - 0.06f
            // Solid walkable luxury marble & bronze tread
            addBox(xMin + 0.08f, yBot, ze, xMax - 0.08f, yTop, zs, PropMaterial.POLISHED_MARBLE, solid = true, vaultable = true, zoneId = zoneId)
            // Warm recessed LED step nose lighting strip
            addBox(xMin + 0.14f, yTop - 0.05f, zs - 0.03f, xMax - 0.14f, yTop - 0.01f, zs + 0.01f, PropMaterial.WARM_LIGHT_STRIP, solid = false, zoneId = zoneId)
        }
        // Sleek brushed-bronze side stringers & shatterable glass stair balustrades
        addBox(xMin, startY, zTop, xMin + 0.09f, startY + 0.16f, zBottom, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = zoneId)
        addBox(xMax - 0.09f, startY, zTop, xMax, startY + 0.16f, zBottom, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = zoneId)
        val midY = (startY + endY) * 0.5f
        addPanel(zoneId, GlassType.MANSION_INTERIOR, xMin - 0.04f, startY + 0.2f, zTop, xMin + 0.04f, midY + 1.0f, zBottom, normalAxis = 0, leaksWater = false)
        addPanel(zoneId, GlassType.MANSION_INTERIOR, xMax - 0.04f, startY + 0.2f, zTop, xMax + 0.04f, midY + 1.0f, zBottom, normalAxis = 0, leaksWater = false)
        if (endY - startY >= 2.8f) {
            stairCascades += StairCascadeZone(zoneId, xMin, xMax, zBottom, zTop, startY, endY)
        }
    }

    /** Adds interior floor-to-ceiling glass room partition wall with a clean open doorway. */
    fun addGlassRoomPartitionZ(
        zoneId: Int,
        x: Float,
        yBase: Float,
        height: Float,
        zStart: Float,
        zEnd: Float,
        doorCenterZ: Float,
        doorHalfWidth: Float = 1.35f
    ) {
        val z0 = min(zStart, zEnd)
        val z1 = max(zStart, zEnd)
        val d0 = doorCenterZ - doorHalfWidth
        val d1 = doorCenterZ + doorHalfWidth
        if (d0 - z0 > 0.6f) {
            addPanel(zoneId, GlassType.MANSION_INTERIOR, x - 0.06f, yBase, z0, x + 0.06f, yBase + height - 0.08f, d0, 0, leaksWater = false)
        }
        if (z1 - d1 > 0.6f) {
            addPanel(zoneId, GlassType.MANSION_INTERIOR, x - 0.06f, yBase, d1, x + 0.06f, yBase + height - 0.08f, z1, 0, leaksWater = false)
        }
        // Overhead glass transom above doorway
        addPanel(zoneId, GlassType.MANSION_INTERIOR, x - 0.06f, yBase + 2.75f, d0, x + 0.06f, yBase + height - 0.08f, d1, 0, leaksWater = false)
        // Sleek matte-titanium doorway jamb posts
        addBox(x - 0.08f, yBase, d0 - 0.07f, x + 0.08f, yBase + height, d0 + 0.07f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addBox(x - 0.08f, yBase, d1 - 0.07f, x + 0.08f, yBase + height, d1 + 0.07f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
    }

    fun addGlassRoomPartitionX(
        zoneId: Int,
        z: Float,
        yBase: Float,
        height: Float,
        xStart: Float,
        xEnd: Float,
        doorCenterX: Float,
        doorHalfWidth: Float = 1.45f
    ) {
        val x0 = min(xStart, xEnd)
        val x1 = max(xStart, xEnd)
        val d0 = doorCenterX - doorHalfWidth
        val d1 = doorCenterX + doorHalfWidth
        if (d0 - x0 > 0.6f) {
            addPanel(zoneId, GlassType.MANSION_INTERIOR, x0, yBase, z - 0.06f, d0, yBase + height - 0.08f, z + 0.06f, 2, leaksWater = false)
        }
        if (x1 - d1 > 0.6f) {
            addPanel(zoneId, GlassType.MANSION_INTERIOR, d1, yBase, z - 0.06f, x1, yBase + height - 0.08f, z + 0.06f, 2, leaksWater = false)
        }
        addPanel(zoneId, GlassType.MANSION_INTERIOR, d0, yBase + 2.75f, z - 0.06f, d1, yBase + height - 0.08f, z + 0.06f, 2, leaksWater = false)
        addBox(d0 - 0.07f, yBase, z - 0.08f, d0 + 0.07f, yBase + height, z + 0.08f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addBox(d1 - 0.07f, yBase, z - 0.08f, d1 + 0.07f, yBase + height, z + 0.08f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
    }

    // =========================================================================
    // HIGH-LOD LUXURY RESIDENTIAL ROOM FURNISHING ASSEMBLIES
    // =========================================================================

    /** Gourmet Kitchen: Waterfall marble island, curved-shell bar stools, tiered pendant cluster, gooseneck brass faucet, espresso & glassware styling, chef's range & hood. */
    fun furnishGourmetKitchen(zoneId: Int, cx: Float, baseY: Float, cz: Float, mirrorX: Float = 1f) {
        // Waterfall Marble Island with recessed bronze toe-kick & overhang
        addBox(cx - 2.02f, baseY, cz - 0.64f, cx + 2.02f, baseY + 0.10f, cz + 0.64f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addBox(cx - 2.12f, baseY + 0.10f, cz - 0.72f, cx + 2.12f, baseY + 0.88f, cz + 0.72f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = zoneId)
        addBox(cx - 2.24f, baseY + 0.88f, cz - 0.84f, cx + 2.24f, baseY + 0.98f, cz + 0.84f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
        // Island Storytelling Props: crystal wine decanter & glasses platter + buoyant sculptural ceramic vase
        addProp(cx - 1.15f, baseY + 0.98f, cz - 0.12f, 0.92f, 0.92f, 0.92f, PropShape.TABLEWARE_SET, PropMaterial.CRYSTAL_GLASSWARE, zoneId, rotY = 18f)
        addBuoyantProp(cx + 1.35f, baseY + 0.98f, cz - 0.18f, 0.56f, 0.64f, 0.56f, PropShape.BOTANICAL_VASE, PropMaterial.TERRACOTTA_VASE, zoneId, rotY = -24f, draft = 0.10f)

        // Tiered Architectural Brass & Warm Glass Pendant Cluster over Island
        addProp(cx, baseY + 2.92f, cz, 2.5f, 1.35f, 1.2f, PropShape.PENDANT_CLUSTER, PropMaterial.BRONZE_FIXTURE, zoneId)
        addBox(cx - 1.55f, baseY + 2.56f, cz - 0.06f, cx + 1.55f, baseY + 2.64f, cz + 0.06f, PropMaterial.WARM_LIGHT_STRIP, solid = false, zoneId = zoneId)

        // 3 Sculpted Curved-Shell Velvet & Brass Bar Seats (buoyant when floodwater rises!)
        for (sx in listOf(-1.28f, 0f, 1.28f)) {
            val sz = cz + 1.22f
            addBuoyantProp(cx + sx, baseY, sz, 1.05f, 1.12f, 1.05f, PropShape.LOUNGE_CHAIR, PropMaterial.VELVET_TEAL, zoneId, rotY = 0f, draft = 0.28f)
        }

        // Back Appliance & Counter Wall (offset along -Z inside kitchen bay)
        val backZ = cz - 2.75f
        // Double-door Stainless Steel Refrigerator + chilled water dispenser recess + bronze handles
        val fridgeX = cx + 2.2f * mirrorX
        addBox(fridgeX - 0.66f, baseY, backZ - 0.48f, fridgeX + 0.66f, baseY + 2.34f, backZ + 0.48f, PropMaterial.STAINLESS_STEEL, zoneId = zoneId)
        addBox(fridgeX - 0.56f, baseY + 1.16f, backZ + 0.46f, fridgeX - 0.16f, baseY + 1.58f, backZ + 0.50f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addProp(fridgeX - 0.09f, baseY + 1.38f, backZ + 0.53f, 0.038f, 0.86f, 0.038f, PropShape.CYLINDER, PropMaterial.BRONZE_FIXTURE, zoneId)
        addProp(fridgeX + 0.09f, baseY + 1.38f, backZ + 0.53f, 0.038f, 0.86f, 0.038f, PropShape.CYLINDER, PropMaterial.BRONZE_FIXTURE, zoneId)

        // Chef's Stainless Range / Oven + 4 Glowing Ember Cooktop Burners + Control Knobs + Suspended Range Hood
        addBox(cx - 0.76f, baseY, backZ - 0.44f, cx + 0.76f, baseY + 0.90f, backZ + 0.44f, PropMaterial.STAINLESS_STEEL, vaultable = true, zoneId = zoneId)
        addBox(cx - 0.58f, baseY + 0.20f, backZ + 0.43f, cx + 0.58f, baseY + 0.70f, backZ + 0.47f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addProp(cx, baseY + 0.73f, backZ + 0.49f, 0.035f, 1.02f, 0.035f, PropShape.CYLINDER, PropMaterial.BRONZE_FIXTURE, zoneId, rotX = 90f, rotY = 90f)
        for (kx in listOf(-0.48f, -0.24f, 0f, 0.24f, 0.48f)) {
            addProp(cx + kx, baseY + 0.83f, backZ + 0.46f, 0.065f, 0.065f, 0.045f, PropShape.CYLINDER, PropMaterial.BRONZE_FIXTURE, zoneId, rotX = 90f)
        }
        for (bx in listOf(-0.34f, 0.34f)) {
            for (bz in listOf(-0.18f, 0.18f)) {
                addProp(cx + bx, baseY + 0.92f, backZ + bz, 0.24f, 0.04f, 0.24f, PropShape.TORUS_RING, PropMaterial.FIREPLACE_EMBER, zoneId)
            }
        }
        // Tapered Stainless Range Hood + Chimney
        addProp(cx, baseY + 2.22f, backZ, 1.72f, 0.42f, 0.88f, PropShape.TAPERED_PLATE, PropMaterial.STAINLESS_STEEL, zoneId)
        addBox(cx - 0.28f, baseY + 2.42f, backZ - 0.24f, cx + 0.28f, baseY + 3.60f, backZ + 0.24f, PropMaterial.STAINLESS_STEEL, solid = false, zoneId = zoneId)

        // Marble Sink Counter with Porcelain Basin, Sculpted 180° Curved Gooseneck Brass Faucet & Countertop Espresso Machine
        val sinkX = cx - 2.0f * mirrorX
        addBox(sinkX - 1.08f, baseY, backZ - 0.44f, sinkX + 1.08f, baseY + 0.88f, backZ + 0.44f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = zoneId)
        addBox(sinkX - 1.14f, baseY + 0.88f, backZ - 0.48f, sinkX + 1.14f, baseY + 0.96f, backZ + 0.48f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
        addProp(sinkX, baseY + 1.04f, backZ, 0.74f, 0.22f, 0.50f, PropShape.OVAL_BASIN, PropMaterial.PORCELAIN_WHITE, zoneId)
        addProp(sinkX, baseY + 0.96f, backZ - 0.30f, 0.52f, 0.56f, 0.52f, PropShape.CURVED_FAUCET, PropMaterial.BRONZE_FIXTURE, zoneId, rotY = 0f)
        // Countertop Luxury Espresso Machine beside sink
        val espX = sinkX - 0.72f * mirrorX
        addBox(espX - 0.20f, baseY + 0.96f, backZ - 0.22f, espX + 0.20f, baseY + 1.38f, backZ + 0.16f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addBox(espX - 0.18f, baseY + 1.24f, backZ + 0.15f, espX + 0.18f, baseY + 1.34f, backZ + 0.20f, PropMaterial.STAINLESS_STEEL, solid = false, zoneId = zoneId)
        addProp(espX, baseY + 1.04f, backZ + 0.12f, 0.09f, 0.12f, 0.09f, PropShape.CYLINDER, PropMaterial.PORCELAIN_WHITE, zoneId)
        // Upper Walnut Cabinetry + Under-Cabinet LED Strip
        addBox(sinkX - 1.08f, baseY + 2.15f, backZ - 0.42f, sinkX + 1.08f, baseY + 2.95f, backZ + 0.14f, PropMaterial.WALNUT_SLATS, solid = false, zoneId = zoneId)
        addBox(sinkX - 0.96f, baseY + 2.10f, backZ - 0.10f, sinkX + 0.96f, baseY + 2.15f, backZ + 0.05f, PropMaterial.WARM_LIGHT_STRIP, solid = false, zoneId = zoneId)
        lights += Vec3(cx, baseY + 2.85f, cz) to Vec3(1.18f, 1.04f, 0.86f)
    }

    /** Grand Living Room: Slate rug, multi-cushion L-sectional sofa, curved accent lounge chair, styled marble coffee table, fireplace & media wall, floor lamp & branching olive tree. */
    fun furnishLivingRoom(zoneId: Int, cx: Float, baseY: Float, cz: Float) {
        // Textured Designer Area Rug with subtle ivory border
        addBox(cx - 2.95f, baseY + 0.01f, cz - 2.45f, cx + 2.95f, baseY + 0.035f, cz + 2.45f, PropMaterial.LINEN_IVORY, solid = false, zoneId = zoneId)
        addBox(cx - 2.80f, baseY + 0.02f, cz - 2.30f, cx + 2.80f, baseY + 0.045f, cz + 2.30f, PropMaterial.RUG_SLATE, solid = false, zoneId = zoneId)
        // L-Shaped Tailored Sectional Sofa with segmented seat cushions & rounded armrests
        addBox(cx - 2.42f, baseY + 0.05f, cz + 0.95f, cx + 1.62f, baseY + 0.24f, cz + 2.16f, PropMaterial.WALNUT_SLATS, solid = false, zoneId = zoneId)
        for (i in 0..2) {
            val sx0 = cx - 2.34f + i * 1.30f
            addBox(sx0, baseY + 0.24f, cz + 0.98f, sx0 + 1.24f, baseY + 0.64f, cz + 2.08f, PropMaterial.LUXURY_FABRIC, vaultable = true, zoneId = zoneId)
            addBox(sx0, baseY + 0.62f, cz + 1.78f, sx0 + 1.24f, baseY + 1.08f, cz + 2.16f, PropMaterial.LUXURY_FABRIC, solid = false, zoneId = zoneId)
        }
        // Sculpted Armrest Bolster (floats free once water reaches sofa height!)
        addBuoyantProp(cx + 1.56f, baseY + 0.56f, cz + 1.54f, 0.22f, 1.12f, 0.22f, PropShape.CYLINDER, PropMaterial.VELVET_TEAL, zoneId, rotX = 90f, draft = 0.08f, centeredY = true)
        // Chaise L-Return
        addBox(cx - 2.42f, baseY + 0.05f, cz - 0.85f, cx - 1.15f, baseY + 0.24f, cz + 1.0f, PropMaterial.WALNUT_SLATS, solid = false, zoneId = zoneId)
        addBox(cx - 2.35f, baseY + 0.24f, cz - 0.82f, cx - 1.18f, baseY + 0.64f, cz + 0.96f, PropMaterial.LUXURY_FABRIC, vaultable = true, zoneId = zoneId)
        // Layered Accent Throw Pillows (buoyant cushions that float off the couch on flood currents!)
        for ((idx, px) in listOf(-1.82f, -0.52f, 0.88f).withIndex()) {
            val pMat = if (idx == 1) PropMaterial.VELVET_TEAL else PropMaterial.LINEN_IVORY
            addBuoyantBox(cx + px - 0.28f, baseY + 0.64f, cz + 1.50f, cx + px + 0.28f, baseY + 0.98f, cz + 1.76f, pMat, zoneId = zoneId, draft = 0.06f)
        }

        // Sculpted Curved Accent Lounge Chair facing the Coffee Table (buoyant!)
        addBuoyantProp(cx + 2.18f, baseY + 0.04f, cz - 0.15f, 1.38f, 1.10f, 1.38f, PropShape.LOUNGE_CHAIR, PropMaterial.VELVET_TEAL, zoneId, rotY = -118f, draft = 0.24f)

        // Sculpted Marble Coffee Table + Curated Tabletop Styling (Tableware, Buoyant Art Books & Candle Lantern!)
        addBox(cx - 0.55f, baseY + 0.04f, cz - 0.65f, cx + 1.45f, baseY + 0.36f, cz + 0.35f, PropMaterial.MATTE_OBSIDIAN, vaultable = true, zoneId = zoneId)
        addBox(cx - 0.66f, baseY + 0.36f, cz - 0.74f, cx + 1.56f, baseY + 0.44f, cz + 0.44f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
        addProp(cx + 0.12f, baseY + 0.44f, cz - 0.16f, 0.86f, 0.86f, 0.86f, PropShape.TABLEWARE_SET, PropMaterial.CRYSTAL_GLASSWARE, zoneId, rotY = -14f)
        // Stacked Hardcover Art Books + Glowing Amber Glass Candle Lantern (lift off coffee table!)
        addBuoyantBox(cx + 0.82f, baseY + 0.44f, cz - 0.38f, cx + 1.28f, baseY + 0.50f, cz + 0.04f, PropMaterial.LINEN_IVORY, zoneId = zoneId, draft = 0.025f)
        addBuoyantBox(cx + 0.86f, baseY + 0.50f, cz - 0.34f, cx + 1.24f, baseY + 0.55f, cz - 0.02f, PropMaterial.VELVET_TEAL, zoneId = zoneId, draft = 0.025f)
        addBuoyantProp(cx - 0.34f, baseY + 0.56f, cz + 0.14f, 0.14f, 0.22f, 0.14f, PropShape.CYLINDER, PropMaterial.WARM_LAMP_GLOW, zoneId, draft = 0.07f, centeredY = true)

        // Linear Glowing Fireplace & Media Console Wall (-Z edge) + Flanking Buoyant Ceramic Botanical Vases
        val fz = cz - 2.55f
        addBox(cx - 2.25f, baseY, fz - 0.34f, cx + 2.25f, baseY + 0.62f, fz + 0.34f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = zoneId)
        addBox(cx - 2.30f, baseY + 0.62f, fz - 0.38f, cx + 2.30f, baseY + 0.68f, fz + 0.38f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
        addBox(cx - 1.45f, baseY + 0.24f, fz + 0.28f, cx + 1.45f, baseY + 0.50f, fz + 0.38f, PropMaterial.FIREPLACE_EMBER, solid = false, zoneId = zoneId)
        addBuoyantProp(cx - 1.88f, baseY + 0.68f, fz, 0.54f, 0.66f, 0.54f, PropShape.BOTANICAL_VASE, PropMaterial.TERRACOTTA_VASE, zoneId, rotY = 22f, draft = 0.10f)
        addBuoyantProp(cx + 1.88f, baseY + 0.68f, fz, 0.54f, 0.66f, 0.54f, PropShape.BOTANICAL_VASE, PropMaterial.TERRACOTTA_VASE, zoneId, rotY = -36f, draft = 0.10f)
        // Floating Media Display Screen
        addBox(cx - 1.55f, baseY + 1.15f, fz - 0.08f, cx + 1.55f, baseY + 2.65f, fz + 0.08f, PropMaterial.MATTE_OBSIDIAN, solid = false, zoneId = zoneId)
        addProp(cx, baseY + 1.90f, fz + 0.06f, 3.18f, 1.56f, 0.10f, PropShape.HOLLOW_FRAME, PropMaterial.BRONZE_FIXTURE, zoneId)
        // Standing Warm Floor Lamp beside Sofa
        val lx = cx + 2.25f; val lz = cz + 1.65f
        addProp(lx, baseY + 0.04f, lz, 0.46f, 0.06f, 0.46f, PropShape.CYLINDER, PropMaterial.BRONZE_FIXTURE, zoneId)
        addProp(lx, baseY + 0.96f, lz, 0.055f, 1.82f, 0.055f, PropShape.CYLINDER, PropMaterial.BRONZE_FIXTURE, zoneId)
        addProp(lx, baseY + 1.98f, lz, 0.58f, 0.44f, 0.58f, PropShape.LAMP_SHADE, PropMaterial.WARM_LAMP_GLOW, zoneId)
        lights += Vec3(cx, baseY + 2.7f, cz) to Vec3(1.22f, 1.00f, 0.78f)
    }

    /** Ocean Dining Pavilion: Sculpted walnut-and-marble banquet table, 6 curved-shell dining chairs, twin wine/glassware settings, ceramic centerpiece & brass halo chandelier. */
    fun furnishDiningRoom(zoneId: Int, cx: Float, baseY: Float, cz: Float) {
        addBox(cx - 0.92f, baseY, cz - 1.88f, cx + 0.92f, baseY + 0.74f, cz + 1.88f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = zoneId)
        addBox(cx - 1.28f, baseY + 0.74f, cz - 2.30f, cx + 1.28f, baseY + 0.84f, cz + 2.30f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
        // Curated Table Centerpiece: buoyant sculptural ceramic vase + twin crystal decanter & glass settings
        addBuoyantProp(cx, baseY + 0.84f, cz, 0.62f, 0.74f, 0.62f, PropShape.BOTANICAL_VASE, PropMaterial.TERRACOTTA_VASE, zoneId, rotY = 15f, draft = 0.11f)
        addProp(cx, baseY + 0.84f, cz - 1.18f, 0.90f, 0.90f, 0.90f, PropShape.TABLEWARE_SET, PropMaterial.CRYSTAL_GLASSWARE, zoneId, rotY = 28f)
        addProp(cx, baseY + 0.84f, cz + 1.18f, 0.90f, 0.90f, 0.90f, PropShape.TABLEWARE_SET, PropMaterial.CRYSTAL_GLASSWARE, zoneId, rotY = -152f)

        // 6 Sculpted Curved-Shell Dining Chairs tucked gracefully along both sides (float & drift on floodwater!)
        for (dz in listOf(-1.35f, 0f, 1.35f)) {
            addBuoyantProp(cx - 1.56f, baseY, cz + dz, 1.15f, 1.04f, 1.15f, PropShape.LOUNGE_CHAIR, PropMaterial.VELVET_TEAL, zoneId, rotY = 90f, draft = 0.24f)
            addBuoyantProp(cx + 1.56f, baseY, cz + dz, 1.15f, 1.04f, 1.15f, PropShape.LOUNGE_CHAIR, PropMaterial.VELVET_TEAL, zoneId, rotY = -90f, draft = 0.24f)
        }
        addProp(cx, baseY + 3.05f, cz, 2.4f, 2.4f, 2.4f, PropShape.TORUS_RING, PropMaterial.WARM_LIGHT_STRIP, zoneId)
        addProp(cx, baseY + 2.92f, cz, 2.6f, 2.6f, 2.6f, PropShape.TORUS_RING, PropMaterial.BRONZE_FIXTURE, zoneId)
        addProp(cx, baseY + 2.95f, cz, 1.85f, 1.25f, 1.85f, PropShape.PENDANT_CLUSTER, PropMaterial.BRONZE_FIXTURE, zoneId, rotY = 90f)
    }

    /** Master / Guest Bedroom: King platform bed, fluted headboard, velvet foot throw, twin lamps, sculptural bedside vase & curved reading chair. */
    fun furnishBedroom(zoneId: Int, cx: Float, baseY: Float, cz: Float, headAtNegativeZ: Boolean = true) {
        val dir = if (headAtNegativeZ) 1f else -1f
        // Bordered Designer Rug under bed
        addBox(cx - 2.75f, baseY + 0.01f, cz - 2.35f, cx + 2.75f, baseY + 0.03f, cz + 2.35f, PropMaterial.LINEN_IVORY, solid = false, zoneId = zoneId)
        addBox(cx - 2.60f, baseY + 0.02f, cz - 2.20f, cx + 2.60f, baseY + 0.045f, cz + 2.20f, PropMaterial.RUG_SLATE, solid = false, zoneId = zoneId)
        // Smoked-Walnut King Platform Frame + Recessed Warm Underglow
        addBox(cx - 1.58f, baseY + 0.05f, cz - 1.48f, cx + 1.58f, baseY + 0.34f, cz + 1.48f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = zoneId)
        addBox(cx - 1.48f, baseY + 0.04f, cz - 1.42f, cx + 1.48f, baseY + 0.09f, cz + 1.42f, PropMaterial.WARM_LIGHT_STRIP, solid = false, zoneId = zoneId)
        // Layered White Linen Mattress, Charcoal Duvet & Buoyant Velvet-Teal Foot Throw
        addBox(cx - 1.44f, baseY + 0.34f, cz - 1.36f, cx + 1.44f, baseY + 0.72f, cz + 1.36f, PropMaterial.LINEN_IVORY, vaultable = true, zoneId = zoneId)
        val duvetZ0 = if (headAtNegativeZ) cz - 0.25f else cz - 1.38f
        val duvetZ1 = if (headAtNegativeZ) cz + 1.38f else cz + 0.25f
        addBox(cx - 1.48f, baseY + 0.68f, duvetZ0, cx + 1.48f, baseY + 0.78f, duvetZ1, PropMaterial.LUXURY_FABRIC, solid = false, zoneId = zoneId)
        val throwZ = if (headAtNegativeZ) cz + 1.02f else cz - 1.02f
        addBuoyantBox(cx - 1.50f, baseY + 0.73f, throwZ - 0.28f, cx + 1.50f, baseY + 0.81f, throwZ + 0.28f, PropMaterial.VELVET_TEAL, zoneId = zoneId, draft = 0.03f)
        // Fluted Upholstered Headboard + Bronze Inlay Trim & Twin Plump Buoyant Pillows
        val headZ = cz - 1.42f * dir
        addBox(cx - 2.40f, baseY + 0.04f, headZ - 0.14f, cx + 2.40f, baseY + 1.62f, headZ + 0.14f, PropMaterial.WALNUT_SLATS, zoneId = zoneId)
        addBox(cx - 2.38f, baseY + 1.56f, headZ - 0.15f, cx + 2.38f, baseY + 1.64f, headZ + 0.15f, PropMaterial.BRONZE_FIXTURE, solid = false, zoneId = zoneId)
        addBox(cx - 1.55f, baseY + 0.68f, headZ + 0.10f * dir - 0.08f, cx + 1.55f, baseY + 1.48f, headZ + 0.10f * dir + 0.08f, PropMaterial.LINEN_IVORY, solid = false, zoneId = zoneId)
        val pillowZ = headZ + 0.42f * dir
        addBuoyantBox(cx - 1.18f, baseY + 0.72f, pillowZ - 0.26f, cx - 0.18f, baseY + 0.96f, pillowZ + 0.26f, PropMaterial.PORCELAIN_WHITE, zoneId = zoneId, draft = 0.06f)
        addBuoyantBox(cx + 0.18f, baseY + 0.72f, pillowZ - 0.26f, cx + 1.18f, baseY + 0.96f, pillowZ + 0.26f, PropMaterial.PORCELAIN_WHITE, zoneId = zoneId, draft = 0.06f)
        addBuoyantBox(cx - 0.42f, baseY + 0.74f, pillowZ + 0.26f * dir - 0.14f, cx + 0.42f, baseY + 0.94f, pillowZ + 0.26f * dir + 0.14f, PropMaterial.VELVET_TEAL, zoneId = zoneId, draft = 0.05f)

        // Flanking Walnut Nightstands + Glowing Warm Drum-Shade Table Lamps + Buoyant Ceramic Vase
        for ((idx, side) in listOf(-2.08f, 2.08f).withIndex()) {
            val nx = cx + side
            val nz = headZ + 0.42f * dir
            addBox(nx - 0.40f, baseY, nz - 0.36f, nx + 0.40f, baseY + 0.56f, nz + 0.36f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = zoneId)
            addBox(nx - 0.42f, baseY + 0.56f, nz - 0.38f, nx + 0.42f, baseY + 0.60f, nz + 0.38f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
            addProp(nx, baseY + 0.74f, nz, 0.12f, 0.30f, 0.12f, PropShape.CYLINDER, PropMaterial.BRONZE_FIXTURE, zoneId)
            addProp(nx, baseY + 1.00f, nz, 0.36f, 0.28f, 0.36f, PropShape.LAMP_SHADE, PropMaterial.WARM_LAMP_GLOW, zoneId)
            if (idx == 0) {
                addBuoyantProp(nx + 0.22f, baseY + 0.60f, nz + 0.16f * dir, 0.34f, 0.42f, 0.34f, PropShape.BOTANICAL_VASE, PropMaterial.TERRACOTTA_VASE, zoneId, rotY = 30f, draft = 0.08f)
            }
        }
        // Sculpted Corner Reading Chair near foot of bed (buoyant!)
        addBuoyantProp(cx + 2.35f, baseY, cz + 1.55f * dir, 1.32f, 1.08f, 1.32f, PropShape.LOUNGE_CHAIR, PropMaterial.VELVET_TEAL, zoneId, rotY = -145f, draft = 0.24f)
        lights += Vec3(cx, baseY + 2.6f, cz) to Vec3(1.24f, 0.98f, 0.74f)
    }

    /** Luxury Spa Bathroom: Freestanding oval soaking tub with curved bronze floor filler & bath caddy, floating double vanity with twin curved faucets, backlit mirror & rain shower. */
    fun furnishLuxuryBathroom(zoneId: Int, cx: Float, baseY: Float, cz: Float, mirrorX: Float = 1f) {
        // Freestanding White-Porcelain Oval Soaking Bathtub + Sculpted 180° Curved Bronze Floor Filler + Buoyant Spa Bath Caddy!
        val tubX = cx + 1.4f * mirrorX
        val tubZ = cz - 1.1f
        addProp(tubX, baseY + 0.38f, tubZ, 1.98f, 0.74f, 1.14f, PropShape.OVAL_BASIN, PropMaterial.PORCELAIN_WHITE, zoneId)
        addProp(tubX + 1.05f * mirrorX, baseY, tubZ, 0.72f, 1.15f, 0.72f, PropShape.CURVED_FAUCET, PropMaterial.BRONZE_FIXTURE, zoneId, rotY = if (mirrorX > 0f) -90f else 90f)
        // Buoyant Walnut Spa Bath Caddy spanning the tub with candle & ceramic bottle
        addBuoyantBox(tubX - 0.18f, baseY + 0.73f, tubZ - 0.56f, tubX + 0.18f, baseY + 0.78f, tubZ + 0.56f, PropMaterial.WALNUT_SLATS, zoneId = zoneId, draft = 0.025f)
        addBuoyantProp(tubX, baseY + 0.86f, tubZ - 0.22f, 0.10f, 0.16f, 0.10f, PropShape.CYLINDER, PropMaterial.WARM_LAMP_GLOW, zoneId, draft = 0.05f, centeredY = true)
        addBuoyantProp(tubX, baseY + 0.78f, tubZ + 0.20f, 0.28f, 0.34f, 0.28f, PropShape.BOTANICAL_VASE, PropMaterial.TERRACOTTA_VASE, zoneId, draft = 0.07f)

        // Floating Double Marble Vanity + Dual Porcelain Vessel Basins + Twin Curved Gooseneck Bronze Faucets + Folded Towels
        val vanZ = cz + 2.15f
        addBox(cx - 1.85f, baseY + 0.38f, vanZ - 0.42f, cx + 1.85f, baseY + 0.86f, vanZ + 0.42f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = zoneId)
        addBox(cx - 1.92f, baseY + 0.86f, vanZ - 0.46f, cx + 1.92f, baseY + 0.94f, vanZ + 0.46f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
        for (bx in listOf(-0.92f, 0.92f)) {
            addProp(cx + bx, baseY + 1.04f, vanZ, 0.64f, 0.22f, 0.46f, PropShape.OVAL_BASIN, PropMaterial.PORCELAIN_WHITE, zoneId)
            addProp(cx + bx, baseY + 0.94f, vanZ + 0.28f, 0.48f, 0.52f, 0.48f, PropShape.CURVED_FAUCET, PropMaterial.BRONZE_FIXTURE, zoneId, rotY = 180f)
        }
        // Folded Spa Linen Towel Stack in center of vanity (floats when water reaches vanity!)
        addBuoyantBox(cx - 0.24f, baseY + 0.94f, vanZ - 0.18f, cx + 0.24f, baseY + 1.02f, vanZ + 0.18f, PropMaterial.LINEN_IVORY, zoneId = zoneId, draft = 0.03f)
        addBuoyantBox(cx - 0.22f, baseY + 1.02f, vanZ - 0.16f, cx + 0.22f, baseY + 1.09f, vanZ + 0.16f, PropMaterial.VELVET_TEAL, zoneId = zoneId, draft = 0.03f)

        // Backlit Halo Mirror above Vanity
        addBox(cx - 1.65f, baseY + 1.38f, vanZ + 0.36f, cx + 1.65f, baseY + 2.52f, vanZ + 0.44f, PropMaterial.WARM_LIGHT_STRIP, solid = false, zoneId = zoneId)
        addProp(cx, baseY + 1.95f, vanZ + 0.34f, 3.35f, 1.18f, 0.12f, PropShape.HOLLOW_FRAME, PropMaterial.BRONZE_FIXTURE, zoneId)

        // Walk-in Glass Rain-Shower Stall
        val shX = cx - 1.85f * mirrorX
        val shZ = cz - 1.25f
        addBox(shX - 0.95f, baseY, shZ - 0.95f, shX + 0.95f, baseY + 0.08f, shZ + 0.95f, PropMaterial.POLISHED_MARBLE, solid = false, zoneId = zoneId)
        addProp(shX, baseY + 2.62f, shZ, 0.58f, 0.06f, 0.58f, PropShape.CYLINDER, PropMaterial.STAINLESS_STEEL, zoneId)
        addProp(shX, baseY + 2.86f, shZ, 0.05f, 0.48f, 0.05f, PropShape.CYLINDER, PropMaterial.STAINLESS_STEEL, zoneId)
        // Shatterable Glass Shower Screen!
        addPanel(zoneId, GlassType.MANSION_INTERIOR, shX + 0.95f * mirrorX - 0.04f, baseY + 0.08f, shZ - 0.92f, shX + 0.95f * mirrorX + 0.04f, baseY + 2.65f, shZ + 0.92f, normalAxis = 0, leaksWater = false)
        lights += Vec3(cx, baseY + 2.75f, cz) to Vec3(1.12f, 1.08f, 0.98f)
    }

    /** Framed backlit museum artwork. */
    fun addFramedArtwork(x: Float, y: Float, z: Float, w: Float, h: Float, rotY: Float, zoneId: Int) {
        addProp(x, y, z, w, h, 0.14f, PropShape.HOLLOW_FRAME, PropMaterial.BRONZE_FIXTURE, zoneId, rotY = rotY)
        addProp(x, y, z, w * 0.86f, h * 0.86f, 0.05f, PropShape.BEVELED_BOX, PropMaterial.GALLERY_ART, zoneId, rotY = rotY)
        addProp(x, y + h * 0.56f, z, w * 0.58f, 0.06f, 0.14f, PropShape.BEVELED_BOX, PropMaterial.WARM_LIGHT_STRIP, zoneId, rotY = rotY)
    }

    /** High-LOD architectural indoor olive/ficus tree in fluted obsidian & bronze planter. */
    fun addIndoorPlanter(x: Float, baseY: Float, z: Float, zoneId: Int, scale: Float = 1.0f) {
        addProp(x, baseY + 0.34f * scale, z, 0.86f * scale, 0.68f * scale, 0.86f * scale, PropShape.FLUTED_COLUMN, PropMaterial.MATTE_OBSIDIAN, zoneId)
        addProp(x, baseY + 0.68f * scale, z, 0.92f * scale, 0.08f * scale, 0.92f * scale, PropShape.TORUS_RING, PropMaterial.BRONZE_FIXTURE, zoneId)
        addProp(x, baseY + 1.05f * scale, z, 0.13f * scale, 0.80f * scale, 0.13f * scale, PropShape.CYLINDER, PropMaterial.WALNUT_SLATS, zoneId)
        addProp(x, baseY + 1.72f * scale, z, 1.55f * scale, 1.42f * scale, 1.55f * scale, PropShape.PLANTER_TREE, PropMaterial.BOTANICAL_LEAF, zoneId, rotY = (x * 19f + z * 11f))
    }

    /**
     * Multi-Layer Living Underwater Ocean Reef Ecosystem flanking every glass tunnel & mansion:
     * - Foreground reef shelves: mossy boulder beds, dense 19-blade seagrass meadows, feathery sea ferns,
     *   fluted tube sponges, tiered table corals, staghorn/brain/sea-fan corals, glowing anemones & tall gas-bladder kelp!
     * - Mid-ground sculpted geology: stratified limestone cliff spires, hexagonal volcanic basalt column clusters,
     *   and sweeping natural underwater limestone sea-arches framing vistas!
     * - Far background canyon ridges for deep underwater depth parallax!
     * - Living schools of tropical reef fish & gliding Manta Rays!
     */
    fun addOceanBackdrop(x: Float, zList: List<Float>, height: Float, zoneId: Int) {
        val sideSign = if (x < 0f) -1f else if (x > 0f) 1f else 0f
        for ((idx, z) in zList.withIndex()) {
            // Volumetric sunlit ocean god-ray shaft
            addProp(x, height * 0.55f, z, 2.6f, height * 1.48f, 2.6f, PropShape.OCEAN_SHAFT, PropMaterial.COOL_COVE_LIGHT, zoneId)

            val nearX = x + sideSign * (0.9f + (idx % 2) * 1.0f)
            val midX = x + sideSign * (5.2f + (idx % 3) * 1.7f)
            val farX = x + sideSign * (13.8f + (idx % 3) * 3.4f)
            val seabedY = -2.35f

            // 1. Foreground Rippled Sand Shelf & Mossy Reef Boulder Beds right outside the glass
            addProp(midX, seabedY, z, 12.5f, 2.8f, 12.5f, PropShape.SEABED_MOUND, PropMaterial.SANDY_SEABED, zoneId, rotY = idx * 33f)
            addProp(nearX + sideSign * 0.4f, seabedY + 0.18f, z - 0.7f, 2.8f, 2.2f, 2.8f, PropShape.BOULDER_CLUSTER, PropMaterial.MOSSY_REEF_ROCK, zoneId, rotY = idx * 59f)
            addProp(nearX + sideSign * 2.1f, seabedY + 0.12f, z + 2.5f, 2.4f, 1.85f, 2.4f, PropShape.BOULDER_CLUSTER, PropMaterial.REEF_LIMESTONE, zoneId, rotY = idx * 83f + 25f)

            // 2. Sculpted Mid-Ground Geology: Stratified Limestone Cliffs, Hex Basalt Clusters & Sweeping Sea-Arches!
            val rockH = height * (1.05f + (idx % 3) * 0.34f)
            addProp(
                midX + sideSign * 2.4f, rockH * 0.24f - 1.75f, z + ((idx % 2) - 0.5f) * 2.2f,
                6.2f + (idx % 2) * 2.4f, rockH, 6.4f,
                PropShape.REEF_ROCK, PropMaterial.REEF_LIMESTONE, zoneId,
                rotY = idx * 47f
            )
            // Hexagonal volcanic basalt column formation echoing the estate's honeycomb windows!
            val basaltH = (3.8f + (idx % 3) * 1.6f).coerceAtMost(height + 1.8f)
            addProp(
                nearX + sideSign * 3.1f, seabedY + 0.05f, z + (if ((idx and 1) == 0) 2.8f else -2.6f),
                3.4f, basaltH, 3.4f,
                PropShape.BASALT_CLUSTER, PropMaterial.BASALT_DARK, zoneId,
                rotY = idx * 41f
            )
            // Sweeping natural underwater limestone sea-arch framing the mid-ground ocean vista!
            if (idx % 2 == 0 && sideSign != 0f) {
                val archH = (5.4f + (idx % 3) * 1.4f).coerceAtMost(height + 2.5f)
                addProp(
                    midX + sideSign * 1.4f, seabedY - 0.1f, z - 2.4f,
                    7.4f, archH, 3.6f,
                    PropShape.REEF_ARCH, PropMaterial.MOSSY_REEF_ROCK, zoneId,
                    rotY = 90f + sideSign * 14f
                )
            }
            // Far background abyssal canyon cliff spires for deep ocean parallax!
            if (sideSign != 0f) {
                val farH = height * (1.55f + (idx % 2) * 0.45f)
                addProp(
                    farX, farH * 0.22f - 2.4f, z + (if ((idx and 1) == 0) -3.0f else 3.2f),
                    10.5f, farH, 10.2f,
                    if ((idx and 1) == 0) PropShape.REEF_ROCK else PropShape.BASALT_CLUSTER,
                    if ((idx and 1) == 0) PropMaterial.MOSSY_REEF_ROCK else PropMaterial.BASALT_DARK,
                    zoneId,
                    rotY = idx * 63f
                )
            }

            // 3. Lush Swaying Giant Kelp Forests, Dense 19-Blade Seagrass Meadows & Feathery Sea Ferns!
            val kelpH = (4.8f + (idx % 3) * 1.7f).coerceAtMost(height + 3.0f)
            addProp(nearX + sideSign * 0.6f, seabedY + 0.28f, z - 1.4f, 1.65f, kelpH, 1.65f, PropShape.KELP_CLUSTER, PropMaterial.KELP_FROND, zoneId, rotY = idx * 61f)
            addProp(nearX + sideSign * 2.5f, seabedY + 0.35f, z + 2.1f, 1.95f, kelpH * 1.15f, 1.95f, PropShape.KELP_CLUSTER, PropMaterial.KELP_FROND, zoneId, rotY = idx * 83f + 40f)
            addProp(nearX - sideSign * 0.3f, seabedY + 0.48f, z + 0.6f, 1.85f, 1.45f, 1.85f, PropShape.SEAGRASS_TUFT, PropMaterial.SEAGRASS_GREEN, zoneId, rotY = idx * 29f)
            addProp(nearX + sideSign * 1.5f, seabedY + 0.45f, z - 2.7f, 1.75f, 1.30f, 1.75f, PropShape.SEAGRASS_TUFT, PropMaterial.SEAGRASS_GREEN, zoneId, rotY = idx * 71f)
            // Feathery pinnate sea ferns nestled along boulder pockets
            addProp(nearX + sideSign * 0.9f, seabedY + 0.56f, z - 0.1f, 1.45f, 1.55f, 1.45f, PropShape.SEA_FERN, PropMaterial.SEA_FERN_JADE, zoneId, rotY = idx * 49f)
            addProp(nearX + sideSign * 2.2f, seabedY + 0.50f, z + 1.2f, 1.30f, 1.35f, 1.30f, PropShape.SEA_FERN, PropMaterial.SEA_FERN_JADE, zoneId, rotY = idx * 97f)

            // 4. Multi-Species Reef Corals (Tiered Table Coral, Fluted Tube Sponges, Staghorn, Brain, Sea Fans & Anemones)
            val coralY = seabedY + 0.62f
            addProp(nearX + sideSign * 1.1f, coralY + 0.10f, z + 1.2f, 1.95f, 1.40f, 1.95f, PropShape.CORAL_TABLE, PropMaterial.CORAL_TABLE_TEAL, zoneId, rotY = idx * 43f)
            val spongeMat = if ((idx and 1) == 0) PropMaterial.SPONGE_MAGENTA else PropMaterial.SPONGE_AMBER
            addProp(nearX + sideSign * 0.3f, coralY + 0.06f, z - 1.9f, 1.25f, 1.55f, 1.25f, PropShape.TUBE_SPONGE, spongeMat, zoneId, rotY = idx * 77f)
            addProp(nearX + sideSign * 1.6f, coralY, z + 0.2f, 1.55f, 1.65f, 1.55f, PropShape.CORAL_STAGHORN, PropMaterial.CORAL_ORANGE, zoneId, rotY = idx * 53f)
            addProp(nearX + sideSign * 2.0f, coralY - 0.10f, z - 0.9f, 1.45f, 1.15f, 1.45f, PropShape.CORAL_BRAIN, PropMaterial.CORAL_BRAIN_GOLD, zoneId, rotY = idx * 37f)
            addProp(nearX + sideSign * 1.2f, coralY + 0.16f, z - 2.6f, 1.45f, 1.65f, 1.45f, PropShape.CORAL_FAN, PropMaterial.CORAL_ROSE, zoneId, rotY = idx * 67f + 20f)
            addProp(nearX + sideSign * 0.1f, coralY + 0.08f, z + 2.4f, 1.05f, 0.98f, 1.05f, PropShape.ANEMONE_CLUSTER, PropMaterial.ANEMONE_GLOW, zoneId, rotY = idx * 41f)

            // 5. Exterior Submarine Structural Anchor Pylon & Warm Reef Floodlight Housing
            if (idx % 2 == 0 && sideSign != 0f) {
                val strutX = x - sideSign * 2.1f
                addProp(strutX, -1.35f, z, 0.42f, 2.8f, 0.42f, PropShape.OCTA_BARREL, PropMaterial.MATTE_OBSIDIAN, zoneId, rotX = 12f)
                addProp(strutX + sideSign * 0.35f, -0.32f, z, 0.36f, 0.20f, 0.36f, PropShape.CYLINDER, PropMaterial.OCEAN_FLOODLIGHT, zoneId)
            }

            // 6. Swimming Schools of Tropical Reef Fish (strictly outside glass bounds!)
            if (sideSign != 0f) {
                val schoolCenter = Vec3(nearX + sideSign * (1.5f + (idx % 2) * 0.9f), 1.35f + (idx % 3) * 1.15f, z)
                val species = when (idx % 3) {
                    0 -> MarineSpecies.GOLDEN_TANG
                    1 -> MarineSpecies.AZURE_DAMSEL
                    else -> MarineSpecies.CORAL_ANTHIAS
                }
                val fishCount = if (idx % 2 == 0) 7 else 5
                for (f in 0 until fishCount) {
                    val phaseOff = (f.toFloat() / fishCount) * 6.283f + idx * 1.15f
                    marineCreatures += MarineCreature(
                        species = species,
                        zoneId = zoneId,
                        orbitCenter = Vec3(
                            schoolCenter.x + ((f % 3) - 1) * 0.52f,
                            schoolCenter.y + ((f % 2) - 0.5f) * 0.48f,
                            schoolCenter.z + ((f % 3) - 1) * 0.62f
                        ),
                        orbitRadiusX = 1.05f + (f % 3) * 0.26f,
                        orbitRadiusZ = 3.1f + (f % 2) * 1.25f,
                        verticalAmp = 0.28f + (f % 3) * 0.12f,
                        orbitSpeed = (0.48f + (f % 3) * 0.08f) * (if (sideSign > 0f) 1f else -1f),
                        phase = phaseOff,
                        scale = 0.36f + (f % 3) * 0.07f
                    )
                }
            }
        }

        // 7. Majestic Gliding Manta Ray & Cruising Sea Turtle sweeping along every glass facade!
        if (zList.isNotEmpty() && sideSign != 0f) {
            val midZ = zList[zList.size / 2]
            marineCreatures += MarineCreature(
                species = MarineSpecies.MANTA_RAY,
                zoneId = zoneId,
                orbitCenter = Vec3(x + sideSign * 1.6f, height + 2.35f, midZ),
                orbitRadiusX = 5.2f,
                orbitRadiusZ = 10.5f,
                verticalAmp = 0.65f,
                orbitSpeed = 0.22f * sideSign,
                phase = x * 0.3f + midZ * 0.1f,
                scale = 2.15f
            )
            // Serene Green Sea Turtle cruising across the coral arches & kelp beds outside the glass
            val turtleZ = zList[(zList.size / 3).coerceIn(0, zList.lastIndex)]
            marineCreatures += MarineCreature(
                species = MarineSpecies.SEA_TURTLE,
                zoneId = zoneId,
                orbitCenter = Vec3(x + sideSign * 4.4f, (1.95f + height * 0.26f).coerceAtMost(height - 0.4f), turtleZ),
                orbitRadiusX = 2.4f,
                orbitRadiusZ = 7.2f,
                verticalAmp = 0.52f,
                orbitSpeed = 0.25f * (if (sideSign > 0f) -1f else 1f),
                phase = x * 0.17f + turtleZ * 0.21f + 1.4f,
                scale = 1.18f
            )
        }
    }

    /**
     * Full 3D Underwater Reef Vista placed directly beyond North & South glass endcaps
     * (Entry South endcap z > +4.0 and Sanctuary North endcap z < -190.0) so looking straight out
     * frames organic limestone cliffs, a sweeping natural stone arch, lush swaying kelp & corals,
     * vibrant fish schools, a gliding sea turtle, and an overhead manta ray!
     */
    fun addEndcapOceanVista(
        centerX: Float,
        zEdge: Float,
        outwardSignZ: Float,
        widthSpan: Float,
        height: Float,
        zoneId: Int
    ) {
        val seabedY = -2.35f
        val halfSpan = widthSpan * 0.5f

        // Sunlit volumetric god-ray shafts framing the vista
        for (i in -1..1) {
            val sx = centerX + i * (halfSpan * 0.55f)
            val sz = zEdge + outwardSignZ * (7.5f + kotlin.math.abs(i) * 2.5f)
            addProp(sx, height * 0.58f, sz, 2.8f, height * 1.55f, 2.8f, PropShape.OCEAN_SHAFT, PropMaterial.COOL_COVE_LIGHT, zoneId)
        }

        // 1. Centerpiece Natural Underwater Stone Arch framing the sunlit open ocean beyond
        val archZ = zEdge + outwardSignZ * 11.2f
        val archH = (height * 1.15f).coerceIn(5.4f, 9.2f)
        addProp(
            centerX + 0.6f, seabedY - 0.15f, archZ,
            (widthSpan * 0.56f).coerceIn(8.2f, 13.5f), archH, 4.2f,
            PropShape.REEF_ARCH, PropMaterial.MOSSY_REEF_ROCK, zoneId,
            rotY = if (outwardSignZ > 0f) 11f else -12f
        )

        // 2. Flanking Organic Weathered Limestone Cliffs, Basalt Clusters & Distant Canyon Spires
        for (side in floatArrayOf(-1f, 1f)) {
            val cliffX = centerX + side * (halfSpan * 0.62f)
            val cliffZ = zEdge + outwardSignZ * (11.5f + (if (side > 0f) 2.2f else 0.5f))
            val cliffH = height * (1.28f + if (side > 0f) 0.24f else 0.08f)
            addProp(
                cliffX, cliffH * 0.22f - 1.85f, cliffZ,
                6.8f, cliffH, 6.4f,
                PropShape.REEF_ROCK, PropMaterial.REEF_LIMESTONE, zoneId,
                rotY = side * 38f + 15f
            )
            addProp(
                centerX + side * (halfSpan * 0.36f), seabedY + 0.05f, zEdge + outwardSignZ * 6.8f,
                3.2f, (3.6f + height * 0.25f).coerceAtMost(6.4f), 3.2f,
                PropShape.BASALT_CLUSTER, PropMaterial.BASALT_DARK, zoneId,
                rotY = side * 52f
            )
            // Deep background canyon ridges melting naturally into underwater aerial perspective
            val farH = height * (1.75f + if (side > 0f) 0.30f else 0.12f)
            addProp(
                centerX + side * (halfSpan * 0.92f), farH * 0.20f - 2.4f, zEdge + outwardSignZ * 22.5f,
                11.5f, farH, 10.5f,
                PropShape.REEF_ROCK, PropMaterial.MOSSY_REEF_ROCK, zoneId,
                rotY = side * 71f
            )
        }
        // Subtle distant center reef silhouette visible through the stone arch
        addProp(
            centerX - 1.8f, height * 0.28f - 2.3f, zEdge + outwardSignZ * 27.5f,
            12.0f, height * 1.65f, 10.0f,
            PropShape.REEF_ROCK, PropMaterial.REEF_LIMESTONE, zoneId,
            rotY = 27f
        )

        // 3. Foreground Mossy Boulders, Lush Swaying Kelp, Sea Ferns, Seagrass & Multi-Species Corals
        val cols = 5
        for (i in 0 until cols) {
            val frac = (i.toFloat() / (cols - 1)) - 0.5f // -0.5..+0.5
            val px = centerX + frac * widthSpan * 0.92f
            val nearZ = zEdge + outwardSignZ * (4.2f + (i % 2) * 1.9f)
            val midZ = zEdge + outwardSignZ * (7.8f + ((i + 1) % 2) * 2.1f)
            val coralY = seabedY + 0.58f

            addProp(px, seabedY + 0.16f, nearZ, 2.7f, 2.0f, 2.7f, PropShape.BOULDER_CLUSTER, if ((i and 1) == 0) PropMaterial.MOSSY_REEF_ROCK else PropMaterial.REEF_LIMESTONE, zoneId, rotY = i * 57f)
            addProp(px + 0.8f, seabedY + 0.44f, nearZ + outwardSignZ * 0.6f, 1.85f, 1.45f, 1.85f, PropShape.SEAGRASS_TUFT, PropMaterial.SEAGRASS_GREEN, zoneId, rotY = i * 31f)
            addProp(px - 0.7f, seabedY + 0.52f, nearZ + outwardSignZ * 1.1f, 1.45f, 1.55f, 1.45f, PropShape.SEA_FERN, PropMaterial.SEA_FERN_JADE, zoneId, rotY = i * 67f)

            val kelpH = (4.6f + (i % 3) * 1.4f).coerceAtMost(height + 2.2f)
            addProp(px + (if ((i and 1) == 0) -1.1f else 1.2f), seabedY + 0.30f, midZ, 1.85f, kelpH, 1.85f, PropShape.KELP_CLUSTER, PropMaterial.KELP_FROND, zoneId, rotY = i * 73f)

            when (i % 4) {
                0 -> addProp(px - 0.3f, coralY + 0.08f, nearZ + outwardSignZ * 0.4f, 1.95f, 1.38f, 1.95f, PropShape.CORAL_TABLE, PropMaterial.CORAL_TABLE_TEAL, zoneId, rotY = i * 41f)
                1 -> addProp(px + 0.2f, coralY + 0.05f, nearZ + outwardSignZ * 0.3f, 1.30f, 1.55f, 1.30f, PropShape.TUBE_SPONGE, PropMaterial.SPONGE_MAGENTA, zoneId, rotY = i * 53f)
                2 -> addProp(px - 0.2f, coralY + 0.02f, nearZ + outwardSignZ * 0.5f, 1.55f, 1.65f, 1.55f, PropShape.CORAL_STAGHORN, PropMaterial.CORAL_ORANGE, zoneId, rotY = i * 47f)
                else -> addProp(px + 0.3f, coralY + 0.14f, nearZ + outwardSignZ * 0.4f, 1.45f, 1.65f, 1.45f, PropShape.CORAL_FAN, PropMaterial.CORAL_ROSE, zoneId, rotY = i * 61f)
            }
            if (i % 2 == 1) {
                addProp(px - 0.9f, coralY + 0.06f, midZ - outwardSignZ * 0.9f, 1.05f, 0.96f, 1.05f, PropShape.ANEMONE_CLUSTER, PropMaterial.ANEMONE_GLOW, zoneId, rotY = i * 83f)
            }
        }

        // 4. Lively 3D Marine Life right outside the glass endcap (strictly outside glass bounds!)
        // School A: Golden Tangs circling gracefully in front of the arch
        val schoolAZ = zEdge + outwardSignZ * 6.4f
        for (f in 0 until 8) {
            val phaseOff = (f.toFloat() / 8f) * 6.283f
            marineCreatures += MarineCreature(
                species = MarineSpecies.GOLDEN_TANG,
                zoneId = zoneId,
                orbitCenter = Vec3(centerX - 1.4f + ((f % 3) - 1) * 0.5f, 1.45f + (f % 2) * 0.55f, schoolAZ),
                orbitRadiusX = (halfSpan * 0.42f).coerceIn(2.6f, 5.2f),
                orbitRadiusZ = 1.65f,
                verticalAmp = 0.32f,
                orbitSpeed = 0.52f + (f % 3) * 0.05f,
                phase = phaseOff,
                scale = 0.38f + (f % 3) * 0.06f
            )
        }
        // School B: Azure Damsels darting slightly deeper near the coral arch
        val schoolBZ = zEdge + outwardSignZ * 8.8f
        for (f in 0 until 7) {
            val phaseOff = (f.toFloat() / 7f) * 6.283f + 2.1f
            marineCreatures += MarineCreature(
                species = MarineSpecies.AZURE_DAMSEL,
                zoneId = zoneId,
                orbitCenter = Vec3(centerX + 2.2f + ((f % 3) - 1) * 0.45f, 2.35f + (f % 2) * 0.52f, schoolBZ),
                orbitRadiusX = (halfSpan * 0.48f).coerceIn(3.0f, 6.0f),
                orbitRadiusZ = 1.95f,
                verticalAmp = 0.36f,
                orbitSpeed = -0.46f - (f % 3) * 0.05f,
                phase = phaseOff,
                scale = 0.35f + (f % 2) * 0.07f
            )
        }
        // Cruising Green Sea Turtle gliding serenely across the arch opening
        marineCreatures += MarineCreature(
            species = MarineSpecies.SEA_TURTLE,
            zoneId = zoneId,
            orbitCenter = Vec3(centerX, (2.25f + height * 0.16f).coerceAtMost(height - 0.6f), zEdge + outwardSignZ * 8.6f),
            orbitRadiusX = (halfSpan * 0.52f).coerceIn(3.6f, 7.5f),
            orbitRadiusZ = 2.4f,
            verticalAmp = 0.45f,
            orbitSpeed = 0.26f * outwardSignZ,
            phase = 0.85f,
            scale = 1.22f
        )
        // Overhead Manta Ray sweeping smoothly across the sunlit canopy above
        marineCreatures += MarineCreature(
            species = MarineSpecies.MANTA_RAY,
            zoneId = zoneId,
            orbitCenter = Vec3(centerX, height + 2.1f, zEdge + outwardSignZ * 12.5f),
            orbitRadiusX = (halfSpan * 0.72f).coerceIn(5.2f, 10.5f),
            orbitRadiusZ = 4.2f,
            verticalAmp = 0.58f,
            orbitSpeed = -0.20f * outwardSignZ,
            phase = 1.7f,
            scale = 2.15f
        )
    }

    /**
     * Populates a sunlit coral & mossy boulder garden directly beneath transparent 1F glass floors
     * (all geometry stays below y = -0.35m so looking down through glass floors showcases living ocean depth!).
     */
    fun addUnderFloorReefGarden(
        xMin: Float, xMax: Float,
        zStart: Float, zEnd: Float,
        zoneId: Int,
        skipBox: AABB? = null
    ) {
        val z0 = min(zStart, zEnd)
        val z1 = max(zStart, zEnd)
        val stepZ = 7.8f
        val stepX = 7.6f
        val seabedY = -2.45f
        var idx = 0
        var z = z0 + 3.2f
        while (z < z1 - 2.4f) {
            var x = xMin + 2.4f
            while (x < xMax - 2.0f) {
                val insideSkip = skipBox != null &&
                    x > skipBox.minX - 1.2f && x < skipBox.maxX + 1.2f &&
                    z > skipBox.minZ - 1.2f && z < skipBox.maxZ + 1.2f
                if (!insideSkip) {
                    val jx = (((idx * 37) % 11) - 5) * 0.24f
                    val jz = (((idx * 53) % 11) - 5) * 0.24f
                    val px = x + jx
                    val pz = z + jz
                    // Gently rippled sandy mound + mossy boulders
                    addProp(px, seabedY - 0.15f, pz, 6.4f, 1.35f, 6.4f, PropShape.SEABED_MOUND, PropMaterial.SANDY_SEABED, zoneId, rotY = idx * 41f)
                    addProp(px + 0.5f, seabedY + 0.22f, pz - 0.4f, 2.3f, 1.55f, 2.3f, PropShape.BOULDER_CLUSTER, if ((idx and 1) == 0) PropMaterial.MOSSY_REEF_ROCK else PropMaterial.REEF_LIMESTONE, zoneId, rotY = idx * 67f)
                    // Swaying seagrass carpet & feathery sea fern (capped safely below glass floor at y=0!)
                    addProp(px - 0.8f, seabedY + 0.35f, pz + 0.7f, 1.65f, 1.15f, 1.65f, PropShape.SEAGRASS_TUFT, PropMaterial.SEAGRASS_GREEN, zoneId, rotY = idx * 29f)
                    addProp(px + 1.0f, seabedY + 0.42f, pz + 0.6f, 1.25f, 1.25f, 1.25f, PropShape.SEA_FERN, PropMaterial.SEA_FERN_JADE, zoneId, rotY = idx * 53f)
                    when (idx % 4) {
                        0 -> addProp(px - 0.4f, seabedY + 0.48f, pz - 0.9f, 1.60f, 1.10f, 1.60f, PropShape.CORAL_TABLE, PropMaterial.CORAL_TABLE_TEAL, zoneId, rotY = idx * 31f)
                        1 -> addProp(px - 0.5f, seabedY + 0.42f, pz - 0.8f, 1.05f, 1.28f, 1.05f, PropShape.TUBE_SPONGE, PropMaterial.SPONGE_MAGENTA, zoneId, rotY = idx * 47f)
                        2 -> addProp(px - 0.3f, seabedY + 0.46f, pz - 0.7f, 1.20f, 1.18f, 1.20f, PropShape.CORAL_STAGHORN, PropMaterial.CORAL_ORANGE, zoneId, rotY = idx * 71f)
                        else -> addProp(px - 0.4f, seabedY + 0.48f, pz - 0.8f, 0.92f, 0.85f, 0.92f, PropShape.ANEMONE_CLUSTER, PropMaterial.ANEMONE_GLOW, zoneId, rotY = idx * 89f)
                    }
                    idx++
                }
                x += stepX
            }
            z += stepZ
        }
    }
}
