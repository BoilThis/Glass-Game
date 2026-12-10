package com.example.glassestate.render

import android.opengl.GLES30

/**
 * Owns all offscreen OpenGL ES 3.0 render targets for the AAA Tropical Reef Pipeline:
 * 1. Real-Time PCF Soft Shadow Map Depth FBO (1024x1024 Ultra / 512x512 Performance)
 * 2. Half-Resolution Live Planar Floor & Water Reflection FBO
 * 3. Full-Resolution HDR Scene FBO (RGBA16F -> R11F_G11F_B10F -> RGBA8) + Readable DEPTH24 Texture
 * 4. SceneRefractionTexture snapshot for true optical glass & water refraction + prism dispersion
 * 5. Half-Resolution Depth-Based SSAO + Bilateral Edge-Preserving Blur FBOs
 * 6. Dual-Scale Silky Bloom Pyramid FBOs (Quarter-Res Tight Sparkle + Eighth-Res Wide Halo)
 */
class PostProcessPipeline {
    private var width = 0
    private var height = 0
    private var ssaoW = 0
    private var ssaoH = 0
    private var bloomW = 0
    private var bloomH = 0
    private var bloomWideW = 0
    private var bloomWideH = 0
    private var reflW = 0
    private var reflH = 0
    var shadowSize = 1024; private set

    // Shadow Map FBO
    var shadowFbo = 0; private set
    var shadowDepthTex = 0; private set
    var shadowReady = false; private set

    // Planar Reflection FBO
    var reflFbo = 0; private set
    var reflColorTex = 0; private set
    private var reflDepthRb = 0
    var reflReady = false; private set

    // Main Scene HDR FBO + Readable Depth Texture (or Renderbuffer fallback) + Refraction copy
    var sceneFbo = 0; private set
    var sceneColorTex = 0; private set
    var sceneDepthTex = 0; private set
    private var sceneDepthRb = 0
    var hasReadableDepth = false; private set
    var refractionTex = 0; private set

    // Half-Res Depth SSAO + Bilateral Blur FBOs
    private var ssaoFboA = 0
    var ssaoTexA = 0; private set
    private var ssaoFboB = 0
    var ssaoTexB = 0; private set
    var ssaoReady = false; private set

    // Dual-Scale Bloom Pyramid FBOs (Quarter-Res + Eighth-Res)
    private var bloomFboA = 0
    var bloomTexA = 0; private set
    private var bloomFboB = 0
    var bloomTexB = 0; private set
    private var bloomWideFboA = 0
    var bloomWideTexA = 0; private set
    private var bloomWideFboB = 0
    var bloomWideTexB = 0; private set

    var ready = false; private set
    var isHdrBuffer = false; private set

