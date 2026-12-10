package com.example.glassestate.render

import android.opengl.GLES30
import android.opengl.Matrix
import com.example.glassestate.engine.GameSimulation
import com.example.glassestate.model.DroneAnimState
import com.example.glassestate.model.DroneArchetype
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * High-Detail Sculpted Entity Renderer (exact inverse-transpose normal matrices on every part):
 * 1. Articulated Luxury-Tactical Security Sentinels (layered ceramic armor plates, exposed titanium
 *    hydraulics, sweeping obsidian visor hood, bronze shoulder stabilizers, twin octagonal weapon pods,
 *    dorsal cooling fins, reverse-joint legs, shadow-casting support, and volumetric scanning cones).
 * 2. 45-Part Precision First-Person Breacher Carbine & Tactical Gloves (angled ceramic shroud,
 *    fluted carbon handguard with bronze heat-shield & vent slots, Picatinny rail teeth, brass
 *    ejection port, charging handle, slotted muzzle brake, hollow open-frame reflex optic, live
 *    multi-segment diegetic ammo counter, and articulated contoured gloved hands).
 */
class EntityModelRenderer(
    private val meshes: MeshLibrary,
    private val textures: ProceduralTextures
) {
    private val baseMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val invMatrix = FloatArray(16)
    private val normalMat3 = FloatArray(9)

    // Smooth first-person weapon inertia lag state (weighty AAA turn & pitch follow-through)
    private var hasPrevAngles = false
    private var prevYaw = 0f
    private var prevPitch = 0f
    private var swayYawLag = 0f
    private var swayPitchLag = 0f
    private var swayRollLag = 0f

    private fun uploadNormalMat(loc: Int) {
        if (Matrix.invertM(invMatrix, 0, modelMatrix, 0)) {
            // Transpose of upper-left 3x3 of inverse(modelMatrix) in column-major order
            normalMat3[0] = invMatrix[0]; normalMat3[1] = invMatrix[4]; normalMat3[2] = invMatrix[8]
            normalMat3[3] = invMatrix[1]; normalMat3[4] = invMatrix[5]; normalMat3[5] = invMatrix[9]
            normalMat3[6] = invMatrix[2]; normalMat3[7] = invMatrix[6]; normalMat3[8] = invMatrix[10]
        } else {
            normalMat3[0] = 1f; normalMat3[1] = 0f; normalMat3[2] = 0f
            normalMat3[3] = 0f; normalMat3[4] = 1f; normalMat3[5] = 0f
            normalMat3[6] = 0f; normalMat3[7] = 0f; normalMat3[8] = 1f
        }
        GLES30.glUniformMatrix3fv(loc, 1, false, normalMat3, 0)
    }

    /** Lightweight shadow-casting pass so patrolling & combat drones cast crisp floor shadows. */
    fun renderDronesShadowPass(sim: GameSimulation, lightVp: FloatArray, shadowMvpLoc: Int) {
        for (d in sim.drones) {
            val sc = d.archetype.scale
            val yawDeg = (d.yaw * 180f / PI).toFloat()
            val hoverBob = if (d.isAlive) sin(d.animTime * 3.8f) * 0.04f else 0f
            val ragdrop = if (!d.isAlive) -0.48f * sc else 0f
            Matrix.setIdentityM(baseMatrix, 0)
            Matrix.translateM(baseMatrix, 0, d.pos.x, d.pos.y + 0.98f * sc + hoverBob + ragdrop, d.pos.z)
            Matrix.rotateM(baseMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(baseMatrix, 0, (d.bodyPitch * 180f / PI).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(baseMatrix, 0, (d.bodyRoll * 180f / PI).toFloat(), 0f, 0f, 1f)
            Matrix.scaleM(baseMatrix, 0, sc, sc, sc)

            fun castPart(mesh: GlMesh, tx: Float, ty: Float, tz: Float, sx: Float, sy: Float, sz: Float) {
                System.arraycopy(baseMatrix, 0, modelMatrix, 0, 16)
                Matrix.translateM(modelMatrix, 0, tx, ty, tz)
                Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
                Matrix.multiplyMM(mvpMatrix, 0, lightVp, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(shadowMvpLoc, 1, false, mvpMatrix, 0)
                mesh.draw()
            }
            castPart(meshes.taperedPlate, 0f, 0.24f, 0f, 0.68f, 0.62f, 0.44f)
            castPart(meshes.sphere, 0f, 0.68f, 0.03f, 0.36f, 0.32f, 0.38f)
            castPart(meshes.capsule, -0.42f, 0.12f, 0.1f, 0.16f, 0.46f, 0.16f)
            castPart(meshes.capsule, 0.42f, 0.12f, 0.1f, 0.16f, 0.46f, 0.16f)
            castPart(meshes.capsule, -0.18f, -0.52f, 0f, 0.16f, 0.72f, 0.16f)
            castPart(meshes.capsule, 0.18f, -0.52f, 0f, 0.16f, 0.72f, 0.16f)
            if (d.shieldActive && d.isAlive) {
                castPart(meshes.beveledBox, -0.22f, 0.20f, 0.52f, 0.68f, 0.92f, 0.10f)
            }
        }
    }

    fun renderDrones(
        sim: GameSimulation,
        vpMatrix: FloatArray,
        opMvp: Int, opModel: Int, opNormalMat: Int,
        setMaterial: (Float, Float, Float, Float, Float, Float, Float, MaterialTextures?, Float) -> Unit
    ) {
        for (d in sim.drones) {
            val sc = d.archetype.scale
            val yawDeg = (d.yaw * 180f / PI).toFloat()
            val moving = d.isAlive && (
                d.state == DroneAnimState.PATROL ||
                    d.state == DroneAnimState.STRAFE_COMBAT ||
                    d.state == DroneAnimState.INVESTIGATE
                )
            val strideSpeed = if (d.archetype == DroneArchetype.STALKER) 11.2f else 8.5f
            val stride = if (moving) sin(d.animTime * strideSpeed) * 0.16f else 0f
            val hoverBob = if (d.isAlive) sin(d.animTime * 3.8f) * 0.04f else 0f
            val ragdrop = if (!d.isAlive) -0.48f * sc else 0f
            val strafeTilt = if (d.state == DroneAnimState.STRAFE_COMBAT) d.strafeDir * 8f else 0f

            Matrix.setIdentityM(baseMatrix, 0)
            Matrix.translateM(baseMatrix, 0, d.pos.x, d.pos.y + 0.98f * sc + hoverBob + ragdrop, d.pos.z)
            Matrix.rotateM(baseMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(baseMatrix, 0, (d.bodyPitch * 180f / PI).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(baseMatrix, 0, (d.bodyRoll * 180f / PI).toFloat() + strafeTilt, 0f, 0f, 1f)
            Matrix.scaleM(baseMatrix, 0, sc, sc, sc)

            fun drawPart(
                mesh: GlMesh, tx: Float, ty: Float, tz: Float,
                sx: Float, sy: Float, sz: Float,
                rx: Float = 0f, ry: Float = 0f, rz: Float = 0f
            ) {
                System.arraycopy(baseMatrix, 0, modelMatrix, 0, 16)
                Matrix.translateM(modelMatrix, 0, tx, ty, tz)
                if (ry != 0f) Matrix.rotateM(modelMatrix, 0, ry, 0f, 1f, 0f)
                if (rx != 0f) Matrix.rotateM(modelMatrix, 0, rx, 1f, 0f, 0f)
                if (rz != 0f) Matrix.rotateM(modelMatrix, 0, rz, 0f, 0f, 1f)
                Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(opMvp, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(opModel, 1, false, modelMatrix, 0)
                uploadNormalMat(opNormalMat)
                mesh.draw()
            }

            val flash = d.hitFlashTimer > 0f
            val isBoss = d.archetype == DroneArchetype.VAULT_BOSS
            val isHeavy = d.archetype == DroneArchetype.AEGIS_HEAVY
            val isStalker = d.archetype == DroneArchetype.STALKER
            val bossP2 = isBoss && d.bossPhase >= 2

            // --- ARCHETYPE-DISTINCT PRIMARY ARMOR CARAPACE ---
            if (flash) {
                setMaterial(1.0f, 0.94f, 0.80f, 1f, 0.2f, 0.15f, 1.0f, null, 0f)
            } else when (d.archetype) {
                DroneArchetype.SENTINEL ->
                    setMaterial(0.95f, 0.94f, 0.91f, 1f, 0.14f, 0.18f, 0f, null, 0f)
                DroneArchetype.STALKER ->
                    setMaterial(0.11f, 0.14f, 0.18f, 1f, 0.84f, 0.18f, 0f, textures.carbon, 0f)
                DroneArchetype.AEGIS_HEAVY ->
                    setMaterial(0.28f, 0.30f, 0.34f, 1f, 0.82f, 0.24f, 0f, textures.carbon, 0f)
                DroneArchetype.VAULT_BOSS ->
                    setMaterial(0.08f, 0.09f, 0.12f, 1f, 0.90f, 0.14f, 0f, textures.carbon, 0f)
            }
            // Angled breastplate, upper back carapace & sculpted pauldrons (widened on Heavy & Boss)
            val torsoW = if (isHeavy || isBoss) 0.66f else if (isStalker) 0.48f else 0.56f
            drawPart(meshes.taperedPlate, 0f, 0.27f, 0.04f, torsoW, 0.46f, 0.38f, rx = 8f)
            drawPart(meshes.taperedPlate, 0f, 0.30f, -0.08f, torsoW * 0.9f, 0.42f, 0.28f, rx = -12f)
            val pauldronX = if (isHeavy || isBoss) 0.45f else 0.38f
            val pauldronS = if (isHeavy || isBoss) 0.30f else if (isStalker) 0.20f else 0.24f
            drawPart(meshes.taperedPlate, -pauldronX, 0.40f, 0f, pauldronS, pauldronS * 0.95f, 0.36f, rz = 22f)
            drawPart(meshes.taperedPlate, pauldronX, 0.40f, 0f, pauldronS, pauldronS * 0.95f, 0.36f, rz = -22f)

            // Dorsal stabilizer fins — tall swept stealth wings on Recon Stalker!
            val finH = if (isStalker) 0.58f else if (isBoss) 0.48f else 0.30f
            val finTilt = if (isStalker) -36f else -24f
            drawPart(meshes.taperedPlate, -0.15f, 0.46f, -0.24f, 0.06f, finH, 0.18f, rx = finTilt, rz = if (isStalker) 14f else 0f)
            drawPart(meshes.taperedPlate, 0.15f, 0.46f, -0.24f, 0.06f, finH, 0.18f, rx = finTilt, rz = if (isStalker) -14f else 0f)

            // --- EXPOSED CARBON-TITANIUM HYDRAULIC CHASSIS & JOINTS ---
            setMaterial(0.24f, 0.26f, 0.29f, 1f, 0.80f, 0.28f, 0f, textures.carbon, 0f)
            drawPart(meshes.cylinder, 0f, -0.04f, 0f, 0.24f, 0.32f, 0.24f)
            drawPart(meshes.beveledBox, 0f, -0.22f, 0f, 0.40f, 0.16f, 0.28f)
            drawPart(meshes.octaBarrel, -0.19f, 0.02f, 0.06f, 0.055f, 0.34f, 0.055f, rz = 12f)
            drawPart(meshes.octaBarrel, 0.19f, 0.02f, 0.06f, 0.055f, 0.34f, 0.055f, rz = -12f)
            drawPart(meshes.cylinder, 0f, 0.52f, 0.01f, 0.15f, 0.14f, 0.15f)

            // --- LUXURY BRONZE / SOVEREIGN GOLD ACCENT TRIM & GYRO RINGS ---
            if (isBoss || isHeavy) {
                setMaterial(0.98f, 0.82f, 0.44f, 1f, 0.96f, 0.13f, 0f, textures.champagne, 0f)
            } else {
                setMaterial(0.95f, 0.85f, 0.66f, 1f, 0.94f, 0.16f, 0f, textures.champagne, 0f)
            }
            drawPart(meshes.torusRing, -pauldronX - 0.02f, 0.34f, 0f, 0.26f, 0.26f, 0.26f, rz = 90f)
            drawPart(meshes.torusRing, pauldronX + 0.02f, 0.34f, 0f, 0.26f, 0.26f, 0.26f, rz = 90f)
            drawPart(meshes.beveledBox, 0f, 0.32f, 0.22f, 0.26f, 0.10f, 0.05f)
            drawPart(meshes.torusRing, 0f, 0.48f, 0.01f, 0.25f, 0.25f, 0.25f)

            // Sovereign Warden royal crown blades + dual shoulder stabilizer arcs
            if (isBoss) {
                drawPart(meshes.taperedPlate, -0.14f, 0.94f, 0.02f, 0.055f, 0.28f, 0.14f, rz = 18f)
                drawPart(meshes.taperedPlate, 0.14f, 0.94f, 0.02f, 0.055f, 0.28f, 0.14f, rz = -18f)
                drawPart(meshes.torusRing, 0f, 0.72f, -0.02f, 0.46f, 0.46f, 0.46f, rx = 74f)
            }

            // --- SCULPTED SENSOR HEAD + SWEEPING OBSIDIAN VISOR HOOD ---
            val headYawDeg = (d.headYawOffset * 180f / PI).toFloat()
            when (d.archetype) {
                DroneArchetype.SENTINEL -> setMaterial(0.95f, 0.94f, 0.91f, 1f, 0.14f, 0.16f, 0f, null, 0f)
                DroneArchetype.STALKER -> setMaterial(0.10f, 0.13f, 0.17f, 1f, 0.85f, 0.15f, 0f, textures.carbon, 0f)
                DroneArchetype.AEGIS_HEAVY -> setMaterial(0.92f, 0.78f, 0.48f, 1f, 0.92f, 0.16f, 0f, textures.champagne, 0f)
                DroneArchetype.VAULT_BOSS -> setMaterial(0.98f, 0.80f, 0.40f, 1f, 0.96f, 0.12f, 0f, textures.champagne, 0f)
            }
            drawPart(meshes.taperedPlate, 0f, 0.72f, -0.02f, 0.34f, 0.26f, 0.38f, ry = headYawDeg)
            drawPart(meshes.sphere, 0f, 0.68f, -0.02f, 0.30f, 0.28f, 0.34f, ry = headYawDeg)
            // Gloss obsidian wraparound visor plate
            setMaterial(0.05f, 0.06f, 0.08f, 1f, 0.85f, 0.07f, 0f, null, 0f)
            drawPart(meshes.beveledBox, 0f, 0.67f, 0.13f, 0.31f, 0.13f, 0.14f, ry = headYawDeg)

            // High-Contrast Glowing Optical Weak-Spot Eye Core + Scanner Bar
            val (eyeR, eyeG, eyeB, eyeEm) = when {
                !d.isAlive -> floatArrayOf(0.08f, 0.10f, 0.12f, 0f)
                bossP2 -> floatArrayOf(1.0f, 0.12f, 0.16f, 2.20f)
                isBoss -> floatArrayOf(1.0f, 0.78f, 0.18f, 1.85f)
                isStalker -> floatArrayOf(0.12f, 0.96f, 1.0f, 1.75f)
                d.state == DroneAnimState.OBSERVE_PASSIVE -> floatArrayOf(0.14f, 0.94f, 1.0f, 1.35f)
                d.state == DroneAnimState.INVESTIGATE || d.state == DroneAnimState.PATROL -> floatArrayOf(1.0f, 0.72f, 0.14f, 1.35f)
                else -> floatArrayOf(1.0f, 0.14f, 0.20f, 1.65f)
            }
            setMaterial(eyeR, eyeG, eyeB, 1f, 0.05f, 0.08f, eyeEm, null, 0f)
            drawPart(meshes.sphere, 0f, 0.67f, 0.20f, 0.12f, 0.095f, 0.065f, ry = headYawDeg)
            drawPart(meshes.beveledBox, 0f, 0.67f, 0.195f, 0.26f, 0.025f, 0.03f, ry = headYawDeg)

            // --- GLOWING DORSAL POWER-CORE WEAK SPOT (Shoot from behind / flank for 2.3x Crit!) ---
            if (d.isAlive) {
                val pulse = 0.85f + 0.15f * sin(d.animTime * (if (bossP2) 11f else 5.5f))
                val (coreR, coreG, coreB, coreEm) = when {
                    bossP2 -> floatArrayOf(1.0f, 0.18f, 0.14f, 2.2f * pulse)
                    isBoss || isHeavy -> floatArrayOf(1.0f, 0.78f, 0.22f, 1.75f * pulse)
                    else -> floatArrayOf(0.18f, 0.94f, 1.0f, 1.55f * pulse)
                }
                setMaterial(coreR, coreG, coreB, 1f, 0.08f, 0.08f, coreEm, null, 0f)
                // Enlarged glowing dorsal reactor orb + thruster halo ring!
                val coreSize = if (isBoss) 0.24f else if (isHeavy) 0.20f else 0.16f
                drawPart(meshes.sphere, 0f, 0.22f, -0.26f, coreSize, coreSize * 1.15f, coreSize)
                drawPart(meshes.torusRing, 0f, 0.22f, -0.24f, coreSize * 1.55f, coreSize * 1.55f, coreSize * 1.55f, rx = 90f)
                drawPart(meshes.beveledBox, -0.15f, 0.44f, -0.29f, 0.028f, 0.20f, 0.02f)
                drawPart(meshes.beveledBox, 0.15f, 0.44f, -0.29f, 0.028f, 0.20f, 0.02f)
                // Boss dual blazing shoulder cryo-core orbs!
                if (isBoss) {
                    drawPart(meshes.sphere, -0.46f, 0.54f, 0.04f, 0.13f, 0.13f, 0.13f)
                    drawPart(meshes.sphere, 0.46f, 0.54f, 0.04f, 0.13f, 0.13f, 0.13f)
                }
            }

            // --- ARTICULATED DUAL WEAPON PODS ---
            val armAngle = -d.armRaise * 74f
            setMaterial(0.22f, 0.25f, 0.28f, 1f, 0.84f, 0.22f, 0f, textures.carbon, 0f)
            drawPart(meshes.capsule, -pauldronX - 0.05f, 0.14f + d.armRaise * 0.12f, 0.12f * d.armRaise, 0.13f, 0.34f, 0.13f, rx = armAngle)
            drawPart(meshes.capsule, pauldronX + 0.05f, 0.14f + d.armRaise * 0.12f, 0.12f * d.armRaise, 0.13f, 0.34f, 0.13f, rx = armAngle)
            // Forearm cowls
            setMaterial(0.94f, 0.93f, 0.90f, 1f, 0.15f, 0.20f, 0f, null, 0f)
            drawPart(meshes.taperedPlate, -pauldronX - 0.05f, 0.06f + d.armRaise * 0.18f, 0.24f * d.armRaise, 0.13f, 0.26f, 0.15f, rx = armAngle)
            drawPart(meshes.taperedPlate, pauldronX + 0.05f, 0.06f + d.armRaise * 0.18f, 0.24f * d.armRaise, 0.13f, 0.26f, 0.15f, rx = armAngle)
            // Brushed titanium octagonal emitter barrels
            setMaterial(0.84f, 0.86f, 0.88f, 1f, 0.96f, 0.14f, 0f, null, 0f)
            drawPart(meshes.octaBarrel, -pauldronX - 0.05f, 0.08f + d.armRaise * 0.22f, 0.38f * d.armRaise, 0.052f, 0.28f, 0.052f, rx = armAngle + 90f)
            drawPart(meshes.octaBarrel, pauldronX + 0.05f, 0.08f + d.armRaise * 0.22f, 0.38f * d.armRaise, 0.052f, 0.28f, 0.052f, rx = armAngle + 90f)

            // --- FRONTAL BALLISTIC AEGIS SHIELD (Aegis Heavy & Sovereign Warden Boss!) ---
            if (d.shieldActive && d.isAlive) {
                val staggered = d.shieldStaggerTimer > 0f
                val shX = if (staggered) -0.58f else -0.22f
                val shZ = if (staggered) 0.30f else 0.52f
                val shRotY = if (staggered) -56f else -14f
                // Heavy matte-obsidian armored core plate
                setMaterial(0.14f, 0.17f, 0.22f, 1f, 0.88f, 0.20f, 0f, textures.carbon, 0f)
                drawPart(meshes.beveledBox, shX, 0.18f, shZ, 0.68f, 0.96f, 0.07f, ry = shRotY)
                // Champagne gold luxury ballistic perimeter trim
                setMaterial(0.98f, 0.84f, 0.50f, 1f, 0.96f, 0.14f, 0f, textures.champagne, 0f)
                drawPart(meshes.beveledBox, shX, 0.66f, shZ + 0.02f, 0.72f, 0.06f, 0.09f, ry = shRotY)
                drawPart(meshes.beveledBox, shX, -0.30f, shZ + 0.02f, 0.72f, 0.06f, 0.09f, ry = shRotY)
                // Glowing energy viewport slit (dims when shield is staggered open!)
                val em = if (staggered) 0.15f else if (bossP2) 1.85f else 1.35f
                if (bossP2) {
                    setMaterial(1.0f, 0.22f, 0.18f, 1f, 0.1f, 0.1f, em, null, 0f)
                } else {
                    setMaterial(0.24f, 0.94f, 1.0f, 1f, 0.1f, 0.1f, em, null, 0f)
                }
                drawPart(meshes.beveledBox, shX, 0.44f, shZ + 0.045f, 0.44f, 0.07f, 0.02f, ry = shRotY)
            }

            // --- REVERSE-JOINT ARTICULATED HYDRAULIC LEGS ---
            if (isStalker || isBoss) {
                setMaterial(0.16f, 0.18f, 0.22f, 1f, 0.82f, 0.22f, 0f, textures.carbon, 0f)
            } else {
                setMaterial(0.93f, 0.92f, 0.89f, 1f, 0.16f, 0.20f, 0f, null, 0f)
            }
            drawPart(meshes.taperedPlate, -0.18f, -0.44f, stride, 0.17f, 0.38f, 0.19f, rx = stride * 68f)
            drawPart(meshes.taperedPlate, 0.18f, -0.44f, -stride, 0.17f, 0.38f, 0.19f, rx = -stride * 68f)
            // Titanium knee actuator spheres
            setMaterial(0.18f, 0.21f, 0.24f, 1f, 0.85f, 0.24f, 0f, null, 0f)
            drawPart(meshes.sphere, -0.18f, -0.64f, stride * 1.1f, 0.15f, 0.15f, 0.15f)
            drawPart(meshes.sphere, 0.18f, -0.64f, -stride * 1.1f, 0.15f, 0.15f, 0.15f)
            // Lower hydraulic shin struts & articulated stabilizer feet
            drawPart(meshes.octaBarrel, -0.18f, -0.80f, stride * 0.78f, 0.085f, 0.34f, 0.085f, rx = -stride * 42f)
            drawPart(meshes.octaBarrel, 0.18f, -0.80f, -stride * 0.78f, 0.085f, 0.34f, 0.085f, rx = stride * 42f)
            drawPart(meshes.beveledBox, -0.18f, -0.96f, stride * 0.65f + 0.04f, 0.13f, 0.06f, 0.24f)
            drawPart(meshes.beveledBox, 0.18f, -0.96f, -stride * 0.65f + 0.04f, 0.13f, 0.06f, 0.24f)
        }
    }

    /** Volumetric additive scanning cones projecting smoothly from live drones' optical visors. */
    fun renderDroneScanCones(
        sim: GameSimulation,
        vpMatrix: FloatArray,
        volProg: Int, volMvp: Int, volModel: Int, volNormalMat: Int,
        volCam: Int, volColor: Int, volUseCaustics: Int,
        eyeX: Float, eyeY: Float, eyeZ: Float
    ) {
        GLES30.glUseProgram(volProg)
        GLES30.glUniform3f(volCam, eyeX, eyeY, eyeZ)
        GLES30.glUniform1f(volUseCaustics, 0f)
        GLES30.glDepthMask(false)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)

        for (d in sim.drones) {
            if (!d.isAlive) continue
            val sc = d.archetype.scale
            val yawDeg = ((d.yaw + d.headYawOffset) * 180f / PI).toFloat()
            val (r, g, b, a) = when {
                d.archetype == DroneArchetype.VAULT_BOSS && d.bossPhase >= 2 -> floatArrayOf(1.0f, 0.14f, 0.16f, 0.28f)
                d.archetype == DroneArchetype.VAULT_BOSS -> floatArrayOf(1.0f, 0.76f, 0.20f, 0.24f)
                d.archetype == DroneArchetype.STALKER -> floatArrayOf(0.14f, 0.95f, 1.0f, 0.20f)
                d.state == DroneAnimState.OBSERVE_PASSIVE -> floatArrayOf(0.14f, 0.90f, 1.0f, 0.16f)
                d.state == DroneAnimState.PATROL || d.state == DroneAnimState.INVESTIGATE -> floatArrayOf(1.0f, 0.72f, 0.18f, 0.18f)
                else -> floatArrayOf(1.0f, 0.16f, 0.22f, 0.24f)
            }
            GLES30.glUniform4f(volColor, r, g, b, a)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, d.pos.x, d.pos.y + 1.64f * sc, d.pos.z)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, 8f, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, 1.45f * sc, 1.25f * sc, 5.4f * sc)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(volMvp, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(volModel, 1, false, modelMatrix, 0)
            uploadNormalMat(volNormalMat)
            meshes.scanCone.draw()
        }

        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(true)
    }

    /**
     * AAA First-Person Luxury-Tactical Breacher Carbine & Articulated Gloved Hands:
     * - Smooth turn/pitch inertia sway lag & subtle roll banking
     * - Live emerging-from-water wet-sheen drying coat (uWetSheen)
     * - Dynamic 3-point tropical sunlit + caustic ocean rim + muzzle-flash bounce lighting
     * - Satin pearl-ceramic shroud, sleek low-profile titanium Picatinny spine & hairline bronze inlays
     * - Animated blowback bolt carrier & charging handle on every shot
     * - Parallax target-lock reactive holographic reflex optic (ice-cyan -> champagne-gold on lock)
     */
    fun renderFirstPersonWeapon(
        sim: GameSimulation,
        dt: Float,
        aspect: Float,
        opProg: Int, opMvp: Int, opModel: Int, opNormalMat: Int,
        opCam: Int, opWaterY: Int, opLightCount: Int, opLightPos: Int, opLightCol: Int,
        opHasShadow: Int, opHasPlanar: Int, opIsReflFloor: Int,
        opSssParams: Int, opWetSheen: Int, opUltraQuality: Int,
        isUltra: Boolean,
        setMaterial: (Float, Float, Float, Float, Float, Float, Float, MaterialTextures?, Float) -> Unit
    ) {
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glUseProgram(opProg)
        GLES30.glDepthMask(true)

        // Update smooth weapon angular sway inertia
        if (!hasPrevAngles) {
            prevYaw = sim.playerYaw
            prevPitch = sim.playerPitch
            hasPrevAngles = true
        }
        var dYaw = sim.playerYaw - prevYaw
        while (dYaw > PI.toFloat()) dYaw -= (2.0 * PI).toFloat()
        while (dYaw < -PI.toFloat()) dYaw += (2.0 * PI).toFloat()
        val dPitch = (sim.playerPitch - prevPitch).coerceIn(-0.22f, 0.22f)
        dYaw = dYaw.coerceIn(-0.26f, 0.26f)
        prevYaw = sim.playerYaw
        prevPitch = sim.playerPitch

        val decay = exp(-dt.coerceIn(0.001f, 0.05f) * 11.5f)
        swayYawLag = (swayYawLag * decay + dYaw * 16.0f).coerceIn(-4.2f, 4.2f)
        swayPitchLag = (swayPitchLag * decay + dPitch * 13.0f).coerceIn(-3.2f, 3.2f)
        swayRollLag = (swayRollLag * decay - dYaw * 22.0f).coerceIn(-5.5f, 5.5f)

        val vmProj = FloatArray(16)
        Matrix.perspectiveM(vmProj, 0, 50f - sim.adsBlend * 6f, aspect, 0.025f, 8f)
        val vmView = FloatArray(16)
        Matrix.setIdentityM(vmView, 0)
        val vmVp = FloatArray(16)
        Matrix.multiplyMM(vmVp, 0, vmProj, 0, vmView, 0)

        val wetCoat = if (sim.isWeaponSubmerged) 1.0f else sim.visorWetness.coerceIn(0f, 1f)
        val causticWave = 0.14f * sin(sim.worldTime * 3.1f) + 0.08f * cos(sim.worldTime * 5.2f)
        val flashAmt = (sim.muzzleFlashTimer / 0.11f).coerceIn(0f, 1f)

        val fillPosX = if (flashAmt > 0.01f) 0.0f else 0.0f
        val fillPosY = if (flashAmt > 0.01f) 0.08f else -0.45f
        val fillPosZ = if (flashAmt > 0.01f) -0.56f else -0.88f
        val fillR = when {
            flashAmt > 0.01f && sim.isWeaponSubmerged -> 0.42f + flashAmt * 0.78f
            flashAmt > 0.01f -> 0.45f + flashAmt * 2.15f
            else -> 0.44f
        }
        val fillG = when {
            flashAmt > 0.01f && sim.isWeaponSubmerged -> 0.60f + flashAmt * 1.95f
            flashAmt > 0.01f -> 0.44f + flashAmt * 1.55f
            else -> 0.50f
        }
        val fillB = when {
            flashAmt > 0.01f && sim.isWeaponSubmerged -> 0.68f + flashAmt * 2.20f
            flashAmt > 0.01f -> 0.36f + flashAmt * 0.72f
            else -> 0.56f
        }

        GLES30.glUniform3f(opCam, 0f, 0f, 0f)
        GLES30.glUniform1f(opWaterY, -10f)
        GLES30.glUniform1f(opHasShadow, 0f)
        GLES30.glUniform1f(opHasPlanar, 0f)
        GLES30.glUniform1f(opIsReflFloor, 0f)
        GLES30.glUniform4f(opSssParams, 0f, 0f, 0f, 0f)
        GLES30.glUniform1f(opWetSheen, wetCoat)
        GLES30.glUniform1f(opUltraQuality, if (isUltra) 1f else 0f)
        GLES30.glUniform1i(opLightCount, 3)
        GLES30.glUniform3fv(
            opLightPos, 3,
            floatArrayOf(0.95f, 1.35f, 0.45f, -1.05f, 0.42f, -0.35f, fillPosX, fillPosY, fillPosZ), 0
        )
        GLES30.glUniform3fv(
            opLightCol, 3,
            floatArrayOf(
                1.48f, 1.36f, 1.18f,
                0.24f, 0.96f + causticWave, 1.12f + causticWave,
                fillR, fillG, fillB
            ), 0
        )

        val ads = sim.adsBlend
        val hipWeight = 1f - ads * 0.80f
        val swayX = sin(sim.viewBobPhase * 0.5f) * 0.010f * hipWeight - swayYawLag * 0.0052f * hipWeight
        val swayY = abs(cos(sim.viewBobPhase * 0.5f)) * 0.0085f * hipWeight + swayPitchLag * 0.0046f * hipWeight
        val breath = sin(sim.worldTime * 1.9f) * 0.0024f * (1f - ads * 0.62f)
        val reloadDrop = if (sim.isReloading) sin(sim.reloadTimer * 3.1f) * 0.14f + 0.11f else 0f
        val meleeThrust = sin((sim.meleeAnimTimer / 0.34f).coerceIn(0f, 1f) * PI.toFloat())
        val stabLift = sin((sim.stabilizerAnimTimer / 0.55f).coerceIn(0f, 1f) * PI.toFloat())

        Matrix.setIdentityM(baseMatrix, 0)
        val baseX = 0.212f * (1f - ads) + swayX - meleeThrust * 0.17f
        val baseY = -0.214f + ads * 0.117f - swayY + breath - reloadDrop + meleeThrust * 0.055f
        val baseZ = -0.455f + sim.weaponRecoil * 0.064f - meleeThrust * 0.24f
        Matrix.translateM(baseMatrix, 0, baseX, baseY, baseZ)
        Matrix.rotateM(baseMatrix, 0, sim.weaponRecoil * 7.4f - reloadDrop * 74f + swayPitchLag * 0.65f * hipWeight, 1f, 0f, 0f)
        Matrix.rotateM(baseMatrix, 0, meleeThrust * 34f - swayYawLag * 0.95f * hipWeight, 0f, 1f, 0f)
        Matrix.rotateM(baseMatrix, 0, swayRollLag * 0.85f * hipWeight, 0f, 0f, 1f)

        fun drawPart(
            mesh: GlMesh, tx: Float, ty: Float, tz: Float,
            sx: Float, sy: Float, sz: Float,
            rx: Float = 0f, ry: Float = 0f, rz: Float = 0f
        ) {
            System.arraycopy(baseMatrix, 0, modelMatrix, 0, 16)
            Matrix.translateM(modelMatrix, 0, tx, ty, tz)
            if (ry != 0f) Matrix.rotateM(modelMatrix, 0, ry, 0f, 1f, 0f)
            if (rx != 0f) Matrix.rotateM(modelMatrix, 0, rx, 1f, 0f, 0f)
            if (rz != 0f) Matrix.rotateM(modelMatrix, 0, rz, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
            Matrix.multiplyMM(mvpMatrix, 0, vmVp, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(opMvp, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(opModel, 1, false, modelMatrix, 0)
            uploadNormalMat(opNormalMat)
            mesh.draw()
        }

        // --- ARTICULATED TACTICAL FOREARMS, BIOMETRIC CUFF & SCULPTED GLOVED HANDS ---
        setMaterial(0.18f, 0.21f, 0.24f, 1f, 0.18f, 0.56f, 0f, textures.carbon, 0f)
        drawPart(meshes.capsule, 0.048f, -0.175f, 0.185f, 0.086f, 0.27f, 0.086f, rx = 74f, ry = -12f)
        // Right contoured palm + articulated thumb & 3 wrapped grip fingers
        setMaterial(0.12f, 0.14f, 0.17f, 1f, 0.24f, 0.46f, 0f, null, 0f)
        drawPart(meshes.sphere, 0.016f, -0.095f, 0.056f, 0.070f, 0.066f, 0.084f)
        drawPart(meshes.capsule, -0.022f, -0.058f, 0.036f, 0.022f, 0.056f, 0.022f, rx = 38f, rz = 64f) // thumb
        drawPart(meshes.capsule, -0.008f, -0.084f, 0.018f, 0.018f, 0.048f, 0.018f, rz = 84f) // index
        drawPart(meshes.capsule, 0.002f, -0.104f, 0.026f, 0.019f, 0.052f, 0.019f, rz = 84f) // middle
        drawPart(meshes.capsule, 0.006f, -0.122f, 0.036f, 0.018f, 0.048f, 0.018f, rz = 84f) // ring
        // Brushed bronze biometric wrist cuff + glowing cyan telemetry pip
        setMaterial(0.95f, 0.85f, 0.66f, 1f, 0.94f, 0.16f, 0f, textures.champagne, 0f)
        drawPart(meshes.torusRing, 0.036f, -0.136f, 0.118f, 0.086f, 0.086f, 0.086f, rx = 72f)
        setMaterial(0.18f, 0.96f, 1.0f, 1f, 0f, 0.1f, 1.25f, null, 0f)
        drawPart(meshes.beveledBox, 0.004f, -0.118f, 0.104f, 0.018f, 0.008f, 0.022f, rx = -18f)

        // Left support forearm, palm & wrapped thumb gripping the angled foregrip
        setMaterial(0.18f, 0.21f, 0.24f, 1f, 0.18f, 0.56f, 0f, textures.carbon, 0f)
        drawPart(meshes.capsule, -0.105f * (1f - ads * 0.45f), -0.118f + stabLift * 0.12f, -0.115f, 0.076f, 0.25f, 0.076f, rx = 68f, ry = 32f)
        setMaterial(0.12f, 0.14f, 0.17f, 1f, 0.24f, 0.46f, 0f, null, 0f)
        drawPart(meshes.sphere, -0.028f, -0.048f + stabLift * 0.10f, -0.195f, 0.064f, 0.056f, 0.080f)
        drawPart(meshes.capsule, -0.034f, -0.016f + stabLift * 0.10f, -0.205f, 0.020f, 0.054f, 0.020f, rx = 74f, ry = -16f)

        // Pressurized Stabilizer Foam Canister when deploying
        if (stabLift > 0.05f) {
            setMaterial(0.18f, 0.96f, 0.72f, 1f, 0.22f, 0.16f, 1.20f, null, 0f)
            drawPart(meshes.cylinder, -0.11f, -0.01f + stabLift * 0.13f, -0.24f, 0.065f, 0.18f, 0.065f, rx = 68f)
        }

        // --- LUXURY-TACTICAL SATIN PEARL-CERAMIC & ANODIZED-TITANIUM BREACHER CARBINE ---
        // Textured satin pearl-ceramic upper receiver & tapered handguard shroud
        setMaterial(0.96f, 0.95f, 0.92f, 1f, 0.14f, 0.14f, 0f, textures.alabaster, 0f)
        drawPart(meshes.taperedPlate, 0f, 0.032f, -0.04f, 0.065f, 0.056f, 0.26f)
        drawPart(meshes.taperedPlate, 0f, 0.028f, -0.23f, 0.056f, 0.048f, 0.18f)
        // Sculpted cheek weld side plates
        drawPart(meshes.beveledBox, -0.029f, 0.016f, 0.04f, 0.011f, 0.040f, 0.14f)
        drawPart(meshes.beveledBox, 0.029f, 0.016f, 0.04f, 0.011f, 0.040f, 0.14f)

        // Matte-carbon lower receiver, trigger guard, angled foregrip, pistol grip & magazine
        setMaterial(0.20f, 0.23f, 0.27f, 1f, 0.76f, 0.28f, 0f, textures.carbon, 0f)
        drawPart(meshes.beveledBox, 0f, -0.016f, -0.04f, 0.053f, 0.045f, 0.28f)
        drawPart(meshes.capsule, 0f, -0.098f, 0.048f, 0.044f, 0.115f, 0.054f, rx = -18f)
        drawPart(meshes.beveledBox, 0f, -0.044f, -0.20f, 0.033f, 0.025f, 0.11f, rx = 16f) // angled foregrip
        // Trigger guard loop & trigger
        drawPart(meshes.beveledBox, 0f, -0.068f, -0.002f, 0.016f, 0.008f, 0.062f)
        drawPart(meshes.beveledBox, 0f, -0.052f, -0.028f, 0.016f, 0.032f, 0.008f)
        drawPart(meshes.beveledBox, 0f, -0.052f, 0.005f, 0.007f, 0.024f, 0.007f, rx = 20f)
        // Extended chamfered magazine + brushed champagne baseplate
        drawPart(meshes.beveledBox, 0f, -0.096f, -0.082f, 0.035f, 0.135f, 0.060f, rx = 10f)
        setMaterial(0.95f, 0.85f, 0.64f, 1f, 0.94f, 0.15f, 0f, textures.champagne, 0f)
        drawPart(meshes.beveledBox, 0f, -0.164f, -0.095f, 0.039f, 0.014f, 0.066f, rx = 10f)

        // Ventilated handguard recessed side cooling slots (dark shadow pockets)
        setMaterial(0.05f, 0.06f, 0.08f, 1f, 0.65f, 0.45f, 0f, null, 0f)
        for (i in 0 until 4) {
            val zSlot = -0.17f - i * 0.036f
            drawPart(meshes.beveledBox, -0.029f, 0.030f, zSlot, 0.005f, 0.013f, 0.022f)
            drawPart(meshes.beveledBox, 0.029f, 0.030f, zSlot, 0.005f, 0.013f, 0.022f)
        }

        // Precision Machined Octagonal Titanium Barrel + Slotted Muzzle Compensator
        setMaterial(0.84f, 0.87f, 0.90f, 1f, 0.96f, 0.12f, 0f, null, 0f)
        drawPart(meshes.octaBarrel, 0f, 0.030f, -0.37f, 0.028f, 0.24f, 0.028f, rx = 90f)
        // Gas tube & under-barrel stabilizer rod
        drawPart(meshes.octaBarrel, 0f, 0.006f, -0.32f, 0.014f, 0.16f, 0.014f, rx = 90f)
        // Slotted matte-titanium muzzle brake + low-profile front sight post
        setMaterial(0.18f, 0.21f, 0.25f, 1f, 0.90f, 0.18f, 0f, null, 0f)
        drawPart(meshes.octaBarrel, 0f, 0.030f, -0.485f, 0.041f, 0.078f, 0.041f, rx = 90f)
        drawPart(meshes.beveledBox, 0f, 0.054f, -0.44f, 0.009f, 0.022f, 0.015f)

        // Low-Profile Anodized Titanium Picatinny Top Spine (sleek gunmetal replacing chunky gold blocks!)
        setMaterial(0.22f, 0.25f, 0.30f, 1f, 0.90f, 0.20f, 0f, textures.carbon, 0f)
        drawPart(meshes.beveledBox, 0f, 0.058f, -0.14f, 0.022f, 0.006f, 0.34f)
        for (i in 0 until 9) {
            val zr = 0.04f - i * 0.038f
            drawPart(meshes.beveledBox, 0f, 0.062f, zr, 0.025f, 0.0045f, 0.014f)
        }

        // Hairline Brushed Champagne-Bronze Side Trim Rails & Animated Blowback Bolt / Charging Handle
        val boltKick = (sim.weaponRecoil * 0.048f).coerceIn(0f, 0.055f)
        setMaterial(0.95f, 0.85f, 0.64f, 1f, 0.96f, 0.14f, 0f, textures.champagne, 0f)
        drawPart(meshes.beveledBox, -0.033f, 0.014f, -0.14f, 0.005f, 0.007f, 0.24f)
        drawPart(meshes.beveledBox, 0.033f, 0.014f, -0.14f, 0.005f, 0.007f, 0.24f)
        // Animated brass ejection bolt plate & left-side charging handle knob sliding rearward on recoil!
        drawPart(meshes.beveledBox, 0.033f, 0.034f, -0.055f + boltKick, 0.006f, 0.020f, 0.054f)
        drawPart(meshes.octaBarrel, -0.043f, 0.042f, -0.11f + boltKick, 0.011f, 0.030f, 0.011f, rz = 90f)

        // Diegetic Live Multi-Segment Glowing Ammo Counter on Rear Receiver Face
        val ammoFrac = (sim.ammoInMag.toFloat() / sim.magCapacity.coerceAtLeast(1)).coerceIn(0f, 1f)
        val (ar, ag, ab) = when {
            ammoFrac > 0.45f -> floatArrayOf(0.16f, 0.96f, 1.0f)
            ammoFrac > 0.20f -> floatArrayOf(1.0f, 0.74f, 0.18f)
            else -> floatArrayOf(1.0f, 0.16f, 0.22f)
        }
        setMaterial(0.05f, 0.07f, 0.09f, 1f, 0.25f, 0.28f, 0f, null, 0f)
        drawPart(meshes.beveledBox, 0f, 0.046f, 0.093f, 0.046f, 0.016f, 0.006f)
        setMaterial(ar, ag, ab, 1f, 0f, 0.1f, 1.55f, null, 0f)
        drawPart(meshes.beveledBox, 0f, 0.046f, 0.097f, 0.040f * ammoFrac.coerceAtLeast(0.08f), 0.009f, 0.004f)

        // Precision Open-Frame Holographic Reflex Sight (true hollowFrame mesh aligned in ADS!)
        setMaterial(0.14f, 0.17f, 0.21f, 1f, 0.88f, 0.20f, 0f, null, 0f)
        drawPart(meshes.beveledBox, 0f, 0.068f, -0.03f, 0.046f, 0.011f, 0.072f)
        drawPart(meshes.hollowFrame, 0f, 0.097f, -0.03f, 0.056f, 0.050f, 0.046f)
        // Precision champagne-bronze optic adjustment turrets
        setMaterial(0.95f, 0.85f, 0.64f, 1f, 0.95f, 0.14f, 0f, textures.champagne, 0f)
        drawPart(meshes.cylinder, 0.031f, 0.073f, -0.03f, 0.011f, 0.011f, 0.011f, rz = 90f)
        drawPart(meshes.cylinder, 0.0f, 0.123f, -0.03f, 0.009f, 0.006f, 0.009f)

        // Anti-Reflective Sapphire Optic Glass + Parallax Target-Lock Holographic Reticle
        val holoParallaxX = (-swayYawLag * 0.0008f).coerceIn(-0.0055f, 0.0055f)
        val holoParallaxY = (swayPitchLag * 0.0008f).coerceIn(-0.0045f, 0.0045f)
        val locked = sim.targetLockedOnDrone
        val (hr, hg, hb) = if (locked) floatArrayOf(1.0f, 0.86f, 0.30f) else floatArrayOf(0.18f, 0.98f, 1.0f)

        GLES30.glDepthMask(false)
        setMaterial(0.24f, 0.86f, 1.0f, 0.16f, 0.12f, 0.05f, 0.28f, null, 0f)
        drawPart(meshes.cube, 0f, 0.097f, -0.03f, 0.044f, 0.038f, 0.002f)

        // Parallax-projected reticle ring, center dot & subtle directional micro-ticks
        setMaterial(hr, hg, hb, 0.96f, 0f, 0.08f, if (locked) 1.85f else 1.60f, null, 0f)
        val rxPos = holoParallaxX
        val ryPos = 0.097f + holoParallaxY
        val rzPos = -0.038f
        val ringScale = if (locked) 0.0165f else 0.0195f
        drawPart(meshes.torusRing, rxPos, ryPos, rzPos, ringScale, ringScale, 0.006f, rx = 90f)
        drawPart(meshes.sphere, rxPos, ryPos, rzPos, 0.0042f, 0.0042f, 0.0042f)
        drawPart(meshes.cube, rxPos - ringScale * 1.15f, ryPos, rzPos, 0.006f, 0.0018f, 0.0018f)
        drawPart(meshes.cube, rxPos + ringScale * 1.15f, ryPos, rzPos, 0.006f, 0.0018f, 0.0018f)
        drawPart(meshes.cube, rxPos, ryPos + ringScale * 1.15f, rzPos, 0.0018f, 0.006f, 0.0018f)
        drawPart(meshes.cube, rxPos, ryPos - ringScale * 1.15f, rzPos, 0.0018f, 0.006f, 0.0018f)
        GLES30.glDepthMask(true)

        // Dynamic Muzzle Effect: Expanding Pressurized Gas Cavitation Bubble underwater, or Starburst Flame in air!
        if (sim.muzzleFlashTimer > 0f) {
            if (sim.isWeaponSubmerged) {
                val expand = (1f - (sim.muzzleFlashTimer / 0.14f).coerceIn(0f, 1f))
                val r = 0.055f + expand * 0.125f
                GLES30.glDepthMask(false)
                setMaterial(0.76f, 0.96f, 1.0f, (0.72f - expand * 0.55f).coerceAtLeast(0.08f), 0.1f, 0.06f, 1.45f, null, 0f)
                drawPart(meshes.sphere, 0f, 0.030f, -0.55f - expand * 0.06f, r, r, r * 1.35f)
                setMaterial(0.45f, 0.94f, 1.0f, (0.65f - expand * 0.55f).coerceAtLeast(0.05f), 0f, 0.1f, 1.6f, null, 0f)
                drawPart(meshes.torusRing, 0f, 0.030f, -0.54f - expand * 0.08f, r * 1.3f, r * 1.3f, r * 0.6f, rx = 90f)
                GLES30.glDepthMask(true)
            } else {
                setMaterial(1.0f, 0.92f, 0.58f, 0.95f, 0f, 0.1f, 2.0f, null, 0f)
                drawPart(meshes.sphere, 0f, 0.030f, -0.545f, 0.085f, 0.085f, 0.18f)
                drawPart(meshes.taperedPlate, 0f, 0.030f, -0.535f, 0.18f, 0.026f, 0.026f, rz = sim.worldTime * 420f)
                drawPart(meshes.taperedPlate, 0f, 0.030f, -0.535f, 0.026f, 0.18f, 0.026f, rz = sim.worldTime * 420f)
            }
        }

        // Restore world-pass defaults
        GLES30.glUniform1f(opWetSheen, 0f)
    }
}
