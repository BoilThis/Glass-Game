package com.example.glassestate.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import com.example.R
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

data class MaterialTextures(
    val albedoId: Int,
    val normalId: Int
)

/**
 * Loads our 5 bundled photorealistic high-resolution architectural & ocean textures from
 * res/drawable, automatically synthesizes crisp 512x512 Sobel tangent-space normal maps and
 * packed surface roughness channels, and provides procedural carbon weave, museum art canvas,
 * and a warm-gallery/turquoise-ocean reflection cubemap.
 */
class ProceduralTextures(context: Context) {

    val alabaster: MaterialTextures     // Honed Roman Travertine stone wall panels
    val marble: MaterialTextures        // Italian Calacatta Gold polished marble + brass seams
    val walnut: MaterialTextures        // Smoked dark walnut fluted acoustic wall slats
    val champagne: MaterialTextures     // Brushed champagne bronze architectural cladding
    val carbon: MaterialTextures        // Fine tactical carbon-graphite weave
    val tunnelStripe: MaterialTextures  // Crisp travertine with dark obsidian & cyan transit inlay
    val galleryArt: MaterialTextures    // Framed museum-grade gold-leaf & turquoise abstract canvas
    val reefRock: MaterialTextures      // Organic weathered ocean limestone, fissures & mossy basalt rock
    val oceanSand: MaterialTextures     // Current-rippled sunlit ocean floor sand & shell grit
    val marineFlora: MaterialTextures   // Organic botanical midrib venation & coral polyp micro-relief
    val envCubemapId: Int               // 6-face luxury gallery & ocean specular cubemap
    val waterNormalId: Int              // Seamless tileable multi-octave capillary wave normal map
    val causticFoamTexId: Int           // Seamless Worley Voronoi caustics (RG) + cellular aerated foam (BA)

    init {
        marble = loadPhotoPbrMaterial(
            context, R.drawable.img_tex_calacatta_marble_1796791489613,
            size = 256, baseRough = 0.09f, grooveRoughBoost = 0.52f, normalStrength = 2.6f
        )
        alabaster = loadPhotoPbrMaterial(
            context, R.drawable.img_tex_travertine_wall_1796791490393,
            size = 256, baseRough = 0.42f, grooveRoughBoost = 0.36f, normalStrength = 3.2f
        )
        walnut = loadPhotoPbrMaterial(
            context, R.drawable.img_tex_walnut_slats_1796791490840,
            size = 256, baseRough = 0.38f, grooveRoughBoost = 0.50f, normalStrength = 5.2f
        )
        champagne = loadPhotoPbrMaterial(
            context, R.drawable.img_tex_brushed_bronze_1796791490909,
            size = 256, baseRough = 0.22f, grooveRoughBoost = 0.35f, normalStrength = 2.8f
        )
        carbon = generateCarbonWeave(128)
        tunnelStripe = generateTunnelPanel(128)
        galleryArt = generateGalleryArtwork(128)
        reefRock = generateReefRock(128)
        oceanSand = generateOceanSand(128)
        marineFlora = generateMarineFlora(128)
        envCubemapId = generateLuxuryCubemap(128)
        waterNormalId = generateSeamlessWaterNormals(128)
        causticFoamTexId = generateVoronoiCausticsAndFoam(128)
    }

    fun release() {
        val ids = intArrayOf(
            alabaster.albedoId, alabaster.normalId,
            marble.albedoId, marble.normalId,
            walnut.albedoId, walnut.normalId,
            champagne.albedoId, champagne.normalId,
            carbon.albedoId, carbon.normalId,
            tunnelStripe.albedoId, tunnelStripe.normalId,
            galleryArt.albedoId, galleryArt.normalId,
            reefRock.albedoId, reefRock.normalId,
            oceanSand.albedoId, oceanSand.normalId,
            marineFlora.albedoId, marineFlora.normalId,
            envCubemapId,
            waterNormalId,
            causticFoamTexId
        )
        GLES30.glDeleteTextures(ids.size, ids, 0)
    }

