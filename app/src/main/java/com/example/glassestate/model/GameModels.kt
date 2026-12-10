package com.example.glassestate.model

import kotlin.math.sqrt

data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Float) = Vec3(x / s, y / s, z / s)
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun lengthSq(): Float = x * x + y * y + z * z
    fun length(): Float = sqrt(lengthSq())
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-5f) Vec3(x / len, y / len, z / len) else Vec3(0f, 0f, -1f)
    }
    fun horizontalDistTo(o: Vec3): Float {
        val dx = x - o.x
        val dz = z - o.z
        return sqrt(dx * dx + dz * dz)
    }
}

data class AABB(
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float
) {
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerY: Float get() = (minY + maxY) * 0.5f
    val centerZ: Float get() = (minZ + maxZ) * 0.5f
    val sizeX: Float get() = maxX - minX
    val sizeY: Float get() = maxY - minY
    val sizeZ: Float get() = maxZ - minZ

    fun containsXZ(x: Float, z: Float, margin: Float = 0f): Boolean =
        x >= minX - margin && x <= maxX + margin && z >= minZ - margin && z <= maxZ + margin
}

enum class GlassType {
    TUNNEL_INTERIOR,     // Thin tunnel bulkhead glass
    TUNNEL_DIVIDER,      // Shatterable side wall separating parallel all-glass tunnels
    MANSION_INTERIOR,    // Room partition walls (kitchen, bedroom, bathroom)
    FLOOR_BRIDGE,        // Shatterable 1F & 2F structural glass floors
    GLASS_CEILING,       // Shatterable overhead glass roofs & tunnel skylights
    OUTER_VIEWING_WALL   // Modular small-section thick outer ocean wall; shattering leaks water!
}

enum class GlassState {
    INTACT,
    CRACKED,
    FRACTURED,
    SHATTERED
}

enum class GlassShape {
    RECTANGULAR,
    HEXAGONAL
}

data class CrackHit(
    val u: Float,
    val v: Float,
    val strength: Float
)

class GlassPanel(
    val id: Int,
    val zoneId: Int,
    val type: GlassType,
    val bounds: AABB,
    val normalAxis: Int, // 0 = X-facing, 1 = Y-facing (floor/ceiling), 2 = Z-facing
    val inflowNormal: Vec3 = Vec3(0f, 0f, 0f),
    val maxHp: Float,
    var hp: Float = maxHp,
    var state: GlassState = GlassState.INTACT,
    var stabilized: Boolean = false,
    var breachSealed: Boolean = false,
    val leaksWaterOnShatter: Boolean = (type == GlassType.OUTER_VIEWING_WALL),
    val shape: GlassShape = GlassShape.RECTANGULAR,
    val hexRadius: Float = 0f,
    val cracks: MutableList<CrackHit> = mutableListOf(),
    var flashTimer: Float = 0f
) {
    val isSolid: Boolean
        get() = state != GlassState.SHATTERED || (type == GlassType.FLOOR_BRIDGE && stabilized)

    val isBreaching: Boolean
        get() = leaksWaterOnShatter && state == GlassState.SHATTERED && !breachSealed

    val isPinholeLeaking: Boolean
        get() = leaksWaterOnShatter &&
            (type == GlassType.OUTER_VIEWING_WALL || type == GlassType.GLASS_CEILING) &&
            (state == GlassState.CRACKED || state == GlassState.FRACTURED) &&
            !stabilized && !breachSealed

    fun damageFraction(): Float = 1f - (hp / maxHp).coerceIn(0f, 1f)
}

data class RoomRegion(
    val name: String,
    val floorNumber: Int, // 0 = tunnel, 1 = 1F, 2 = 2F
    val bounds: AABB,
    val zoneId: Int
)

