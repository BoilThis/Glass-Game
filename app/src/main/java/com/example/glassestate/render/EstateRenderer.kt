package com.example.glassestate.render

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.glassestate.engine.GameSimulation
import com.example.glassestate.engine.WaterFluidGrid
import com.example.glassestate.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 6-Pass Photorealistic Luxury OpenGL ES 3.0 Renderer for Glass Estate:
 * Pass 0: Real-Time PCF Soft Shadow Map (1024x1024 Ultra / 512x512 Balanced)
 * Pass 1: Live Planar Mirror Reflection FBO across the Calacatta Marble floor (y = 0)
 * Pass 2: 360° Sunlit Underwater Ocean Dome + Linear Cook-Torrance PBR Architecture, Props & Sentinels
 * Copy:   Snapshot rendered opaque scene into SceneRefractionTexture
 * Pass 3: True 100% Optical Refractive Glass, Prismatic Shards & Multi-Octave Crystal Water
 * Pass 4: 45-Part Precision First-Person Breacher Carbine & Articulated Tactical Gloves
 * Pass 5: HDR Bloom + ACES Filmic Tone Mapping + sRGB Gamma 2.2 Composite
 */
class EstateRenderer(
    private val context: Context,
    private val sim: GameSimulation
) : GLSurfaceView.Renderer {

    private var shadowProgram = 0
    private var skyProgram = 0
    private var opaqueProgram = 0
    private var glassProgram = 0
    private var waterProgram = 0
    private var breachFlowProgram = 0
    private var oceanCanopyProgram = 0
    private var volumetricProgram = 0
    private var marineSnowProgram = 0
    private var ssaoProgram = 0
    private var ssaoBlurProgram = 0
    private var brightProgram = 0
    private var blurProgram = 0
    private var compositeProgram = 0

    private var marineSnowVao = 0
    private var marineSnowVbo = 0
    private val marineSnowMaxCount = 360

    private lateinit var meshes: MeshLibrary
    private lateinit var textures: ProceduralTextures
    private lateinit var entityRenderer: EntityModelRenderer
    private val postProcess = PostProcessPipeline()

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val reflViewMatrix = FloatArray(16)
    private val reflVpMatrix = FloatArray(16)
    private val lightProjMatrix = FloatArray(16)
    private val lightViewMatrix = FloatArray(16)
    private val lightVpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val invMatrix = FloatArray(16)
    private val normalMat3 = FloatArray(9)

    private var viewportWidth = 1280
    private var viewportHeight = 720
    private var lastFrameNanos = 0L

    // Shadow pass uniform
    private var shLightMvp = 0

    // Skybox dome uniforms
    private var skyMvp = 0; private var skyModel = 0; private var skyCausticTex = 0
    private var skyTime = 0; private var skyClipY = 0; private var skyOutSrgb = 0

    // Opaque PBR uniforms
    private var opMvp = 0; private var opModel = 0; private var opNormalMat = 0
    private var opLightSpace = 0; private var opCam = 0
    private var opColor = 0; private var opMetal = 0; private var opRough = 0
    private var opEmissive = 0; private var opUseTex = 0; private var opWorldTexScale = 0
    private var opWaterY = 0; private var opTime = 0
    private var opAnimMode = 0; private var opAnimPhase = 0; private var opBreachPull = 0
    private var opZoneMin = 0; private var opZoneMax = 0
    private var opLightCount = 0; private var opLightPos = 0; private var opLightCol = 0
    private var opClipY = 0; private var opHasShadow = 0; private var opShadowTexel = 0
    private var opIsReflFloor = 0; private var opHasPlanarRefl = 0; private var opOutSrgb = 0
    private var opUltraQuality = 0; private var opSssParams = 0; private var opWetSheen = 0
    private var opAlbedoMap = 0; private var opNormalMap = 0; private var opEnvMap = 0
    private var opShadowMap = 0; private var opPlanarReflTex = 0; private var opCausticTex = 0

    // Refractive Glass uniforms
    private var glMvp = 0; private var glModel = 0; private var glNormalMat = 0; private var glCam = 0
    private var glTint = 0; private var glBaseAlpha = 0; private var glDamage = 0
    private var glStabilized = 0; private var glOuter = 0; private var glIsHexCell = 0; private var glWaterY = 0
    private var glTime = 0; private var glFlash = 0; private var glCrackCount = 0
    private var glCracks = 0; private var glSceneTex = 0; private var glEnvMap = 0
    private var glCausticTex = 0; private var glHasSceneTex = 0; private var glOutSrgb = 0
    private var glUltraQuality = 0

    // Real-Flow Shallow-Water uniforms
    private var waMvp = 0; private var waModel = 0; private var waTime = 0
    private var waTurb = 0; private var waCam = 0; private var waBreach = 0
    private var waFloorY = 0; private var waMaxFluidDepth = 0
    private var waRippleCount = 0; private var waRipples = 0
    private var waFluidMap = 0; private var waFoamBedMap = 0; private var waSceneTex = 0; private var waEnvMap = 0
    private var waWaterNormalMap = 0; private var waCausticTex = 0; private var waPlanarReflTex = 0
    private var waHasSceneTex = 0; private var waHasPlanarRefl = 0; private var waOutSrgb = 0

    // 3D Torricelli Breach Waterfall, Plunge Collar, Floor Geyser, Doorway Surge & Hex Core uniforms
    private var bfMvp = 0; private var bfModel = 0; private var bfNormalMat = 0
    private var bfCam = 0; private var bfTime = 0; private var bfFlowSpeed = 0
    private var bfSubmergedFrac = 0; private var bfFlowMode = 0; private var bfHasSceneTex = 0; private var bfOutSrgb = 0
    private var bfArcParams = 0; private var bfMergeVec = 0
    private var bfWaterNormalMap = 0; private var bfCausticTex = 0; private var bfEnvMap = 0; private var bfSceneTex = 0

    // Overhead 3D Ocean Surface Canopy (Snell's Window) uniforms
    private var ocMvp = 0; private var ocModel = 0; private var ocCam = 0
    private var ocTime = 0; private var ocOutSrgb = 0
    private var ocWaterNormalMap = 0; private var ocCausticTex = 0

    // Volumetric Beam uniforms
    private var volMvp = 0; private var volModel = 0; private var volNormalMat = 0
    private var volCam = 0; private var volColor = 0
    private var volTime = 0; private var volUseCaustics = 0; private var volCausticTex = 0

    // 3D Drifting Sunlit Marine Snow uniforms
    private var msVp = 0; private var msCam = 0; private var msTime = 0; private var msViewH = 0

    // Post-Process (Depth SSAO + Dual-Scale Bloom + FXAA 3.11 + Tropical ACES) uniforms
    private var ssaoDepthLoc = 0; private var ssaoInvResLoc = 0
    private var ssaoNearLoc = 0; private var ssaoFarLoc = 0; private var ssaoUltraLoc = 0
    private var sbSsaoLoc = 0; private var sbDepthLoc = 0; private var sbStepLoc = 0
    private var brSceneLoc = 0; private var brThreshLoc = 0
    private var blInputLoc = 0; private var blStepLoc = 0
    private var cpSceneLoc = 0; private var cpBloomLoc = 0; private var cpBloomWideLoc = 0
    private var cpSsaoLoc = 0; private var cpInvResLoc = 0; private var cpBloomStrLoc = 0
    private var cpHasWideBloomLoc = 0; private var cpSsaoStrLoc = 0
    private var cpSubLoc = 0; private var cpTimeLoc = 0

    private val lightPosBuf = FloatArray(24)
    private val lightColBuf = FloatArray(24)
    private val rippleBuf = FloatArray(48) // 12 ripples * vec4
    private val fluidTexIds = HashMap<Int, Int>()
    private val fluidAuxTexIds = HashMap<Int, Int>()
    private var fluidUploadBuf: ByteBuffer = ByteBuffer.allocateDirect(4096 * 4)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        shadowProgram = compileProgram("shadow", ShaderSources.SHADOW_VERTEX, ShaderSources.SHADOW_FRAGMENT)
        skyProgram = compileProgram("sky", ShaderSources.SKY_VERTEX, ShaderSources.SKY_FRAGMENT)
        opaqueProgram = compileProgram("opaque", ShaderSources.OPAQUE_VERTEX, ShaderSources.OPAQUE_FRAGMENT)
        glassProgram = compileProgram("glass", ShaderSources.GLASS_VERTEX, ShaderSources.GLASS_FRAGMENT)
        waterProgram = compileProgram("water", ShaderSources.WATER_VERTEX, ShaderSources.WATER_FRAGMENT)
        breachFlowProgram = compileProgram("breachFlow", ShaderSources.BREACH_FLOW_VERTEX, ShaderSources.BREACH_FLOW_FRAGMENT)
        oceanCanopyProgram = compileProgram("oceanCanopy", ShaderSources.OCEAN_CANOPY_VERTEX, ShaderSources.OCEAN_CANOPY_FRAGMENT)
        volumetricProgram = compileProgram("volumetric", ShaderSources.VOLUMETRIC_VERTEX, ShaderSources.VOLUMETRIC_FRAGMENT)
        marineSnowProgram = compileProgram("marineSnow", ShaderSources.MARINE_SNOW_VERTEX, ShaderSources.MARINE_SNOW_FRAGMENT)
        ssaoProgram = compileProgram("ssao", ShaderSources.POST_VERTEX, ShaderSources.POST_SSAO_FRAGMENT)
        ssaoBlurProgram = compileProgram("ssaoBlur", ShaderSources.POST_VERTEX, ShaderSources.POST_SSAO_BLUR_FRAGMENT)
        brightProgram = compileProgram("bright", ShaderSources.POST_VERTEX, ShaderSources.POST_BRIGHT_PASS_FRAGMENT)
        blurProgram = compileProgram("blur", ShaderSources.POST_VERTEX, ShaderSources.POST_BLUR_FRAGMENT)
        compositeProgram = compileProgram("composite", ShaderSources.POST_VERTEX, ShaderSources.POST_COMPOSITE_FRAGMENT)

        cacheUniforms()
        initMarineSnowBuffer()
        meshes = MeshLibrary()
        textures = ProceduralTextures(context)
        entityRenderer = EntityModelRenderer(meshes, textures)
        fluidTexIds.clear()
        fluidAuxTexIds.clear()
        lastFrameNanos = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        val shSize = if (sim.settings.graphicsQuality == GraphicsQuality.ULTRA_RICH) 1024 else 512
        postProcess.resize(viewportWidth, viewportHeight, shSize)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNanos) * 1e-9f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = now

        sim.step(dt)

        val isUltra = sim.settings.graphicsQuality == GraphicsQuality.ULTRA_RICH
        val targetShadowSize = if (isUltra) 1024 else 512
        if (postProcess.shadowSize != targetShadowSize) {
            postProcess.resize(viewportWidth, viewportHeight, targetShadowSize)
        }

        val eye = sim.getEyePosition()
        val look = sim.getLookDirection()
        val currentZone = sim.findZoneAt(eye)
        val localWaterY = sim.waterHeightAt(eye.x, eye.y, eye.z, currentZone)
        val submerged = localWaterY > eye.y - 0.04f

        val aspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        val baseFov = sim.settings.fovDegrees.coerceIn(58f, 92f)
        val fov = (baseFov - sim.adsBlend * 18f + sim.dashFovKick).coerceIn(48f, 104f)
        Matrix.perspectiveM(projMatrix, 0, fov, aspect, 0.08f, 145f)
        Matrix.setLookAtM(
            viewMatrix, 0,
            eye.x, eye.y, eye.z,
            eye.x + look.x, eye.y + look.y, eye.z + look.z,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // =========================================================================
        // PASS 0: REAL-TIME PCF SHADOW MAP DEPTH PASS
        // =========================================================================
        buildShadowMatrix(eye)
        if (postProcess.shadowReady) {
            renderShadowPass(eye)
        }

        // =========================================================================
        // PASS 1: DYNAMIC LIVE PLANAR REFLECTION PASS (Mirrors active floodwater OR marble floor!)
        // =========================================================================
        val upperY = currentZone.upperFloorY
        val upperGrid = sim.upperFluidGrids[currentZone.zoneId]
        val onUpperDeck = upperY != null && eye.y >= upperY - 0.15f
        val activeFloodWater = if (onUpperDeck) {
            upperGrid?.hasWater == true
        } else {
            currentZone.waterLevel > currentZone.floorY + 0.04f
        }
        val reflPlaneY = if (onUpperDeck && upperY != null) {
            if (activeFloodWater && upperGrid != null) {
                upperGrid.waterHeightAt(eye.x, eye.z).coerceAtLeast(upperY + 0.04f)
            } else {
                upperY
            }
        } else {
            if (activeFloodWater) currentZone.waterLevel else 0.0f
        }
        val usePlanarRefl = isUltra && postProcess.reflReady && !submerged && eye.y > reflPlaneY + 0.10f
        if (usePlanarRefl) {
            renderPlanarReflectionPass(eye, look, currentZone, reflPlaneY)
        }

        // =========================================================================
        // PASS 2: MAIN OPAQUE LINEAR PBR + 360° OCEAN DOME + SNELL'S WINDOW CANOPY
        // =========================================================================
        val outputSrgbDirect = !postProcess.ready
        if (postProcess.ready) {
            postProcess.bindSceneTarget()
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
        }

        GLES30.glClearColor(0.02f, 0.16f, 0.22f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // Render 360° pure procedural sunlit underwater ocean depth dome + living overhead Snell's Window canopy!
        renderOceanSkyDome(eye, vpMatrix, clipPlaneY = -100f, outputSrgb = outputSrgbDirect)
        renderOceanCanopy(eye, vpMatrix, outputSrgb = outputSrgbDirect)

        // Main opaque linear PBR world
        bindOpaqueCommon(
            eye = eye, look = look, zone = currentZone,
            maxLights = if (isUltra) 8 else 4,
            clipPlaneY = -100f,
            enableShadows = postProcess.shadowReady,
            enablePlanarRefl = usePlanarRefl && !activeFloodWater,
            outputSrgb = outputSrgbDirect,
            isUltra = isUltra
        )
        renderArchitecture(eye, vpMatrix, allowFloorReflections = usePlanarRefl && !activeFloodWater, skipFloors = false)
        renderContinuousSeabed(vpMatrix)
        renderSculptedProps(eye, vpMatrix)
        renderBuoyantProps(eye, vpMatrix)
        renderMarineLife(eye, vpMatrix)
        renderWatertightBulkheads(eye, vpMatrix)
        renderBilgePumps(eye, vpMatrix)
        renderInteractables(eye, vpMatrix)
        GLES30.glUniform1f(opIsReflFloor, 0f)
        entityRenderer.renderDrones(sim, vpMatrix, opMvp, opModel, opNormalMat, ::setOpaqueMaterial)
        renderEffects(vpMatrix)
        renderExteriorOceanBubbles(eye, vpMatrix, submerged)

        // Volumetric Drone Optical Scanning Cones, Caustic Ocean Sun Shafts & 3D Drifting Marine Snow
        entityRenderer.renderDroneScanCones(
            sim, vpMatrix, volumetricProgram, volMvp, volModel, volNormalMat, volCam, volColor, volUseCaustics,
            eye.x, eye.y, eye.z
        )
        renderOceanLightShafts(eye, vpMatrix)
        renderMarineSnow(eye, vpMatrix, isUltra)

        // Render horizontal glass floors BEFORE refraction snapshot so rolling floor water
        // physically refracts and distorts the glass floor panels & titanium frames underneath!
        GLES30.glDepthMask(false)
        renderGlassPanels(eye, currentZone.waterLevel, outputSrgbDirect, floorsOnly = true, isUltra = isUltra)
        GLES30.glDepthMask(true)

        // =========================================================================
        // SNAPSHOT: Copy rendered opaque scene + ocean dome + marine snow + glass floors into SceneRefractionTex
        // =========================================================================
        if (postProcess.ready) {
            postProcess.snapshotRefraction()
        }

        // =========================================================================
        // PASS 3: REAL-FLOW FLOOR WATER, EXTERIOR SUCTION FUNNELS, OPTICAL GLASS, TORRENTS & SHARDS
        // =========================================================================
        GLES30.glDepthMask(false)
        renderWaterVolumes(eye, usePlanarRefl, outputSrgbDirect)
        renderExteriorSuctionFunnels(eye, outputSrgbDirect)
        renderGlassPanels(eye, currentZone.waterLevel, outputSrgbDirect, floorsOnly = false, isUltra = isUltra)
        renderBreachWaterfalls(eye, outputSrgbDirect)
        renderShards(eye, currentZone.waterLevel, outputSrgbDirect, isUltra = isUltra)
        GLES30.glDepthMask(true)

        // =========================================================================
        // PASS 3B: DEPTH-BASED SCREEN-SPACE AMBIENT OCCLUSION (SSAO + Bilateral Blur)
        // Executed BEFORE Pass 4 clears the depth buffer for the first-person weapon!
        // =========================================================================
        if (postProcess.ready) {
            postProcess.executeSsaoPass(
                quad = meshes.fullscreenQuad,
                ssaoProg = ssaoProgram,
                ssaoDepthLoc = ssaoDepthLoc,
                ssaoInvResLoc = ssaoInvResLoc,
                ssaoNearLoc = ssaoNearLoc,
                ssaoFarLoc = ssaoFarLoc,
                ssaoUltraLoc = ssaoUltraLoc,
                ssaoBlurProg = ssaoBlurProgram,
                sbSsaoLoc = sbSsaoLoc,
                sbDepthLoc = sbDepthLoc,
                sbStepLoc = sbStepLoc,
                nearPlane = 0.08f,
                farPlane = 145f,
                isUltra = isUltra
            )
        }

        // =========================================================================
        // PASS 4: PRECISION FIRST-PERSON BREACHER CARBINE, HOLO OPTIC & WET SHEEN
        // =========================================================================
        if (sim.phase != GamePhase.TITLE) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, textures.envCubemapId)
            entityRenderer.renderFirstPersonWeapon(
                sim = sim,
                dt = dt,
                aspect = aspect,
                opProg = opaqueProgram,
                opMvp = opMvp,
                opModel = opModel,
                opNormalMat = opNormalMat,
                opCam = opCam,
                opWaterY = opWaterY,
                opLightCount = opLightCount,
                opLightPos = opLightPos,
                opLightCol = opLightCol,
                opHasShadow = opHasShadow,
                opHasPlanar = opHasPlanarRefl,
                opIsReflFloor = opIsReflFloor,
                opSssParams = opSssParams,
                opWetSheen = opWetSheen,
                opUltraQuality = opUltraQuality,
                isUltra = isUltra,
                setMaterial = ::setOpaqueMaterial
            )
        }

        // =========================================================================
        // PASS 5: FXAA 3.11 + SSAO + DUAL-SCALE SILKY BLOOM + TROPICAL ACES COMPOSITE
        // =========================================================================
        if (postProcess.ready) {
            postProcess.executeBloomAndComposite(
                quad = meshes.fullscreenQuad,
                brightProg = brightProgram, brightSceneLoc = brSceneLoc, brightThreshLoc = brThreshLoc,
                blurProg = blurProgram, blurInputLoc = blInputLoc, blurStepLoc = blStepLoc,
                compProg = compositeProgram,
                compSceneLoc = cpSceneLoc,
                compBloomLoc = cpBloomLoc,
                compBloomWideLoc = cpBloomWideLoc,
                compSsaoLoc = cpSsaoLoc,
                compInvResLoc = cpInvResLoc,
                compBloomStrengthLoc = cpBloomStrLoc,
                compHasWideBloomLoc = cpHasWideBloomLoc,
                compSsaoStrengthLoc = cpSsaoStrLoc,
                compSubmergedLoc = cpSubLoc,
                compTimeLoc = cpTimeLoc,
                isUltra = isUltra,
                submerged = submerged,
                time = sim.worldTime
            )
        }
    }

    private fun buildShadowMatrix(eye: Vec3) {
        // Snap shadow focus to 0.5m grid to eliminate shimmering as camera moves
        val fx = kotlin.math.floor(eye.x * 2f) * 0.5f
        val fz = kotlin.math.floor((eye.z - 6f) * 2f) * 0.5f
        val lx = fx + 14.5f
        val ly = 29.0f
        val lz = fz + 11.8f
        Matrix.orthoM(lightProjMatrix, 0, -24f, 24f, -24f, 24f, 4f, 68f)
        Matrix.setLookAtM(lightViewMatrix, 0, lx, ly, lz, fx, 1.5f, fz, 0f, 1f, 0f)
        Matrix.multiplyMM(lightVpMatrix, 0, lightProjMatrix, 0, lightViewMatrix, 0)
    }

    private fun renderShadowPass(eye: Vec3) {
        postProcess.bindShadowTarget()
        GLES30.glUseProgram(shadowProgram)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(2.2f, 4.0f)

        // Cast shadows from columns, mullions, desks, sofas, arch ribs, planters & walls (skip ceilings so light enters!)
        for (b in sim.boxes) {
            if (!b.solid && b.material != PropMaterial.MATTE_OBSIDIAN) continue
            if (b.bounds.minY >= 3.4f && b.bounds.sizeX > 5f && b.bounds.sizeZ > 5f) continue // Skip main roof slabs
            if (b.bounds.maxY <= 0.05f) continue // Skip floor slabs
            if (abs(b.bounds.centerZ - eye.z) > 36f) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.bounds.centerX, b.bounds.centerY, b.bounds.centerZ)
            Matrix.scaleM(modelMatrix, 0, b.bounds.sizeX, b.bounds.sizeY, b.bounds.sizeZ)
            Matrix.multiplyMM(mvpMatrix, 0, lightVpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(shLightMvp, 1, false, mvpMatrix, 0)
            meshes.cube.draw()
        }

        for (p in sim.sculptedProps) {
            if (p.shape == PropShape.OCEAN_SHAFT ||
                p.shape == PropShape.REEF_ROCK ||
                p.shape == PropShape.REEF_ARCH ||
                p.shape == PropShape.BASALT_CLUSTER ||
                p.shape == PropShape.BOULDER_CLUSTER ||
                p.shape == PropShape.SEABED_MOUND ||
                p.shape == PropShape.KELP_CLUSTER ||
                p.shape == PropShape.SEAGRASS_TUFT ||
                p.shape == PropShape.SEA_FERN ||
                p.shape == PropShape.CORAL_STAGHORN ||
                p.shape == PropShape.CORAL_BRAIN ||
                p.shape == PropShape.CORAL_FAN ||
                p.shape == PropShape.CORAL_TABLE ||
                p.shape == PropShape.TUBE_SPONGE ||
                p.shape == PropShape.ANEMONE_CLUSTER ||
                p.shape == PropShape.HEX_HUB_NODE
            ) continue
            if (abs(p.pos.z - eye.z) > 36f) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.pos.x, p.pos.y, p.pos.z)
            val ry = p.rotYDeg + p.spinSpeed * sim.worldTime
            if (ry != 0f) Matrix.rotateM(modelMatrix, 0, ry, 0f, 1f, 0f)
            if (p.rotXDeg != 0f) Matrix.rotateM(modelMatrix, 0, p.rotXDeg, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, p.scale.x, p.scale.y, p.scale.z)
            Matrix.multiplyMM(mvpMatrix, 0, lightVpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(shLightMvp, 1, false, mvpMatrix, 0)
            shapeToMesh(p.shape).draw()
        }

        for (bp in sim.buoyantProps) {
            if (bp.radius < 0.34f || abs(bp.pos.z - eye.z) > 34f) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bp.pos.x, bp.pos.y, bp.pos.z)
            if (bp.rotYDeg != 0f) Matrix.rotateM(modelMatrix, 0, bp.rotYDeg, 0f, 1f, 0f)
            if (bp.rotXDeg != 0f) Matrix.rotateM(modelMatrix, 0, bp.rotXDeg, 1f, 0f, 0f)
            if (bp.rotZDeg != 0f) Matrix.rotateM(modelMatrix, 0, bp.rotZDeg, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, bp.scale.x, bp.scale.y, bp.scale.z)
            Matrix.multiplyMM(mvpMatrix, 0, lightVpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(shLightMvp, 1, false, mvpMatrix, 0)
            (bp.shape?.let { shapeToMesh(it) } ?: meshes.beveledBox).draw()
        }

        entityRenderer.renderDronesShadowPass(sim, lightVpMatrix, shLightMvp)

        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glEnable(GLES30.GL_BLEND)
    }

    private fun renderPlanarReflectionPass(eye: Vec3, look: Vec3, zone: WaterZone, reflPlaneY: Float) {
        postProcess.bindPlanarReflectionTarget()

        // Exact reflection camera mirrored across y = reflPlaneY (live water level or marble floor):
        // maps reflected point (screenX, screenY) cleanly to (screenX, 1 - screenY)!
        val reflEye = Vec3(eye.x, 2f * reflPlaneY - eye.y, eye.z)
        val reflLook = Vec3(look.x, -look.y, look.z)
        Matrix.setLookAtM(
            reflViewMatrix, 0,
            reflEye.x, reflEye.y, reflEye.z,
            reflEye.x + reflLook.x, reflEye.y + reflLook.y, reflEye.z + reflLook.z,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(reflVpMatrix, 0, projMatrix, 0, reflViewMatrix, 0)

        renderOceanSkyDome(reflEye, reflVpMatrix, clipPlaneY = -100f, outputSrgb = true)
        renderOceanCanopy(reflEye, reflVpMatrix, outputSrgb = true)

        bindOpaqueCommon(
            eye = reflEye, look = reflLook, zone = zone,
            maxLights = 4,
            clipPlaneY = reflPlaneY + 0.02f,
            enableShadows = postProcess.shadowReady,
            enablePlanarRefl = false,
            outputSrgb = true,
            isUltra = false
        )
        renderArchitecture(eye, reflVpMatrix, allowFloorReflections = false, skipFloors = reflPlaneY < 0.05f)
        renderContinuousSeabed(reflVpMatrix)
        renderSculptedProps(eye, reflVpMatrix)
        renderBuoyantProps(eye, reflVpMatrix)
        renderMarineLife(eye, reflVpMatrix)
        renderWatertightBulkheads(eye, reflVpMatrix)
        renderBilgePumps(eye, reflVpMatrix)
        renderInteractables(eye, reflVpMatrix)
        entityRenderer.renderDrones(sim, reflVpMatrix, opMvp, opModel, opNormalMat, ::setOpaqueMaterial)
    }

    private fun renderOceanSkyDome(camPos: Vec3, activeVp: FloatArray, clipPlaneY: Float, outputSrgb: Boolean) {
        GLES30.glUseProgram(skyProgram)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_BLEND)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.causticFoamTexId)
        GLES30.glUniform1i(skyCausticTex, 0)
        GLES30.glUniform1f(skyTime, sim.worldTime)
        GLES30.glUniform1f(skyClipY, clipPlaneY)
        GLES30.glUniform1f(skyOutSrgb, if (outputSrgb) 1f else 0f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camPos.x, camPos.y, camPos.z)
        Matrix.scaleM(modelMatrix, 0, 120f, 120f, 120f)
        Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(skyMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(skyModel, 1, false, modelMatrix, 0)
        meshes.skyDome.draw()

        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_BLEND)
    }

    /** Renders the undulating sunlit overhead 3D ocean surface canopy (y = +14.5m) with Snell's Window! */
    private fun renderOceanCanopy(camPos: Vec3, activeVp: FloatArray, outputSrgb: Boolean) {
        GLES30.glUseProgram(oceanCanopyProgram)
        GLES30.glDepthMask(false)
        GLES30.glEnable(GLES30.GL_BLEND)

        GLES30.glUniform3f(ocCam, camPos.x, camPos.y, camPos.z)
        GLES30.glUniform1f(ocTime, sim.worldTime)
        GLES30.glUniform1f(ocOutSrgb, if (outputSrgb) 1f else 0f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.waterNormalId)
        GLES30.glUniform1i(ocWaterNormalMap, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.causticFoamTexId)
        GLES30.glUniform1i(ocCausticTex, 1)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camPos.x, 14.5f, camPos.z)
        Matrix.scaleM(modelMatrix, 0, 185f, 1f, 185f)
        Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(ocMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(ocModel, 1, false, modelMatrix, 0)
        meshes.oceanCanopy.draw()

        GLES30.glDepthMask(true)
    }

    private fun bindOpaqueCommon(
        eye: Vec3, look: Vec3, zone: WaterZone,
        maxLights: Int, clipPlaneY: Float,
        enableShadows: Boolean, enablePlanarRefl: Boolean, outputSrgb: Boolean,
        isUltra: Boolean
    ) {
        GLES30.glUseProgram(opaqueProgram)
        GLES30.glDepthMask(true)
        GLES30.glUniform3f(opCam, eye.x, eye.y, eye.z)
        GLES30.glUniform1f(opWaterY, zone.waterLevel)
        GLES30.glUniform1f(opTime, sim.worldTime)
        GLES30.glUniform1f(opAnimMode, 0f)
        GLES30.glUniform1f(opAnimPhase, 0f)
        val breach = sim.nearestActiveOuterBreach
        if (breach != null) {
            GLES30.glUniform4f(opBreachPull, breach.x, breach.y, breach.z, 1.0f)
        } else {
            GLES30.glUniform4f(opBreachPull, 0f, 0f, 0f, 0f)
        }
        GLES30.glUniform3f(opZoneMin, zone.bounds.minX, zone.bounds.minY, zone.bounds.minZ)
        GLES30.glUniform3f(opZoneMax, zone.bounds.maxX, zone.bounds.maxY, zone.bounds.maxZ)
        GLES30.glUniform1f(opClipY, clipPlaneY)
        GLES30.glUniform1f(opHasShadow, if (enableShadows) 1f else 0f)
        GLES30.glUniform1f(opShadowTexel, 1f / postProcess.shadowSize.toFloat())
        GLES30.glUniform1f(opHasPlanarRefl, if (enablePlanarRefl) 1f else 0f)
        GLES30.glUniform1f(opOutSrgb, if (outputSrgb) 1f else 0f)
        GLES30.glUniform1f(opUltraQuality, if (isUltra) 1f else 0f)
        GLES30.glUniform4f(opSssParams, 0f, 0f, 0f, 0f)
        GLES30.glUniform1f(opWetSheen, 0f)
        GLES30.glUniformMatrix4fv(opLightSpace, 1, false, lightVpMatrix, 0)

        GLES30.glUniform1i(opAlbedoMap, 0)
        GLES30.glUniform1i(opNormalMap, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, textures.envCubemapId)
        GLES30.glUniform1i(opEnvMap, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, postProcess.shadowDepthTex)
        GLES30.glUniform1i(opShadowMap, 3)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (enablePlanarRefl) postProcess.reflColorTex else 0)
        GLES30.glUniform1i(opPlanarReflTex, 4)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE5)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.causticFoamTexId)
        GLES30.glUniform1i(opCausticTex, 5)

        uploadActiveLights(eye, look, maxLights)
    }

    private fun uploadActiveLights(eye: Vec3, look: Vec3, maxLights: Int) {
        val sorted = sim.pointLights.sortedBy { (pos, _) -> (pos - eye).lengthSq() }
        var count = 0
        if (sim.muzzleFlashTimer > 0f && count < maxLights) {
            val mp = eye + look * 0.7f
            lightPosBuf[0] = mp.x; lightPosBuf[1] = mp.y; lightPosBuf[2] = mp.z
            if (sim.isWeaponSubmerged) {
                // Cool turquoise-white underwater cavitation gas bubble flash instead of orange fire!
                lightColBuf[0] = 0.85f; lightColBuf[1] = 2.35f; lightColBuf[2] = 2.65f
            } else {
                lightColBuf[0] = 3.2f; lightColBuf[1] = 2.4f; lightColBuf[2] = 1.2f
            }
            count++
        }
        val hasActiveBreach = sim.zones.any { it.activeBreaches > 0 }
        val pulse = if (hasActiveBreach) sim.audio.currentTensionPulse.coerceIn(0f, 1f) else 0f
        for ((pos, col) in sorted) {
            if (count >= maxLights) break
            lightPosBuf[count * 3] = pos.x
            lightPosBuf[count * 3 + 1] = pos.y
            lightPosBuf[count * 3 + 2] = pos.z
            if (pulse > 0.01f) {
                // Subtle warm-amber harmonic emergency swell synced to the adaptive score beat
                lightColBuf[count * 3] = col.x * (1f + pulse * 0.34f) + pulse * 0.14f
                lightColBuf[count * 3 + 1] = col.y * (1f - pulse * 0.10f) + pulse * 0.04f
                lightColBuf[count * 3 + 2] = col.z * (1f - pulse * 0.24f)
            } else {
                lightColBuf[count * 3] = col.x
                lightColBuf[count * 3 + 1] = col.y
                lightColBuf[count * 3 + 2] = col.z
            }
            count++
        }
        GLES30.glUniform1i(opLightCount, count)
        GLES30.glUniform3fv(opLightPos, count, lightPosBuf, 0)
        GLES30.glUniform3fv(opLightCol, count, lightColBuf, 0)
    }

    private fun renderArchitecture(eye: Vec3, activeVp: FloatArray, allowFloorReflections: Boolean, skipFloors: Boolean) {
        for (b in sim.boxes) {
            if (abs(b.bounds.centerZ - eye.z) > 54f) continue
            val isMainFloor = b.material == PropMaterial.POLISHED_MARBLE && abs(b.bounds.maxY) < 0.08f
            if (skipFloors && isMainFloor) continue

            val m = materialStyle(b.material)
            setOpaqueMaterial(m.r, m.g, m.b, 1f, m.metal, m.rough, m.emissive, m.tex, m.worldScale)
            GLES30.glUniform1f(opIsReflFloor, if (allowFloorReflections && isMainFloor) 1f else 0f)

            val useBevel = b.vaultable ||
                b.material == PropMaterial.CHAMPAGNE_METAL ||
                b.material == PropMaterial.VAULT_GOLD ||
                b.material == PropMaterial.LUXURY_FABRIC ||
                b.material == PropMaterial.LINEN_IVORY ||
                b.material == PropMaterial.STAINLESS_STEEL ||
                b.material == PropMaterial.PORCELAIN_WHITE
            drawBox(b.bounds, if (useBevel) meshes.beveledBox else meshes.cube, activeVp)
        }
        GLES30.glUniform1f(opIsReflFloor, 0f)
    }

    /** Renders the continuous 3D rolling sandy seabed terrain extending seamlessly 360° around & beneath the estate. */
    private fun renderContinuousSeabed(activeVp: FloatArray) {
        val m = materialStyle(PropMaterial.SANDY_SEABED)
        setOpaqueMaterial(m.r, m.g, m.b, 1f, m.metal, m.rough, m.emissive, m.tex, 0.14f)
        GLES30.glUniform1f(opIsReflFloor, 0f)
        GLES30.glUniform1f(opAnimMode, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, -2.55f, -92f)
        Matrix.scaleM(modelMatrix, 0, 156f, 4.4f, 286f)
        drawCurrentOpaque(meshes.seabedTerrain, activeVp)
    }

    private fun renderSculptedProps(eye: Vec3, activeVp: FloatArray) {
        GLES30.glUniform1f(opIsReflFloor, 0f)
        for (p in sim.sculptedProps) {
            if (p.shape == PropShape.OCEAN_SHAFT) continue
            val isExteriorMacro = p.shape == PropShape.REEF_ROCK ||
                p.shape == PropShape.REEF_ARCH ||
                p.shape == PropShape.BASALT_CLUSTER ||
                p.shape == PropShape.BOULDER_CLUSTER ||
                p.shape == PropShape.SEABED_MOUND ||
                p.shape == PropShape.KELP_CLUSTER
            val cullDist = if (isExteriorMacro) 82f else if (p.shape == PropShape.HEX_HUB_NODE) 42f else 56f
            if (abs(p.pos.z - eye.z) > cullDist) continue
            val m = materialStyle(p.material)
            val worldScale = when {
                p.shape == PropShape.FLUTED_COLUMN -> 0.42f
                p.shape == PropShape.REEF_ROCK ||
                    p.shape == PropShape.REEF_ARCH ||
                    p.shape == PropShape.BASALT_CLUSTER ||
                    p.shape == PropShape.BOULDER_CLUSTER ||
                    p.shape == PropShape.SEABED_MOUND -> m.worldScale.coerceAtLeast(0.18f)
                p.material == PropMaterial.GALLERY_ART -> 0f
                else -> 0f
            }
            setOpaqueMaterial(m.r, m.g, m.b, 1f, m.metal, m.rough, m.emissive, m.tex, worldScale)
            uploadOrganicSss(p.material)

            val isSwayingFlora = p.shape == PropShape.KELP_CLUSTER ||
                p.shape == PropShape.SEAGRASS_TUFT ||
                p.shape == PropShape.SEA_FERN ||
                p.shape == PropShape.ANEMONE_CLUSTER
            if (isSwayingFlora) {
                GLES30.glUniform1f(opAnimMode, 1f)
                GLES30.glUniform1f(opAnimPhase, p.pos.x * 0.71f + p.pos.z * 0.43f)
            } else {
                GLES30.glUniform1f(opAnimMode, 0f)
            }

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.pos.x, p.pos.y, p.pos.z)
            val ry = p.rotYDeg + p.spinSpeed * sim.worldTime
            if (ry != 0f) Matrix.rotateM(modelMatrix, 0, ry, 0f, 1f, 0f)
            if (p.rotXDeg != 0f) Matrix.rotateM(modelMatrix, 0, p.rotXDeg, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, p.scale.x, p.scale.y, p.scale.z)
            drawCurrentOpaque(shapeToMesh(p.shape), activeVp)
        }
        GLES30.glUniform1f(opAnimMode, 0f)
        GLES30.glUniform4f(opSssParams, 0f, 0f, 0f, 0f)
    }

    private fun uploadOrganicSss(mat: PropMaterial) {
        when (mat) {
            PropMaterial.KELP_FROND -> GLES30.glUniform4f(opSssParams, 0.24f, 0.96f, 0.44f, 0.95f)
            PropMaterial.SEAGRASS_GREEN, PropMaterial.SEA_FERN_JADE -> GLES30.glUniform4f(opSssParams, 0.28f, 0.98f, 0.58f, 0.90f)
            PropMaterial.CORAL_ORANGE, PropMaterial.SPONGE_AMBER -> GLES30.glUniform4f(opSssParams, 1.00f, 0.56f, 0.20f, 0.82f)
            PropMaterial.CORAL_ROSE, PropMaterial.SPONGE_MAGENTA -> GLES30.glUniform4f(opSssParams, 1.00f, 0.36f, 0.68f, 0.82f)
            PropMaterial.CORAL_TABLE_TEAL, PropMaterial.ANEMONE_GLOW -> GLES30.glUniform4f(opSssParams, 0.22f, 0.98f, 0.88f, 0.88f)
            PropMaterial.CORAL_BRAIN_GOLD -> GLES30.glUniform4f(opSssParams, 0.98f, 0.80f, 0.26f, 0.56f)
            PropMaterial.BOTANICAL_LEAF -> GLES30.glUniform4f(opSssParams, 0.26f, 0.80f, 0.36f, 0.68f)
            else -> GLES30.glUniform4f(opSssParams, 0f, 0f, 0f, 0f)
        }
    }

    /** Renders lightweight furniture, cushions, chairs, vases & accessories that float and drift when flooded. */
    private fun renderBuoyantProps(eye: Vec3, activeVp: FloatArray) {
        val props = sim.buoyantProps
        if (props.isEmpty()) return
        GLES30.glUniform1f(opIsReflFloor, 0f)
        GLES30.glUniform1f(opAnimMode, 0f)
        for (bp in props) {
            if (abs(bp.pos.z - eye.z) > 54f) continue
            val m = materialStyle(bp.material)
            val worldScale = if (bp.shape == null) m.worldScale else 0f
            setOpaqueMaterial(m.r, m.g, m.b, 1f, m.metal, m.rough, m.emissive, m.tex, worldScale)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bp.pos.x, bp.pos.y, bp.pos.z)
            if (bp.rotYDeg != 0f) Matrix.rotateM(modelMatrix, 0, bp.rotYDeg, 0f, 1f, 0f)
            if (bp.rotXDeg != 0f) Matrix.rotateM(modelMatrix, 0, bp.rotXDeg, 1f, 0f, 0f)
            if (bp.rotZDeg != 0f) Matrix.rotateM(modelMatrix, 0, bp.rotZDeg, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, bp.scale.x, bp.scale.y, bp.scale.z)
            val mesh = bp.shape?.let { shapeToMesh(it) } ?: meshes.beveledBox
            drawCurrentOpaque(mesh, activeVp)
        }
    }

    /** Renders exterior schools of GPU-animated tropical reef fish and gliding pelagic manta rays. */
    private fun renderMarineLife(eye: Vec3, activeVp: FloatArray) {
        val creatures = sim.marineCreatures
        if (creatures.isEmpty()) return
        GLES30.glUniform1f(opIsReflFloor, 0f)

        for (c in creatures) {
            if (abs(c.pos.z - eye.z) > 68f) continue
            when (c.species) {
                MarineSpecies.GOLDEN_TANG -> {
                    setOpaqueMaterial(0.98f, 0.78f, 0.12f, 1f, 0.22f, 0.24f, 0.18f, null, 0f)
                    GLES30.glUniform4f(opSssParams, 1.00f, 0.86f, 0.22f, 0.68f)
                    GLES30.glUniform1f(opAnimMode, 2f)
                }
                MarineSpecies.AZURE_DAMSEL -> {
                    setOpaqueMaterial(0.14f, 0.64f, 0.98f, 1f, 0.28f, 0.22f, 0.22f, null, 0f)
                    GLES30.glUniform4f(opSssParams, 0.20f, 0.80f, 1.00f, 0.68f)
                    GLES30.glUniform1f(opAnimMode, 2f)
                }
                MarineSpecies.CORAL_ANTHIAS -> {
                    setOpaqueMaterial(0.98f, 0.36f, 0.24f, 1f, 0.18f, 0.26f, 0.20f, null, 0f)
                    GLES30.glUniform4f(opSssParams, 1.00f, 0.44f, 0.28f, 0.76f)
                    GLES30.glUniform1f(opAnimMode, 2f)
                }
                MarineSpecies.MANTA_RAY -> {
                    setOpaqueMaterial(0.14f, 0.24f, 0.36f, 1f, 0.16f, 0.28f, 0.08f, null, 0f)
                    GLES30.glUniform4f(opSssParams, 0.26f, 0.78f, 0.92f, 0.78f)
                    GLES30.glUniform1f(opAnimMode, 3f)
                }
                MarineSpecies.SEA_TURTLE -> {
                    setOpaqueMaterial(0.34f, 0.48f, 0.25f, 1f, 0.14f, 0.32f, 0.10f, null, 0f)
                    GLES30.glUniform4f(opSssParams, 0.48f, 0.78f, 0.38f, 0.58f)
                    GLES30.glUniform1f(opAnimMode, 4f)
                }
            }
            GLES30.glUniform1f(opAnimPhase, c.swimPhase)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, c.pos.x, c.pos.y, c.pos.z)
            Matrix.rotateM(modelMatrix, 0, c.yaw, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, c.pitch, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, c.bankRoll, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, c.scale, c.scale, c.scale)
            val mesh = when (c.species) {
                MarineSpecies.MANTA_RAY -> meshes.mantaRayMesh
                MarineSpecies.SEA_TURTLE -> meshes.seaTurtleMesh
                else -> meshes.fishMesh
            }
            drawCurrentOpaque(mesh, activeVp)
        }
        GLES30.glUniform1f(opAnimMode, 0f)
        GLES30.glUniform4f(opSssParams, 0f, 0f, 0f, 0f)
    }

    private fun shapeToMesh(shape: PropShape): GlMesh = when (shape) {
        PropShape.BEVELED_BOX -> meshes.beveledBox
        PropShape.FLUTED_COLUMN -> meshes.flutedColumn
        PropShape.SPHERE -> meshes.sphere
        PropShape.TORUS_RING -> meshes.torusRing
        PropShape.ARCH_RIB -> meshes.archRib
        PropShape.CYLINDER -> meshes.cylinder
        PropShape.OCEAN_SHAFT -> meshes.scanCone
        PropShape.REEF_ROCK -> meshes.reefRock
        PropShape.TAPERED_PLATE -> meshes.taperedPlate
        PropShape.OCTA_BARREL -> meshes.octaBarrel
        PropShape.PLANTER_TREE -> meshes.planterTree
        PropShape.HOLLOW_FRAME -> meshes.hollowFrame
        PropShape.OVAL_BASIN -> meshes.ovalBasin
        PropShape.LAMP_SHADE -> meshes.lampShade
        PropShape.KELP_CLUSTER -> meshes.kelpCluster
        PropShape.SEAGRASS_TUFT -> meshes.seagrassTuft
        PropShape.CORAL_STAGHORN -> meshes.coralStaghorn
        PropShape.CORAL_BRAIN -> meshes.coralBrain
        PropShape.CORAL_FAN -> meshes.coralFan
        PropShape.ANEMONE_CLUSTER -> meshes.anemoneCluster
        PropShape.SEABED_MOUND -> meshes.seabedMound
        PropShape.LOUNGE_CHAIR -> meshes.loungeChair
        PropShape.CURVED_FAUCET -> meshes.curvedFaucet
        PropShape.BOTANICAL_VASE -> meshes.botanicalVase
        PropShape.TABLEWARE_SET -> meshes.tablewareSet
        PropShape.PENDANT_CLUSTER -> meshes.pendantCluster
        PropShape.HEX_HUB_NODE -> meshes.hexHubNode
        PropShape.REEF_ARCH -> meshes.reefArch
        PropShape.BASALT_CLUSTER -> meshes.basaltCluster
        PropShape.BOULDER_CLUSTER -> meshes.boulderCluster
        PropShape.CORAL_TABLE -> meshes.coralTable
        PropShape.TUBE_SPONGE -> meshes.tubeSponge
        PropShape.SEA_FERN -> meshes.seaFern
    }

    private fun renderOceanLightShafts(eye: Vec3, activeVp: FloatArray) {
        GLES30.glUseProgram(volumetricProgram)
        GLES30.glUniform3f(volCam, eye.x, eye.y, eye.z)
        GLES30.glUniform1f(volTime, sim.worldTime)
        GLES30.glUniform1f(volUseCaustics, 1f)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.causticFoamTexId)
        GLES30.glUniform1i(volCausticTex, 0)
        GLES30.glDepthMask(false)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)

        for (p in sim.sculptedProps) {
            if (p.shape != PropShape.OCEAN_SHAFT) continue
            if (abs(p.pos.z - eye.z) > 74f) continue
            val shimmer = 0.16f + 0.06f * sin(sim.worldTime * 1.35f + p.pos.z * 0.35f)
            GLES30.glUniform4f(volColor, 0.28f, 0.96f, 1.0f, shimmer)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.pos.x, p.pos.y + 5.2f, p.pos.z)
            Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, 16f, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, p.scale.x * 2.0f, p.scale.z * 2.0f, p.scale.y * 1.45f)
            Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(volMvp, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(volModel, 1, false, modelMatrix, 0)
            uploadNormalMat(volNormalMat)
            meshes.scanCone.draw()
        }

        GLES30.glUniform1f(volUseCaustics, 0f)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(true)
    }

    /** Populates a single GPU VBO with 360 deterministic 3D sunlit plankton & marine-snow seeds outside the estate. */
    private fun initMarineSnowBuffer() {
        val data = FloatArray(marineSnowMaxCount * 4)
        var seed = 0x5A3C7B19L
        fun nextF(): Float {
            seed = (seed * 6364136223846793005L + 1442695040888963407L) and 0x7FFFFFFFFFFFFFFFL
            return ((seed ushr 16) and 0xFFFFL) / 65535.0f
        }
        for (i in 0 until marineSnowMaxCount) {
            val base = i * 4
            if (i < (marineSnowMaxCount * 3) / 4) {
                // Exterior ocean flanks strictly outside the panoramic viewing walls (|x| >= 15.6m)
                val side = if ((i and 1) == 0) -1f else 1f
                data[base] = side * (15.6f + nextF() * 19.5f)
                data[base + 1] = -1.2f + nextF() * 14.0f
            } else {
                // Overhead sunlit ocean canopy strictly above the estate glass skylights (y >= 10.4m)
                data[base] = -16.0f + nextF() * 32.0f
                data[base + 1] = 10.4f + nextF() * 3.8f
            }
            data[base + 2] = nextF() * 64.0f
            data[base + 3] = nextF()
        }

        val vaoArr = IntArray(1)
        val vboArr = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoArr, 0)
        GLES30.glGenBuffers(1, vboArr, 0)
        marineSnowVao = vaoArr[0]
        marineSnowVbo = vboArr[0]

        val fb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(data).position(0)

        GLES30.glBindVertexArray(marineSnowVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, marineSnowVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 4, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    /** Renders GPU-animated sunlit drifting marine snow & plankton motes in the exterior ocean around the estate. */
    private fun renderMarineSnow(eye: Vec3, activeVp: FloatArray, isUltra: Boolean) {
        if (marineSnowVao == 0) return
        GLES30.glUseProgram(marineSnowProgram)
        GLES30.glUniformMatrix4fv(msVp, 1, false, activeVp, 0)
        GLES30.glUniform3f(msCam, eye.x, eye.y, eye.z)
        GLES30.glUniform1f(msTime, sim.worldTime)
        GLES30.glUniform1f(msViewH, viewportHeight.toFloat())
        GLES30.glDepthMask(false)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        GLES30.glBindVertexArray(marineSnowVao)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, if (isUltra) marineSnowMaxCount else marineSnowMaxCount / 2)
        GLES30.glBindVertexArray(0)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(true)
    }

    /** Renders chamfered luxury titanium watertight bulkhead arches, status LEDs, shootable override pads & sliding armored frames. */
    private fun renderWatertightBulkheads(eye: Vec3, activeVp: FloatArray) {
        GLES30.glUniform1f(opIsReflFloor, 0f)
        val pulse = 0.65f + 0.35f * sin(sim.worldTime * 5.2f)

        for (bh in sim.bulkheads) {
            if (abs(bh.portalCenter.z - eye.z) > 56f) continue
            val cx = bh.portalCenter.x
            val cz = bh.portalCenter.z
            val halfW = bh.portalWidth * 0.5f
            val h = bh.portalHeight

            // 1. Twin heavy chamfered matte-titanium door jambs & overhead lintel
            setOpaqueMaterial(0.16f, 0.18f, 0.22f, 1f, 0.84f, 0.24f, 0f, textures.carbon, 0.55f)
            drawBox(AABB(cx - halfW - 0.22f, 0f, cz - 0.20f, cx - halfW + 0.04f, h + 0.22f, cz + 0.20f), meshes.beveledBox, activeVp)
            drawBox(AABB(cx + halfW - 0.04f, 0f, cz - 0.20f, cx + halfW + 0.22f, h + 0.22f, cz + 0.20f), meshes.beveledBox, activeVp)
            drawBox(AABB(cx - halfW - 0.22f, h - 0.04f, cz - 0.22f, cx + halfW + 0.22f, h + 0.30f, cz + 0.22f), meshes.beveledBox, activeVp)

            // Brushed champagne-bronze threshold trim strip on floor
            setOpaqueMaterial(0.95f, 0.84f, 0.60f, 1f, 0.94f, 0.18f, 0f, textures.champagne, 0.5f)
            drawBox(AABB(cx - halfW, -0.01f, cz - 0.16f, cx + halfW, 0.035f, cz + 0.16f), meshes.beveledBox, activeVp)

            // 2. Dual-sided Status LED Header Bars:
            //    Pulsing Amber = Floodwater trapped behind sealed glass!
            //    Emerald       = Sealed watertight (dry)
            //    Ice Cyan      = Open passage
            val trappedWater = bh.isClosed && abs(bh.pressureDelta) > 0.18f
            val (lr, lg, lb, lEm) = when {
                trappedWater -> floatArrayOf(1.0f, 0.56f, 0.12f, 1.85f * pulse)
                bh.isClosed -> floatArrayOf(0.12f, 0.96f, 0.62f, 1.45f)
                else -> floatArrayOf(0.20f, 0.92f, 1.0f, 1.15f)
            }
            setOpaqueMaterial(lr, lg, lb, 1f, 0.1f, 0.12f, lEm, null, 0f)
            drawBox(AABB(cx - halfW * 0.72f, h + 0.05f, cz + 0.21f, cx + halfW * 0.72f, h + 0.16f, cz + 0.25f), meshes.cube, activeVp)
            drawBox(AABB(cx - halfW * 0.72f, h + 0.05f, cz - 0.25f, cx + halfW * 0.72f, h + 0.16f, cz - 0.21f), meshes.cube, activeVp)

            // 3. Shootable Remote Override Switch Pads on both South & North jambs
            val flash = bh.switchFlashTimer > 0f
            val sr = if (flash) 1.0f else lr
            val sg = if (flash) 0.96f else lg
            val sb = if (flash) 0.78f else lb
            val sEm = if (flash) 2.6f else (1.35f * (0.85f + 0.15f * pulse))
            for (sw in listOf(bh.switchBoundsSouth, bh.switchBoundsNorth)) {
                setOpaqueMaterial(0.12f, 0.14f, 0.17f, 1f, 0.85f, 0.22f, 0f, textures.carbon, 0.6f)
                drawBox(sw, meshes.beveledBox, activeVp)
                setOpaqueMaterial(sr, sg, sb, 1f, 0.1f, 0.1f, sEm, null, 0f)
                val pad = AABB(
                    sw.minX + 0.07f, sw.minY + 0.08f, sw.minZ - 0.02f,
                    sw.maxX - 0.07f, sw.maxY - 0.08f, sw.maxZ + 0.02f
                )
                drawBox(pad, meshes.cube, activeVp)
            }

            // 4. Heavy Sliding Titanium Door Frame (leaves wide central blast-glass viewport drawn in Pass 3!)
            if (bh.closeProgress > 0.02f) {
                val dropDist = (1f - bh.closeProgress) * h
                val bottomY = dropDist
                val topY = h + dropDist
                val clampedTop = topY.coerceAtMost(h + 0.04f)
                if (bottomY < clampedTop - 0.08f) {
                    setOpaqueMaterial(0.20f, 0.23f, 0.27f, 1f, 0.88f, 0.22f, 0f, textures.carbon, 0.5f)
                    // Heavy bottom armored skirt (0.62m tall)
                    val skirtTop = (bottomY + 0.62f).coerceAtMost(clampedTop)
                    drawBox(AABB(cx - halfW + 0.04f, bottomY, cz - 0.11f, cx + halfW - 0.04f, skirtTop, cz + 0.11f), meshes.beveledBox, activeVp)
                    // Top header bar (0.34m)
                    val headBot = (clampedTop - 0.34f).coerceAtLeast(skirtTop)
                    if (headBot < clampedTop - 0.02f) {
                        drawBox(AABB(cx - halfW + 0.04f, headBot, cz - 0.11f, cx + halfW - 0.04f, clampedTop, cz + 0.11f), meshes.beveledBox, activeVp)
                    }
                    // Left & right armored side stiles framing the central blast-glass viewport
                    if (skirtTop < headBot) {
                        drawBox(AABB(cx - halfW + 0.04f, skirtTop, cz - 0.10f, cx - halfW + 0.36f, headBot, cz + 0.10f), meshes.beveledBox, activeVp)
                        drawBox(AABB(cx + halfW - 0.36f, skirtTop, cz - 0.10f, cx + halfW - 0.04f, headBot, cz + 0.10f), meshes.beveledBox, activeVp)
                    }
                    // Champagne-gold horizontal locking bar across lower skirt
                    setOpaqueMaterial(0.95f, 0.84f, 0.56f, 1f, 0.95f, 0.15f, 0f, textures.champagne, 0.45f)
                    drawBox(AABB(cx - halfW + 0.14f, bottomY + 0.28f, cz - 0.13f, cx + halfW - 0.14f, bottomY + 0.36f, cz + 0.13f), meshes.beveledBox, activeVp)
                }
            }
        }
    }

    /** Renders each zone's brass floor sump drain grate and illuminated emergency bilge pump console. */
    private fun renderBilgePumps(eye: Vec3, activeVp: FloatArray) {
        GLES30.glUniform1f(opIsReflFloor, 0f)
        val pulse = 0.65f + 0.35f * sin(sim.worldTime * 6.0f)

        for (pump in sim.bilgePumps) {
            if (abs(pump.consolePos.z - eye.z) > 54f) continue
            val (sr, sg, sb, sEm) = when {
                pump.isDraining && pump.isStrained -> floatArrayOf(1.0f, 0.58f, 0.14f, 1.95f * pulse)
                pump.isDraining -> floatArrayOf(0.14f, 0.98f, 0.68f, 1.85f * pulse)
                else -> floatArrayOf(0.24f, 0.90f, 1.0f, 0.95f)
            }

            // 1. Floor Sump Drain Grate (obsidian pit + champagne-bronze slotted bars + glowing turbine glow)
            val sp = pump.sumpPos
            setOpaqueMaterial(0.08f, 0.10f, 0.12f, 1f, 0.65f, 0.35f, 0f, textures.carbon, 0.6f)
            drawBox(AABB(sp.x - 0.62f, sp.y - 0.03f, sp.z - 0.62f, sp.x + 0.62f, sp.y + 0.03f, sp.z + 0.62f), meshes.beveledBox, activeVp)
            if (pump.isDraining) {
                setOpaqueMaterial(sr, sg, sb, 1f, 0.1f, 0.15f, sEm * 0.72f, null, 0f)
                drawBox(AABB(sp.x - 0.44f, sp.y - 0.01f, sp.z - 0.44f, sp.x + 0.44f, sp.y + 0.025f, sp.z + 0.44f), meshes.cube, activeVp)
            }
            setOpaqueMaterial(0.92f, 0.80f, 0.54f, 1f, 0.94f, 0.20f, 0f, textures.champagne, 0.45f)
            for (k in -2..2) {
                val off = k * 0.20f
                drawBox(AABB(sp.x - 0.54f, sp.y + 0.02f, sp.z + off - 0.035f, sp.x + 0.54f, sp.y + 0.055f, sp.z + off + 0.035f), meshes.cube, activeVp)
            }

            // 2. Emergency Bilge Pump Control Console Pedestal
            val cp = pump.consolePos
            setOpaqueMaterial(0.14f, 0.16f, 0.20f, 1f, 0.80f, 0.24f, 0f, textures.carbon, 0.55f)
            drawBox(AABB(cp.x - 0.28f, cp.y, cp.z - 0.22f, cp.x + 0.28f, cp.y + 1.08f, cp.z + 0.22f), meshes.beveledBox, activeVp)
            setOpaqueMaterial(0.95f, 0.84f, 0.58f, 1f, 0.94f, 0.16f, 0f, textures.champagne, 0.45f)
            drawBox(AABB(cp.x - 0.34f, cp.y + 1.04f, cp.z - 0.26f, cp.x + 0.34f, cp.y + 1.14f, cp.z + 0.26f), meshes.beveledBox, activeVp)
            // Illuminated top telemetry screen & front status beacon
            setOpaqueMaterial(sr, sg, sb, 1f, 0.1f, 0.1f, sEm, null, 0f)
            drawBox(AABB(cp.x - 0.24f, cp.y + 1.14f, cp.z - 0.18f, cp.x + 0.24f, cp.y + 1.19f, cp.z + 0.18f), meshes.cube, activeVp)
            drawBox(AABB(cp.x - 0.18f, cp.y + 0.68f, cp.z - 0.24f, cp.x + 0.18f, cp.y + 0.84f, cp.z + 0.24f), meshes.cube, activeVp)
        }
    }

    private fun renderInteractables(eye: Vec3, activeVp: FloatArray) {
        val pulse = 0.72f + 0.28f * sin(sim.worldTime * 4.2f)
        for (item in sim.interactables) {
            if (item.used || abs(item.pos.z - eye.z) > 60f) continue
            when (item.type) {
                InteractType.STABILIZER_PICKUP -> {
                    val bob = sin(sim.worldTime * 3.0f) * 0.055f
                    setOpaqueMaterial(0.18f, 0.96f, 0.72f, 1f, 0.2f, 0.14f, 1.05f * pulse, null, 0f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, item.pos.x, item.pos.y + bob, item.pos.z)
                    Matrix.rotateM(modelMatrix, 0, sim.worldTime * 52f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.22f, 0.44f, 0.22f)
                    drawCurrentOpaque(meshes.cylinder, activeVp)

                    setOpaqueMaterial(0.95f, 0.84f, 0.60f, 1f, 0.94f, 0.16f, 0f, textures.champagne, 0f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, item.pos.x, item.pos.y + bob, item.pos.z)
                    Matrix.rotateM(modelMatrix, 0, sim.worldTime * 52f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.34f, 0.34f, 0.34f)
                    drawCurrentOpaque(meshes.torusRing, activeVp)
                }
                InteractType.AMMO_CACHE -> {
                    setOpaqueMaterial(0.95f, 0.82f, 0.54f, 1f, 0.88f, 0.20f, 0.28f * pulse, textures.champagne, 0f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, item.pos.x, item.pos.y, item.pos.z)
                    Matrix.scaleM(modelMatrix, 0, 0.58f, 0.30f, 0.40f)
                    drawCurrentOpaque(meshes.beveledBox, activeVp)
                }
                InteractType.MEDKIT_PICKUP -> {
                    val bob = sin(sim.worldTime * 3.2f) * 0.045f
                    // Sleek porcelain-white medical case
                    setOpaqueMaterial(0.97f, 0.98f, 0.99f, 1f, 0.14f, 0.18f, 0.22f * pulse, null, 0f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, item.pos.x, item.pos.y + bob, item.pos.z)
                    Matrix.rotateM(modelMatrix, 0, sim.worldTime * 36f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.52f, 0.28f, 0.36f)
                    drawCurrentOpaque(meshes.beveledBox, activeVp)
                    // Glowing crimson medical cross on top
                    setOpaqueMaterial(0.98f, 0.16f, 0.22f, 1f, 0.1f, 0.15f, 1.35f * pulse, null, 0f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, item.pos.x, item.pos.y + bob + 0.155f, item.pos.z)
                    Matrix.rotateM(modelMatrix, 0, sim.worldTime * 36f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.24f, 0.04f, 0.08f)
                    drawCurrentOpaque(meshes.cube, activeVp)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, item.pos.x, item.pos.y + bob + 0.155f, item.pos.z)
                    Matrix.rotateM(modelMatrix, 0, sim.worldTime * 36f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.08f, 0.04f, 0.24f)
                    drawCurrentOpaque(meshes.cube, activeVp)
                }
                InteractType.MEDICAL_VAULT -> {
                    val lift = if (sim.phase == GamePhase.VAULT_SEQUENCE) sim.vaultSequenceTimer * 0.35f else 0f
                    setOpaqueMaterial(0.18f, 0.98f, 0.86f, 1f, 0.1f, 0.1f, 1.55f, null, 0f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, item.pos.x, item.pos.y + 0.38f + lift + sin(sim.worldTime * 2.5f) * 0.06f, item.pos.z - 0.85f)
                    Matrix.rotateM(modelMatrix, 0, sim.worldTime * 65f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, 0.40f, 0.84f, 0.40f)
                    drawCurrentOpaque(meshes.capsule, activeVp)
                }
                else -> Unit
            }
        }
    }

    private fun renderEffects(activeVp: FloatArray) {
        for (t in sim.tracers) {
            if (!t.active) continue
            val alpha = (t.life / t.maxLife).coerceIn(0f, 1f)
            val thickness = when {
                t.isSupercavitating -> 0.042f * (0.45f + alpha * 0.55f)
                t.isUnderwater -> 0.056f * (0.40f + alpha * 0.60f)
                else -> 0.025f
            }
            when {
                t.isSupercavitating -> setOpaqueMaterial(0.45f, 0.98f, 1.0f, alpha * 0.86f, 0.1f, 0.08f, 1.75f, null, 0f)
                t.isUnderwater -> setOpaqueMaterial(0.84f, 0.96f, 1.0f, alpha * 0.76f, 0.05f, 0.12f, 1.35f, null, 0f)
                t.isEnemy -> setOpaqueMaterial(1.0f, 0.18f, 0.24f, alpha, 0f, 0.1f, 1.8f, null, 0f)
                else -> setOpaqueMaterial(1.0f, 0.92f, 0.60f, alpha, 0f, 0.1f, 1.6f, null, 0f)
            }
            val mid = (t.start + t.end) * 0.5f
            val delta = t.end - t.start
            val len = delta.length().coerceAtLeast(0.05f)
            val yaw = (atan2(delta.x, delta.z) * 180f / PI).toFloat()
            val pitch = (-atan2(delta.y, sqrt(delta.x * delta.x + delta.z * delta.z)) * 180f / PI).toFloat()

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, mid.x, mid.y, mid.z)
            Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, pitch, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, thickness, thickness, len)
            drawCurrentOpaque(if (t.isUnderwater) meshes.cylinder else meshes.cube, activeVp)
        }

        for (p in sim.particles) {
            if (!p.active) continue
            val alpha = (p.life / p.maxLife).coerceIn(0f, 1f) * p.a
            val isWaterSpray = p.b > 0.90f && p.g > 0.85f
            val emissive = if (isWaterSpray) 0.28f else 1.25f
            val drawAlpha = if (isWaterSpray) alpha * 0.48f else alpha
            setOpaqueMaterial(p.r, p.g, p.b, drawAlpha, 0.05f, 0.08f, emissive, null, 0f)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.pos.x, p.pos.y, p.pos.z)
            if (isWaterSpray) {
                // Fine translucent water spray droplets elongated gently along motion vector (no big white balls!)
                val speed = p.vel.length()
                val dropR = (p.size * 0.36f).coerceIn(0.018f, 0.048f)
                if (speed > 0.8f) {
                    val yaw = (atan2(p.vel.x, p.vel.z) * 180.0 / PI).toFloat()
                    val pitch = (-atan2(p.vel.y, sqrt(p.vel.x * p.vel.x + p.vel.z * p.vel.z)) * 180.0 / PI).toFloat()
                    Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, pitch, 1f, 0f, 0f)
                    val stretch = (1.2f + speed * 0.32f).coerceAtMost(3.2f)
                    Matrix.scaleM(modelMatrix, 0, dropR, dropR, dropR * stretch)
                } else {
                    Matrix.scaleM(modelMatrix, 0, dropR, dropR, dropR)
                }
            } else {
                Matrix.scaleM(modelMatrix, 0, p.size, p.size, p.size)
            }
            drawCurrentOpaque(meshes.sphere, activeVp)
        }
    }

    /** Renders drifting sunlit underwater ocean bubbles outside the glass + camera micro-bubbles when submerged. */
    private fun renderExteriorOceanBubbles(eye: Vec3, activeVp: FloatArray, submerged: Boolean) {
        val t = sim.worldTime
        setOpaqueMaterial(0.76f, 0.98f, 1.0f, 0.58f, 0.1f, 0.06f, 1.15f, null, 0f)
        // Exterior ocean rising bubble columns flanking every parallel glass tunnel & mansion
        for (i in 0 until 26) {
            val side = if ((i and 1) == 0) -1f else 1f
            val baseZ = ((eye.z / 24f).toInt() * 24f) + ((i - 13) * 3.1f)
            val baseX = side * (16.5f + ((i * 7) % 9) * 1.15f)
            val yCycle = ((t * (0.85f + (i % 5) * 0.18f) + i * 1.9f) % 14.5f) - 1.5f
            val swayX = sin(t * 1.8f + i * 1.3f) * 0.45f
            val swayZ = cos(t * 1.5f + i * 0.9f) * 0.35f
            val rad = 0.08f + (i % 4) * 0.035f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, baseX + swayX, yCycle, baseZ + swayZ)
            Matrix.scaleM(modelMatrix, 0, rad, rad, rad)
            drawCurrentOpaque(meshes.sphere, activeVp)
        }
        // Close-range rising air micro-bubbles right around the player when submerged!
        if (submerged) {
            setOpaqueMaterial(0.86f, 0.98f, 1.0f, 0.72f, 0.1f, 0.05f, 1.35f, null, 0f)
            for (i in 0 until 16) {
                val ang = i * 0.85f + t * 0.25f
                val dist = 0.9f + (i % 5) * 0.65f
                val bx = eye.x + cos(ang) * dist + sin(t * 2.6f + i) * 0.14f
                val bz = eye.z + sin(ang) * dist + cos(t * 2.2f + i) * 0.14f
                val by = eye.y - 1.2f + ((t * (0.95f + (i % 4) * 0.22f) + i * 0.43f) % 2.6f)
                val rad = 0.022f + (i % 3) * 0.012f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, bx, by, bz)
                Matrix.scaleM(modelMatrix, 0, rad, rad, rad)
                drawCurrentOpaque(meshes.sphere, activeVp)
            }
        }
    }

    private fun renderGlassPanels(eye: Vec3, waterLevel: Float, outputSrgb: Boolean, floorsOnly: Boolean, isUltra: Boolean) {
        GLES30.glUseProgram(glassProgram)
        GLES30.glUniform3f(glCam, eye.x, eye.y, eye.z)
        GLES30.glUniform1f(glWaterY, waterLevel)
        GLES30.glUniform1f(glTime, sim.worldTime)
        GLES30.glUniform1f(glHasSceneTex, if (!floorsOnly && postProcess.ready) 1f else 0f)
        GLES30.glUniform1f(glOutSrgb, if (outputSrgb) 1f else 0f)
        GLES30.glUniform1f(glUltraQuality, if (isUltra) 1f else 0f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, postProcess.refractionTex)
        GLES30.glUniform1i(glSceneTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, textures.envCubemapId)
        GLES30.glUniform1i(glEnvMap, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.causticFoamTexId)
        GLES30.glUniform1i(glCausticTex, 2)

        val visible = sim.panels
            .filter { p ->
                val isFloor = p.type == GlassType.FLOOR_BRIDGE
                floorsOnly == isFloor &&
                    (p.state != GlassState.SHATTERED || p.stabilized || p.breachSealed) &&
                    abs(p.bounds.centerZ - eye.z) < 46f
            }
            .sortedByDescending { p ->
                val dx = p.bounds.centerX - eye.x
                val dy = p.bounds.centerY - eye.y
                val dz = p.bounds.centerZ - eye.z
                dx * dx + dy * dy + dz * dz
            }

        val crackBuf = FloatArray(16)
        for (p in visible) {
            val (tr, tg, tb, baseA) = when {
                p.breachSealed || (p.type == GlassType.FLOOR_BRIDGE && p.stabilized) ->
                    floatArrayOf(0.28f, 0.94f, 0.74f, 0.42f)
                p.type == GlassType.OUTER_VIEWING_WALL ->
                    floatArrayOf(0.58f, 0.94f, 1.0f, 0.17f)
                p.type == GlassType.GLASS_CEILING ->
                    floatArrayOf(0.68f, 0.96f, 1.0f, 0.14f)
                p.type == GlassType.FLOOR_BRIDGE ->
                    floatArrayOf(0.76f, 0.96f, 1.0f, 0.21f)
                p.type == GlassType.TUNNEL_DIVIDER ->
                    floatArrayOf(0.78f, 0.97f, 1.0f, 0.16f)
                else ->
                    floatArrayOf(0.84f, 0.97f, 1.0f, 0.15f)
            }
            GLES30.glUniform3f(glTint, tr, tg, tb)
            GLES30.glUniform1f(glBaseAlpha, baseA)
            GLES30.glUniform1f(glDamage, p.damageFraction())
            GLES30.glUniform1f(glStabilized, if (p.stabilized || p.breachSealed) 1f else 0f)
            GLES30.glUniform1f(glOuter, if (p.leaksWaterOnShatter) 1f else 0f)
            GLES30.glUniform1f(glIsHexCell, if (p.shape == GlassShape.HEXAGONAL) 1f else 0f)
            GLES30.glUniform1f(glFlash, p.flashTimer * 4.5f)

            val count = p.cracks.size.coerceAtMost(4)
            GLES30.glUniform1i(glCrackCount, count)
            for (i in 0 until count) {
                val c = p.cracks[i]
                crackBuf[i * 4] = c.u
                crackBuf[i * 4 + 1] = c.v
                crackBuf[i * 4 + 2] = c.strength
                crackBuf[i * 4 + 3] = i.toFloat()
            }
            GLES30.glUniform4fv(glCracks, 4, crackBuf, 0)

            val b = p.bounds
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.centerX, b.centerY, b.centerZ)
            if (p.shape == GlassShape.HEXAGONAL) {
                when (p.normalAxis) {
                    0 -> {
                        Matrix.rotateM(modelMatrix, 0, 90f, 0f, 1f, 0f)
                        Matrix.scaleM(modelMatrix, 0, b.sizeZ, b.sizeY, b.sizeX)
                    }
                    1 -> {
                        Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
                        Matrix.scaleM(modelMatrix, 0, b.sizeX, b.sizeZ, b.sizeY)
                    }
                    else -> {
                        Matrix.scaleM(modelMatrix, 0, b.sizeX, b.sizeY, b.sizeZ)
                    }
                }
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(glMvp, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(glModel, 1, false, modelMatrix, 0)
                uploadNormalMat(glNormalMat)
                meshes.hexPane.draw()
            } else {
                Matrix.scaleM(modelMatrix, 0, b.sizeX, b.sizeY, b.sizeZ)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(glMvp, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(glModel, 1, false, modelMatrix, 0)
                uploadNormalMat(glNormalMat)
                meshes.cube.draw()
            }
        }

        // Persistent jagged broken glass rim teeth clinging inside shattered frames (until sealed!)
        GLES30.glUniform3f(glTint, 0.86f, 0.98f, 1.0f)
        GLES30.glUniform1f(glBaseAlpha, 0.44f)
        GLES30.glUniform1f(glDamage, 0.82f)
        GLES30.glUniform1f(glStabilized, 0f)
        GLES30.glUniform1f(glOuter, 0f)
        GLES30.glUniform1f(glIsHexCell, 0f)
        GLES30.glUniform1f(glFlash, 0.22f)
        GLES30.glUniform1i(glCrackCount, 0)
        for (p in sim.panels) {
            val isFloor = p.type == GlassType.FLOOR_BRIDGE
            if (floorsOnly != isFloor) continue
            if (p.state != GlassState.SHATTERED || p.breachSealed || p.stabilized) continue
            if (abs(p.bounds.centerZ - eye.z) > 40f) continue

            val b = p.bounds
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, b.centerX, b.centerY, b.centerZ)
            when (p.normalAxis) {
                0 -> {
                    Matrix.rotateM(modelMatrix, 0, 90f, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, b.sizeZ, b.sizeY, b.sizeX.coerceAtLeast(0.08f))
                }
                1 -> {
                    Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
                    Matrix.scaleM(modelMatrix, 0, b.sizeX, b.sizeZ, b.sizeY.coerceAtLeast(0.08f))
                }
                else -> {
                    Matrix.scaleM(modelMatrix, 0, b.sizeX, b.sizeY, b.sizeZ.coerceAtLeast(0.08f))
                }
            }
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(glMvp, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(glModel, 1, false, modelMatrix, 0)
            uploadNormalMat(glNormalMat)
            if (p.shape == GlassShape.HEXAGONAL) meshes.shatteredHexRim.draw() else meshes.shatteredRectRim.draw()
        }

        // Draw transparent armored blast-glass viewports inside closed / closing Watertight Bulkheads!
        if (!floorsOnly) {
            GLES30.glUniform1f(glIsHexCell, 0f)
            GLES30.glUniform1f(glDamage, 0f)
            GLES30.glUniform1f(glStabilized, 0f)
            GLES30.glUniform1f(glOuter, 0f)
            GLES30.glUniform1f(glFlash, 0f)
            GLES30.glUniform1i(glCrackCount, 0)
            for (bh in sim.bulkheads) {
                if (bh.closeProgress <= 0.04f || abs(bh.portalCenter.z - eye.z) > 52f) continue
                val h = bh.portalHeight
                val dropDist = (1f - bh.closeProgress) * h
                val winBot = dropDist + 0.62f
                val winTop = (h + dropDist - 0.34f).coerceAtMost(h)
                if (winTop <= winBot + 0.08f) continue
                val winW = (bh.portalWidth - 0.72f).coerceAtLeast(0.5f)
                val trapped = abs(bh.pressureDelta) > 0.18f
                if (trapped) {
                    GLES30.glUniform3f(glTint, 0.36f, 0.88f, 0.94f)
                    GLES30.glUniform1f(glBaseAlpha, 0.24f)
                } else {
                    GLES30.glUniform3f(glTint, 0.74f, 0.96f, 1.0f)
                    GLES30.glUniform1f(glBaseAlpha, 0.19f)
                }
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, bh.portalCenter.x, (winBot + winTop) * 0.5f, bh.portalCenter.z)
                Matrix.scaleM(modelMatrix, 0, winW, winTop - winBot, 0.12f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(glMvp, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(glModel, 1, false, modelMatrix, 0)
                uploadNormalMat(glNormalMat)
                meshes.cube.draw()
            }
        }
    }

    private fun renderShards(eye: Vec3, waterLevel: Float, outputSrgb: Boolean, isUltra: Boolean) {
        GLES30.glUseProgram(glassProgram)
        GLES30.glUniform3f(glCam, eye.x, eye.y, eye.z)
        GLES30.glUniform1f(glWaterY, waterLevel)
        GLES30.glUniform1f(glTime, sim.worldTime)
        GLES30.glUniform1f(glOutSrgb, if (outputSrgb) 1f else 0f)
        GLES30.glUniform1f(glUltraQuality, if (isUltra) 1f else 0f)
        GLES30.glUniform3f(glTint, 0.88f, 0.98f, 1.0f)
        GLES30.glUniform1f(glBaseAlpha, 0.48f)
        GLES30.glUniform1f(glDamage, 0.62f)
        GLES30.glUniform1f(glStabilized, 0f)
        GLES30.glUniform1f(glOuter, 0f)
        GLES30.glUniform1f(glIsHexCell, 0f)
        GLES30.glUniform1f(glFlash, 0.42f)
        GLES30.glUniform1i(glCrackCount, 0)

        for (s in sim.shards) {
            if (!s.active) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, s.pos.x, s.pos.y, s.pos.z)
            Matrix.rotateM(modelMatrix, 0, s.rotX * 57.3f, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, s.rotY * 57.3f, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, s.rotZ * 57.3f, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, s.scale, s.scale, s.scale)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(glMvp, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(glModel, 1, false, modelMatrix, 0)
            uploadNormalMat(glNormalMat)
            when (s.shapeVariant) {
                1 -> meshes.shardPoly.draw()
                2 -> meshes.shardCube.draw()
                3 -> meshes.shardWedge.draw()
                else -> meshes.shard.draw()
            }
        }
    }

    private fun uploadFluidRgbaTexture(key: Int, map: HashMap<Int, Int>, bytes: ByteArray, cols: Int, rows: Int): Int {
        val texId = map.getOrPut(key) {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            ids[0]
        }
        if (fluidUploadBuf.capacity() < bytes.size) {
            fluidUploadBuf = ByteBuffer.allocateDirect(bytes.size)
        }
        fluidUploadBuf.clear()
        fluidUploadBuf.put(bytes)
        fluidUploadBuf.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, cols, rows, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, fluidUploadBuf
        )
        return texId
    }

    private fun renderWaterVolumes(eye: Vec3, hasPlanarRefl: Boolean, outputSrgb: Boolean) {
        GLES30.glUseProgram(waterProgram)
        GLES30.glUniform1f(waTime, sim.worldTime)
        GLES30.glUniform3f(waCam, eye.x, eye.y, eye.z)
        GLES30.glUniform1f(waHasSceneTex, if (postProcess.ready) 1f else 0f)
        GLES30.glUniform1f(waOutSrgb, if (outputSrgb) 1f else 0f)

        // Upload active interactive ripples (footsteps, wakes, bullets, glass shards, waterfall splashes!)
        var ripCount = 0
        for (r in sim.waterRipples) {
            if (!r.active || ripCount >= 12) continue
            val age = (sim.worldTime - r.startTime).coerceAtLeast(0f)
            if (age > 2.8f) continue
            rippleBuf[ripCount * 4] = r.x
            rippleBuf[ripCount * 4 + 1] = r.z
            rippleBuf[ripCount * 4 + 2] = age
            rippleBuf[ripCount * 4 + 3] = r.strength
            ripCount++
        }
        GLES30.glUniform1i(waRippleCount, ripCount)
        if (ripCount > 0) {
            GLES30.glUniform4fv(waRipples, ripCount, rippleBuf, 0)
        }

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, postProcess.refractionTex)
        GLES30.glUniform1i(waSceneTex, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, textures.envCubemapId)
        GLES30.glUniform1i(waEnvMap, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.waterNormalId)
        GLES30.glUniform1i(waWaterNormalMap, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.causticFoamTexId)
        GLES30.glUniform1i(waCausticTex, 3)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasPlanarRefl) postProcess.reflColorTex else 0)
        GLES30.glUniform1i(waPlanarReflTex, 4)

        for (z in sim.zones) {
            if (abs(z.bounds.centerZ - eye.z) > 64f) continue
            val grids = listOfNotNull(sim.fluidGrids[z.zoneId], sim.upperFluidGrids[z.zoneId])
            val b = z.bounds
            val turb = (z.activeBreaches * 0.65f + 0.25f).coerceIn(0.25f, 1.65f)
            val upperY = z.upperFloorY

            for (grid in grids) {
                if (!grid.hasWater) continue
                val key = grid.zoneId * 2 + (if (grid.isUpperDeck) 1 else 0)
                val fluidTex = uploadFluidRgbaTexture(key, fluidTexIds, grid.rgbaBuffer, grid.cols, grid.rows)
                val auxTex = uploadFluidRgbaTexture(key, fluidAuxTexIds, grid.auxRgbaBuffer, grid.cols, grid.rows)

                GLES30.glActiveTexture(GLES30.GL_TEXTURE5)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fluidTex)
                GLES30.glUniform1i(waFluidMap, 5)

                GLES30.glActiveTexture(GLES30.GL_TEXTURE6)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, auxTex)
                GLES30.glUniform1i(waFoamBedMap, 6)

                val useGridPlanar = hasPlanarRefl && if (grid.isUpperDeck) {
                    eye.y >= grid.floorY - 0.15f
                } else {
                    upperY == null || eye.y < upperY - 0.15f
                }
                GLES30.glUniform1f(waHasPlanarRefl, if (useGridPlanar) 1f else 0f)
                GLES30.glUniform1f(waTurb, turb)
                GLES30.glUniform3f(waBreach, z.breachOrigin.x, z.waterLevel, z.breachOrigin.z)
                GLES30.glUniform1f(waFloorY, grid.floorY)
                GLES30.glUniform1f(waMaxFluidDepth, grid.maxDepth)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, b.centerX, grid.floorY, b.centerZ)
                Matrix.scaleM(modelMatrix, 0, b.sizeX, 1f, b.sizeZ)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(waMvp, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(waModel, 1, false, modelMatrix, 0)
                meshes.waterGrid.draw()
            }
        }
    }

    /**
     * Renders screen-space refractive 3D water entry flows:
     * - Wall hex streams (vena-contracta arc + foaming 3D plunge collar)
     * - Ceiling hex cascades (organic Voronoi-eroded waterfall + splash collar)
     * - 1F ocean floor-breach upwelling geysers (boiling translucent fountain dome + splash ring)
     * - Watertight bulkhead doorway dam-break flood surges (hydraulic crest bore)
     */
    private fun bindBreachFlowCommon(eye: Vec3, outputSrgb: Boolean) {
        GLES30.glUseProgram(breachFlowProgram)
        GLES30.glUniform3f(bfCam, eye.x, eye.y, eye.z)
        GLES30.glUniform1f(bfTime, sim.worldTime)
        GLES30.glUniform1f(bfHasSceneTex, if (postProcess.ready) 1f else 0f)
        GLES30.glUniform1f(bfOutSrgb, if (outputSrgb) 1f else 0f)
        GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
        GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.waterNormalId)
        GLES30.glUniform1i(bfWaterNormalMap, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures.causticFoamTexId)
        GLES30.glUniform1i(bfCausticTex, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, textures.envCubemapId)
        GLES30.glUniform1i(bfEnvMap, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, postProcess.refractionTex)
        GLES30.glUniform1i(bfSceneTex, 3)
    }

    /**
     * Renders the swirling exterior ocean suction vortex funnels OUTSIDE every shattered outer
     * wall & ceiling hex BEFORE vertical glass panels so neighboring intact hexes frame the vortex!
     * Strictly scaled by exact (apertureWidth, apertureHeight) with zero cluster inflation so the
     * 6-sided throat matches the broken hex frame millimeter-for-millimeter.
     */
    private fun renderExteriorSuctionFunnels(eye: Vec3, outputSrgb: Boolean) {
        val waterfalls = sim.activeWaterfalls
        if (waterfalls.isEmpty()) return
        bindBreachFlowCommon(eye, outputSrgb)
        GLES30.glUniform1f(bfFlowMode, 4f)

        for (wf in waterfalls) {
            if (abs(wf.origin.z - eye.z) > 56f) continue
            if (wf.mode != WaterFlowMode.WALL_HEX_STREAM && wf.mode != WaterFlowMode.CEILING_HEX_CASCADE) continue
            GLES30.glUniform1f(bfFlowSpeed, wf.jetSpeed)
            GLES30.glUniform1f(bfSubmergedFrac, wf.submergedFraction)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
            if (wf.mode == WaterFlowMode.CEILING_HEX_CASCADE) {
                // Local -Z opens upward into the exterior ocean above the shattered skylight hex!
                Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
            } else {
                val yawDeg = (atan2(wf.inflowNormal.x, wf.inflowNormal.z) * 180.0 / PI).toFloat()
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            }
            Matrix.scaleM(modelMatrix, 0, wf.apertureWidth, wf.apertureHeight, 1.05f)
            drawBreachMesh(meshes.exteriorSuctionFunnel)
        }
    }

    /**
     * Renders screen-space refractive 3D interior water entry flows:
     * - Wall hex streams (Mode 5 head-on translucent hex aperture core + decoupled hex-to-round parabolic jet + plunge collar)
     * - Adjacent wall hex bridges (fuses neighboring broken hex streams into one wider unified wall of water)
     * - Ceiling hex cascades (Mode 5 hex aperture core + hex-locked falling cascade + splash collar)
     * - 1F ocean floor-breach upwelling geysers (boiling translucent fountain dome + splash ring)
     * - Watertight bulkhead doorway dam-break flood surges (hydraulic crest bore)
     */
    private fun renderBreachWaterfalls(eye: Vec3, outputSrgb: Boolean) {
        val waterfalls = sim.activeWaterfalls
        if (waterfalls.isEmpty()) return
        bindBreachFlowCommon(eye, outputSrgb)

        for (wf in waterfalls) {
            if (abs(wf.origin.z - eye.z) > 56f) continue
            GLES30.glUniform1f(bfFlowSpeed, wf.jetSpeed)
            GLES30.glUniform1f(bfSubmergedFrac, wf.submergedFraction)

            when (wf.mode) {
                WaterFlowMode.CEILING_HEX_CASCADE -> {
                    GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
                    GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)
                    val dropH = (wf.origin.y - wf.impactPos.y).coerceAtLeast(0.4f)

                    // 1. Mode 5 translucent rushing ocean aperture core locked 1:1 to ceiling hex bezel
                    GLES30.glUniform1f(bfFlowMode, 5f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                    Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
                    Matrix.scaleM(modelMatrix, 0, wf.apertureWidth, wf.apertureHeight, 1.0f)
                    drawBreachMesh(meshes.hexApertureCore)

                    // 2. Mode 0 hex-locked vertical skylight cascade rounding smoothly as it falls
                    GLES30.glUniform1f(bfFlowMode, 0f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                    Matrix.scaleM(modelMatrix, 0, wf.apertureWidth, dropH, wf.apertureHeight)
                    drawBreachMesh(meshes.ceilingCascade)

                    // 3. Inner high-density liquid column core
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                    Matrix.scaleM(modelMatrix, 0, wf.apertureWidth * 0.64f, dropH, wf.apertureHeight * 0.64f)
                    drawBreachMesh(meshes.ceilingCascade)

                    // 4. Foaming plunge-pool splash collar on floor/water surface
                    GLES30.glUniform1f(bfFlowMode, 1f)
                    val collarW = maxOf(wf.apertureWidth, wf.apertureHeight) * 1.18f * wf.clusterBoost
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.impactPos.x, wf.impactPos.y + 0.03f, wf.impactPos.z)
                    Matrix.scaleM(modelMatrix, 0, collarW, 0.40f, collarW)
                    drawBreachMesh(meshes.plungeCollar)
                }

                WaterFlowMode.FLOOR_UPWELLING_GEYSER -> {
                    GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
                    GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)
                    val geyserH = (0.72f + (1f - wf.submergedFraction * 0.45f) * 1.20f).coerceIn(0.45f, 2.0f)
                    val geyserW = wf.width * 0.90f
                    GLES30.glUniform1f(bfFlowMode, 2f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y + 0.02f, wf.origin.z)
                    Matrix.scaleM(modelMatrix, 0, geyserW, geyserH, geyserW)
                    drawBreachMesh(meshes.floorGeyserDome)

                    // Boiling splash collar ring around the base of the upwelling geyser
                    GLES30.glUniform1f(bfFlowMode, 1f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.impactPos.x, wf.impactPos.y + 0.03f, wf.impactPos.z)
                    Matrix.scaleM(modelMatrix, 0, wf.width * 1.28f, 0.44f, wf.width * 1.28f)
                    drawBreachMesh(meshes.plungeCollar)
                }

                WaterFlowMode.DOORWAY_FLOOD_SURGE -> {
                    GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
                    GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)
                    val yawDeg = (atan2(wf.inflowNormal.x, wf.inflowNormal.z) * 180.0 / PI).toFloat()
                    val surgeH = (0.48f + (wf.jetSpeed - 2.4f) * 0.18f).coerceIn(0.42f, 1.25f)
                    val surgeLen = (1.8f + (wf.jetSpeed - 2.4f) * 0.45f).coerceIn(1.7f, 3.8f)
                    GLES30.glUniform1f(bfFlowMode, 3f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                    Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, wf.width * 0.96f, surgeH, surgeLen)
                    drawBreachMesh(meshes.doorwaySurgeCrest)
                }

                WaterFlowMode.WALL_HEX_BRIDGE -> {
                    // Coalesced water curtain connecting two adjacent shattered wall hexes into one wider torrent!
                    if (wf.submergedFraction < 0.95f) {
                        val dx = wf.impactPos.x - wf.origin.x
                        val dz = wf.impactPos.z - wf.origin.z
                        val horizLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.50f)
                        val dropH = (wf.origin.y - wf.impactPos.y).coerceAtLeast(0.28f)
                        val yawDeg = (atan2(wf.inflowNormal.x, wf.inflowNormal.z) * 180.0 / PI).toFloat()

                        GLES30.glUniform1f(bfFlowMode, 0f)
                        GLES30.glUniform4f(bfArcParams, horizLen, dropH, wf.apertureWidth, wf.apertureHeight)
                        GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                        drawBreachMesh(meshes.breachArcRibbon)

                        // Reset decoupled parabola params and draw merged splash collar
                        GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
                        GLES30.glUniform1f(bfFlowMode, 1f)
                        val collarW = wf.apertureWidth * 1.05f
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, wf.impactPos.x, wf.impactPos.y + 0.03f, wf.impactPos.z)
                        Matrix.scaleM(modelMatrix, 0, collarW, 0.36f, collarW)
                        drawBreachMesh(meshes.plungeCollar)
                    }
                }

                WaterFlowMode.WALL_HEX_STREAM -> {
                    val dx = wf.impactPos.x - wf.origin.x
                    val dz = wf.impactPos.z - wf.origin.z
                    val horizLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.62f)
                    val dropH = (wf.origin.y - wf.impactPos.y).coerceAtLeast(0.32f)
                    val yawDeg = (atan2(wf.inflowNormal.x, wf.inflowNormal.z) * 180.0 / PI).toFloat()

                    // 1. Mode 5: Translucent head-on rushing hex aperture core locked 1:1 to shattered hex frame!
                    GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
                    GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)
                    GLES30.glUniform1f(bfFlowMode, 5f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                    Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                    Matrix.scaleM(modelMatrix, 0, wf.apertureWidth, wf.apertureHeight, 1.0f)
                    drawBreachMesh(meshes.hexApertureCore)

                    if (wf.submergedFraction < 0.95f) {
                        // 2. Mode 0: Rigid-transform decoupled hex-to-round parabolic torrent (zero oval distortion!)
                        GLES30.glUniform1f(bfFlowMode, 0f)
                        GLES30.glUniform4f(bfArcParams, horizLen, dropH, wf.apertureWidth, wf.apertureHeight)
                        GLES30.glUniform4f(bfMergeVec, wf.mergeDirX, wf.mergeDirY, wf.mergeStrength, 0f)
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                        drawBreachMesh(meshes.breachArcRibbon)

                        // 3. Inner denser deep-teal refractive liquid core centered strictly at wf.origin
                        GLES30.glUniform4f(bfArcParams, horizLen * 0.94f, dropH, wf.apertureWidth * 0.64f, wf.apertureHeight * 0.64f)
                        GLES30.glUniform4f(bfMergeVec, wf.mergeDirX, wf.mergeDirY, wf.mergeStrength * 0.80f, 0f)
                        drawBreachMesh(meshes.breachArcRibbon)

                        // 4. Sculpted 3D foaming plunge-pool splash collar where stream impacts floor/water!
                        GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
                        GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)
                        GLES30.glUniform1f(bfFlowMode, 1f)
                        val collarW = wf.apertureWidth * 1.18f * wf.clusterBoost
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, wf.impactPos.x, wf.impactPos.y + 0.03f, wf.impactPos.z)
                        Matrix.scaleM(modelMatrix, 0, collarW, 0.38f, collarW)
                        drawBreachMesh(meshes.plungeCollar)
                    }
                }

                WaterFlowMode.STAIR_CASCADE -> {
                    if (wf.submergedFraction < 0.96f) {
                        val dx = wf.impactPos.x - wf.origin.x
                        val dz = wf.impactPos.z - wf.origin.z
                        val horizLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.55f)
                        val dropH = (wf.origin.y - wf.impactPos.y).coerceAtLeast(0.32f)
                        val yawDeg = (atan2(wf.inflowNormal.x, wf.inflowNormal.z) * 180.0 / PI).toFloat()

                        // Cascading whitewater sheet tumbling down staircases or 2F atrium overlooks onto 1F
                        GLES30.glUniform1f(bfFlowMode, 0f)
                        GLES30.glUniform4f(bfArcParams, horizLen, dropH, wf.apertureWidth, wf.apertureHeight)
                        GLES30.glUniform4f(bfMergeVec, 0f, 0f, 0f, 0f)
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, wf.origin.x, wf.origin.y, wf.origin.z)
                        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                        drawBreachMesh(meshes.breachArcRibbon)

                        // Foaming plunge collar where the staircase cascade hits 1F / lower floodwater
                        GLES30.glUniform4f(bfArcParams, 0f, 0f, 0f, 0f)
                        GLES30.glUniform1f(bfFlowMode, 1f)
                        val collarW = (wf.apertureWidth * 1.15f).coerceIn(0.65f, 3.2f)
                        Matrix.setIdentityM(modelMatrix, 0)
                        Matrix.translateM(modelMatrix, 0, wf.impactPos.x, wf.impactPos.y + 0.03f, wf.impactPos.z)
                        Matrix.scaleM(modelMatrix, 0, collarW, 0.34f, collarW)
                        drawBreachMesh(meshes.plungeCollar)
                    }
                }

                WaterFlowMode.CRACKED_PINHOLE_JET -> Unit
            }
        }
    }

    private fun drawBreachMesh(mesh: GlMesh) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(bfMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(bfModel, 1, false, modelMatrix, 0)
        uploadNormalMat(bfNormalMat)
        mesh.draw()
    }

    private fun drawBox(b: AABB, mesh: GlMesh, activeVp: FloatArray) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, b.centerX, b.centerY, b.centerZ)
        Matrix.scaleM(modelMatrix, 0, b.sizeX, b.sizeY, b.sizeZ)
        drawCurrentOpaque(mesh, activeVp)
    }

    private fun drawCurrentOpaque(mesh: GlMesh, activeVp: FloatArray) {
        Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(opMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(opModel, 1, false, modelMatrix, 0)
        uploadNormalMat(opNormalMat)
        mesh.draw()
    }

    private fun uploadNormalMat(loc: Int) {
        if (Matrix.invertM(invMatrix, 0, modelMatrix, 0)) {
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

    private fun setOpaqueMaterial(
        r: Float, g: Float, b: Float, a: Float,
        metal: Float, rough: Float, emissive: Float,
        tex: MaterialTextures?,
        worldTexScale: Float
    ) {
        GLES30.glUniform4f(opColor, r, g, b, a)
        GLES30.glUniform1f(opMetal, metal)
        GLES30.glUniform1f(opRough, rough)
        GLES30.glUniform1f(opEmissive, emissive)
        GLES30.glUniform1f(opWorldTexScale, worldTexScale)
        if (tex != null) {
            GLES30.glUniform1f(opUseTex, 1f)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.albedoId)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.normalId)
        } else {
            GLES30.glUniform1f(opUseTex, 0f)
        }
    }

    private data class MatStyle(
        val r: Float, val g: Float, val b: Float,
        val metal: Float, val rough: Float, val emissive: Float,
        val tex: MaterialTextures?,
        val worldScale: Float
    )

    private fun materialStyle(mat: PropMaterial): MatStyle = when (mat) {
        PropMaterial.ALABASTER_PANEL -> MatStyle(1.0f, 0.99f, 0.97f, 0.04f, 0.42f, 0f, textures.alabaster, 0.34f)
        PropMaterial.POLISHED_MARBLE -> MatStyle(1.0f, 0.99f, 0.98f, 0.08f, 0.09f, 0f, textures.marble, 0.30f)
        PropMaterial.WALNUT_SLATS -> MatStyle(1.0f, 0.98f, 0.95f, 0.06f, 0.42f, 0f, textures.walnut, 0.48f)
        PropMaterial.GALLERY_ART -> MatStyle(1.0f, 1.0f, 1.0f, 0.14f, 0.34f, 0.22f, textures.galleryArt, 0f)
        PropMaterial.MATTE_OBSIDIAN -> MatStyle(0.14f, 0.16f, 0.19f, 0.72f, 0.28f, 0f, textures.carbon, 0.65f)
        PropMaterial.BOTANICAL_LEAF -> MatStyle(0.14f, 0.36f, 0.22f, 0.02f, 0.68f, 0f, null, 0f)
        PropMaterial.REEF_LIMESTONE -> MatStyle(0.46f, 0.66f, 0.68f, 0.03f, 0.78f, 0.06f, textures.reefRock, 0.22f)
        PropMaterial.TUNNEL_WHITE_STRIPE -> MatStyle(1.0f, 1.0f, 1.0f, 0.08f, 0.34f, 0f, textures.tunnelStripe, 0.28f)
        PropMaterial.CARBON_SLATE -> MatStyle(0.34f, 0.38f, 0.42f, 0.78f, 0.26f, 0f, textures.carbon, 0.55f)
        PropMaterial.CHAMPAGNE_METAL -> MatStyle(1.0f, 0.98f, 0.95f, 0.94f, 0.18f, 0f, textures.champagne, 0.42f)
        PropMaterial.WARM_LIGHT_STRIP -> {
            val breachPulse = if (sim.zones.any { it.activeBreaches > 0 }) sim.audio.currentTensionPulse else 0f
            MatStyle(1.0f, 0.92f - breachPulse * 0.22f, 0.76f - breachPulse * 0.42f, 0f, 0.1f, 1.55f + breachPulse * 0.55f, null, 0f)
        }
        PropMaterial.COOL_COVE_LIGHT -> {
            val breachPulse = if (sim.zones.any { it.activeBreaches > 0 }) sim.audio.currentTensionPulse else 0f
            MatStyle(0.22f + breachPulse * 0.68f, 0.95f - breachPulse * 0.28f, 1.0f - breachPulse * 0.62f, 0f, 0.1f, 1.45f + breachPulse * 0.48f, null, 0f)
        }
        PropMaterial.LUXURY_FABRIC -> MatStyle(0.26f, 0.24f, 0.22f, 0.03f, 0.86f, 0f, textures.carbon, 1.1f)
        PropMaterial.FROSTED_STONE -> MatStyle(0.92f, 0.90f, 0.86f, 0.05f, 0.48f, 0f, textures.alabaster, 0.38f)
        PropMaterial.DARK_SLATE -> MatStyle(0.24f, 0.28f, 0.32f, 0.24f, 0.24f, 0f, textures.marble, 0.35f)
        PropMaterial.VAULT_GOLD -> MatStyle(1.0f, 0.88f, 0.54f, 0.96f, 0.14f, 0.20f, textures.champagne, 0.46f)
        PropMaterial.VAULT_CRYO_CORE -> MatStyle(0.18f, 0.98f, 0.86f, 0.1f, 0.1f, 1.65f, null, 0f)
        PropMaterial.EXTRACT_POD_CYAN -> MatStyle(0.20f, 0.94f, 1.0f, 0.2f, 0.14f, 1.40f, null, 0f)
        PropMaterial.STABILIZER_FOAM -> MatStyle(0.22f, 0.96f, 0.72f, 0.1f, 0.32f, 0.42f, null, 0f)
        PropMaterial.PORCELAIN_WHITE -> MatStyle(0.98f, 0.98f, 0.99f, 0.06f, 0.12f, 0f, null, 0f)
        PropMaterial.STAINLESS_STEEL -> MatStyle(0.82f, 0.85f, 0.89f, 0.95f, 0.20f, 0f, textures.champagne, 0.55f)
        PropMaterial.LINEN_IVORY -> MatStyle(0.94f, 0.91f, 0.86f, 0.02f, 0.88f, 0f, textures.alabaster, 0.85f)
        PropMaterial.WARM_LAMP_GLOW -> MatStyle(1.0f, 0.86f, 0.62f, 0f, 0.2f, 1.35f, null, 0f)
        PropMaterial.FIREPLACE_EMBER -> MatStyle(1.0f, 0.46f, 0.14f, 0f, 0.1f, 1.70f, null, 0f)
        PropMaterial.RUG_SLATE -> MatStyle(0.22f, 0.25f, 0.30f, 0.02f, 0.92f, 0f, textures.carbon, 1.25f)
        PropMaterial.MEDKIT_CRIMSON -> MatStyle(0.96f, 0.16f, 0.22f, 0.1f, 0.18f, 1.15f, null, 0f)
        PropMaterial.CORAL_ORANGE -> MatStyle(1.0f, 0.50f, 0.24f, 0.03f, 0.62f, 0.16f, textures.marineFlora, 0f)
        PropMaterial.CORAL_ROSE -> MatStyle(0.96f, 0.34f, 0.60f, 0.04f, 0.58f, 0.18f, textures.marineFlora, 0f)
        PropMaterial.CORAL_BRAIN_GOLD -> MatStyle(0.92f, 0.76f, 0.30f, 0.04f, 0.64f, 0.14f, textures.marineFlora, 0f)
        PropMaterial.ANEMONE_GLOW -> MatStyle(0.32f, 0.94f, 0.82f, 0.05f, 0.38f, 0.72f, null, 0f)
        PropMaterial.KELP_FROND -> MatStyle(0.24f, 0.62f, 0.34f, 0.02f, 0.56f, 0.09f, textures.marineFlora, 0f)
        PropMaterial.SEAGRASS_GREEN -> MatStyle(0.30f, 0.72f, 0.40f, 0.02f, 0.58f, 0.10f, textures.marineFlora, 0f)
        PropMaterial.SANDY_SEABED -> MatStyle(0.76f, 0.82f, 0.74f, 0.02f, 0.86f, 0.06f, textures.oceanSand, 0.16f)
        PropMaterial.TERRACOTTA_VASE -> MatStyle(0.76f, 0.42f, 0.28f, 0.08f, 0.44f, 0f, textures.alabaster, 0.5f)
        PropMaterial.CRYSTAL_GLASSWARE -> MatStyle(0.82f, 0.96f, 1.0f, 0.42f, 0.06f, 0.24f, null, 0f)
        PropMaterial.VELVET_TEAL -> MatStyle(0.10f, 0.36f, 0.42f, 0.04f, 0.84f, 0f, textures.carbon, 1.15f)
        PropMaterial.BRONZE_FIXTURE -> MatStyle(0.76f, 0.58f, 0.34f, 0.92f, 0.22f, 0f, textures.champagne, 0.5f)
        PropMaterial.OCEAN_FLOODLIGHT -> MatStyle(1.0f, 0.90f, 0.68f, 0.10f, 0.12f, 2.05f, null, 0f)
        PropMaterial.BASALT_DARK -> MatStyle(0.24f, 0.30f, 0.35f, 0.08f, 0.70f, 0.04f, textures.reefRock, 0.28f)
        PropMaterial.MOSSY_REEF_ROCK -> MatStyle(0.36f, 0.60f, 0.48f, 0.02f, 0.80f, 0.06f, textures.reefRock, 0.24f)
        PropMaterial.CORAL_TABLE_TEAL -> MatStyle(0.26f, 0.82f, 0.74f, 0.04f, 0.58f, 0.16f, textures.marineFlora, 0f)
        PropMaterial.SPONGE_MAGENTA -> MatStyle(0.86f, 0.26f, 0.68f, 0.04f, 0.66f, 0.18f, textures.marineFlora, 0f)
        PropMaterial.SPONGE_AMBER -> MatStyle(0.96f, 0.68f, 0.22f, 0.04f, 0.64f, 0.16f, textures.marineFlora, 0f)
        PropMaterial.SEA_FERN_JADE -> MatStyle(0.22f, 0.74f, 0.54f, 0.03f, 0.54f, 0.12f, textures.marineFlora, 0f)
    }

    private fun cacheUniforms() {
        shLightMvp = GLES30.glGetUniformLocation(shadowProgram, "uLightMvp")

        skyMvp = GLES30.glGetUniformLocation(skyProgram, "uMvp")
        skyModel = GLES30.glGetUniformLocation(skyProgram, "uModel")
        skyCausticTex = GLES30.glGetUniformLocation(skyProgram, "uCausticTex")
        skyTime = GLES30.glGetUniformLocation(skyProgram, "uTime")
        skyClipY = GLES30.glGetUniformLocation(skyProgram, "uClipPlaneY")
        skyOutSrgb = GLES30.glGetUniformLocation(skyProgram, "uOutputSrgb")

        opMvp = GLES30.glGetUniformLocation(opaqueProgram, "uMvp")
        opModel = GLES30.glGetUniformLocation(opaqueProgram, "uModel")
        opNormalMat = GLES30.glGetUniformLocation(opaqueProgram, "uNormalMat")
        opLightSpace = GLES30.glGetUniformLocation(opaqueProgram, "uLightSpaceMatrix")
        opCam = GLES30.glGetUniformLocation(opaqueProgram, "uCamPos")
        opColor = GLES30.glGetUniformLocation(opaqueProgram, "uBaseColor")
        opMetal = GLES30.glGetUniformLocation(opaqueProgram, "uMetallic")
        opRough = GLES30.glGetUniformLocation(opaqueProgram, "uRoughness")
        opEmissive = GLES30.glGetUniformLocation(opaqueProgram, "uEmissive")
        opUseTex = GLES30.glGetUniformLocation(opaqueProgram, "uUseTex")
        opWorldTexScale = GLES30.glGetUniformLocation(opaqueProgram, "uWorldTexScale")
        opWaterY = GLES30.glGetUniformLocation(opaqueProgram, "uWaterLevel")
        opTime = GLES30.glGetUniformLocation(opaqueProgram, "uTime")
        opAnimMode = GLES30.glGetUniformLocation(opaqueProgram, "uAnimMode")
        opAnimPhase = GLES30.glGetUniformLocation(opaqueProgram, "uAnimPhase")
        opBreachPull = GLES30.glGetUniformLocation(opaqueProgram, "uBreachPull")
        opZoneMin = GLES30.glGetUniformLocation(opaqueProgram, "uZoneBoundsMin")
        opZoneMax = GLES30.glGetUniformLocation(opaqueProgram, "uZoneBoundsMax")
        opLightCount = GLES30.glGetUniformLocation(opaqueProgram, "uLightCount")
        opLightPos = GLES30.glGetUniformLocation(opaqueProgram, "uLightPos")
        opLightCol = GLES30.glGetUniformLocation(opaqueProgram, "uLightCol")
        opClipY = GLES30.glGetUniformLocation(opaqueProgram, "uClipPlaneY")
        opHasShadow = GLES30.glGetUniformLocation(opaqueProgram, "uHasShadowMap")
        opShadowTexel = GLES30.glGetUniformLocation(opaqueProgram, "uShadowTexelSize")
        opIsReflFloor = GLES30.glGetUniformLocation(opaqueProgram, "uIsReflectiveFloor")
        opHasPlanarRefl = GLES30.glGetUniformLocation(opaqueProgram, "uHasPlanarRefl")
        opOutSrgb = GLES30.glGetUniformLocation(opaqueProgram, "uOutputSrgb")
        opUltraQuality = GLES30.glGetUniformLocation(opaqueProgram, "uUltraQuality")
        opSssParams = GLES30.glGetUniformLocation(opaqueProgram, "uSssParams")
        opWetSheen = GLES30.glGetUniformLocation(opaqueProgram, "uWetSheen")
        opAlbedoMap = GLES30.glGetUniformLocation(opaqueProgram, "uAlbedoMap")
        opNormalMap = GLES30.glGetUniformLocation(opaqueProgram, "uNormalMap")
        opEnvMap = GLES30.glGetUniformLocation(opaqueProgram, "uEnvMap")
        opShadowMap = GLES30.glGetUniformLocation(opaqueProgram, "uShadowMap")
        opPlanarReflTex = GLES30.glGetUniformLocation(opaqueProgram, "uPlanarReflTex")
        opCausticTex = GLES30.glGetUniformLocation(opaqueProgram, "uCausticTex")

        glMvp = GLES30.glGetUniformLocation(glassProgram, "uMvp")
        glModel = GLES30.glGetUniformLocation(glassProgram, "uModel")
        glNormalMat = GLES30.glGetUniformLocation(glassProgram, "uNormalMat")
        glCam = GLES30.glGetUniformLocation(glassProgram, "uCamPos")
        glTint = GLES30.glGetUniformLocation(glassProgram, "uGlassTint")
        glBaseAlpha = GLES30.glGetUniformLocation(glassProgram, "uBaseAlpha")
        glDamage = GLES30.glGetUniformLocation(glassProgram, "uDamage")
        glStabilized = GLES30.glGetUniformLocation(glassProgram, "uStabilized")
        glOuter = GLES30.glGetUniformLocation(glassProgram, "uIsOuterWall")
        glIsHexCell = GLES30.glGetUniformLocation(glassProgram, "uIsHexCell")
        glWaterY = GLES30.glGetUniformLocation(glassProgram, "uWaterLevel")
        glTime = GLES30.glGetUniformLocation(glassProgram, "uTime")
        glFlash = GLES30.glGetUniformLocation(glassProgram, "uFlash")
        glCrackCount = GLES30.glGetUniformLocation(glassProgram, "uCrackCount")
        glCracks = GLES30.glGetUniformLocation(glassProgram, "uCracks")
        glSceneTex = GLES30.glGetUniformLocation(glassProgram, "uSceneTex")
        glEnvMap = GLES30.glGetUniformLocation(glassProgram, "uEnvMap")
        glCausticTex = GLES30.glGetUniformLocation(glassProgram, "uCausticTex")
        glHasSceneTex = GLES30.glGetUniformLocation(glassProgram, "uHasSceneTex")
        glOutSrgb = GLES30.glGetUniformLocation(glassProgram, "uOutputSrgb")
        glUltraQuality = GLES30.glGetUniformLocation(glassProgram, "uUltraQuality")

        waMvp = GLES30.glGetUniformLocation(waterProgram, "uMvp")
        waModel = GLES30.glGetUniformLocation(waterProgram, "uModel")
        waTime = GLES30.glGetUniformLocation(waterProgram, "uTime")
        waTurb = GLES30.glGetUniformLocation(waterProgram, "uTurbulence")
        waCam = GLES30.glGetUniformLocation(waterProgram, "uCamPos")
        waBreach = GLES30.glGetUniformLocation(waterProgram, "uBreachOrigin")
        waFloorY = GLES30.glGetUniformLocation(waterProgram, "uFloorY")
        waMaxFluidDepth = GLES30.glGetUniformLocation(waterProgram, "uMaxFluidDepth")
        waRippleCount = GLES30.glGetUniformLocation(waterProgram, "uRippleCount")
        waRipples = GLES30.glGetUniformLocation(waterProgram, "uRipples")
        waFluidMap = GLES30.glGetUniformLocation(waterProgram, "uFluidMap")
        waFoamBedMap = GLES30.glGetUniformLocation(waterProgram, "uFoamBedMap")
        waSceneTex = GLES30.glGetUniformLocation(waterProgram, "uSceneTex")
        waEnvMap = GLES30.glGetUniformLocation(waterProgram, "uEnvMap")
        waWaterNormalMap = GLES30.glGetUniformLocation(waterProgram, "uWaterNormalMap")
        waCausticTex = GLES30.glGetUniformLocation(waterProgram, "uCausticTex")
        waPlanarReflTex = GLES30.glGetUniformLocation(waterProgram, "uPlanarReflTex")
        waHasSceneTex = GLES30.glGetUniformLocation(waterProgram, "uHasSceneTex")
        waHasPlanarRefl = GLES30.glGetUniformLocation(waterProgram, "uHasPlanarRefl")
        waOutSrgb = GLES30.glGetUniformLocation(waterProgram, "uOutputSrgb")

        bfMvp = GLES30.glGetUniformLocation(breachFlowProgram, "uMvp")
        bfModel = GLES30.glGetUniformLocation(breachFlowProgram, "uModel")
        bfNormalMat = GLES30.glGetUniformLocation(breachFlowProgram, "uNormalMat")
        bfCam = GLES30.glGetUniformLocation(breachFlowProgram, "uCamPos")
        bfTime = GLES30.glGetUniformLocation(breachFlowProgram, "uTime")
        bfFlowSpeed = GLES30.glGetUniformLocation(breachFlowProgram, "uFlowSpeed")
        bfSubmergedFrac = GLES30.glGetUniformLocation(breachFlowProgram, "uSubmergedFrac")
        bfFlowMode = GLES30.glGetUniformLocation(breachFlowProgram, "uFlowMode")
        bfHasSceneTex = GLES30.glGetUniformLocation(breachFlowProgram, "uHasSceneTex")
        bfOutSrgb = GLES30.glGetUniformLocation(breachFlowProgram, "uOutputSrgb")
        bfArcParams = GLES30.glGetUniformLocation(breachFlowProgram, "uArcParams")
        bfMergeVec = GLES30.glGetUniformLocation(breachFlowProgram, "uMergeVec")
        bfWaterNormalMap = GLES30.glGetUniformLocation(breachFlowProgram, "uWaterNormalMap")
        bfCausticTex = GLES30.glGetUniformLocation(breachFlowProgram, "uCausticTex")
        bfEnvMap = GLES30.glGetUniformLocation(breachFlowProgram, "uEnvMap")
        bfSceneTex = GLES30.glGetUniformLocation(breachFlowProgram, "uSceneTex")

        ocMvp = GLES30.glGetUniformLocation(oceanCanopyProgram, "uMvp")
        ocModel = GLES30.glGetUniformLocation(oceanCanopyProgram, "uModel")
        ocCam = GLES30.glGetUniformLocation(oceanCanopyProgram, "uCamPos")
        ocTime = GLES30.glGetUniformLocation(oceanCanopyProgram, "uTime")
        ocOutSrgb = GLES30.glGetUniformLocation(oceanCanopyProgram, "uOutputSrgb")
        ocWaterNormalMap = GLES30.glGetUniformLocation(oceanCanopyProgram, "uWaterNormalMap")
        ocCausticTex = GLES30.glGetUniformLocation(oceanCanopyProgram, "uCausticTex")

        volMvp = GLES30.glGetUniformLocation(volumetricProgram, "uMvp")
        volModel = GLES30.glGetUniformLocation(volumetricProgram, "uModel")
        volNormalMat = GLES30.glGetUniformLocation(volumetricProgram, "uNormalMat")
        volCam = GLES30.glGetUniformLocation(volumetricProgram, "uCamPos")
        volColor = GLES30.glGetUniformLocation(volumetricProgram, "uBeamColor")
        volTime = GLES30.glGetUniformLocation(volumetricProgram, "uTime")
        volUseCaustics = GLES30.glGetUniformLocation(volumetricProgram, "uUseCaustics")
        volCausticTex = GLES30.glGetUniformLocation(volumetricProgram, "uCausticTex")

        msVp = GLES30.glGetUniformLocation(marineSnowProgram, "uVp")
        msCam = GLES30.glGetUniformLocation(marineSnowProgram, "uCamPos")
        msTime = GLES30.glGetUniformLocation(marineSnowProgram, "uTime")
        msViewH = GLES30.glGetUniformLocation(marineSnowProgram, "uViewportHeight")

        ssaoDepthLoc = GLES30.glGetUniformLocation(ssaoProgram, "uDepthTex")
        ssaoInvResLoc = GLES30.glGetUniformLocation(ssaoProgram, "uInvRes")
        ssaoNearLoc = GLES30.glGetUniformLocation(ssaoProgram, "uNear")
        ssaoFarLoc = GLES30.glGetUniformLocation(ssaoProgram, "uFar")
        ssaoUltraLoc = GLES30.glGetUniformLocation(ssaoProgram, "uUltraQuality")

        sbSsaoLoc = GLES30.glGetUniformLocation(ssaoBlurProgram, "uSsaoTex")
        sbDepthLoc = GLES30.glGetUniformLocation(ssaoBlurProgram, "uDepthTex")
        sbStepLoc = GLES30.glGetUniformLocation(ssaoBlurProgram, "uTexelStep")

        brSceneLoc = GLES30.glGetUniformLocation(brightProgram, "uSceneTex")
        brThreshLoc = GLES30.glGetUniformLocation(brightProgram, "uThreshold")
        blInputLoc = GLES30.glGetUniformLocation(blurProgram, "uInputTex")
        blStepLoc = GLES30.glGetUniformLocation(blurProgram, "uTexelStep")

        cpSceneLoc = GLES30.glGetUniformLocation(compositeProgram, "uSceneTex")
        cpBloomLoc = GLES30.glGetUniformLocation(compositeProgram, "uBloomTex")
        cpBloomWideLoc = GLES30.glGetUniformLocation(compositeProgram, "uBloomWideTex")
        cpSsaoLoc = GLES30.glGetUniformLocation(compositeProgram, "uSsaoTex")
        cpInvResLoc = GLES30.glGetUniformLocation(compositeProgram, "uInvRes")
        cpBloomStrLoc = GLES30.glGetUniformLocation(compositeProgram, "uBloomStrength")
        cpHasWideBloomLoc = GLES30.glGetUniformLocation(compositeProgram, "uHasWideBloom")
        cpSsaoStrLoc = GLES30.glGetUniformLocation(compositeProgram, "uSsaoStrength")
        cpSubLoc = GLES30.glGetUniformLocation(compositeProgram, "uSubmerged")
        cpTimeLoc = GLES30.glGetUniformLocation(compositeProgram, "uTime")
    }

    private fun compileProgram(label: String, vsSrc: String, fsSrc: String): Int {
        val vs = compileShader("$label.vs", GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader("$label.fs", GLES30.GL_FRAGMENT_SHADER, fsSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e("EstateRenderer", "Program link failed ($label): ${GLES30.glGetProgramInfoLog(prog)}")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(label: String, type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("EstateRenderer", "Shader compile failed ($label): ${GLES30.glGetShaderInfoLog(shader)}")
        }
        return shader
    }
}