    /**
     * Decodes a bundled high-res photographic texture, resamples cleanly to [size]x[size],
     * derives a perceptual heightfield for Sobel tangent-space normal mapping, and packs
     * micro-roughness into the albedo alpha channel.
     */
    private fun loadPhotoPbrMaterial(
        context: Context,
        resId: Int,
        size: Int,
        baseRough: Float,
        grooveRoughBoost: Float,
        normalStrength: Float
    ): MaterialTextures {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val raw = BitmapFactory.decodeResource(context.resources, resId, opts)
        val bmp = if (raw != null) {
            if (raw.width == size && raw.height == size) raw
            else Bitmap.createScaledBitmap(raw, size, size, true).also { raw.recycle() }
        } else {
            return generateCarbonWeave(256)
        }

        val pixels = IntArray(size * size)
        bmp.getPixels(pixels, 0, size, 0, 0, size, size)
        bmp.recycle()

        val albedo = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val luma = r * 0.299f + g * 0.587f + b * 0.114f
            heights[i] = luma

            // Darker grooves/pores/slat gaps become rougher; bright polished faces stay glossy
            val rough = (baseRough + (1f - luma).coerceIn(0f, 1f) * grooveRoughBoost).coerceIn(0.06f, 0.94f)
            val idx = i * 4
            albedo[idx] = ((r * 255f).toInt().coerceIn(0, 255)).toByte()
            albedo[idx + 1] = ((g * 255f).toInt().coerceIn(0, 255)).toByte()
            albedo[idx + 2] = ((b * 255f).toInt().coerceIn(0, 255)).toByte()
            albedo[idx + 3] = ((rough * 255f).toInt().coerceIn(0, 255)).toByte()
        }