enum class PropMaterial {
    DARK_SLATE,
    ALABASTER_PANEL,
    POLISHED_MARBLE,
    TUNNEL_WHITE_STRIPE,
    CARBON_SLATE,
    CHAMPAGNE_METAL,
    WARM_LIGHT_STRIP,
    COOL_COVE_LIGHT,
    LUXURY_FABRIC,
    FROSTED_STONE,
    VAULT_GOLD,
    VAULT_CRYO_CORE,
    EXTRACT_POD_CYAN,
    STABILIZER_FOAM,
    WALNUT_SLATS,
    GALLERY_ART,
    MATTE_OBSIDIAN,
    BOTANICAL_LEAF,
    REEF_LIMESTONE,
    PORCELAIN_WHITE,
    STAINLESS_STEEL,
    LINEN_IVORY,
    WARM_LAMP_GLOW,
    FIREPLACE_EMBER,
    RUG_SLATE,
    MEDKIT_CRIMSON,
    CORAL_ORANGE,
    CORAL_ROSE,
    CORAL_BRAIN_GOLD,
    ANEMONE_GLOW,
    KELP_FROND,
    SEAGRASS_GREEN,
    SANDY_SEABED,
    TERRACOTTA_VASE,
    CRYSTAL_GLASSWARE,
    VELVET_TEAL,
    BRONZE_FIXTURE,
    OCEAN_FLOODLIGHT,
    BASALT_DARK,
    MOSSY_REEF_ROCK,
    CORAL_TABLE_TEAL,
    SPONGE_MAGENTA,
    SPONGE_AMBER,
    SEA_FERN_JADE
}

enum class PropShape {
    BEVELED_BOX,
    FLUTED_COLUMN,
    SPHERE,
    TORUS_RING,
    ARCH_RIB,
    CYLINDER,
    OCEAN_SHAFT,
    REEF_ROCK,
    TAPERED_PLATE,
    OCTA_BARREL,
    PLANTER_TREE,
    HOLLOW_FRAME,
    OVAL_BASIN,
    LAMP_SHADE,
    KELP_CLUSTER,
    SEAGRASS_TUFT,
    CORAL_STAGHORN,
    CORAL_BRAIN,
    CORAL_FAN,
    ANEMONE_CLUSTER,
    SEABED_MOUND,
    LOUNGE_CHAIR,
    CURVED_FAUCET,
    BOTANICAL_VASE,
    TABLEWARE_SET,
    PENDANT_CLUSTER,
    HEX_HUB_NODE,
    REEF_ARCH,
    BASALT_CLUSTER,
    BOULDER_CLUSTER,
    CORAL_TABLE,
    TUBE_SPONGE,
    SEA_FERN
}

data class SculptedProp(
    val pos: Vec3,
    val scale: Vec3,
    val rotYDeg: Float = 0f,
    val rotXDeg: Float = 0f,
    val shape: PropShape,
    val material: PropMaterial,
    val zoneId: Int = 0,
    val spinSpeed: Float = 0f
)

data class ArchitecturalBox(
    val bounds: AABB,
    val material: PropMaterial,
    val solid: Boolean = true,
    val vaultable: Boolean = false, // Low debris/furniture or stair steps player can smoothly step/vault over
    val zoneId: Int = 0
)

/**
 * Lightweight residential furniture & decor (pillows, throws, dining/lounge chairs, vases, bath caddies)
 * that sit rock-steady when dry and lift, bob, tilt, and drift along live shallow-water currents when flooded!
 */
class BuoyantProp(
    val zoneId: Int,
    val restPos: Vec3,
    val scale: Vec3,
    val restRotYDeg: Float,
    val restRotXDeg: Float,
    val material: PropMaterial,
    val shape: PropShape?, // null = beveledBox (from box cushion/pillow/book/caddy)
    val radius: Float,
    val draft: Float,
    val baseYOffset: Float,
    var pos: Vec3 = restPos,
    var vel: Vec3 = Vec3(),
    var rotXDeg: Float = restRotXDeg,
    var rotYDeg: Float = restRotYDeg,
    var rotZDeg: Float = 0f,
    var detached: Boolean = false,
    var rippleCooldown: Float = 0f
)

/** Describes a 2F-to-1F staircase chute so 2F floodwater visibly tumbles down the steps onto 1F. */
data class StairCascadeZone(
    val zoneId: Int,
    val xMin: Float,
    val xMax: Float,
    val zBottom: Float,
    val zTop: Float,
    val startY: Float,
    val endY: Float
)

class WaterZone(
    val zoneId: Int,
    val name: String,
    val bounds: AABB,
    val floorY: Float = 0f,
    val maxFloodY: Float = 5.2f,
    var waterLevel: Float = -0.35f,
    var targetSpillRate: Float = 0f,
    var activeBreaches: Int = 0,
    val connectedZones: List<Int> = emptyList(),
    var breachOrigin: Vec3 = Vec3(0f, 1.5f, 0f),
    val upperFloorY: Float? = null,
    val upperFloorCutouts: List<AABB> = emptyList()
)

