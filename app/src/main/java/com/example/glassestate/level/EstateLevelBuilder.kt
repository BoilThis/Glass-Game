package com.example.glassestate.level

import com.example.glassestate.model.*

data class EstateLevelData(
    val zones: List<WaterZone>,
    val rooms: List<RoomRegion>,
    val boxes: List<ArchitecturalBox>,
    val sculptedProps: List<SculptedProp>,
    val glassPanels: List<GlassPanel>,
    val bulkheads: List<WatertightBulkhead>,
    val bilgePumps: List<BilgePump>,
    val drones: List<SecurityDrone>,
    val interactables: List<WorldInteractable>,
    val pointLights: List<Pair<Vec3, Vec3>>,
    val marineCreatures: List<MarineCreature>,
    val buoyantProps: List<BuoyantProp>,
    val stairCascades: List<StairCascadeZone>
)

/**
 * Builds the expansive all-glass underwater complex:
 * - Zone 0: Entry Parallel All-Glass Tunnels (32m long, East & West side-by-side shatterable glass tubes)
 * - Zone 1: Mansion I — Coastal Glass Residence (2-Story: 1F Living, Gourmet Kitchen, Dining, Stairs -> 2F Master Bedroom, Luxury Bathroom)
 * - Zone 2: Parallel All-Glass Tunnel A (36m long dual glass tubes + observation supply bubble)
 * - Zone 3: Mansion II — Sunken Gallery Villa (2-Story: 1F Reflection Pool, Wine Kitchen, Guest Bedroom, Art Lounge -> 2F Sky Art Gallery, Spa Bath, Early Extract)
 * - Zone 4: Parallel Deep All-Glass Tunnel B (36m long dual deep-ocean glass tubes + supply alcove)
 * - Zone 5: Mansion III — Sovereign Sanctuary & Vault (2-Story: 1F Reception, Banquet Kitchen, Living/Study, Spa Bath -> 2F Penthouse Bedroom & Medical Vault)
 */
object EstateLevelBuilder {