    fun resize(w: Int, h: Int, requestedShadowSize: Int = 1024) {
        if (w <= 0 || h <= 0) return
        if (ready && w == width && h == height && requestedShadowSize == shadowSize) return
        release()
        width = w
        height = h
        shadowSize = requestedShadowSize
        ssaoW = (w / 2).coerceAtLeast(160)
        ssaoH = (h / 2).coerceAtLeast(90)
        bloomW = (w / 4).coerceAtLeast(64)
        bloomH = (h / 4).coerceAtLeast(64)
        bloomWideW = (w / 8).coerceAtLeast(32)
        bloomWideH = (h / 8).coerceAtLeast(32)
        reflW = (w / 2).coerceAtLeast(256)
        reflH = (h / 2).coerceAtLeast(144)

        // 1. Shadow Map Depth FBO
        shadowReady = createShadowFbo(shadowSize)

        // 2. Planar Floor Reflection FBO (half-res RGBA8 + depth)
        reflReady = createPlanarReflFbo(reflW, reflH)

        // 3. Main Scene FBO: try RGBA16F -> R11F_G11F_B10F -> RGBA8 (prefer readable DEPTH24 texture for SSAO!)
        var sceneInternalFmt = GLES30.GL_RGBA16F
        var sceneFormat = GLES30.GL_RGBA
        var sceneType = GLES30.GL_HALF_FLOAT
        isHdrBuffer = tryCreateSceneFbo(sceneInternalFmt, sceneFormat, sceneType, useDepthTexture = true)
        if (!isHdrBuffer) {
            destroySceneFbo()
            sceneInternalFmt = GLES30.GL_R11F_G11F_B10F
            sceneFormat = GLES30.GL_RGB
            sceneType = GLES30.GL_UNSIGNED_INT_10F_11F_11F_REV
            isHdrBuffer = tryCreateSceneFbo(sceneInternalFmt, sceneFormat, sceneType, useDepthTexture = true)
        }
        if (!isHdrBuffer) {
            destroySceneFbo()
            sceneInternalFmt = GLES30.GL_RGBA8
            sceneFormat = GLES30.GL_RGBA
            sceneType = GLES30.GL_UNSIGNED_BYTE
            ready = tryCreateSceneFbo(sceneInternalFmt, sceneFormat, sceneType, useDepthTexture = true)
            if (!ready) {
                destroySceneFbo()
                ready = tryCreateSceneFbo(sceneInternalFmt, sceneFormat, sceneType, useDepthTexture = false)
            }
        } else {
            ready = true
        }

        if (ready) {
            refractionTex = createColorTex(width, height, sceneInternalFmt, sceneFormat, sceneType)

            if (hasReadableDepth) {
                val sa = createSimpleFbo(ssaoW, ssaoH, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
                ssaoFboA = sa.first; ssaoTexA = sa.second
                val sb = createSimpleFbo(ssaoW, ssaoH, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
                ssaoFboB = sb.first; ssaoTexB = sb.second
                ssaoReady = ssaoFboA != 0 && ssaoFboB != 0
            }

            val a = createSimpleFbo(bloomW, bloomH, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
            bloomFboA = a.first; bloomTexA = a.second
            val b = createSimpleFbo(bloomW, bloomH, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
            bloomFboB = b.first; bloomTexB = b.second

            val wa = createSimpleFbo(bloomWideW, bloomWideH, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
            bloomWideFboA = wa.first; bloomWideTexA = wa.second
            val wb = createSimpleFbo(bloomWideW, bloomWideH, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
            bloomWideFboB = wb.first; bloomWideTexB = wb.second
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun createShadowFbo(size: Int): Boolean {
        val fboArr = IntArray(1)
        val texArr = IntArray(1)
        GLES30.glGenFramebuffers(1, fboArr, 0)
        GLES30.glGenTextures(1, texArr, 0)
        shadowFbo = fboArr[0]
        shadowDepthTex = texArr[0]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, size, size, 0,
            GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_TEXTURE_2D, shadowDepthTex, 0
        )
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            destroyShadowFbo()
            return false
        }
        return true
    }

    private fun createPlanarReflFbo(w: Int, h: Int): Boolean {
        val fboArr = IntArray(1)
        GLES30.glGenFramebuffers(1, fboArr, 0)
        reflFbo = fboArr[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, reflFbo)

        reflColorTex = createColorTex(w, h, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, reflColorTex, 0
        )

        val rbArr = IntArray(1)
        GLES30.glGenRenderbuffers(1, rbArr, 0)
        reflDepthRb = rbArr[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, reflDepthRb)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, w, h)
        GLES30.glFramebufferRenderbuffer(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_RENDERBUFFER, reflDepthRb
        )

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            destroyReflFbo()
            return false
        }
        return true
    }

    private fun tryCreateSceneFbo(
        internalFormat: Int,
        format: Int,
        type: Int,
        useDepthTexture: Boolean
    ): Boolean {
        val fboArr = IntArray(1)
        GLES30.glGenFramebuffers(1, fboArr, 0)
        sceneFbo = fboArr[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)

        sceneColorTex = createColorTex(width, height, internalFormat, format, type)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, sceneColorTex, 0
        )

        if (useDepthTexture) {
            val dTexArr = IntArray(1)
            GLES30.glGenTextures(1, dTexArr, 0)
            sceneDepthTex = dTexArr[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneDepthTex)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24, width, height, 0,
                GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
                GLES30.GL_TEXTURE_2D, sceneDepthTex, 0
            )
            hasReadableDepth = true
        } else {
            val rbArr = IntArray(1)
            GLES30.glGenRenderbuffers(1, rbArr, 0)
            sceneDepthRb = rbArr[0]
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, sceneDepthRb)
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, width, height)
            GLES30.glFramebufferRenderbuffer(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
                GLES30.GL_RENDERBUFFER, sceneDepthRb
            )
            hasReadableDepth = false
        }

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return status == GLES30.GL_FRAMEBUFFER_COMPLETE
    }