class GlassShard(
    var active: Boolean = false,
    var pos: Vec3 = Vec3(),
    var vel: Vec3 = Vec3(),
    var rotX: Float = 0f,
    var rotY: Float = 0f,
    var rotZ: Float = 0f,
    var rotSpeedX: Float = 0f,
    var rotSpeedY: Float = 0f,
    var rotSpeedZ: Float = 0f,
    var scale: Float = 0.2f,
    var life: Float = 0f,
    var isThick: Boolean = false,
    var zoneId: Int = 0,
    var shapeVariant: Int = 0
)

enum class MarineSpecies {
    GOLDEN_TANG,
    AZURE_DAMSEL,
    CORAL_ANTHIAS,
    MANTA_RAY,
    SEA_TURTLE
}

class MarineCreature(
    val species: MarineSpecies,
    val zoneId: Int,
    val orbitCenter: Vec3,
    val orbitRadiusX: Float,
    val orbitRadiusZ: Float,
    val verticalAmp: Float,
    val orbitSpeed: Float,
    val phase: Float,
    val scale: Float,
    var pos: Vec3 = orbitCenter,
    var yaw: Float = 0f,
    var pitch: Float = 0f,
    var bankRoll: Float = 0f,
    var scatterOffset: Vec3 = Vec3(),
    var scatterVel: Vec3 = Vec3(),
    var swimPhase: Float = phase
)

class EffectParticle(
    var active: Boolean = false,
    var pos: Vec3 = Vec3(),
    var vel: Vec3 = Vec3(),
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
    var a: Float = 1f,
    var size: Float = 0.08f,
    var life: Float = 0f,
    var maxLife: Float = 0.5f,
    var gravity: Float = 9.8f
)

class BulletTracer(
    var active: Boolean = false,
    var start: Vec3 = Vec3(),
    var end: Vec3 = Vec3(),
    var life: Float = 0f,
    var maxLife: Float = 0.14f,
    var isEnemy: Boolean = false,
    var isUnderwater: Boolean = false,
    var isSupercavitating: Boolean = false
)

class WaterRipple(
    var active: Boolean = false,
    var x: Float = 0f,
    var z: Float = 0f,
    var startTime: Float = 0f,
    var strength: Float = 1f,
    var maxRadius: Float = 4.5f
)

enum class WaterFlowMode {
    WALL_HEX_STREAM,
    WALL_HEX_BRIDGE,
    CEILING_HEX_CASCADE,
    FLOOR_UPWELLING_GEYSER,
    DOORWAY_FLOOD_SURGE,
    CRACKED_PINHOLE_JET,
    STAIR_CASCADE
}

data class ActiveWaterfall(
    val panelId: Int,
    val zoneId: Int,
    val origin: Vec3,
    val inflowNormal: Vec3,
    val width: Float,
    val jetSpeed: Float,
    val impactPos: Vec3,
    val isCeiling: Boolean,
    val submergedFraction: Float, // 0 = full airborne Torricelli arc, 1 = submerged turbulent vortex boil
    val mode: WaterFlowMode = if (isCeiling) WaterFlowMode.CEILING_HEX_CASCADE else WaterFlowMode.WALL_HEX_STREAM,
    val clusterBoost: Float = 1f,
    val apertureWidth: Float = width,
    val apertureHeight: Float = width,
    val mergeDirX: Float = 0f,
    val mergeDirY: Float = 0f,
    val mergeStrength: Float = 0f
)

class WatertightBulkhead(
    val id: Int,
    val zoneA: Int, // South side (higher Z)
    val zoneB: Int, // North side (lower Z)
    val portalCenter: Vec3,
    val portalWidth: Float,
    val portalHeight: Float,
    val label: String,
    val bounds: AABB,
    val switchBoundsSouth: AABB,
    val switchBoundsNorth: AABB,
    var isClosed: Boolean = false,
    var closeProgress: Float = 0f,
    var pressureDelta: Float = 0f, // hA - hB (>0 means deeper water on South/zoneA side)
    var surgeIntensity: Float = 0f,
    var surgeDirZ: Float = 0f,
    var switchFlashTimer: Float = 0f
) {
    val isBlocking: Boolean get() = closeProgress > 0.42f
}

class BilgePump(
    val id: Int,
    val zoneId: Int,
    val consolePos: Vec3,
    val sumpPos: Vec3,
    val label: String,
    var isDraining: Boolean = false,
    var isStrained: Boolean = false,
    var humTimer: Float = 0f
)

enum class DroneAnimState {
    OBSERVE_PASSIVE, // Visible onboarding drone, non-aggressive until provoked
    IDLE,
    PATROL,
    INVESTIGATE,
    STRAFE_COMBAT,
    AIM_FIRE,
    STAGGER,
    WADE_BRACE,
    FOOTING_SLIP,
    FALLING,
    DEAD_RAGDOLL
}