    fun build(meta: MetaProgress, activeUpgrades: Set<UpgradeType>): EstateLevelData {
        val b = LevelBuilderDsl()
        val difficultyScale = 1f + activeUpgrades.size * 0.08f
        val startWaterBias = (meta.residualWaterBias * 0.5f).coerceIn(0f, 0.16f)

        // =========================================================================
        // ZONE 0: ENTRY PARALLEL ALL-GLASS TUNNELS (z: +4 -> -28, 32m long!)
        // East Entry Tube (x: -2.6..+2.6) + West Parallel Tube (x: -7.8..-2.6)
        // =========================================================================
        b.zones += WaterZone(
            zoneId = 0,
            name = "Entry Glass Tunnels",
            bounds = AABB(-8.0f, -1.6f, -28f, 2.8f, 3.8f, 4.2f),
            floorY = 0f,
            maxFloodY = 3.5f,
            waterLevel = -0.40f + startWaterBias * 0.3f,
            connectedZones = listOf(1)
        )
        b.addParallelGlassTunnels(
            zoneId = 0,
            westTubeCenterX = -5.2f,
            eastTubeCenterX = 0f,
            tubeHalfWidth = 2.6f,
            zStart = 4.0f,
            zEnd = -28.0f,
            height = 3.6f,
            westLabel = "WEST PARALLEL GLASS TUBE",
            eastLabel = "MAIN ENTRY GLASS TUBE",
            preCrackDividerIndex = 1
        )
        // Rear all-glass endcap behind player spawn
        b.addModularOuterWallX(0, 4.0f, 0f, 3.6f, -7.8f, 2.6f, inflowZ = -1f, paneWidth = 2.6f, paneHeight = 1.8f)

        // Onboarding pre-cracked interior glass bulkhead in Main Entry Tube + Stabilizer & Medkit
        b.addPanel(0, GlassType.TUNNEL_INTERIOR, -2.42f, 0.04f, -4.56f, 2.42f, 3.48f, -4.42f, 2, preCracked = true, leaksWater = false)
        b.addBox(-0.60f, 0.02f, -8.2f, 0.60f, 0.68f, -7.2f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = 0)
        b.addBox(-0.66f, 0.66f, -8.26f, 0.66f, 0.72f, -7.14f, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = 0)
        b.addInteractable(0, InteractType.STABILIZER_PICKUP, Vec3(0f, 1.02f, -7.7f), "PICK UP STABILIZER CHARGE")

        // Parallel West Tube Tactical Cache (visible right through the shatterable glass divider wall!)
        b.addBox(-5.8f, 0.02f, -15.6f, -4.6f, 0.66f, -14.4f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = 0)
        b.addInteractable(0, InteractType.AMMO_CACHE, Vec3(-5.2f, 0.90f, -14.7f), "RESUPPLY AMMO (+30)")
        b.addInteractable(0, InteractType.MEDKIT_PICKUP, Vec3(-5.2f, 0.92f, -15.3f), "MEDKIT (+40 HEALTH)")
        b.addInteractable(0, InteractType.STABILIZER_PICKUP, Vec3(-5.2f, 1.02f, -22.5f), "PICK UP STABILIZER CHARGE")

        // Entry Tunnel Emergency Bilge Pump & Twin Watertight Bulkhead Locks entering Mansion I (z = -28)
        b.addBilgePump(0, Vec3(2.15f, 0f, -19.5f), Vec3(0.0f, 0f, -19.5f), "ENTRY TUNNEL BILGE PUMP")
        b.addWatertightBulkhead(0, 1, centerX = -5.2f, portalZ = -28.0f, width = 5.05f, height = 3.55f, label = "WEST ENTRY WATER LOCK")
        b.addWatertightBulkhead(0, 1, centerX = 0.0f, portalZ = -28.0f, width = 5.05f, height = 3.55f, label = "MAIN ENTRY WATER LOCK")
        b.addUnderFloorReefGarden(-7.6f, 2.4f, 3.5f, -27.5f, 0)
        b.addEndcapOceanVista(centerX = -2.6f, zEdge = 4.0f, outwardSignZ = 1f, widthSpan = 16.5f, height = 5.2f, zoneId = 0)

        // =========================================================================
        // ZONE 1: MANSION I — COASTAL GLASS RESIDENCE (2 STORIES! z: -28 -> -54, x: -14 -> +14, h: 8.0m)
        // 1F: Grand Living Room, Gourmet Kitchen, Ocean Dining, Floating Glass Staircase
        // 2F (Glass Floor at y=4.0m): Master Bedroom, Luxury En-Suite Bathroom, Ocean Mezzanine
        // =========================================================================
        val m1StairCutout = listOf(
            AABB(2.3f, 3.8f, -51.4f, 6.1f, 4.2f, -41.2f),
            AABB(-3.0f, 3.8f, -35.5f, 3.0f, 4.2f, -29.0f) // Double-height entry atrium glass overlook!
        )
        b.zones += WaterZone(
            zoneId = 1,
            name = "Mansion I — Coastal Residence",
            bounds = AABB(-14.2f, -1.6f, -54f, 14.2f, 8.2f, -28f),
            floorY = 0f,
            maxFloodY = 6.8f,
            waterLevel = -0.45f + startWaterBias * 0.5f,
            connectedZones = listOf(0, 2),
            upperFloorY = 4.0f,
            upperFloorCutouts = m1StairCutout
        )
        // Named Sub-Room Volumes (1F & 2F) for live HUD signage
        b.addRoom("1F GRAND LIVING ROOM", 1, -14f, -0.5f, -42f, -3f, 3.9f, -28f, 1)
        b.addRoom("1F GOURMET KITCHEN", 1, 3f, -0.5f, -42f, 14f, 3.9f, -28f, 1)
        b.addRoom("1F OCEAN DINING PAVILION", 1, -14f, -0.5f, -54f, -2.5f, 3.9f, -42f, 1)
        b.addRoom("1F GRAND GLASS STAIRCASE", 1, 2.2f, -0.5f, -52.5f, 6.2f, 4.2f, -40.5f, 1)
        b.addRoom("1F ATRIUM FOYER", 1, -3f, -0.5f, -54f, 3f, 3.9f, -28f, 1)
        b.addRoom("2F MASTER BEDROOM", 2, -14f, 3.9f, -44f, -2f, 8.2f, -28f, 1)
        b.addRoom("2F LUXURY EN-SUITE BATHROOM", 2, 4f, 3.9f, -41.5f, 14f, 8.2f, -28f, 1)
        b.addRoom("2F OCEAN MEZZANINE", 2, -14f, 3.9f, -54f, 14f, 8.2f, -41.5f, 1)

        // 100% Modular All-Glass Shell: 1F Ocean Floor (upwelling geysers if shattered!), 2F Glass Floor, Geodesic Hex Roof & Outer Walls
        b.addModularGlassFloor(1, 0f, -14f, 14f, -54f, -28f, tileX = 4.6f, tileZ = 4.3f, leaksWater = true)
        b.addModularGlassFloor(1, 4.0f, -14f, 14f, -54f, -28f, tileX = 4.6f, tileZ = 4.3f, cutouts = m1StairCutout)
        b.addModularGlassCeiling(1, 8.0f, -14f, 14f, -54f, -28f, tileX = 4.6f, tileZ = 4.3f)

        // Small-Section Modular Outer Ocean Walls (West x=-14, East x=+14, South z=-28, North z=-54)
        b.addModularOuterWallZ(1, -14f, 0f, 8.0f, -28f, -54f, inflowX = 1f, paneWidth = 2.9f, paneHeight = 2.0f)
        b.addModularOuterWallZ(1, 14f, 0f, 8.0f, -28f, -54f, inflowX = -1f, paneWidth = 2.9f, paneHeight = 2.0f)
        b.addModularOuterWallX(1, -28f, 0f, 8.0f, -14f, 14f, inflowZ = -1f, paneWidth = 2.8f, paneHeight = 2.0f, gapMinX = -7.8f, gapMaxX = 2.6f, gapMaxY = 3.6f)
        b.addModularOuterWallX(1, -54f, 0f, 8.0f, -14f, 14f, inflowZ = 1f, paneWidth = 2.8f, paneHeight = 2.0f, gapMinX = -6.0f, gapMaxX = 6.0f, gapMaxY = 3.8f)

        // Interior Shatterable Glass Room Partitions (1F & 2F)
        b.addGlassRoomPartitionZ(1, -3.2f, 0f, 3.9f, -28.2f, -41.8f, doorCenterZ = -35.0f)
        b.addGlassRoomPartitionZ(1, 3.2f, 0f, 3.9f, -28.2f, -40.8f, doorCenterZ = -34.5f)
        b.addGlassRoomPartitionX(1, -41.8f, 0f, 3.9f, -13.8f, -3.2f, doorCenterX = -8.5f)
        b.addGlassRoomPartitionZ(1, -2.2f, 4.0f, 3.9f, -28.2f, -43.6f, doorCenterZ = -39.5f)
        b.addGlassRoomPartitionZ(1, 4.2f, 4.0f, 3.9f, -28.2f, -41.2f, doorCenterZ = -37.2f)
        b.addGlassRoomPartitionX(1, -41.2f, 4.0f, 3.9f, 4.2f, 13.8f, doorCenterX = 9.0f)
        // Glass Safety Balustrade overlooking the Entry Atrium on 2F
        b.addPanel(1, GlassType.MANSION_INTERIOR, -3.0f, 4.02f, -35.6f, 3.0f, 5.15f, -35.48f, 2, leaksWater = false)

        // Walkable Grand Floating Glass Staircase (1F -> 2F)
        b.addGrandGlassStaircase(1, xMin = 2.6f, xMax = 5.8f, zBottom = -41.4f, zTop = -51.0f, startY = 0f, endY = 4.0f, steps = 12)

        // Furnish All Rooms in Mansion I!
        b.furnishLivingRoom(1, cx = -8.6f, baseY = 0f, cz = -35.0f)
        b.furnishGourmetKitchen(1, cx = 8.8f, baseY = 0f, cz = -35.5f, mirrorX = 1f)
        b.furnishDiningRoom(1, cx = -8.4f, baseY = 0f, cz = -48.0f)
        b.furnishBedroom(1, cx = -8.2f, baseY = 4.0f, cz = -35.0f, headAtNegativeZ = true)
        b.furnishLuxuryBathroom(1, cx = 9.2f, baseY = 4.0f, cz = -34.5f, mirrorX = 1f)

        // Architectural Colonnade, Chandelier & Planters
        b.addProp(0f, 7.1f, -38f, 4.6f, 4.6f, 4.6f, PropShape.TORUS_RING, PropMaterial.WARM_LIGHT_STRIP, 1)
        b.addProp(0f, 6.85f, -38f, 5.0f, 5.0f, 5.0f, PropShape.TORUS_RING, PropMaterial.CHAMPAGNE_METAL, 1, spin = 12f)
        b.addIndoorPlanter(-12.2f, 0f, -29.8f, 1, 1.0f)
        b.addIndoorPlanter(12.2f, 0f, -52.0f, 1, 1.0f)
        b.addIndoorPlanter(-12.2f, 4.0f, -51.8f, 1, 1.0f)
        b.addOceanBackdrop(-19.0f, listOf(-33f, -41f, -49f), 8.5f, 1)
        b.addOceanBackdrop(19.0f, listOf(-33f, -41f, -49f), 8.5f, 1)
        b.addUnderFloorReefGarden(-13.5f, 13.5f, -28.5f, -53.5f, 1)

        // Supplies in Mansion I: Medkit on Kitchen Island + Medkit & Stabilizer in 2F Master Bathroom!
        b.addInteractable(1, InteractType.MEDKIT_PICKUP, Vec3(8.8f, 1.18f, -35.5f), "KITCHEN MEDKIT (+40 HEALTH)")
        b.addInteractable(1, InteractType.MEDKIT_PICKUP, Vec3(8.2f, 5.14f, -32.35f), "BATHROOM MEDKIT (+40 HEALTH)")
        b.addInteractable(1, InteractType.AMMO_CACHE, Vec3(10.2f, 5.12f, -32.35f), "RESUPPLY AMMO (+30)")
        b.addInteractable(1, InteractType.STABILIZER_PICKUP, Vec3(-8.2f, 4.95f, -48.5f), "PICK UP STABILIZER CHARGE")

        // Fair Mansion I Drones: 1 Passive Sentinel on 1F + 1 Patrolling 2F Mezzanine/Bedroom
        b.addDrone(1, Vec3(-0.6f, 0f, -40.5f), Vec3(1.5f, 0f, -46.5f), 72f * difficultyScale, passive = true)
        b.addDrone(1, Vec3(-4.8f, 4.0f, -46.5f), Vec3(5.0f, 4.0f, -49.5f), 76f * difficultyScale, passive = false)

        // Mansion I Emergency Bilge Pump & Twin Watertight Bulkhead Locks entering Tunnel A (z = -54)
        b.addBilgePump(1, Vec3(-2.65f, 0f, -44.2f), Vec3(0.0f, 0f, -44.2f), "MANSION I BILGE PUMP")
        b.addWatertightBulkhead(1, 2, centerX = -3.2f, portalZ = -54.0f, width = 5.45f, height = 3.75f, label = "TUNNEL A WEST LOCK")
        b.addWatertightBulkhead(1, 2, centerX = 3.2f, portalZ = -54.0f, width = 5.45f, height = 3.75f, label = "TUNNEL A EAST LOCK")

        // =========================================================================
        // ZONE 2: PARALLEL ALL-GLASS TUNNEL A (z: -54 -> -90, 36m long!)
        // West Parallel Tube (x: -6.0..-0.4) + East Parallel Tube (x: +0.4..+6.0)
        // + East Mid-Tunnel Glass Observation Supply Bubble
        // =========================================================================
        b.zones += WaterZone(
            zoneId = 2,
            name = "Parallel Glass Tunnel A",
            bounds = AABB(-6.2f, -1.6f, -90f, 10.6f, 4.0f, -54f),
            floorY = 0f,
            maxFloodY = 3.6f,
            waterLevel = -0.42f + startWaterBias * 0.5f,
            connectedZones = listOf(1, 3)
        )
        b.addParallelGlassTunnels(
            zoneId = 2,
            westTubeCenterX = -3.2f,
            eastTubeCenterX = 3.2f,
            tubeHalfWidth = 2.8f,
            zStart = -54.0f,
            zEnd = -90.0f,
            height = 3.8f,
            westLabel = "TUNNEL A · WEST PARALLEL TUBE",
            eastLabel = "TUNNEL A · EAST PARALLEL TUBE",
            preCrackOuterIndex = if (meta.totalRuns >= 2) 3 else -1,
            preCrackDividerIndex = 2,
            eastAlcoveZRange = -68f to -76f
        )
        // Mid-tunnel glass observation supply alcove accessible by shooting through East outer-adjacent divider!
        b.addRoom("TUNNEL A · SUPPLY POD", 0, 6.0f, -0.5f, -76f, 10.4f, 3.8f, -68f, 2)
        b.addModularGlassFloor(2, 0f, 6.0f, 10.4f, -76f, -68f, tileX = 4.4f, tileZ = 4.0f)
        b.addModularGlassCeiling(2, 3.8f, 6.0f, 10.4f, -76f, -68f, tileX = 4.4f, tileZ = 4.0f)
        b.addModularOuterWallZ(2, 10.4f, 0f, 3.8f, -68f, -76f, inflowX = -1f, paneWidth = 2.7f, paneHeight = 1.9f)
        b.addModularOuterWallX(2, -68f, 0f, 3.8f, 6.0f, 10.4f, inflowZ = -1f, paneWidth = 2.2f, paneHeight = 1.9f)
        b.addModularOuterWallX(2, -76f, 0f, 3.8f, 6.0f, 10.4f, inflowZ = 1f, paneWidth = 2.2f, paneHeight = 1.9f)
        b.addBox(7.4f, 0.02f, -73.6f, 9.0f, 0.62f, -70.4f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = 2)
        b.addInteractable(2, InteractType.AMMO_CACHE, Vec3(8.2f, 0.84f, -71.2f), "RESUPPLY AMMO (+32)")
        b.addInteractable(2, InteractType.MEDKIT_PICKUP, Vec3(8.2f, 0.88f, -72.8f), "MEDKIT (+40 HEALTH)")
        b.addInteractable(2, InteractType.STABILIZER_PICKUP, Vec3(-3.2f, 0.92f, -72.0f), "PICK UP STABILIZER CHARGE")

        // 1 Recon Stalker patrolling East Tube (player can flank via West Parallel Tube & shatter divider!)
        b.addDrone(2, Vec3(3.2f, 0f, -68.0f), Vec3(3.2f, 0f, -81.0f), 70f * difficultyScale, passive = false, archetype = DroneArchetype.STALKER)

        // Tunnel A Emergency Bilge Pump & Twin Watertight Bulkhead Locks entering Mansion II (z = -90)
        b.addBilgePump(2, Vec3(5.55f, 0f, -63.0f), Vec3(3.2f, 0f, -63.0f), "TUNNEL A BILGE PUMP")
        b.addWatertightBulkhead(2, 3, centerX = -3.2f, portalZ = -90.0f, width = 5.45f, height = 3.75f, label = "MANSION II WEST LOCK")
        b.addWatertightBulkhead(2, 3, centerX = 3.2f, portalZ = -90.0f, width = 5.45f, height = 3.75f, label = "MANSION II EAST LOCK")
        b.addUnderFloorReefGarden(-5.8f, 5.8f, -54.5f, -89.5f, 2)

        // =========================================================================
        // ZONE 3: MANSION II — SUNKEN GALLERY VILLA (2 STORIES! z: -90 -> -120, x: -16 -> +16, h: 8.4m)
        // 1F: Sunken Reflection Pool & Glass Bridges, Wine Kitchen, Guest Bedroom, Formal Art Lounge, Grand Stairs
        // 2F (y=4.0m): Sky Art Gallery Wing, Master Spa Bathroom, Early Extraction Pod Bay
        // =========================================================================
        val m2Cutouts = listOf(AABB(-14.6f, 3.8f, -115.6f, -11.0f, 4.2f, -105.0f))
        b.zones += WaterZone(
            zoneId = 3,
            name = "Mansion II — Sunken Gallery Villa",
            bounds = AABB(-16.2f, -2.4f, -120f, 16.2f, 8.6f, -90f),
            floorY = 0f,
            maxFloodY = 7.2f,
            waterLevel = -1.55f + startWaterBias * 0.7f,
            connectedZones = listOf(2, 4),
            upperFloorY = 4.0f,
            upperFloorCutouts = m2Cutouts
        )
        b.addRoom("1F SUNKEN REFLECTION POOL", 1, -4.6f, -2.5f, -111f, 4.6f, 3.9f, -99f, 3)
        b.addRoom("1F GUEST BEDROOM", 1, -16f, -0.5f, -103f, -5.2f, 3.9f, -90f, 3)
        b.addRoom("1F WINE KITCHEN & BAR", 1, 5.2f, -0.5f, -103f, 16f, 3.9f, -90f, 3)
        b.addRoom("1F FORMAL ART LOUNGE", 1, 5.2f, -0.5f, -120f, 16f, 3.9f, -103f, 3)
        b.addRoom("1F WEST GLASS STAIRCASE", 1, -14.8f, -0.5f, -116.5f, -10.8f, 4.2f, -104.5f, 3)
        b.addRoom("2F MASTER SPA BATHROOM", 2, -16f, 3.9f, -103f, -5.2f, 8.6f, -90f, 3)
        b.addRoom("2F SKY ART GALLERY WING", 2, -5.2f, 3.9f, -120f, 16f, 8.6f, -90f, 3)
        b.addRoom("2F EXTRACTION POD BAY", 2, -16f, 3.9f, -120f, -8f, 8.6f, -112f, 3)

        // 1F Glass Floor (leaks ocean geyser if shattered) with Reflection Pool Basin Cutout + Sunken Basin Steps
        val poolCutout = listOf(AABB(-4.6f, -0.2f, -111.0f, 4.6f, 0.2f, -99.0f))
        b.addModularGlassFloor(3, 0f, -16f, 16f, -120f, -90f, tileX = 4.6f, tileZ = 4.4f, leaksWater = true, cutouts = poolCutout)
        // Sunken Reflection Pool Glass Bottom & Climb-Out Steps
        b.addModularGlassFloor(3, -2.2f, -4.6f, 4.6f, -111.0f, -99.0f, tileX = 4.6f, tileZ = 4.0f)
        b.addBox(-4.8f, -2.2f, -111.0f, -4.5f, 0f, -99.0f, PropMaterial.ALABASTER_PANEL, zoneId = 3)
        b.addBox(4.5f, -2.2f, -111.0f, 4.8f, 0f, -99.0f, PropMaterial.ALABASTER_PANEL, zoneId = 3)
        b.addBox(-4.6f, -2.2f, -99.2f, 4.6f, 0f, -98.8f, PropMaterial.ALABASTER_PANEL, zoneId = 3)
        b.addBox(-4.6f, -2.2f, -111.2f, 4.6f, 0f, -110.8f, PropMaterial.ALABASTER_PANEL, zoneId = 3)
        // Easy 6-step climb out of reflection basin
        b.addGrandGlassStaircase(3, xMin = -1.8f, xMax = 1.8f, zBottom = -108.0f, zTop = -110.8f, startY = -2.2f, endY = 0f, steps = 6)
        // Breakable Glass Bridge Panes spanning the sunken reflection basin
        b.addPanel(3, GlassType.FLOOR_BRIDGE, -4.4f, -0.12f, -104.9f, 4.4f, 0.01f, -99.2f, 1, leaksWater = false)
        b.addPanel(3, GlassType.FLOOR_BRIDGE, -4.4f, -0.12f, -110.8f, 4.4f, 0.01f, -105.1f, 1, leaksWater = false)

        // 2F Shatterable Glass Floor (with Stairwell Cutout) & Glass Roof
        b.addModularGlassFloor(3, 4.0f, -16f, 16f, -120f, -90f, tileX = 4.6f, tileZ = 4.4f, cutouts = m2Cutouts)
        b.addModularGlassCeiling(3, 8.4f, -16f, 16f, -120f, -90f, tileX = 4.6f, tileZ = 4.4f)

        // Small-Section Modular Outer Ocean Walls
        b.addModularOuterWallZ(3, -16f, 0f, 8.4f, -90f, -120f, inflowX = 1f, paneWidth = 3.0f, paneHeight = 2.1f)
        b.addModularOuterWallZ(3, 16f, 0f, 8.4f, -90f, -120f, inflowX = -1f, paneWidth = 3.0f, paneHeight = 2.1f)
        b.addModularOuterWallX(3, -90f, 0f, 8.4f, -16f, 16f, inflowZ = -1f, paneWidth = 3.0f, paneHeight = 2.1f, gapMinX = -6.0f, gapMaxX = 6.0f, gapMaxY = 3.8f)
        b.addModularOuterWallX(3, -120f, 0f, 8.4f, -16f, 16f, inflowZ = 1f, paneWidth = 3.0f, paneHeight = 2.1f, gapMinX = -6.0f, gapMaxX = 6.0f, gapMaxY = 3.8f)

        // Interior Shatterable Glass Partitions
        b.addGlassRoomPartitionZ(3, -5.2f, 0f, 3.9f, -90.2f, -102.8f, doorCenterZ = -96.5f)
        b.addGlassRoomPartitionZ(3, 5.2f, 0f, 3.9f, -90.2f, -102.8f, doorCenterZ = -96.5f)
        b.addGlassRoomPartitionZ(3, -5.2f, 4.0f, 4.2f, -90.2f, -102.8f, doorCenterZ = -96.5f)

        // Walkable Grand Glass Staircase (West Wing 1F -> 2F)
        b.addGrandGlassStaircase(3, xMin = -14.4f, xMax = -11.2f, zBottom = -105.2f, zTop = -115.2f, startY = 0f, endY = 4.0f, steps = 12)

        // Furnish Mansion II Rooms!
        b.furnishBedroom(3, cx = -10.6f, baseY = 0f, cz = -96.5f, headAtNegativeZ = true)
        b.furnishGourmetKitchen(3, cx = 10.6f, baseY = 0f, cz = -96.5f, mirrorX = 1f)
        b.furnishLivingRoom(3, cx = 10.6f, baseY = 0f, cz = -111.5f)
        b.furnishLuxuryBathroom(3, cx = -10.6f, baseY = 4.0f, cz = -96.5f, mirrorX = -1f)

        // 2F Sky Art Gallery Exhibition Pedestals & Backlit Framed Works
        for ((px, pz) in listOf(7.5f to -98f, 11.5f to -108f, 7.5f to -115f)) {
            b.addBox(px - 0.85f, 4.0f, pz - 0.85f, px + 0.85f, 5.05f, pz + 0.85f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = 3)
            b.addProp(px, 5.95f, pz, 1.05f, 1.05f, 1.05f, PropShape.SPHERE, PropMaterial.VAULT_GOLD, 3)
            b.addProp(px, 5.95f, pz, 1.55f, 1.55f, 1.55f, PropShape.TORUS_RING, PropMaterial.CHAMPAGNE_METAL, 3, rotX = 58f, spin = 22f)
        }
        b.addFramedArtwork(10.5f, 6.2f, -90.4f, 3.2f, 2.2f, 180f, 3)
        b.addFramedArtwork(10.5f, 6.2f, -119.6f, 3.2f, 2.2f, 0f, 3)
        b.addProp(0f, 7.4f, -105f, 6.0f, 6.0f, 6.0f, PropShape.TORUS_RING, PropMaterial.WARM_LIGHT_STRIP, 3)
        b.addOceanBackdrop(-21.0f, listOf(-95f, -105f, -115f), 9.0f, 3)
        b.addOceanBackdrop(21.0f, listOf(-95f, -105f, -115f), 9.0f, 3)
        b.addUnderFloorReefGarden(-15.5f, 15.5f, -90.5f, -119.5f, 3, skipBox = AABB(-4.8f, -2.5f, -111.2f, 4.8f, 0.2f, -98.8f))

        // 2F Early Extraction Pod Bay
        b.addBox(-15.0f, 4.0f, -118.6f, -12.0f, 6.8f, -116.0f, PropMaterial.CHAMPAGNE_METAL, zoneId = 3)
        b.addBox(-14.4f, 4.3f, -118.0f, -12.6f, 6.4f, -115.9f, PropMaterial.EXTRACT_POD_CYAN, solid = false, zoneId = 3)
        b.addInteractable(3, InteractType.EARLY_EXTRACT, Vec3(-13.5f, 5.2f, -115.4f), "EARLY EXTRACTION POD (CLEAR VILLA FIRST)", unlocked = false)
        b.addInteractable(3, InteractType.MEDKIT_PICKUP, Vec3(-10.6f, 5.15f, -94.4f), "SPA BATH MEDKIT (+40 HEALTH)")
        b.addInteractable(3, InteractType.AMMO_CACHE, Vec3(10.6f, 1.15f, -96.5f), "RESUPPLY AMMO (+32)")
        b.addInteractable(3, InteractType.STABILIZER_PICKUP, Vec3(0f, 4.85f, -105.0f), "PICK UP STABILIZER CHARGE")

        // 2 Distinct Mansion II Units (Aegis Heavy on 1F glass bridge over pool, Recon Stalker on 2F Sky Art Gallery!)
        b.addDrone(3, Vec3(0.4f, 0f, -102.5f), Vec3(-2.4f, 0f, -107.5f), 132f * difficultyScale, archetype = DroneArchetype.AEGIS_HEAVY)
        b.addDrone(3, Vec3(8.5f, 4.0f, -104.0f), Vec3(0.5f, 4.0f, -110.0f), 74f * difficultyScale, archetype = DroneArchetype.STALKER)

        // Mansion II Emergency Bilge Pump & Twin Watertight Bulkhead Locks entering Tunnel B (z = -120)
        b.addBilgePump(3, Vec3(-5.85f, 0f, -105.0f), Vec3(-7.6f, 0f, -105.0f), "MANSION II BILGE PUMP")
        b.addWatertightBulkhead(3, 4, centerX = -3.2f, portalZ = -120.0f, width = 5.45f, height = 3.75f, label = "TUNNEL B WEST LOCK")
        b.addWatertightBulkhead(3, 4, centerX = 3.2f, portalZ = -120.0f, width = 5.45f, height = 3.75f, label = "TUNNEL B EAST LOCK")

        // =========================================================================
        // ZONE 4: PARALLEL DEEP GLASS TUNNEL B (z: -120 -> -156, 36m long!)
        // West Deep Tube (x: -6.0..-0.4) + East Deep Tube (x: +0.4..+6.0) + West Supply Pod
        // =========================================================================
        b.zones += WaterZone(
            zoneId = 4,
            name = "Deep Parallel Glass Tunnel B",
            bounds = AABB(-10.6f, -1.6f, -156f, 6.2f, 4.0f, -120f),
            floorY = 0f,
            maxFloodY = 3.6f,
            waterLevel = -0.38f + startWaterBias * 0.6f,
            connectedZones = listOf(3, 5)
        )
        b.addParallelGlassTunnels(
            zoneId = 4,
            westTubeCenterX = -3.2f,
            eastTubeCenterX = 3.2f,
            tubeHalfWidth = 2.8f,
            zStart = -120.0f,
            zEnd = -156.0f,
            height = 3.8f,
            westLabel = "TUNNEL B · WEST DEEP TUBE",
            eastLabel = "TUNNEL B · EAST DEEP TUBE",
            preCrackOuterIndex = if (meta.totalRuns >= 1) 4 else -1,
            preCrackDividerIndex = 3,
            westAlcoveZRange = -134f to -142f
        )
        // West Supply Alcove off Deep Tunnel B
        b.addRoom("TUNNEL B · MEDICAL ALCOVE", 0, -10.4f, -0.5f, -142f, -6.0f, 3.8f, -134f, 4)
        b.addModularGlassFloor(4, 0f, -10.4f, -6.0f, -142f, -134f, tileX = 4.4f, tileZ = 4.0f)
        b.addModularGlassCeiling(4, 3.8f, -10.4f, -6.0f, -142f, -134f, tileX = 4.4f, tileZ = 4.0f)
        b.addModularOuterWallZ(4, -10.4f, 0f, 3.8f, -134f, -142f, inflowX = 1f, paneWidth = 2.7f, paneHeight = 1.9f)
        b.addModularOuterWallX(4, -134f, 0f, 3.8f, -10.4f, -6.0f, inflowZ = -1f, paneWidth = 2.2f, paneHeight = 1.9f)
        b.addModularOuterWallX(4, -142f, 0f, 3.8f, -10.4f, -6.0f, inflowZ = 1f, paneWidth = 2.2f, paneHeight = 1.9f)
        b.addBox(-9.0f, 0.02f, -139.6f, -7.4f, 0.62f, -136.4f, PropMaterial.WALNUT_SLATS, vaultable = true, zoneId = 4)
        b.addInteractable(4, InteractType.MEDKIT_PICKUP, Vec3(-8.2f, 0.88f, -137.2f), "MEDKIT (+40 HEALTH)")
        b.addInteractable(4, InteractType.AMMO_CACHE, Vec3(-8.2f, 0.84f, -138.8f), "RESUPPLY AMMO (+36)")
        b.addInteractable(4, InteractType.STABILIZER_PICKUP, Vec3(3.2f, 0.92f, -138.0f), "PICK UP STABILIZER CHARGE")

        b.addDrone(4, Vec3(-3.2f, 0f, -134.0f), Vec3(-3.2f, 0f, -148.0f), 78f * difficultyScale, archetype = DroneArchetype.STALKER)

        // Tunnel B Emergency Bilge Pump & Twin Watertight Bulkhead Locks entering Mansion III (z = -156)
        b.addBilgePump(4, Vec3(-5.55f, 0f, -129.0f), Vec3(-3.2f, 0f, -129.0f), "TUNNEL B BILGE PUMP")
        b.addWatertightBulkhead(4, 5, centerX = -3.2f, portalZ = -156.0f, width = 5.45f, height = 3.75f, label = "SANCTUARY WEST LOCK")
        b.addWatertightBulkhead(4, 5, centerX = 3.2f, portalZ = -156.0f, width = 5.45f, height = 3.75f, label = "SANCTUARY EAST LOCK")
        b.addUnderFloorReefGarden(-5.8f, 5.8f, -120.5f, -155.5f, 4)

        // =========================================================================
        // ZONE 5: MANSION III — SOVEREIGN SANCTUARY & VAULT (2 STORIES! z: -156 -> -190, x: -18 -> +18, h: 9.0m)
        // 1F: Grand Reception, Banquet Kitchen & Dining, Sovereign Living, Spa Bath, Dual Monumental Staircases
        // 2F (y=4.2m): Master Penthouse Bedroom & Private Medical Vault Chamber
        // =========================================================================
        val m3Cutouts = listOf(
            AABB(-11.8f, 4.0f, -184.4f, -8.0f, 4.5f, -173.0f),
            AABB(8.0f, 4.0f, -184.4f, 11.8f, 4.5f, -173.0f),
            AABB(-4.5f, 4.0f, -168.0f, 4.5f, 4.5f, -158.0f) // Double-height chandelier atrium
        )
        b.zones += WaterZone(
            zoneId = 5,
            name = "Mansion III — Sovereign Sanctuary",
            bounds = AABB(-18.2f, -1.6f, -190f, 18.2f, 9.2f, -156f),
            floorY = 0f,
            maxFloodY = 7.6f,
            waterLevel = -0.45f + startWaterBias * 0.7f,
            connectedZones = listOf(4),
            upperFloorY = 4.2f,
            upperFloorCutouts = m3Cutouts
        )
        b.addRoom("1F GRAND RECEPTION HALL", 1, -6.5f, -0.5f, -176f, 6.5f, 4.1f, -156f, 5)
        b.addRoom("1F BANQUET KITCHEN & DINING", 1, 6.5f, -0.5f, -174f, 18f, 4.1f, -156f, 5)
        b.addRoom("1F SOVEREIGN LIVING HALL", 1, -18f, -0.5f, -174f, -6.5f, 4.1f, -156f, 5)
        b.addRoom("1F SANCTUARY SPA BATHROOM", 1, -18f, -0.5f, -190f, -8f, 4.1f, -174f, 5)
        b.addRoom("2F MASTER PENTHOUSE BEDROOM", 2, 6.5f, 4.1f, -174f, 18f, 9.2f, -156f, 5)
        b.addRoom("2F PRIVATE MEDICAL VAULT", 2, -8.5f, 4.1f, -190f, 8.5f, 9.2f, -175f, 5)
        b.addRoom("2F SANCTUARY MEZZANINE", 2, -18f, 4.1f, -190f, 18f, 9.2f, -156f, 5)

        // 1F (ocean-facing) & 2F Modular Shatterable Glass Floors (with Dual Stairwell Cutouts) & Geodesic Hex Roof
        b.addModularGlassFloor(5, 0f, -18f, 18f, -190f, -156f, tileX = 4.6f, tileZ = 4.4f, leaksWater = true)
        b.addModularGlassFloor(5, 4.2f, -18f, 18f, -190f, -156f, tileX = 4.6f, tileZ = 4.4f, cutouts = m3Cutouts)
        b.addModularGlassCeiling(5, 9.0f, -18f, 18f, -190f, -156f, tileX = 4.6f, tileZ = 4.4f)

        // Small-Section Modular Outer Ocean Walls on all 4 sides
        b.addModularOuterWallZ(5, -18f, 0f, 9.0f, -156f, -190f, inflowX = 1f, paneWidth = 3.1f, paneHeight = 2.25f)
        b.addModularOuterWallZ(5, 18f, 0f, 9.0f, -156f, -190f, inflowX = -1f, paneWidth = 3.1f, paneHeight = 2.25f)
        b.addModularOuterWallX(5, -156f, 0f, 9.0f, -18f, 18f, inflowZ = -1f, paneWidth = 3.0f, paneHeight = 2.25f, gapMinX = -6.0f, gapMaxX = 6.0f, gapMaxY = 3.8f)
        b.addModularOuterWallX(5, -190f, 0f, 9.0f, -18f, 18f, inflowZ = 1f, paneWidth = 3.0f, paneHeight = 2.25f)

        // Interior Shatterable Glass Room Partitions
        b.addGlassRoomPartitionZ(5, -6.5f, 0f, 4.1f, -156.2f, -173.5f, doorCenterZ = -165.0f)
        b.addGlassRoomPartitionZ(5, 6.5f, 0f, 4.1f, -156.2f, -173.5f, doorCenterZ = -165.0f)
        b.addGlassRoomPartitionX(5, -173.8f, 0f, 4.1f, -17.8f, -11.8f, doorCenterX = -14.8f)
        b.addGlassRoomPartitionZ(5, 6.5f, 4.2f, 4.6f, -156.2f, -173.5f, doorCenterZ = -165.0f)

        // Dual Monumental Floating Glass Staircases (East & West, 1F -> 2F)
        b.addGrandGlassStaircase(5, xMin = -11.5f, xMax = -8.3f, zBottom = -173.4f, zTop = -183.8f, startY = 0f, endY = 4.2f, steps = 13)
        b.addGrandGlassStaircase(5, xMin = 8.3f, xMax = 11.5f, zBottom = -173.4f, zTop = -183.8f, startY = 0f, endY = 4.2f, steps = 13)

        // Furnish All Mansion III Rooms!
        b.furnishLivingRoom(5, cx = -12.2f, baseY = 0f, cz = -164.5f)
        b.furnishGourmetKitchen(5, cx = 12.2f, baseY = 0f, cz = -163.5f, mirrorX = 1f)
        b.furnishDiningRoom(5, cx = 13.8f, baseY = 0f, cz = -182.0f)
        b.furnishLuxuryBathroom(5, cx = -13.2f, baseY = 0f, cz = -182.0f, mirrorX = -1f)
        b.furnishBedroom(5, cx = 12.2f, baseY = 4.2f, cz = -164.5f, headAtNegativeZ = true)

        // Towering Fluted Sanctuary Colonnade & Suspended Gold Halo Chandelier
        for ((cx, cz) in listOf(-6.2f to -163f, 6.2f to -163f, -6.2f to -174f, 6.2f to -174f)) {
            b.addProp(cx, 4.5f, cz, 0.96f, 9.0f, 0.96f, PropShape.FLUTED_COLUMN, PropMaterial.ALABASTER_PANEL, 5)
            b.addProp(cx, 2.2f, cz, 1.24f, 1.24f, 1.24f, PropShape.TORUS_RING, PropMaterial.WARM_LIGHT_STRIP, 5)
            b.addProp(cx, 6.8f, cz, 1.24f, 1.24f, 1.24f, PropShape.TORUS_RING, PropMaterial.WARM_LIGHT_STRIP, 5)
        }
        b.addProp(0f, 7.8f, -166f, 7.2f, 7.2f, 7.2f, PropShape.TORUS_RING, PropMaterial.WARM_LIGHT_STRIP, 5)
        b.addProp(0f, 7.45f, -166f, 7.8f, 7.8f, 7.8f, PropShape.TORUS_RING, PropMaterial.CHAMPAGNE_METAL, 5, spin = 10f)
        b.addIndoorPlanter(-15.5f, 0f, -158.0f, 5, 1.15f)
        b.addIndoorPlanter(15.5f, 0f, -158.0f, 5, 1.15f)
        b.addOceanBackdrop(-23.0f, listOf(-161f, -173f, -185f), 9.6f, 5)
        b.addOceanBackdrop(23.0f, listOf(-161f, -173f, -185f), 9.6f, 5)
        b.addEndcapOceanVista(centerX = 0f, zEdge = -190.0f, outwardSignZ = -1f, widthSpan = 34.0f, height = 9.6f, zoneId = 5)
        b.addUnderFloorReefGarden(-17.5f, 17.5f, -156.5f, -189.5f, 5)

        // 2F PRIVATE MEDICAL VAULT CHAMBER (Elevated Center-South Sanctuary Dais at y = 4.2m!)
        b.addBox(-4.6f, 4.2f, -188.0f, 4.6f, 4.42f, -180.5f, PropMaterial.MATTE_OBSIDIAN, vaultable = true, zoneId = 5)
        b.addBox(-4.2f, 4.42f, -187.6f, 4.2f, 4.62f, -180.9f, PropMaterial.POLISHED_MARBLE, vaultable = true, zoneId = 5)
        b.addBox(-4.28f, 4.58f, -187.68f, 4.28f, 4.64f, -180.82f, PropMaterial.CHAMPAGNE_METAL, solid = false, zoneId = 5)
        b.addBox(-1.9f, 4.62f, -186.2f, 1.9f, 7.65f, -183.6f, PropMaterial.VAULT_GOLD, zoneId = 5)
        b.addBox(-1.1f, 5.08f, -183.65f, 1.1f, 7.08f, -183.35f, PropMaterial.VAULT_CRYO_CORE, solid = false, zoneId = 5)
        b.addProp(0f, 6.25f, -183.3f, 2.95f, 2.95f, 2.95f, PropShape.TORUS_RING, PropMaterial.VAULT_GOLD, 5, rotX = 65f, spin = 32f)
        b.addProp(0f, 6.25f, -183.3f, 2.45f, 2.45f, 2.45f, PropShape.TORUS_RING, PropMaterial.VAULT_CRYO_CORE, 5, rotX = -65f, spin = -44f)
        b.lights += Vec3(0f, 7.2f, -183.0f) to Vec3(0.32f, 1.05f, 0.94f)
        b.addPanel(5, GlassType.MANSION_INTERIOR, -4.0f, 4.62f, -181.2f, 4.0f, 7.9f, -181.04f, 2, leaksWater = false)
        b.addInteractable(5, InteractType.MEDICAL_VAULT, Vec3(0f, 5.65f, -182.2f), "SECURE MEDICAL VAULT (ORGANS + GENOMIC KEY)")

        // Supplies in Mansion III
        b.addInteractable(5, InteractType.MEDKIT_PICKUP, Vec3(12.2f, 1.18f, -163.5f), "KITCHEN MEDKIT (+40 HEALTH)")
        b.addInteractable(5, InteractType.MEDKIT_PICKUP, Vec3(-13.2f, 1.16f, -179.85f), "SPA BATH MEDKIT (+40 HEALTH)")
        b.addInteractable(5, InteractType.AMMO_CACHE, Vec3(-12.2f, 0.65f, -164.5f), "RESUPPLY AMMO (+36)")
        b.addInteractable(5, InteractType.STABILIZER_PICKUP, Vec3(0f, 1.0f, -174.0f), "PICK UP STABILIZER CHARGE")

        // 3 Sanctuary Units (Aegis Heavy + Recon Stalker on 1F, Sovereign Warden Vault Boss guarding 2F Medical Vault!)
        b.addDrone(5, Vec3(-4.5f, 0f, -167f), Vec3(4.5f, 0f, -167f), 145f * difficultyScale, archetype = DroneArchetype.AEGIS_HEAVY)
        b.addDrone(5, Vec3(11.0f, 0f, -171f), Vec3(11.0f, 0f, -180f), 80f * difficultyScale, archetype = DroneArchetype.STALKER)
        b.addDrone(5, Vec3(0f, 4.2f, -177.5f), Vec3(5.5f, 4.2f, -177.5f), 310f * difficultyScale, archetype = DroneArchetype.VAULT_BOSS)

        // Mansion III Emergency Bilge Pump
        b.addBilgePump(5, Vec3(-5.8f, 0f, -169.5f), Vec3(0.0f, 0f, -169.5f), "SANCTUARY BILGE PUMP")

        return EstateLevelData(
            zones = b.zones,
            rooms = b.rooms,
            boxes = b.boxes,
            sculptedProps = b.props,
            glassPanels = b.panels,
            bulkheads = b.bulkheads,
            bilgePumps = b.bilgePumps,
            drones = b.drones,
            interactables = b.interactables,
            pointLights = b.lights,
            marineCreatures = b.marineCreatures,
            buoyantProps = b.buoyantProps,
            stairCascades = b.stairCascades
        )
    }
}