    private fun createSimpleFbo(w: Int, h: Int, internalFormat: Int, format: Int, type: Int): Pair<Int, Int> {
        val fboArr = IntArray(1)
        GLES30.glGenFramebuffers(1, fboArr, 0)
        val tex = createColorTex(w, h, internalFormat, format, type)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboArr[0])
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, tex, 0
        )
        return fboArr[0] to tex
    }

    private fun createColorTex(w: Int, h: Int, internalFormat: Int, format: Int, type: Int): Int {
        val texArr = IntArray(1)
        GLES30.glGenTextures(1, texArr, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texArr[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internalFormat, w, h, 0, format, type, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return texArr[0]
    }

    fun bindShadowTarget() {
        if (!shadowReady) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, shadowSize, shadowSize)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
    }

    fun bindPlanarReflectionTarget() {
        if (!reflReady) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, reflFbo)
        GLES30.glViewport(0, 0, reflW, reflH)
        GLES30.glClearColor(0.05f, 0.30f, 0.40f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
    }

    fun bindSceneTarget() {
        if (!ready) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)
        GLES30.glViewport(0, 0, width, height)
    }

    /** Copies the rendered opaque scene color into refractionTex for true optical glass/water refraction. */
    fun snapshotRefraction() {
        if (!ready) return
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, sceneFbo)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, refractionTex)
        GLES30.glCopyTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height)
    }

    /**
     * Runs Half-Res Depth-Based SSAO + Edge-Preserving Bilateral Blur BEFORE the first-person weapon
     * clears the hardware depth buffer (so world architecture, furniture, drones & reef receive crisp AO
     * without viewmodel depth-halo artifacts!). Restores sceneFbo binding afterwards.
     */
    fun executeSsaoPass(
        quad: GlMesh,
        ssaoProg: Int, ssaoDepthLoc: Int, ssaoInvResLoc: Int, ssaoNearLoc: Int, ssaoFarLoc: Int, ssaoUltraLoc: Int,
        ssaoBlurProg: Int, sbSsaoLoc: Int, sbDepthLoc: Int, sbStepLoc: Int,
        nearPlane: Float,
        farPlane: Float,
        isUltra: Boolean
    ) {
        if (!ready || !ssaoReady || !hasReadableDepth) return
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)

        // 1. Depth-based SSAO sample pass (8-tap rotated Ultra / 4-tap rotated Performance)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ssaoFboA)
        GLES30.glViewport(0, 0, ssaoW, ssaoH)
        GLES30.glUseProgram(ssaoProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneDepthTex)
        GLES30.glUniform1i(ssaoDepthLoc, 0)
        GLES30.glUniform2f(ssaoInvResLoc, 1f / width.toFloat(), 1f / height.toFloat())
        GLES30.glUniform1f(ssaoNearLoc, nearPlane)
        GLES30.glUniform1f(ssaoFarLoc, farPlane)
        GLES30.glUniform1f(ssaoUltraLoc, if (isUltra) 1f else 0f)
        quad.draw()

        // 2. Separable depth-aware bilateral blur (H -> V) for silky noise-free contact shadows
        GLES30.glUseProgram(ssaoBlurProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneDepthTex)
        GLES30.glUniform1i(sbDepthLoc, 1)
        GLES30.glUniform1i(sbSsaoLoc, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ssaoFboB)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ssaoTexA)
        GLES30.glUniform2f(sbStepLoc, 1f / ssaoW.toFloat(), 0f)
        quad.draw()

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ssaoFboA)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ssaoTexB)
        GLES30.glUniform2f(sbStepLoc, 0f, 1f / ssaoH.toFloat())
        quad.draw()

        // Restore main scene target for the first-person viewmodel pass
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFbo)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
    }

    fun executeBloomAndComposite(
        quad: GlMesh,
        brightProg: Int, brightSceneLoc: Int, brightThreshLoc: Int,
        blurProg: Int, blurInputLoc: Int, blurStepLoc: Int,
        compProg: Int,
        compSceneLoc: Int, compBloomLoc: Int, compBloomWideLoc: Int, compSsaoLoc: Int,
        compInvResLoc: Int, compBloomStrengthLoc: Int, compHasWideBloomLoc: Int,
        compSsaoStrengthLoc: Int, compSubmergedLoc: Int, compTimeLoc: Int,
        isUltra: Boolean,
        submerged: Boolean,
        time: Float
    ) {
        if (!ready) return
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)

        // Stage 1: Bright pass -> Quarter-Res Tight Bloom (active in BOTH Ultra & Performance!)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA)
        GLES30.glViewport(0, 0, bloomW, bloomH)
        GLES30.glUseProgram(brightProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneColorTex)
        GLES30.glUniform1i(brightSceneLoc, 0)
        GLES30.glUniform1f(brightThreshLoc, if (isHdrBuffer) 0.90f else 0.76f)
        quad.draw()

        GLES30.glUseProgram(blurProg)
        GLES30.glUniform1i(blurInputLoc, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboB)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA)
        GLES30.glUniform2f(blurStepLoc, 1.45f / bloomW, 0f)
        quad.draw()

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomFboA)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexB)
        GLES30.glUniform2f(blurStepLoc, 0f, 1.45f / bloomH)
        quad.draw()

        // Stage 2 (Ultra): Eighth-Res Wide Silky Bloom Halo for cinematic chandeliers & sunlit caustics
        if (isUltra) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomWideFboB)
            GLES30.glViewport(0, 0, bloomWideW, bloomWideH)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA)
            GLES30.glUniform2f(blurStepLoc, 1.85f / bloomWideW, 0f)
            quad.draw()

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, bloomWideFboA)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomWideTexB)
            GLES30.glUniform2f(blurStepLoc, 0f, 1.85f / bloomWideH)
            quad.draw()
        }

        // Final Composite: FXAA 3.11 + SSAO + Multi-Scale Bloom + Tropical ACES + Dithering
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(compProg)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneColorTex)
        GLES30.glUniform1i(compSceneLoc, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTexA)
        GLES30.glUniform1i(compBloomLoc, 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (isUltra) bloomWideTexA else bloomTexA)
        GLES30.glUniform1i(compBloomWideLoc, 2)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (ssaoReady) ssaoTexA else bloomTexA)
        GLES30.glUniform1i(compSsaoLoc, 3)

        GLES30.glUniform2f(compInvResLoc, 1f / width.toFloat(), 1f / height.toFloat())
        GLES30.glUniform1f(compBloomStrengthLoc, if (isUltra) 0.46f else 0.34f)
        GLES30.glUniform1f(compHasWideBloomLoc, if (isUltra) 1f else 0f)
        GLES30.glUniform1f(compSsaoStrengthLoc, if (ssaoReady) (if (isUltra) 0.85f else 0.68f) else 0f)
        GLES30.glUniform1f(compSubmergedLoc, if (submerged) 1f else 0f)
        GLES30.glUniform1f(compTimeLoc, time)
        quad.draw()

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
    }

    private fun destroyShadowFbo() {
        if (shadowFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
        if (shadowDepthTex != 0) GLES30.glDeleteTextures(1, intArrayOf(shadowDepthTex), 0)
        shadowFbo = 0; shadowDepthTex = 0; shadowReady = false
    }

    private fun destroyReflFbo() {
        if (reflFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(reflFbo), 0)
        if (reflColorTex != 0) GLES30.glDeleteTextures(1, intArrayOf(reflColorTex), 0)
        if (reflDepthRb != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(reflDepthRb), 0)
        reflFbo = 0; reflColorTex = 0; reflDepthRb = 0; reflReady = false
    }

    private fun destroySceneFbo() {
        if (sceneFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(sceneFbo), 0)
        if (sceneColorTex != 0) GLES30.glDeleteTextures(1, intArrayOf(sceneColorTex), 0)
        if (sceneDepthTex != 0) GLES30.glDeleteTextures(1, intArrayOf(sceneDepthTex), 0)
        if (sceneDepthRb != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(sceneDepthRb), 0)
        sceneFbo = 0; sceneColorTex = 0; sceneDepthTex = 0; sceneDepthRb = 0
        hasReadableDepth = false
    }

    fun release() {
        destroyShadowFbo()
        destroyReflFbo()
        destroySceneFbo()
        val fbos = intArrayOf(ssaoFboA, ssaoFboB, bloomFboA, bloomFboB, bloomWideFboA, bloomWideFboB)
            .filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES30.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = intArrayOf(refractionTex, ssaoTexA, ssaoTexB, bloomTexA, bloomTexB, bloomWideTexA, bloomWideTexB)
            .filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)
        refractionTex = 0
        ssaoFboA = 0; ssaoTexA = 0; ssaoFboB = 0; ssaoTexB = 0; ssaoReady = false
        bloomFboA = 0; bloomTexA = 0; bloomFboB = 0; bloomTexB = 0
        bloomWideFboA = 0; bloomWideTexA = 0; bloomWideFboB = 0; bloomWideTexB = 0
        ready = false
    }
}