enum class DroneArchetype(
    val displayName: String,
    val scale: Float,
    val speedMul: Float,
    val hasFrontalShield: Boolean,
    val weakSpotMul: Float
) {
    SENTINEL("SENTINEL", 1.0f, 1.0f, false, 2.0f),
    STALKER("RECON STALKER", 0.90f, 1.42f, false, 2.35f),
    AEGIS_HEAVY("AEGIS HEAVY", 1.18f, 0.76f, true, 2.30f),
    VAULT_BOSS("SOVEREIGN WARDEN", 1.34f, 1.08f, true, 2.40f)
}

enum class DroneDeathVariant {
    NONE,
    HEADSHOT_SNAP,
    TORSO_BLOWBACK,
    FALL_THROUGH_GLASS,
    WATER_SHORT_CIRCUIT,
    WATER_SINK_FLOOD,
    MELEE_KNOCKBACK,
    DEBRIS_PINNED,
    CRITICAL_OVERLOAD,
    BREACH_CURRENT_SWEPT,
    SILENT_TAKEDOWN
}

class SecurityDrone(
    val id: Int,
    val zoneId: Int,
    val homePos: Vec3,
    val patrolTarget: Vec3,
    var pos: Vec3 = homePos,
    var vel: Vec3 = Vec3(),
    var yaw: Float = 0f,
    var maxHp: Float = 100f,
    var hp: Float = 100f,
    var state: DroneAnimState = DroneAnimState.PATROL,
    var deathVariant: DroneDeathVariant = DroneDeathVariant.NONE,
    var provoked: Boolean = false,
    var passiveUntilProvoked: Boolean = false,
    var stateTimer: Float = 0f,
    var fireCooldown: Float = 1.2f,
    var burstRemaining: Int = 0,
    var animTime: Float = 0f,
    var staggerTimer: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var strafeDir: Float = 1f,
    var investigatePos: Vec3? = null,
    var shortCircuitTimer: Float = 0f,
    // Ragdoll / articulated pose angles
    var bodyPitch: Float = 0f,
    var bodyRoll: Float = 0f,
    var headYawOffset: Float = 0f,
    var armRaise: Float = 0f,
    var ragdollTime: Float = 0f,
    var waterDepth: Float = 0f,
    val archetype: DroneArchetype = DroneArchetype.SENTINEL,
    var bossPhase: Int = 1,
    var shieldActive: Boolean = archetype.hasFrontalShield,
    var shieldStaggerTimer: Float = 0f
) {
    val isAlive: Boolean get() = state != DroneAnimState.DEAD_RAGDOLL
}

enum class InteractType {
    STABILIZER_PICKUP,
    AMMO_CACHE,
    MEDKIT_PICKUP,
    SEAL_BREACH,
    REINFORCE_PANEL,
    BRIDGE_GAP,
    WATER_LOCK_TOGGLE,
    BILGE_PUMP_TOGGLE,
    EARLY_EXTRACT,
    MEDICAL_VAULT,
    SILENT_TAKEDOWN
}

class WorldInteractable(
    val id: Int,
    val zoneId: Int,
    val type: InteractType,
    val pos: Vec3,
    val label: String,
    var used: Boolean = false,
    var unlocked: Boolean = true,
    val targetPanelId: Int = -1
)

enum class UpgradeType(
    val title: String,
    val subtitle: String,
    val effectSummary: String
) {
    EXTENDED_MAG(
        "TITANIUM MAGAZINE",
        "Weapon Capacity +6 Rounds",
        "Increases clip from 14 to 20 rounds and speeds reload by 20%."
    ),
    BREACH_ROUNDS(
        "SUPERCAVITATING HYDRO-DARTS",
        "+35% Impact & 3x Underwater Range",
        "Blunt-nosed supercavitating rounds shatter glass cleanly and slice through floodwater with minimal drag."
    ),
    HYDRO_THRUSTERS(
        "HYDRO-STABILIZED RIG",
        "+30% Wading Speed & +6s Oxygen",
        "Improved movement in floodwater and extended submerged endurance."
    ),
    FOAM_RESERVE(
        "PRESSURIZED SEALANT PACK",
        "+2 Stabilizer Charges & Faster Seal",
        "Immediate +2 stabilizers and stronger outer-wall reinforcement."
    )
}