        return MaterialTextures(
            albedoId = uploadTexture2D(size, size, albedo, wrapRepeat = true),
            normalId = uploadTexture2D(size, size, buildSobelNormalMap(size, heights, normalStrength), wrapRepeat = true)
        )
    }

    private fun hash2(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0x7FFFFFFF) / 2147483647f
    }

    private fun generateCarbonWeave(size: Int): MaterialTextures {
        val albedo = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)

        for (y in 0 until size) {
            for (x in 0 until size) {
                val cellX = (x / 4) and 1
                val cellY = (y / 4) and 1
                val diag = ((x + y) / 4) and 1
                val fx = (x % 4) / 4f
                val fy = (y % 4) / 4f
                val weave = if (diag == 0) sin(fx * PI.toFloat()) else sin(fy * PI.toFloat())
                val grain = (hash2(x, y) - 0.5f) * 0.02f
                val base = 0.11f + weave * 0.055f + (if (cellX == cellY) 0.015f else 0f) + grain

                val idx = (y * size + x) * 4
                albedo[idx] = ((base * 0.94f).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 1] = ((base * 1.00f).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 2] = ((base * 1.08f).coerceIn(0f, 1f) * 255f).toInt().toByte()
                val rough = (0.24f + (1f - weave) * 0.24f).coerceIn(0.16f, 0.55f)
                albedo[idx + 3] = (rough * 255f).toInt().toByte()
                heights[y * size + x] = weave * 0.5f + grain
            }
        }
        return MaterialTextures(
            uploadTexture2D(size, size, albedo, wrapRepeat = true),
            uploadTexture2D(size, size, buildSobelNormalMap(size, heights, 3.0f), wrapRepeat = true)
        )
    }

    private fun generateTunnelPanel(size: Int): MaterialTextures {
        val albedo = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val gx = (u * 2f) % 1f
                val seam = if (minOf(gx, 1f - gx) < 0.015f) 0.65f else 1f
                val grain = (hash2(x, y) - 0.5f) * 0.025f
                // Warm ivory travertine upper, brushed bronze trim band, dark smoked slate lower dado
                val (r, g, b, rough, h) = when {
                    v < 0.22f -> floatArrayOf(0.16f + grain, 0.15f + grain, 0.16f + grain, 0.42f, 0.55f)
                    v in 0.22f..0.255f -> floatArrayOf(0.84f, 0.71f, 0.46f, 0.18f, 0.96f)
                    v in 0.58f..0.605f -> floatArrayOf(0.18f, 0.78f, 0.86f, 0.14f, 0.92f)
                    else -> floatArrayOf(0.90f + grain, 0.88f + grain, 0.84f + grain, 0.36f, 0.80f)
                }
                val idx = (y * size + x) * 4
                albedo[idx] = ((r * seam).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 1] = ((g * seam).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 2] = ((b * seam).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 3] = (rough * 255f).toInt().toByte()
                heights[y * size + x] = h * seam
            }
        }
        return MaterialTextures(
            uploadTexture2D(size, size, albedo, wrapRepeat = true),
            uploadTexture2D(size, size, buildSobelNormalMap(size, heights, 3.2f), wrapRepeat = true)
        )
    }

    /** Museum-grade abstract luxury gallery canvas: deep marine indigo, ivory brushstroke & gold leaf arcs. */
    private fun generateGalleryArtwork(size: Int): MaterialTextures {
        val albedo = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val canvasGrain = (sin(x * 1.4f) * cos(y * 1.4f)) * 0.02f
                val wave1 = sin(u * 4.5f + v * 2.2f + sin(v * 6f) * 0.6f)
                val wave2 = cos(u * 3.1f - v * 5.2f)
                val goldRibbon = exp(-((v - (0.52f + 0.16f * sin(u * 5.4f))) * 14f).let { it * it })
                val ivorySweep = exp(-((v - (0.34f - 0.12f * cos(u * 4.2f))) * 7f).let { it * it })

                var r = 0.07f + 0.06f * (wave1 * 0.5f + 0.5f)
                var g = 0.22f + 0.16f * (wave2 * 0.5f + 0.5f)
                var b = 0.30f + 0.20f * (wave1 * 0.5f + 0.5f)

                r = r * (1f - ivorySweep * 0.85f) + 0.94f * ivorySweep * 0.85f
                g = g * (1f - ivorySweep * 0.85f) + 0.91f * ivorySweep * 0.85f
                b = b * (1f - ivorySweep * 0.85f) + 0.85f * ivorySweep * 0.85f

                r = r * (1f - goldRibbon) + 0.96f * goldRibbon
                g = g * (1f - goldRibbon) + 0.78f * goldRibbon
                b = b * (1f - goldRibbon) + 0.36f * goldRibbon

                val idx = (y * size + x) * 4
                albedo[idx] = ((r + canvasGrain).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 1] = ((g + canvasGrain).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 2] = ((b + canvasGrain).coerceIn(0f, 1f) * 255f).toInt().toByte()
                albedo[idx + 3] = ((0.55f - goldRibbon * 0.35f).coerceIn(0.15f, 0.75f) * 255f).toInt().toByte()
                heights[y * size + x] = 0.4f + goldRibbon * 0.5f + ivorySweep * 0.25f + canvasGrain * 2f
            }
        }
        return MaterialTextures(
            uploadTexture2D(size, size, albedo, wrapRepeat = false),
            uploadTexture2D(size, size, buildSobelNormalMap(size, heights, 2.4f), wrapRepeat = false)
        )
    }

    /**
     * Tileable organic weathered ocean reef rock: isotropic 2D domain-warped fBm limestone,
     * irregular natural fracture pockets, porous coral pitting, and mottled olive-moss patina
     * with zero repeating horizontal stripes.
     */
    private fun generateReefRock(size: Int): MaterialTextures {
        val albedo = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size

                // Isotropic domain warp breaks up any axis alignment cleanly
                val warpX = periodicNoise(u * 3f + 0.17f, v * 3f + 0.41f, 3)
                val warpY = periodicNoise(u * 3f + 0.63f, v * 3f + 0.19f, 3)
                val wu = ((u + (warpX - 0.5f) * 0.24f) % 1f + 1f) % 1f
                val wv = ((v + (warpY - 0.5f) * 0.24f) % 1f + 1f) % 1f

                val nLow = periodicNoise(wu * 4f, wv * 4f, 4)
                val nMid = periodicNoise(wu * 8f, wv * 8f, 8)
                val nFine = periodicNoise(wu * 16f, wv * 16f, 16)
                val nMicro = periodicNoise(u * 32f, v * 32f, 32)
                val nAlt = periodicNoise(((wu + 0.37f) % 1f) * 6f, ((wv + 0.71f) % 1f) * 6f, 6)

                // Irregular curved erosion fractures via ridged multi-scale noise (no linear stripes)
                val ridgeLow = exp(-abs(nLow - 0.49f) * 18f)
                val ridgeAlt = exp(-abs(nAlt - 0.52f) * 20f)
                val creviceMask = (ridgeLow * 0.42f + ridgeAlt * 0.34f).coerceIn(0f, 0.72f)

                // Porous marine limestone micro-pitting
                val pit = if (nFine < 0.32f) (0.32f - nFine) * 1.15f else 0f

                // Rich multi-octave relief heightfield
                val fbm = nLow * 0.42f + nMid * 0.28f + nFine * 0.19f + nMicro * 0.11f
                val h = (0.32f + fbm * 0.62f - creviceMask * 0.38f - pit * 0.22f).coerceIn(0.06f, 1f)

                // Natural mottled mossy algae and mineral pockets
                val moss = ((nAlt * 0.58f + nMid * 0.42f - 0.44f) * 2.1f + creviceMask * 0.28f)
                    .coerceIn(0f, 1f)
                val mineralLight = ((nLow * 0.5f + nFine * 0.5f - 0.55f) * 1.6f).coerceIn(0f, 0.25f)

                val baseVal = (0.48f + h * 0.44f + mineralLight - creviceMask * 0.24f).coerceIn(0.20f, 0.96f)
                val r = (baseVal * (1f - moss * 0.24f)).coerceIn(0f, 1f)
                val g = (baseVal * (1f + moss * 0.05f)).coerceIn(0f, 1f)
                val b = (baseVal * (1f - moss * 0.16f)).coerceIn(0f, 1f)
                val rough = (0.70f + (1f - h) * 0.22f + nMicro * 0.06f).coerceIn(0.56f, 0.96f)

                val idx = (y * size + x) * 4
                albedo[idx] = (r * 255f).toInt().toByte()
                albedo[idx + 1] = (g * 255f).toInt().toByte()
                albedo[idx + 2] = (b * 255f).toInt().toByte()
                albedo[idx + 3] = (rough * 255f).toInt().toByte()
                heights[y * size + x] = h
            }
        }
        return MaterialTextures(
            uploadTexture2D(size, size, albedo, wrapRepeat = true),
            uploadTexture2D(size, size, buildSobelNormalMap(size, heights, 4.2f), wrapRepeat = true)
        )
    }

    /**
     * Tileable sunlit current-rippled ocean seafloor sand with subtle cross-ripples & coral shell grit.
     */
    private fun generateOceanSand(size: Int): MaterialTextures {
        val albedo = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)
        val twoPi = (2.0 * PI).toFloat()

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val warp = (periodicNoise(u * 4f, v * 4f, 4) - 0.5f) * 0.22f
                val mainRipple = sin((u * 6f + v * 2f + warp) * twoPi)
                // Asymmetric wind/current sand crest profile
                val crest = (mainRipple + 0.24f * sin((u * 12f + v * 4f + warp * 2f) * twoPi)) * 0.5f + 0.5f
                val cross = sin((u * 2f - v * 5f + warp) * twoPi) * 0.5f + 0.5f
                val grit = periodicNoise(u * 32f, v * 32f, 32)
                val shell = if (hash2(x * 3, y * 5) > 0.965f) 0.12f else 0f

                val h = (crest * 0.62f + cross * 0.20f + grit * 0.18f).coerceIn(0f, 1f)
                val valBase = (0.74f + crest * 0.16f + (grit - 0.5f) * 0.10f + shell).coerceIn(0.45f, 0.98f)
                val r = (valBase * 1.02f).coerceIn(0f, 1f)
                val g = (valBase * 0.99f).coerceIn(0f, 1f)
                val b = (valBase * 0.93f).coerceIn(0f, 1f)
                val rough = (0.78f + (1f - crest) * 0.14f).coerceIn(0.65f, 0.95f)

                val idx = (y * size + x) * 4
                albedo[idx] = (r * 255f).toInt().toByte()
                albedo[idx + 1] = (g * 255f).toInt().toByte()
                albedo[idx + 2] = (b * 255f).toInt().toByte()
                albedo[idx + 3] = (rough * 255f).toInt().toByte()
                heights[y * size + x] = h
            }
        }
        return MaterialTextures(
            uploadTexture2D(size, size, albedo, wrapRepeat = true),
            uploadTexture2D(size, size, buildSobelNormalMap(size, heights, 3.6f), wrapRepeat = true)
        )
    }

    /**
     * Tileable organic marine flora & reef coral texture: botanical longitudinal midrib veins,
     * fine lateral cellular striations, and porous coral polyp micro-relief.
     */
    private fun generateMarineFlora(size: Int): MaterialTextures {
        val albedo = ByteArray(size * size * 4)
        val heights = FloatArray(size * size)
        val twoPi = (2.0 * PI).toFloat()

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val centerDist = abs(u - 0.5f) * 2f
                val midrib = exp(-centerDist * centerDist * 28f)
                val lateralVein = (sin((v * 14f + centerDist * 6f) * twoPi) * 0.5f + 0.5f) * 0.35f
                val longStriation = sin(u * 18f * twoPi) * 0.5f + 0.5f
                val cellular = periodicNoise(u * 20f, v * 20f, 20)

                val h = (0.35f + midrib * 0.38f + lateralVein * 0.30f + longStriation * 0.14f + cellular * 0.18f)
                    .coerceIn(0f, 1f)
                val tint = (0.72f + midrib * 0.20f + lateralVein * 0.14f + (cellular - 0.5f) * 0.16f).coerceIn(0.42f, 1f)
                val rough = (0.38f + (1f - midrib) * 0.22f + cellular * 0.16f).coerceIn(0.26f, 0.80f)

                val idx = (y * size + x) * 4
                albedo[idx] = (tint * 0.96f * 255f).toInt().toByte()
                albedo[idx + 1] = (tint * 1.00f * 255f).toInt().toByte()
                albedo[idx + 2] = (tint * 0.94f * 255f).toInt().toByte()
                albedo[idx + 3] = (rough * 255f).toInt().toByte()
                heights[y * size + x] = h
            }
        }
        return MaterialTextures(
            uploadTexture2D(size, size, albedo, wrapRepeat = true),
            uploadTexture2D(size, size, buildSobelNormalMap(size, heights, 3.2f), wrapRepeat = true)
        )
    }

    private fun buildSobelNormalMap(size: Int, h: FloatArray, strength: Float): ByteArray {
        val out = ByteArray(size * size * 4)
        for (y in 0 until size) {
            val ym = (y - 1 + size) % size
            val yp = (y + 1) % size
            for (x in 0 until size) {
                val xm = (x - 1 + size) % size
                val xp = (x + 1) % size
                val tl = h[ym * size + xm]; val t = h[ym * size + x]; val tr = h[ym * size + xp]
                val l = h[y * size + xm]; val r = h[y * size + xp]
                val bl = h[yp * size + xm]; val b = h[yp * size + x]; val br = h[yp * size + xp]

                val dx = ((tr + 2f * r + br) - (tl + 2f * l + bl)) * strength * 0.25f
                val dy = ((bl + 2f * b + br) - (tl + 2f * t + tr)) * strength * 0.25f
                var nx = -dx
                var ny = -dy
                var nz = 1f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                nx *= invLen; ny *= invLen; nz *= invLen

                val idx = (y * size + x) * 4
                out[idx] = ((nx * 0.5f + 0.5f) * 255f).toInt().toByte()
                out[idx + 1] = ((ny * 0.5f + 0.5f) * 255f).toInt().toByte()
                out[idx + 2] = ((nz * 0.5f + 0.5f) * 255f).toInt().toByte()
                out[idx + 3] = 255.toByte()
            }
        }
        return out
    }

    private fun uploadTexture2D(w: Int, h: Int, rgba: ByteArray, wrapRepeat: Boolean): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        val wrap = if (wrapRepeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)

        val buf = ByteBuffer.allocateDirect(rgba.size).put(rgba)
        buf.position(0)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf
        )
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        return ids[0]
    }

    /**
     * Synthesizes a high-contrast luxury gallery & underwater ocean reflection cubemap:
     * Warm recessed chandelier ceiling cove lights (+Y), deep ocean turquoise light horizon (±X),
     * warm smoked-walnut & travertine gallery walls (±Z), and subtle veined marble floor bounce (-Y).
     */
    private fun generateLuxuryCubemap(size: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, ids[0])

        val faces = intArrayOf(
            GLES30.GL_TEXTURE_CUBE_MAP_POSITIVE_X,
            GLES30.GL_TEXTURE_CUBE_MAP_NEGATIVE_X,
            GLES30.GL_TEXTURE_CUBE_MAP_POSITIVE_Y,
            GLES30.GL_TEXTURE_CUBE_MAP_NEGATIVE_Y,
            GLES30.GL_TEXTURE_CUBE_MAP_POSITIVE_Z,
            GLES30.GL_TEXTURE_CUBE_MAP_NEGATIVE_Z
        )

        val pixels = ByteArray(size * size * 4)
        for (f in 0 until 6) {
            for (y in 0 until size) {
                val v = (y + 0.5f) / size * 2f - 1f
                for (x in 0 until size) {
                    val u = (x + 0.5f) / size * 2f - 1f
                    var dx = 0f; var dy = 0f; var dz = 0f
                    when (f) {
                        0 -> { dx = 1f; dy = -v; dz = -u }
                        1 -> { dx = -1f; dy = -v; dz = u }
                        2 -> { dx = u; dy = 1f; dz = v }
                        3 -> { dx = u; dy = -1f; dz = -v }
                        4 -> { dx = u; dy = -v; dz = 1f }
                        5 -> { dx = -u; dy = -v; dz = -1f }
                    }
                    val inv = 1f / sqrt(dx * dx + dy * dy + dz * dz)
                    dx *= inv; dy *= inv; dz *= inv

                    val r: Float; val g: Float; val b: Float
                    if (dy > 0.26f) {
                        // Radiant sunlit Snell's Window overhead + warm luxury champagne ceiling coffers
                        val strip = exp(-((abs(dx) - 0.36f) * 16f).let { it * it })
                        val spotRing = exp(-((sqrt(dx * dx + dz * dz) - 0.26f) * 12f).let { it * it }) * 0.90f
                        val sunSpot = exp(-(((dx - 0.22f) * (dx - 0.22f) + (dz - 0.18f) * (dz - 0.18f)) * 10f))
                        val glow = (strip + spotRing).coerceIn(0f, 1f)
                        r = 0.26f + glow * 0.72f + sunSpot * 0.42f
                        g = 0.36f + glow * 0.62f + sunSpot * 0.48f
                        b = 0.42f + glow * 0.50f + sunSpot * 0.44f
                    } else if (dy < -0.22f) {
                        val tile = if (((floor(dx * 5f) + floor(dz * 5f)).toInt() and 1) == 0) 0.06f else 0f
                        r = 0.24f + tile
                        g = 0.36f + tile
                        b = 0.42f + tile
                    } else {
                        // Hyper-vibrant sunlit tropical reef turquoise bays on ±X, warm sunlit travertine on ±Z
                        val sideOcean = abs(dx)
                        val sunBand = exp(-((dy - 0.16f) * 6.5f).let { it * it })
                        r = 0.42f * (1f - sideOcean * 0.74f) + 0.10f * sideOcean + sunBand * 0.38f
                        g = 0.40f * (1f - sideOcean * 0.16f) + 0.74f * sideOcean + sunBand * 0.48f
                        b = 0.35f * (1f - sideOcean * 0.08f) + 0.86f * sideOcean + sunBand * 0.44f
                    }
                    val idx = (y * size + x) * 4
                    pixels[idx] = (r.coerceIn(0f, 1f) * 255f).toInt().toByte()
                    pixels[idx + 1] = (g.coerceIn(0f, 1f) * 255f).toInt().toByte()
                    pixels[idx + 2] = (b.coerceIn(0f, 1f) * 255f).toInt().toByte()
                    pixels[idx + 3] = 255.toByte()
                }
            }
            val buf = ByteBuffer.allocateDirect(pixels.size).put(pixels)
            buf.position(0)
            GLES30.glTexImage2D(
                faces[f], 0, GLES30.GL_RGBA8, size, size, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf
            )
        }
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_CUBE_MAP)
        return ids[0]
    }

    /**
     * Synthesizes a seamless periodic tileable tangent-space water micro-ripple normal map
     * from 14 non-axis-aligned harmonic wave octaves + smooth periodic value noise.
     */
    private fun generateSeamlessWaterNormals(size: Int): Int {
        val heights = FloatArray(size * size)
        val twoPi = (2.0 * PI).toFloat()

        // Integer wave vectors (kx, ky, amp, phase) guarantee exact seamless periodicity at 0..1!
        val waves = arrayOf(
            floatArrayOf(2f, 1f, 0.28f, 0.4f),
            floatArrayOf(-1f, 3f, 0.22f, 1.7f),
            floatArrayOf(3f, -2f, 0.18f, 2.9f),
            floatArrayOf(-4f, -1f, 0.14f, 0.8f),
            floatArrayOf(2f, 5f, 0.12f, 4.1f),
            floatArrayOf(-5f, 3f, 0.10f, 2.2f),
            floatArrayOf(6f, -4f, 0.085f, 5.0f),
            floatArrayOf(-3f, -7f, 0.072f, 1.3f),
            floatArrayOf(8f, 3f, 0.058f, 3.6f),
            floatArrayOf(-7f, 6f, 0.048f, 0.9f),
            floatArrayOf(5f, -9f, 0.040f, 4.7f),
            floatArrayOf(-11f, -4f, 0.032f, 2.5f),
            floatArrayOf(9f, 10f, 0.024f, 1.1f),
            floatArrayOf(-13f, 7f, 0.019f, 3.9f)
        )

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                var h = 0f
                for (w in waves) {
                    val ph = (w[0] * u + w[1] * v) * twoPi + w[3]
                    // Steepened trochoidal ridge profile mimics real capillary surface tension
                    val s = sin(ph)
                    h += (s + 0.22f * s * abs(s)) * w[2]
                }
                // Subtle tileable high-frequency periodic value noise
                h += periodicNoise(u * 16f, v * 16f, 16) * 0.065f
                heights[y * size + x] = h
            }
        }
        return uploadTexture2D(size, size, buildSobelNormalMap(size, heights, 4.2f), wrapRepeat = true)
    }

    /**
     * Synthesizes a seamless tileable Worley Voronoi caustic & aerated cellular foam texture:
     * R = crisp primary Voronoi caustic ridge network (F2 - F1 sharp optical filaments)
     * G = finer secondary Voronoi caustic web (for dual-layer animated interference!)
     * B = lacy aerated whitewater foam cells
     * A = organic cloud modulation for shoreline froth
     */
    private fun generateVoronoiCausticsAndFoam(size: Int): Int {
        val rgba = ByteArray(size * size * 4)

        fun buildGridPoints(cells: Int, seedOffset: Int): FloatArray {
            val pts = FloatArray(cells * cells * 2)
            for (cy in 0 until cells) {
                for (cx in 0 until cells) {
                    val idx = (cy * cells + cx) * 2
                    pts[idx] = cx + 0.12f + hash2(cx + seedOffset, cy + seedOffset * 3) * 0.76f
                    pts[idx + 1] = cy + 0.12f + hash2(cx * 7 + seedOffset + 19, cy * 13 + seedOffset) * 0.76f
                }
            }
            return pts
        }

        fun worleyEdge(u: Float, v: Float, cells: Int, pts: FloatArray): Pair<Float, Float> {
            val gx = u * cells
            val gy = v * cells
            val ix = floor(gx).toInt()
            val iy = floor(gy).toInt()
            var d1 = 99f
            var d2 = 99f
            for (oy in -1..1) {
                val ny = ((iy + oy) % cells + cells) % cells
                val wrapY = if (iy + oy < 0) -cells.toFloat() else if (iy + oy >= cells) cells.toFloat() else 0f
                for (ox in -1..1) {
                    val nx = ((ix + ox) % cells + cells) % cells
                    val wrapX = if (ix + ox < 0) -cells.toFloat() else if (ix + ox >= cells) cells.toFloat() else 0f
                    val idx = (ny * cells + nx) * 2
                    val px = pts[idx] + wrapX
                    val py = pts[idx + 1] + wrapY
                    val dx = px - gx
                    val dy = py - gy
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist < d1) {
                        d2 = d1
                        d1 = dist
                    } else if (dist < d2) {
                        d2 = dist
                    }
                }
            }
            return d1 to (d2 - d1)
        }

        val ptsPrimary = buildGridPoints(6, 17)
        val ptsSecondary = buildGridPoints(10, 83)
        val ptsFoam = buildGridPoints(14, 211)

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val (_, e1) = worleyEdge(u, v, 6, ptsPrimary)
                val (_, e2) = worleyEdge(u, v, 10, ptsSecondary)
                val (dFoam, eFoam) = worleyEdge(u, v, 14, ptsFoam)

                // Sharp optical caustic filament along Voronoi cell ridges (where F2 - F1 -> 0)
                val caustic1 = exp(-e1 * 11.5f).coerceIn(0f, 1f)
                val caustic2 = exp(-e2 * 10.0f).coerceIn(0f, 1f)
                // Lacy cellular foam webbing (bright along bubble walls, hollow inside big bubbles)
                val foamWeb = (exp(-eFoam * 7.5f) * 0.78f + (1f - (dFoam * 1.4f).coerceIn(0f, 1f)) * 0.28f).coerceIn(0f, 1f)
                val foamCloud = (periodicNoise(u * 8f, v * 8f, 8) * 0.65f + periodicNoise(u * 16f, v * 16f, 16) * 0.35f)
                    .coerceIn(0f, 1f)

                val idx = (y * size + x) * 4
                rgba[idx] = (caustic1 * 255f).toInt().toByte()
                rgba[idx + 1] = (caustic2 * 255f).toInt().toByte()
                rgba[idx + 2] = (foamWeb * 255f).toInt().toByte()
                rgba[idx + 3] = (foamCloud * 255f).toInt().toByte()
            }
        }
        return uploadTexture2D(size, size, rgba, wrapRepeat = true)
    }

    private fun periodicNoise(x: Float, y: Float, period: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)
        val x0 = ((ix % period) + period) % period
        val x1 = (x0 + 1) % period
        val y0 = ((iy % period) + period) % period
        val y1 = (y0 + 1) % period
        val v00 = hash2(x0, y0)
        val v10 = hash2(x1, y0)
        val v01 = hash2(x0, y1)
        val v11 = hash2(x1, y1)
        val a = v00 + (v10 - v00) * sx
        val b = v01 + (v11 - v01) * sx
        return a + (b - a) * sy
    }
}