enum class CheckpointId(val index: Int, val label: String, val spawnPos: Vec3, val spawnYaw: Float) {
    ENTRY_TUNNEL(0, "Entry Glass Tunnels", Vec3(0f, 0f, 2.0f), 0f),
    MANSION_I(1, "Mansion I — Coastal Residence", Vec3(0f, 0f, -29.8f), 0f),
    MANSION_II(2, "Mansion II — Sunken Gallery Villa", Vec3(0f, 0f, -92.0f), 0f),
    MANSION_III(3, "Mansion III — Sovereign Sanctuary", Vec3(0f, 0f, -158.0f), 0f)
}

enum class GamePhase {
    TITLE,
    PLAYING,
    PAUSED,
    UPGRADE_SELECT,
    VAULT_SEQUENCE,
    VICTORY_VAULT,
    VICTORY_EARLY_EXTRACT,
    FAILED
}

enum class FailureReason {
    NONE,
    ELIMINATED,
    DROWNED,
    PATH_FLOODED
}

data class DamageIndicator(
    val id: Long,
    val angleRad: Float, // Relative angle to player facing (0 = ahead, PI = behind, +PI/2 = right)
    val alpha: Float,
    val isHazard: Boolean = false
)

enum class AcousticCueType {
    BREACH_TORRENT,
    GLASS_STRESS,
    HOSTILE_PING
}

data class AcousticCue(
    val id: Long,
    val angleRad: Float, // Relative angle to player facing (0 = ahead, PI = behind, +PI/2 = right)
    val alpha: Float,
    val type: AcousticCueType
)

data class SubtitleCue(
    val text: String,
    val isAlert: Boolean = false,
    val remainingSec: Float = 2.6f
)

enum class GraphicsQuality(val label: String) {
    ULTRA_RICH("Ultra Rich (30 FPS)"),
    BALANCED_60("Performance (60 FPS)")
}

data class GameSettings(
    val lookSensitivity: Float = 1.0f,
    val fovDegrees: Float = 74f,
    val aimAssistStrength: Float = 0.85f,
    val autoFireEnabled: Boolean = true,
    val cameraBobEnabled: Boolean = true,
    val leftHandedMirror: Boolean = false,
    val joystickScale: Float = 1.0f,
    val controlsOpacity: Float = 0.78f,
    val subtitlesEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val crouchToggle: Boolean = true,
    val dynamicCrosshair: Boolean = true,
    val graphicsQuality: GraphicsQuality = GraphicsQuality.ULTRA_RICH,
    val masterVolume: Float = 0.90f,
    val musicVolume: Float = 0.72f,
    val sfxVolume: Float = 0.90f,
    val audioMuted: Boolean = false
)

data class MetaProgress(
    val totalRuns: Int = 0,
    val vaultExtractions: Int = 0,
    val earlyExtractions: Int = 0,
    val totalBreaches: Int = 0,
    val totalStabilizersUsed: Int = 0,
    val bestCheckpointIndex: Int = 0,
    val unlockedUpgrades: Set<UpgradeType> = emptySet(),
    val residualWaterBias: Float = 0f // Light meta persistence between runs
)

data class RunSummary(
    val elapsedSec: Float = 0f,
    val dronesNeutralized: Int = 0,
    val panelsShattered: Int = 0,
    val outerBreaches: Int = 0,
    val stabilizersUsed: Int = 0,
    val mansionsCleared: Int = 0,
    val deathVariantLast: String = ""
)

data class HudSnapshot(
    val phase: GamePhase = GamePhase.TITLE,
    val failureReason: FailureReason = FailureReason.NONE,
    val health: Float = 120f,
    val maxHealth: Float = 120f,
    val ammoInMag: Int = 14,
    val magCapacity: Int = 14,
    val reserveAmmo: Int = 84,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val stabilizers: Int = 3,
    val stamina: Float = 1f,
    val isAds: Boolean = false,
    val isCrouching: Boolean = false,
    val isSprinting: Boolean = false,
    val waterDepth: Float = 0f,
    val isSubmerged: Boolean = false,
    val oxygenRemaining: Float = 18f,
    val maxOxygen: Float = 18f,
    val activeBreaches: Int = 0,
    val currentZoneName: String = "Entry Glass Tunnels",
    val currentRoomLabel: String = "EAST ENTRY TUBE",
    val underwaterBallisticsLabel: String = "",
    val targetLocked: Boolean = false,
    val objectiveText: String = "Shatter the cracked glass ahead or break into the parallel glass tunnel.",
    val zoneBannerText: String = "",
    val zoneBannerAlpha: Float = 0f,
    val contextualPrompt: String? = null,
    val contextualActionType: InteractType? = null,
    val crosshairSpread: Float = 0.15f,
    val hitMarkerAlpha: Float = 0f,
    val hitMarkerCritical: Boolean = false,
    val damageFlashAlpha: Float = 0f,
    val damageIndicators: List<DamageIndicator> = emptyList(),
    val activeSubtitles: List<SubtitleCue> = emptyList(),
    val onboardingHintStep: Int = 0, // 0=move, 1=look/fire, 2=interact, 3=done
    val checkpoint: CheckpointId = CheckpointId.ENTRY_TUNNEL,
    val vaultSequenceProgress: Float = 0f,
    val upgradeChoices: List<UpgradeType> = emptyList(),
    val activeUpgrades: Set<UpgradeType> = emptySet(),
    val runSummary: RunSummary = RunSummary(),
    val alertLevel: Int = 1,
    val dronesRemainingInZone: Int = 0,
    val earlyExtractAvailable: Boolean = false,
    val acousticCues: List<AcousticCue> = emptyList(),
    val visorWetness: Float = 0f,
    val acousticNoiseLevel: Float = 0f,
    val audioTensionPulse: Float = 0f,
    val dashCharge: Float = 1f,
    val isDashing: Boolean = false,
    val canSilentTakedown: Boolean = false,
    val bossActive: Boolean = false,
    val bossName: String = "",
    val bossHpFrac: Float = 0f,
    val bossPhase: Int = 1
)

class TouchInputState {
    @Volatile var moveX: Float = 0f // -1..1 strafe
    @Volatile var moveY: Float = 0f // -1..1 forward/back (+1 = forward)
    @Volatile var sprintRequested: Boolean = false
    @Volatile var firing: Boolean = false
    @Volatile var adsHeld: Boolean = false
    @Volatile var crouchHeld: Boolean = false

    // One-shot / accumulated deltas consumed by simulation thread
    private val lock = Any()
    private var lookDeltaX = 0f
    private var lookDeltaY = 0f
    private var jumpQueued = false
    private var reloadQueued = false
    private var meleeQueued = false
    private var interactQueued = false
    private var toggleAdsQueued = false
    private var toggleCrouchQueued = false
    private var dashQueued = false

    fun addLookDelta(dx: Float, dy: Float) = synchronized(lock) {
        lookDeltaX += dx
        lookDeltaY += dy
    }

    fun consumeLookDelta(): Pair<Float, Float> = synchronized(lock) {
        val out = Pair(lookDeltaX, lookDeltaY)
        lookDeltaX = 0f
        lookDeltaY = 0f
        out
    }

    fun queueJump() = synchronized(lock) { jumpQueued = true }
    fun consumeJump(): Boolean = synchronized(lock) { val v = jumpQueued; jumpQueued = false; v }

    fun queueReload() = synchronized(lock) { reloadQueued = true }
    fun consumeReload(): Boolean = synchronized(lock) { val v = reloadQueued; reloadQueued = false; v }

    fun queueMelee() = synchronized(lock) { meleeQueued = true }
    fun consumeMelee(): Boolean = synchronized(lock) { val v = meleeQueued; meleeQueued = false; v }

    fun queueInteract() = synchronized(lock) { interactQueued = true }
    fun consumeInteract(): Boolean = synchronized(lock) { val v = interactQueued; interactQueued = false; v }

    fun queueToggleAds() = synchronized(lock) { toggleAdsQueued = true }
    fun consumeToggleAds(): Boolean = synchronized(lock) { val v = toggleAdsQueued; toggleAdsQueued = false; v }

    fun queueToggleCrouch() = synchronized(lock) { toggleCrouchQueued = true }
    fun consumeToggleCrouch(): Boolean = synchronized(lock) { val v = toggleCrouchQueued; toggleCrouchQueued = false; v }

    fun queueDash() = synchronized(lock) { dashQueued = true }
    fun consumeDash(): Boolean = synchronized(lock) { val v = dashQueued; dashQueued = false; v }

    fun clearAll() = synchronized(lock) {
        moveX = 0f
        moveY = 0f
        sprintRequested = false
        firing = false
        adsHeld = false
        lookDeltaX = 0f
        lookDeltaY = 0f
        jumpQueued = false
        reloadQueued = false
        meleeQueued = false
        interactQueued = false
        toggleAdsQueued = false
        toggleCrouchQueued = false
        dashQueued = false
    }
}
