package com.example.glassestate.render

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GlMesh(
    val vao: Int,
    val vbo: Int,
    val vertexCount: Int
) {
    fun draw() {
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
    }

    fun release() {
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
    }
}

/**
 * High-detail sculpted procedural 3D geometry library:
 * beveled architectural blocks, fluted columns, curved arches, spheres, capsules, torus rings,
 * tapered armor/weapon plates, octagonal precision barrels, hollow picture/optic frames,
 * sculpted reef cliffs, tiered architectural planters, inward 360° ocean sky dome,
 * volumetric scanning cones, crystal shards, subdivided water, and fullscreen quad.
 */
class MeshLibrary {
    val cube: GlMesh
    val beveledBox: GlMesh
    val cylinder: GlMesh
    val flutedColumn: GlMesh
    val sphere: GlMesh
    val capsule: GlMesh
    val torusRing: GlMesh
    val scanCone: GlMesh
    val archRib: GlMesh
    val shard: GlMesh
    val shardPoly: GlMesh
    val shardCube: GlMesh
    val shardWedge: GlMesh
    val shatteredHexRim: GlMesh
    val shatteredRectRim: GlMesh
    val waterGrid: GlMesh
    val fullscreenQuad: GlMesh
    val skyDome: GlMesh
    val reefRock: GlMesh
    val taperedPlate: GlMesh
    val octaBarrel: GlMesh
    val planterTree: GlMesh
    val hollowFrame: GlMesh
    val ovalBasin: GlMesh
    val lampShade: GlMesh
    val breachArcRibbon: GlMesh
    val exteriorSuctionFunnel: GlMesh
    val hexApertureCore: GlMesh
    val ceilingCascade: GlMesh
    val oceanCanopy: GlMesh
    val hexPane: GlMesh
    val plungeCollar: GlMesh
    val floorGeyserDome: GlMesh
    val doorwaySurgeCrest: GlMesh
    val fishMesh: GlMesh
    val mantaRayMesh: GlMesh
    val kelpCluster: GlMesh
    val seagrassTuft: GlMesh
    val coralStaghorn: GlMesh
    val coralBrain: GlMesh
    val coralFan: GlMesh
    val anemoneCluster: GlMesh
    val seabedMound: GlMesh
    val loungeChair: GlMesh
    val curvedFaucet: GlMesh
    val botanicalVase: GlMesh
    val tablewareSet: GlMesh
    val pendantCluster: GlMesh
    val hexHubNode: GlMesh
    val reefArch: GlMesh
    val basaltCluster: GlMesh
    val boulderCluster: GlMesh
    val coralTable: GlMesh
    val tubeSponge: GlMesh
    val seaFern: GlMesh
    val seaTurtleMesh: GlMesh
    val seabedTerrain: GlMesh

    init {
        cube = uploadInterleaved(buildUnitCube())
        beveledBox = uploadInterleaved(buildBeveledBox(0.06f))
        cylinder = uploadInterleaved(buildCylinder(24, fluted = false))
        flutedColumn = uploadInterleaved(buildCylinder(32, fluted = true))
        sphere = uploadInterleaved(buildSphere(22, 14, inward = false))
        capsule = uploadInterleaved(buildCapsule(16, 6, 0.34f, 0.32f))
        torusRing = uploadInterleaved(buildTorus(32, 12, 0.42f, 0.08f))
        scanCone = uploadInterleaved(buildOpenCone(20))
        archRib = uploadInterleaved(buildArchRib(18))
        shard = uploadInterleaved(buildTriangularShard())
        shardPoly = uploadInterleaved(OrganicMeshBuilders.buildPolyShard())
        shardCube = uploadInterleaved(OrganicMeshBuilders.buildCubeShard())
        shardWedge = uploadInterleaved(OrganicMeshBuilders.buildWedgeShard())
        shatteredHexRim = uploadInterleaved(OrganicMeshBuilders.buildShatteredHexRim())
        shatteredRectRim = uploadInterleaved(OrganicMeshBuilders.buildShatteredRectRim())
        waterGrid = uploadInterleaved(buildWaterGrid(84))
        fullscreenQuad = uploadInterleaved(buildFullscreenQuad())
        skyDome = uploadInterleaved(buildSphere(32, 16, inward = true))
        reefRock = uploadInterleaved(OrganicMeshBuilders.buildStratifiedReefCliff())
        taperedPlate = uploadInterleaved(buildTaperedPlate())
        octaBarrel = uploadInterleaved(buildCylinder(8, fluted = false))
        planterTree = uploadInterleaved(OrganicMeshBuilders.buildBranchingIndoorTree())
        hollowFrame = uploadInterleaved(buildHollowFrame(0.085f))
        ovalBasin = uploadInterleaved(buildOvalBasin(28))
        lampShade = uploadInterleaved(buildLampShade(20))
        breachArcRibbon = uploadInterleaved(OrganicMeshBuilders.buildBreachJetTube(24, 20))
        exteriorSuctionFunnel = uploadInterleaved(OrganicMeshBuilders.buildExteriorSuctionFunnel(24, 14))
        hexApertureCore = uploadInterleaved(OrganicMeshBuilders.buildHexApertureCore(24, 6))
        ceilingCascade = uploadInterleaved(OrganicMeshBuilders.buildCeilingHexCascade(24, 16))
        oceanCanopy = uploadInterleaved(buildWaterGrid(32))
        hexPane = uploadInterleaved(buildHexPane())
        plungeCollar = uploadInterleaved(buildPlungeCollar(24, 5))
        floorGeyserDome = uploadInterleaved(buildFloorGeyserDome(20, 12))
        doorwaySurgeCrest = uploadInterleaved(buildDoorwaySurgeCrest(14, 12))
        fishMesh = uploadInterleaved(OrganicMeshBuilders.buildReefFish())
        mantaRayMesh = uploadInterleaved(OrganicMeshBuilders.buildMantaRay())
        kelpCluster = uploadInterleaved(OrganicMeshBuilders.buildKelpCluster())
        seagrassTuft = uploadInterleaved(OrganicMeshBuilders.buildSeagrassTuft())
        coralStaghorn = uploadInterleaved(OrganicMeshBuilders.buildCoralStaghorn())
        coralBrain = uploadInterleaved(OrganicMeshBuilders.buildCoralBrain())
        coralFan = uploadInterleaved(OrganicMeshBuilders.buildCoralFan())
        anemoneCluster = uploadInterleaved(OrganicMeshBuilders.buildAnemoneCluster())
        seabedMound = uploadInterleaved(OrganicMeshBuilders.buildSeabedMound())
        loungeChair = uploadInterleaved(OrganicMeshBuilders.buildLoungeChair())
        curvedFaucet = uploadInterleaved(OrganicMeshBuilders.buildCurvedFaucet())
        botanicalVase = uploadInterleaved(OrganicMeshBuilders.buildBotanicalVase())
        tablewareSet = uploadInterleaved(OrganicMeshBuilders.buildTablewareSet())
        pendantCluster = uploadInterleaved(OrganicMeshBuilders.buildPendantCluster())
        hexHubNode = uploadInterleaved(OrganicMeshBuilders.buildHexHubNode())
        reefArch = uploadInterleaved(OrganicMeshBuilders.buildReefArch())
        basaltCluster = uploadInterleaved(OrganicMeshBuilders.buildBasaltCluster())
        boulderCluster = uploadInterleaved(OrganicMeshBuilders.buildBoulderCluster())
        coralTable = uploadInterleaved(OrganicMeshBuilders.buildCoralTable())
        tubeSponge = uploadInterleaved(OrganicMeshBuilders.buildTubeSponge())
        seaFern = uploadInterleaved(OrganicMeshBuilders.buildSeaFern())
        seaTurtleMesh = uploadInterleaved(OrganicMeshBuilders.buildSeaTurtle())
        seabedTerrain = uploadInterleaved(OrganicMeshBuilders.buildContinuousSeabedTerrain())
    }

    fun release() {
        listOf(
            cube, beveledBox, cylinder, flutedColumn, sphere, capsule,
            torusRing, scanCone, archRib, shard, shardPoly, shardCube, shardWedge,
            shatteredHexRim, shatteredRectRim, waterGrid, fullscreenQuad,
            skyDome, reefRock, taperedPlate, octaBarrel, planterTree, hollowFrame,
            ovalBasin, lampShade, breachArcRibbon, exteriorSuctionFunnel, hexApertureCore, ceilingCascade,
            oceanCanopy, hexPane, plungeCollar, floorGeyserDome, doorwaySurgeCrest,
            fishMesh, mantaRayMesh, kelpCluster, seagrassTuft, coralStaghorn,
            coralBrain, coralFan, anemoneCluster, seabedMound, loungeChair,
            curvedFaucet, botanicalVase, tablewareSet, pendantCluster, hexHubNode,
            reefArch, basaltCluster, boulderCluster, coralTable, tubeSponge, seaFern,
            seaTurtleMesh, seabedTerrain
        ).forEach { it.release() }
    }

    private fun uploadInterleaved(data: FloatArray): GlMesh {
        val vaoArr = IntArray(1)
        val vboArr = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoArr, 0)
        GLES30.glGenBuffers(1, vboArr, 0)

        GLES30.glBindVertexArray(vaoArr[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboArr[0])

        val buffer = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(data)
        buffer.position(0)

        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buffer, GLES30.GL_STATIC_DRAW)

        val stride = 8 * 4 // pos(3) + normal(3) + uv(2)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glBindVertexArray(0)
        return GlMesh(vaoArr[0], vboArr[0], data.size / 8)
    }

    private fun emitQuad(
        out: ArrayList<Float>,
        p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray,
        nx: Float, ny: Float, nz: Float
    ) {
        fun v(p: FloatArray, u: Float, vv: Float) {
            out.add(p[0]); out.add(p[1]); out.add(p[2])
            out.add(nx); out.add(ny); out.add(nz)
            out.add(u); out.add(vv)
        }
        v(p0, 0f, 0f); v(p1, 1f, 0f); v(p2, 1f, 1f)
        v(p0, 0f, 0f); v(p2, 1f, 1f); v(p3, 0f, 1f)
    }

    private fun emitQuadAutoNormal(
        out: ArrayList<Float>,
        p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray
    ) {
        val ux = p1[0] - p0[0]; val uy = p1[1] - p0[1]; val uz = p1[2] - p0[2]
        val vx = p2[0] - p0[0]; val vy = p2[1] - p0[1]; val vz = p2[2] - p0[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len
        emitQuad(out, p0, p1, p2, p3, nx, ny, nz)
    }

    private fun emitBoxSub(
        out: ArrayList<Float>,
        cx: Float, cy: Float, cz: Float,
        hx: Float, hy: Float, hz: Float
    ) {
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        emitQuad(out, floatArrayOf(x0, y0, z1), floatArrayOf(x1, y0, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x0, y1, z1), 0f, 0f, 1f)
        emitQuad(out, floatArrayOf(x1, y0, z0), floatArrayOf(x0, y0, z0), floatArrayOf(x0, y1, z0), floatArrayOf(x1, y1, z0), 0f, 0f, -1f)
        emitQuad(out, floatArrayOf(x1, y0, z1), floatArrayOf(x1, y0, z0), floatArrayOf(x1, y1, z0), floatArrayOf(x1, y1, z1), 1f, 0f, 0f)
        emitQuad(out, floatArrayOf(x0, y0, z0), floatArrayOf(x0, y0, z1), floatArrayOf(x0, y1, z1), floatArrayOf(x0, y1, z0), -1f, 0f, 0f)
        emitQuad(out, floatArrayOf(x0, y1, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x1, y1, z0), floatArrayOf(x0, y1, z0), 0f, 1f, 0f)
        emitQuad(out, floatArrayOf(x0, y0, z0), floatArrayOf(x1, y0, z0), floatArrayOf(x1, y0, z1), floatArrayOf(x0, y0, z1), 0f, -1f, 0f)
    }

    private fun buildUnitCube(): FloatArray {
        val out = ArrayList<Float>(36 * 8)
        emitBoxSub(out, 0f, 0f, 0f, 0.5f, 0.5f, 0.5f)
        return out.toFloatArray()
    }

    private fun buildBeveledBox(bevel: Float): FloatArray {
        val out = ArrayList<Float>(120 * 8)
        val o = 0.5f
        val i = o - bevel
        val d = 0.70710677f

        emitQuad(out, floatArrayOf(-i,-i,o), floatArrayOf(i,-i,o), floatArrayOf(i,i,o), floatArrayOf(-i,i,o), 0f, 0f, 1f)
        emitQuad(out, floatArrayOf(i,-i,-o), floatArrayOf(-i,-i,-o), floatArrayOf(-i,i,-o), floatArrayOf(i,i,-o), 0f, 0f, -1f)
        emitQuad(out, floatArrayOf(o,-i,i), floatArrayOf(o,-i,-i), floatArrayOf(o,i,-i), floatArrayOf(o,i,i), 1f, 0f, 0f)
        emitQuad(out, floatArrayOf(-o,-i,-i), floatArrayOf(-o,-i,i), floatArrayOf(-o,i,i), floatArrayOf(-o,i,-i), -1f, 0f, 0f)
        emitQuad(out, floatArrayOf(-i,o,i), floatArrayOf(i,o,i), floatArrayOf(i,o,-i), floatArrayOf(-i,o,-i), 0f, 1f, 0f)
        emitQuad(out, floatArrayOf(-i,-o,-i), floatArrayOf(i,-o,-i), floatArrayOf(i,-o,i), floatArrayOf(-i,-o,i), 0f, -1f, 0f)

        emitQuad(out, floatArrayOf(-i,i,o), floatArrayOf(i,i,o), floatArrayOf(i,o,i), floatArrayOf(-i,o,i), 0f, d, d)
        emitQuad(out, floatArrayOf(i,i,-o), floatArrayOf(-i,i,-o), floatArrayOf(-i,o,-i), floatArrayOf(i,o,-i), 0f, d, -d)
        emitQuad(out, floatArrayOf(o,i,i), floatArrayOf(o,i,-i), floatArrayOf(i,o,-i), floatArrayOf(i,o,i), d, d, 0f)
        emitQuad(out, floatArrayOf(-o,i,-i), floatArrayOf(-o,i,i), floatArrayOf(-i,o,i), floatArrayOf(-i,o,-i), -d, d, 0f)

        emitQuad(out, floatArrayOf(-i,-o,i), floatArrayOf(i,-o,i), floatArrayOf(i,-i,o), floatArrayOf(-i,-i,o), 0f, -d, d)
        emitQuad(out, floatArrayOf(i,-o,-i), floatArrayOf(-i,-o,-i), floatArrayOf(-i,-i,-o), floatArrayOf(i,-i,-o), 0f, -d, -d)
        emitQuad(out, floatArrayOf(i,-o,i), floatArrayOf(i,-o,-i), floatArrayOf(o,-i,-i), floatArrayOf(o,-i,i), d, -d, 0f)
        emitQuad(out, floatArrayOf(-i,-o,-i), floatArrayOf(-i,-o,i), floatArrayOf(-o,-i,i), floatArrayOf(-o,-i,-i), -d, -d, 0f)

        emitQuad(out, floatArrayOf(i,-i,o), floatArrayOf(o,-i,i), floatArrayOf(o,i,i), floatArrayOf(i,i,o), d, 0f, d)
        emitQuad(out, floatArrayOf(o,-i,-i), floatArrayOf(i,-i,-o), floatArrayOf(i,i,-o), floatArrayOf(o,i,-i), d, 0f, -d)
        emitQuad(out, floatArrayOf(-i,-i,-o), floatArrayOf(-o,-i,-i), floatArrayOf(-o,i,-i), floatArrayOf(-i,i,-o), -d, 0f, -d)
        emitQuad(out, floatArrayOf(-o,-i,i), floatArrayOf(-i,-i,o), floatArrayOf(-i,i,o), floatArrayOf(-o,i,i), -d, 0f, d)

        return out.toFloatArray()
    }

    /** Sleek trapezoidal angled armor / weapon shroud / furniture plinth plate. */
    private fun buildTaperedPlate(): FloatArray {
        val out = ArrayList<Float>(48 * 8)
        val b = 0.50f
        val t = 0.34f
        val zB = 0.50f
        val zT = 0.40f
        val y0 = -0.50f
        val y1 = 0.50f

        // Bottom & Top
        emitQuadAutoNormal(out, floatArrayOf(-b, y0, -zB), floatArrayOf(b, y0, -zB), floatArrayOf(b, y0, zB), floatArrayOf(-b, y0, zB))
        emitQuadAutoNormal(out, floatArrayOf(-t, y1, zT), floatArrayOf(t, y1, zT), floatArrayOf(t, y1, -zT), floatArrayOf(-t, y1, -zT))
        // Front (+Z) & Back (-Z)
        emitQuadAutoNormal(out, floatArrayOf(-b, y0, zB), floatArrayOf(b, y0, zB), floatArrayOf(t, y1, zT), floatArrayOf(-t, y1, zT))
        emitQuadAutoNormal(out, floatArrayOf(b, y0, -zB), floatArrayOf(-b, y0, -zB), floatArrayOf(-t, y1, -zT), floatArrayOf(t, y1, -zT))
        // Right (+X) & Left (-X)
        emitQuadAutoNormal(out, floatArrayOf(b, y0, zB), floatArrayOf(b, y0, -zB), floatArrayOf(t, y1, -zT), floatArrayOf(t, y1, zT))
        emitQuadAutoNormal(out, floatArrayOf(-b, y0, -zB), floatArrayOf(-b, y0, zB), floatArrayOf(-t, y1, zT), floatArrayOf(-t, y1, -zT))

        return out.toFloatArray()
    }

    /** True open rectangular frame (4 clean border bars) for backlit art frames & reflex optics. */
    private fun buildHollowFrame(bar: Float): FloatArray {
        val out = ArrayList<Float>(144 * 8)
        val h = 0.5f
        val hb = bar * 0.5f
        // Top & Bottom horizontal bars
        emitBoxSub(out, 0f, h - hb, 0f, h, hb, h)
        emitBoxSub(out, 0f, -h + hb, 0f, h, hb, h)
        // Left & Right vertical bars
        emitBoxSub(out, -h + hb, 0f, 0f, hb, h - bar, h)
        emitBoxSub(out, h - hb, 0f, 0f, hb, h - bar, h)
        return out.toFloatArray()
    }

    /** Sculpted luxury oval freestanding soaking bathtub / vessel sink basin with hollow rim. */
    private fun buildOvalBasin(segments: Int): FloatArray {
        val out = ArrayList<Float>(segments * 30 * 8)
        val outerBotR = 0.38f
        val outerTopR = 0.50f
        val innerTopR = 0.41f
        val innerBotR = 0.31f
        val yBot = -0.50f
        val yInnerFloor = -0.34f
        val yTop = 0.50f
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            // Outer curved shell
            emitQuadAutoNormal(
                out,
                floatArrayOf(c0 * outerBotR, yBot, s0 * outerBotR),
                floatArrayOf(c1 * outerBotR, yBot, s1 * outerBotR),
                floatArrayOf(c1 * outerTopR, yTop, s1 * outerTopR),
                floatArrayOf(c0 * outerTopR, yTop, s0 * outerTopR)
            )
            // Rounded top porcelain rim
            emitQuad(
                out,
                floatArrayOf(c0 * outerTopR, yTop, s0 * outerTopR),
                floatArrayOf(c1 * outerTopR, yTop, s1 * outerTopR),
                floatArrayOf(c1 * innerTopR, yTop, s1 * innerTopR),
                floatArrayOf(c0 * innerTopR, yTop, s0 * innerTopR),
                0f, 1f, 0f
            )
            // Inner basin wall
            emitQuadAutoNormal(
                out,
                floatArrayOf(c0 * innerTopR, yTop, s0 * innerTopR),
                floatArrayOf(c1 * innerTopR, yTop, s1 * innerTopR),
                floatArrayOf(c1 * innerBotR, yInnerFloor, s1 * innerBotR),
                floatArrayOf(c0 * innerBotR, yInnerFloor, s0 * innerBotR)
            )
            // Inner basin floor pie slice
            emitQuad(
                out,
                floatArrayOf(0f, yInnerFloor, 0f),
                floatArrayOf(c0 * innerBotR, yInnerFloor, s0 * innerBotR),
                floatArrayOf(c1 * innerBotR, yInnerFloor, s1 * innerBotR),
                floatArrayOf(0f, yInnerFloor, 0f),
                0f, 1f, 0f
            )
        }
        return out.toFloatArray()
    }

    /** Tapered luxury bedside / floor lamp drum shade. */
    private fun buildLampShade(segments: Int): FloatArray {
        val out = ArrayList<Float>(segments * 12 * 8)
        val rBot = 0.50f
        val rTop = 0.34f
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            emitQuadAutoNormal(
                out,
                floatArrayOf(c0 * rBot, -0.5f, s0 * rBot),
                floatArrayOf(c1 * rBot, -0.5f, s1 * rBot),
                floatArrayOf(c1 * rTop, 0.5f, s1 * rTop),
                floatArrayOf(c0 * rTop, 0.5f, s0 * rTop)
            )
            emitQuadAutoNormal(
                out,
                floatArrayOf(c1 * rBot, -0.5f, s1 * rBot),
                floatArrayOf(c0 * rBot, -0.5f, s0 * rBot),
                floatArrayOf(c0 * rTop, 0.5f, s0 * rTop),
                floatArrayOf(c1 * rTop, 0.5f, s1 * rTop)
            )
        }
        return out.toFloatArray()
    }

    /** Sculpted faceted submerged limestone reef cliff rock for panoramic exterior views. */
    private fun buildReefCliffRock(): FloatArray {
        val lonSteps = 14
        val latSteps = 8
        val out = ArrayList<Float>(lonSteps * latSteps * 6 * 8)
        fun rockPos(lat: Double, lon: Double): FloatArray {
            val cl = cos(lat)
            val bx = (cl * cos(lon)).toFloat()
            val by = sin(lat).toFloat()
            val bz = (cl * sin(lon)).toFloat()
            val ridge = 1f + 0.22f * sin(lon * 3.0 + lat * 2.0).toFloat() +
                0.14f * cos(lon * 5.0 - lat * 4.0).toFloat() +
                0.08f * sin(lat * 7.0).toFloat()
            val baseFlatten = if (by < -0.25f) 1.25f else 0.85f
            return floatArrayOf(bx * 0.5f * ridge * baseFlatten, (by * 0.55f + 0.05f) * ridge, bz * 0.5f * ridge * baseFlatten)
        }
        fun emitTri(a: FloatArray, b: FloatArray, c: FloatArray) {
            val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
            val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= len; ny /= len; nz /= len
            fun v(p: FloatArray, u: Float, vv: Float) {
                out.add(p[0]); out.add(p[1]); out.add(p[2])
                out.add(nx); out.add(ny); out.add(nz)
                out.add(u); out.add(vv)
            }
            v(a, 0f, 0f); v(b, 1f, 0f); v(c, 0.5f, 1f)
        }
        for (iy in 0 until latSteps) {
            val lat0 = -PI * 0.48 + (iy.toDouble() / latSteps) * PI * 0.96
            val lat1 = -PI * 0.48 + ((iy + 1).toDouble() / latSteps) * PI * 0.96
            for (ix in 0 until lonSteps) {
                val lon0 = (ix.toDouble() / lonSteps) * 2.0 * PI
                val lon1 = ((ix + 1).toDouble() / lonSteps) * 2.0 * PI
                val p00 = rockPos(lat0, lon0); val p10 = rockPos(lat0, lon1)
                val p11 = rockPos(lat1, lon1); val p01 = rockPos(lat1, lon0)
                emitTri(p00, p10, p11)
                emitTri(p00, p11, p01)
            }
        }
        return out.toFloatArray()
    }

    /** Sculpted architectural indoor botanical foliage cluster (3 organic layered crowns). */
    private fun buildPlanterFoliage(): FloatArray {
        val out = ArrayList<Float>(1400 * 8)
        fun addCluster(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float) {
            val lonS = 10; val latS = 6
            fun pt(lat: Double, lon: Double): FloatArray {
                val cl = cos(lat)
                val nx = (cl * cos(lon)).toFloat()
                val ny = sin(lat).toFloat()
                val nz = (cl * sin(lon)).toFloat()
                val ruffle = 1f + 0.16f * sin(lon * 5.0 + lat * 4.0).toFloat()
                return floatArrayOf(cx + nx * rx * ruffle, cy + ny * ry * ruffle, cz + nz * rz * ruffle, nx, ny, nz)
            }
            fun emit(v: FloatArray, u: Float, vv: Float) {
                out.add(v[0]); out.add(v[1]); out.add(v[2])
                out.add(v[3]); out.add(v[4]); out.add(v[5])
                out.add(u); out.add(vv)
            }
            for (iy in 0 until latS) {
                val v0 = iy.toFloat() / latS; val v1 = (iy + 1).toFloat() / latS
                val lat0 = -PI * 0.5 + v0 * PI; val lat1 = -PI * 0.5 + v1 * PI
                for (ix in 0 until lonS) {
                    val u0 = ix.toFloat() / lonS; val u1 = (ix + 1).toFloat() / lonS
                    val lon0 = u0 * 2.0 * PI; val lon1 = u1 * 2.0 * PI
                    val a = pt(lat0, lon0); val b = pt(lat0, lon1)
                    val c = pt(lat1, lon1); val d = pt(lat1, lon0)
                    emit(a, u0, v0); emit(b, u1, v0); emit(c, u1, v1)
                    emit(a, u0, v0); emit(c, u1, v1); emit(d, u0, v1)
                }
            }
        }
        addCluster(0f, 0.22f, 0f, 0.44f, 0.34f, 0.44f)
        addCluster(-0.22f, -0.04f, 0.16f, 0.30f, 0.24f, 0.30f)
        addCluster(0.24f, 0.02f, -0.14f, 0.32f, 0.25f, 0.32f)
        addCluster(0.04f, 0.42f, 0.04f, 0.26f, 0.22f, 0.26f)
        return out.toFloatArray()
    }

    private fun buildCylinder(segments: Int, fluted: Boolean): FloatArray {
        val out = ArrayList<Float>(segments * 12 * 8)
        val baseR = 0.5f
        val h = 0.5f
        fun radiusAt(a: Double): Float {
            return if (fluted) baseR * (0.93f + 0.07f * cos(a * 16.0).toFloat()) else baseR
        }
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val r0 = radiusAt(a0); val r1 = radiusAt(a1)
            val x0 = (cos(a0) * r0).toFloat(); val z0 = (sin(a0) * r0).toFloat()
            val x1 = (cos(a1) * r1).toFloat(); val z1 = (sin(a1) * r1).toFloat()
            val nx0 = cos(a0).toFloat(); val nz0 = sin(a0).toFloat()
            val nx1 = cos(a1).toFloat(); val nz1 = sin(a1).toFloat()

            fun addV(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float) {
                out.add(x); out.add(y); out.add(z); out.add(nx); out.add(ny); out.add(nz); out.add(u); out.add(v)
            }
            val u0 = i.toFloat() / segments
            val u1 = (i + 1).toFloat() / segments
            addV(x0, -h, z0, nx0, 0f, nz0, u0, 0f)
            addV(x1, -h, z1, nx1, 0f, nz1, u1, 0f)
            addV(x1, h, z1, nx1, 0f, nz1, u1, 1f)
            addV(x0, -h, z0, nx0, 0f, nz0, u0, 0f)
            addV(x1, h, z1, nx1, 0f, nz1, u1, 1f)
            addV(x0, h, z0, nx0, 0f, nz0, u0, 1f)
            addV(0f, h, 0f, 0f, 1f, 0f, 0.5f, 0.5f)
            addV(x0, h, z0, 0f, 1f, 0f, u0, 1f)
            addV(x1, h, z1, 0f, 1f, 0f, u1, 1f)
            addV(0f, -h, 0f, 0f, -1f, 0f, 0.5f, 0.5f)
            addV(x1, -h, z1, 0f, -1f, 0f, u1, 0f)
            addV(x0, -h, z0, 0f, -1f, 0f, u0, 0f)
        }
        return out.toFloatArray()
    }

    private fun buildSphere(lonSteps: Int, latSteps: Int, inward: Boolean): FloatArray {
        val out = ArrayList<Float>(lonSteps * latSteps * 6 * 8)
        val nSign = if (inward) -1f else 1f
        fun vert(lat: Double, lon: Double, u: Float, v: Float) {
            val cl = cos(lat)
            val nx = (cl * cos(lon)).toFloat()
            val ny = sin(lat).toFloat()
            val nz = (cl * sin(lon)).toFloat()
            out.add(nx * 0.5f); out.add(ny * 0.5f); out.add(nz * 0.5f)
            out.add(nx * nSign); out.add(ny * nSign); out.add(nz * nSign)
            out.add(u); out.add(v)
        }
        for (iy in 0 until latSteps) {
            val v0 = iy.toFloat() / latSteps
            val v1 = (iy + 1).toFloat() / latSteps
            val lat0 = -PI * 0.5 + v0 * PI
            val lat1 = -PI * 0.5 + v1 * PI
            for (ix in 0 until lonSteps) {
                val u0 = ix.toFloat() / lonSteps
                val u1 = (ix + 1).toFloat() / lonSteps
                val lon0 = u0 * 2.0 * PI
                val lon1 = u1 * 2.0 * PI
                if (!inward) {
                    vert(lat0, lon0, u0, v0); vert(lat0, lon1, u1, v0); vert(lat1, lon1, u1, v1)
                    vert(lat0, lon0, u0, v0); vert(lat1, lon1, u1, v1); vert(lat1, lon0, u0, v1)
                } else {
                    vert(lat0, lon0, u0, v0); vert(lat1, lon1, u1, v1); vert(lat0, lon1, u1, v0)
                    vert(lat0, lon0, u0, v0); vert(lat1, lon0, u0, v1); vert(lat1, lon1, u1, v1)
                }
            }
        }
        return out.toFloatArray()
    }

    private fun buildCapsule(lonSteps: Int, hemiRings: Int, radius: Float, halfCyl: Float): FloatArray {
        val totalRings = hemiRings * 2 + 1
        val out = ArrayList<Float>(lonSteps * totalRings * 6 * 8)
        data class Ring(val y: Float, val r: Float, val ny: Float, val nr: Float, val v: Float)
        val rings = mutableListOf<Ring>()
        for (i in 0..hemiRings) {
            val a = -PI * 0.5 + (i.toDouble() / hemiRings) * (PI * 0.5)
            rings += Ring((-halfCyl + sin(a) * radius).toFloat(), (cos(a) * radius).toFloat(), sin(a).toFloat(), cos(a).toFloat(), i.toFloat() / totalRings)
        }
        for (i in 0..hemiRings) {
            val a = (i.toDouble() / hemiRings) * (PI * 0.5)
            rings += Ring((halfCyl + sin(a) * radius).toFloat(), (cos(a) * radius).toFloat(), sin(a).toFloat(), cos(a).toFloat(), (hemiRings + 1 + i).toFloat() / totalRings)
        }
        for (ri in 0 until rings.size - 1) {
            val r0 = rings[ri]; val r1 = rings[ri + 1]
            for (ix in 0 until lonSteps) {
                val u0 = ix.toFloat() / lonSteps; val u1 = (ix + 1).toFloat() / lonSteps
                val a0 = u0 * 2.0 * PI; val a1 = u1 * 2.0 * PI
                fun emit(rg: Ring, a: Double, u: Float) {
                    val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                    out.add(ca * rg.r); out.add(rg.y); out.add(sa * rg.r)
                    out.add(ca * rg.nr); out.add(rg.ny); out.add(sa * rg.nr)
                    out.add(u); out.add(rg.v)
                }
                emit(r0, a0, u0); emit(r0, a1, u1); emit(r1, a1, u1)
                emit(r0, a0, u0); emit(r1, a1, u1); emit(r1, a0, u0)
            }
        }
        return out.toFloatArray()
    }

    private fun buildTorus(majorSteps: Int, minorSteps: Int, majorR: Float, minorR: Float): FloatArray {
        val out = ArrayList<Float>(majorSteps * minorSteps * 6 * 8)
        fun emit(u: Float, v: Float) {
            val phi = u * 2.0 * PI
            val theta = v * 2.0 * PI
            val cPhi = cos(phi).toFloat(); val sPhi = sin(phi).toFloat()
            val cTh = cos(theta).toFloat(); val sTh = sin(theta).toFloat()
            val r = majorR + minorR * cTh
            out.add(r * cPhi); out.add(minorR * sTh); out.add(r * sPhi)
            out.add(cTh * cPhi); out.add(sTh); out.add(cTh * sPhi)
            out.add(u); out.add(v)
        }
        for (i in 0 until majorSteps) {
            val u0 = i.toFloat() / majorSteps; val u1 = (i + 1).toFloat() / majorSteps
            for (j in 0 until minorSteps) {
                val v0 = j.toFloat() / minorSteps; val v1 = (j + 1).toFloat() / minorSteps
                emit(u0, v0); emit(u1, v0); emit(u1, v1)
                emit(u0, v0); emit(u1, v1); emit(u0, v1)
            }
        }
        return out.toFloatArray()
    }

    private fun buildOpenCone(segments: Int): FloatArray {
        val out = ArrayList<Float>(segments * 3 * 8)
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val x0 = cos(a0).toFloat() * 0.5f; val y0 = sin(a0).toFloat() * 0.5f
            val x1 = cos(a1).toFloat() * 0.5f; val y1 = sin(a1).toFloat() * 0.5f
            out.add(0f); out.add(0f); out.add(0f); out.add(0f); out.add(0f); out.add(-1f); out.add(0.5f); out.add(0f)
            out.add(x0); out.add(y0); out.add(1f); out.add(x0 * 2f); out.add(y0 * 2f); out.add(0.3f); out.add(0f); out.add(1f)
            out.add(x1); out.add(y1); out.add(1f); out.add(x1 * 2f); out.add(y1 * 2f); out.add(0.3f); out.add(1f); out.add(1f)
        }
        return out.toFloatArray()
    }

    private fun buildArchRib(steps: Int): FloatArray {
        val out = ArrayList<Float>(steps * 24 * 8)
        val innerR = 0.43f
        val outerR = 0.50f
        val halfZ = 0.5f
        for (i in 0 until steps) {
            val a0 = (i.toDouble() / steps) * PI
            val a1 = ((i + 1).toDouble() / steps) * PI
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            emitQuad(
                out,
                floatArrayOf(c0 * innerR, s0 * innerR, -halfZ),
                floatArrayOf(c1 * innerR, s1 * innerR, -halfZ),
                floatArrayOf(c1 * innerR, s1 * innerR, halfZ),
                floatArrayOf(c0 * innerR, s0 * innerR, halfZ),
                -c0, -s0, 0f
            )
            emitQuad(
                out,
                floatArrayOf(c0 * innerR, s0 * innerR, halfZ),
                floatArrayOf(c1 * innerR, s1 * innerR, halfZ),
                floatArrayOf(c1 * outerR, s1 * outerR, halfZ),
                floatArrayOf(c0 * outerR, s0 * outerR, halfZ),
                0f, 0f, 1f
            )
            emitQuad(
                out,
                floatArrayOf(c1 * innerR, s1 * innerR, -halfZ),
                floatArrayOf(c0 * innerR, s0 * innerR, -halfZ),
                floatArrayOf(c0 * outerR, s0 * outerR, -halfZ),
                floatArrayOf(c1 * outerR, s1 * outerR, -halfZ),
                0f, 0f, -1f
            )
        }
        return out.toFloatArray()
    }

    private fun buildTriangularShard(): FloatArray {
        val out = ArrayList<Float>(24 * 8)
        fun tri(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            nx: Float, ny: Float, nz: Float
        ) {
            out.add(ax); out.add(ay); out.add(az); out.add(nx); out.add(ny); out.add(nz); out.add(0f); out.add(0f)
            out.add(bx); out.add(by); out.add(bz); out.add(nx); out.add(ny); out.add(nz); out.add(1f); out.add(0f)
            out.add(cx); out.add(cy); out.add(cz); out.add(nx); out.add(ny); out.add(nz); out.add(0.5f); out.add(1f)
        }
        val t = 0.07f
        tri(-0.5f, -0.35f, t, 0.55f, -0.15f, t, -0.05f, 0.65f, t, 0f, 0f, 1f)
        tri(-0.05f, 0.65f, -t, 0.55f, -0.15f, -t, -0.5f, -0.35f, -t, 0f, 0f, -1f)
        tri(-0.5f, -0.35f, t, -0.5f, -0.35f, -t, 0.55f, -0.15f, t, 0f, -1f, 0f)
        tri(0.55f, -0.15f, t, -0.5f, -0.35f, -t, 0.55f, -0.15f, -t, 0f, -1f, 0f)
        tri(0.55f, -0.15f, t, 0.55f, -0.15f, -t, -0.05f, 0.65f, t, 0.8f, 0.6f, 0f)
        tri(-0.05f, 0.65f, t, 0.55f, -0.15f, -t, -0.05f, 0.65f, -t, 0.8f, 0.6f, 0f)
        tri(-0.05f, 0.65f, t, -0.05f, 0.65f, -t, -0.5f, -0.35f, t, -0.85f, 0.45f, 0f)
        tri(-0.5f, -0.35f, t, -0.05f, 0.65f, -t, -0.5f, -0.35f, -t, -0.85f, 0.45f, 0f)
        return out.toFloatArray()
    }

    private fun buildWaterGrid(divisions: Int): FloatArray {
        val out = ArrayList<Float>(divisions * divisions * 6 * 8)
        val step = 1f / divisions
        for (ix in 0 until divisions) {
            for (iz in 0 until divisions) {
                val x0 = -0.5f + ix * step; val x1 = x0 + step
                val z0 = -0.5f + iz * step; val z1 = z0 + step
                val u0 = ix * step; val u1 = (ix + 1) * step
                val v0 = iz * step; val v1 = (iz + 1) * step
                fun addV(x: Float, z: Float, u: Float, v: Float) {
                    out.add(x); out.add(0f); out.add(z)
                    out.add(0f); out.add(1f); out.add(0f)
                    out.add(u); out.add(v)
                }
                addV(x0, z0, u0, v0); addV(x0, z1, u0, v1); addV(x1, z1, u1, v1)
                addV(x0, z0, u0, v0); addV(x1, z1, u1, v1); addV(x1, z0, u1, v0)
            }
        }
        return out.toFloatArray()
    }

    private fun buildFullscreenQuad(): FloatArray = floatArrayOf(
        -1f, -1f, 0f, 0f, 0f, 1f, 0f, 0f,
        1f, -1f, 0f, 0f, 0f, 1f, 1f, 0f,
        1f, 1f, 0f, 0f, 0f, 1f, 1f, 1f,
        -1f, -1f, 0f, 0f, 0f, 1f, 0f, 0f,
        1f, 1f, 0f, 0f, 0f, 1f, 1f, 1f,
        -1f, 1f, 0f, 0f, 0f, 1f, 0f, 1f
    )

    /**
     * Sculpted parabolic pressurized liquid waterfall stream (local space: width X in [-0.5..0.5],
     * horizontal throw Z in [0..1], parabolic drop Y in [0..-1]). Uses a smooth half-arch curved
     * cross-section with rounded side shoulders so it reads as a true 3D volume of pouring water
     * from any viewing angle without harsh edges or hollow rings.
     */
    private fun buildBreachArcRibbon(cols: Int, rows: Int): FloatArray {
        val out = ArrayList<Float>(cols * rows * 6 * 8)
        fun samplePt(u: Float, v: Float): FloatArray {
            val s = (u - 0.5f) * 2f // -1..+1 across stream width
            // Realistic vena-contracta narrowing just past the hex orifice, then natural fanning into plunge pool
            val venaPinch = sin(v.coerceAtMost(0.65f) * PI.toFloat() / 0.65f) * 0.09f
            val spread = 0.44f - venaPinch + v * v * 0.25f
            val x = s * spread
            val archThickness = (1f - s * s).coerceAtLeast(0f)
            val crownY = archThickness * (0.19f - v * 0.07f)
            val shoulderDrop = (s * s) * 0.14f * (1f - v * 0.45f)
            val y = -(v * v) + crownY - shoulderDrop
            val z = v + archThickness * 0.08f * (1f - v * 0.5f)
            return floatArrayOf(x, y, z)
        }
        fun sampleNorm(u: Float, v: Float): FloatArray {
            val s = (u - 0.5f) * 2f
            val nx = s * 0.85f
            val ny = 0.95f * (1f - v * 0.55f)
            val nz = 1.65f * v + 0.25f
            val inv = 1f / sqrt(nx * nx + ny * ny + nz * nz)
            return floatArrayOf(nx * inv, ny * inv, nz * inv)
        }
        for (r in 0 until rows) {
            val v0 = r.toFloat() / rows
            val v1 = (r + 1).toFloat() / rows
            for (c in 0 until cols) {
                val u0 = c.toFloat() / cols
                val u1 = (c + 1).toFloat() / cols
                val p00 = samplePt(u0, v0); val n00 = sampleNorm(u0, v0)
                val p10 = samplePt(u1, v0); val n10 = sampleNorm(u1, v0)
                val p11 = samplePt(u1, v1); val n11 = sampleNorm(u1, v1)
                val p01 = samplePt(u0, v1); val n01 = sampleNorm(u0, v1)
                fun emitV(p: FloatArray, n: FloatArray, u: Float, v: Float) {
                    out.add(p[0]); out.add(p[1]); out.add(p[2])
                    out.add(n[0]); out.add(n[1]); out.add(n[2])
                    out.add(u); out.add(v)
                }
                emitV(p00, n00, u0, v0); emitV(p10, n10, u1, v0); emitV(p11, n11, u1, v1)
                emitV(p00, n00, u0, v0); emitV(p11, n11, u1, v1); emitV(p01, n01, u0, v1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Sculpted roaring vertical waterfall cylinder/curtain for shattered glass ceilings
     * and 2F-to-1F floor cascades (local Y from 0 at top down to -1 at impact pool).
     */
    private fun buildCeilingCascade(segs: Int, rows: Int): FloatArray {
        val out = ArrayList<Float>(segs * rows * 6 * 8)
        for (r in 0 until rows) {
            val v0 = r.toFloat() / rows
            val v1 = (r + 1).toFloat() / rows
            // Pinches slightly mid-fall then flares at foaming plunge base!
            val rad0 = 0.44f - sin(v0 * PI.toFloat()) * 0.08f + v0 * v0 * 0.24f
            val rad1 = 0.44f - sin(v1 * PI.toFloat()) * 0.08f + v1 * v1 * 0.24f
            for (s in 0 until segs) {
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                val a0 = u0 * 2f * PI.toFloat()
                val a1 = u1 * 2f * PI.toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                fun emitV(rad: Float, cs: Float, sn: Float, y: Float, u: Float, v: Float) {
                    out.add(cs * rad); out.add(y); out.add(sn * rad)
                    out.add(cs); out.add(0.15f); out.add(sn)
                    out.add(u); out.add(v)
                }
                emitV(rad0, c0, s0, -v0, u0, v0)
                emitV(rad0, c1, s1, -v0, u1, v0)
                emitV(rad1, c1, s1, -v1, u1, v1)
                emitV(rad0, c0, s0, -v0, u0, v0)
                emitV(rad1, c1, s1, -v1, u1, v1)
                emitV(rad1, c0, s0, -v1, u0, v1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Extruded 3D regular flat-top hexagonal prism filling the unit bounding box [-0.5..0.5]^3:
     * - Front & back faces in local XY plane (z = ±0.5) with normalized UVs matching exact 6-sided SDF
     * - Six thick glass bevel perimeter walls so shattering one hex leaves a crisp 3D hexagonal aperture!
     */
    private fun buildHexPane(): FloatArray {
        val out = ArrayList<Float>(72 * 8)
        // Normalized unit-box flat-top hexagon vertices: x in [-0.5..0.5], y in [-0.5..0.5]
        val vx = floatArrayOf(0.50f, 0.25f, -0.25f, -0.50f, -0.25f, 0.25f)
        val vy = floatArrayOf(0.00f, 0.50f, 0.50f, 0.00f, -0.50f, -0.50f)
        val hz = 0.50f

        fun addV(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float) {
            out.add(x); out.add(y); out.add(z)
            out.add(nx); out.add(ny); out.add(nz)
            out.add(u); out.add(v)
        }

        // Front (+Z) & Back (-Z) 6-triangle fans
        for (i in 0 until 6) {
            val n = (i + 1) % 6
            // Front (+Z)
            addV(0f, 0f, hz, 0f, 0f, 1f, 0.5f, 0.5f)
            addV(vx[i], vy[i], hz, 0f, 0f, 1f, vx[i] + 0.5f, vy[i] + 0.5f)
            addV(vx[n], vy[n], hz, 0f, 0f, 1f, vx[n] + 0.5f, vy[n] + 0.5f)
            // Back (-Z)
            addV(0f, 0f, -hz, 0f, 0f, -1f, 0.5f, 0.5f)
            addV(vx[n], vy[n], -hz, 0f, 0f, -1f, vx[n] + 0.5f, vy[n] + 0.5f)
            addV(vx[i], vy[i], -hz, 0f, 0f, -1f, vx[i] + 0.5f, vy[i] + 0.5f)

            // Outer rim edge quad (UV pinned near edge so shader renders titanium honeycomb rim)
            val mx = (vx[i] + vx[n]) * 0.5f
            val my = (vy[i] + vy[n]) * 0.5f
            val len = sqrt(mx * mx + my * my).coerceAtLeast(1e-4f)
            val enx = mx / len
            val eny = my / len
            addV(vx[i], vy[i], hz, enx, eny, 0f, vx[i] + 0.5f, vy[i] + 0.5f)
            addV(vx[i], vy[i], -hz, enx, eny, 0f, vx[i] + 0.5f, vy[i] + 0.5f)
            addV(vx[n], vy[n], -hz, enx, eny, 0f, vx[n] + 0.5f, vy[n] + 0.5f)
            addV(vx[i], vy[i], hz, enx, eny, 0f, vx[i] + 0.5f, vy[i] + 0.5f)
            addV(vx[n], vy[n], -hz, enx, eny, 0f, vx[n] + 0.5f, vy[n] + 0.5f)
            addV(vx[n], vy[n], hz, enx, eny, 0f, vx[n] + 0.5f, vy[n] + 0.5f)
        }
        return out.toFloatArray()
    }

    /**
     * Sculpted low radial foaming plunge-pool splash collar (radius 0.5 in XZ, soft dome height y in [0..0.34]).
     * Blends the base of wall waterfalls & ceiling cascades smoothly into the shallow-water floor grid!
     */
    private fun buildPlungeCollar(segs: Int, rings: Int): FloatArray {
        val out = ArrayList<Float>(segs * rings * 6 * 8)
        for (r in 0 until rings) {
            val t0 = r.toFloat() / rings
            val t1 = (r + 1).toFloat() / rings
            val rad0 = 0.08f + t0 * 0.44f
            val rad1 = 0.08f + t1 * 0.44f
            // Raised foaming splash cushion peaking around r ~ 0.35 then feathering flat to water surface
            val h0 = sin(t0 * PI.toFloat()) * 0.28f + (1f - t0) * 0.10f
            val h1 = sin(t1 * PI.toFloat()) * 0.28f + (1f - t1) * 0.10f
            for (s in 0 until segs) {
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                val a0 = u0 * 2f * PI.toFloat()
                val a1 = u1 * 2f * PI.toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                fun emit(rad: Float, cs: Float, sn: Float, h: Float, u: Float, v: Float) {
                    val nx = cs * 0.32f; val ny = 0.94f; val nz = sn * 0.32f
                    out.add(cs * rad); out.add(h); out.add(sn * rad)
                    out.add(nx); out.add(ny); out.add(nz)
                    out.add(u); out.add(v)
                }
                emit(rad0, c0, s0, h0, u0, t0)
                emit(rad0, c1, s1, h0, u1, t0)
                emit(rad1, c1, s1, h1, u1, t1)
                emit(rad0, c0, s0, h0, u0, t0)
                emit(rad1, c1, s1, h1, u1, t1)
                emit(rad1, c0, s0, h1, u0, t1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Sculpted bubbling 1F floor-breach upwelling geyser fountain dome (y rises 0 -> 1.0 then curls outward).
     * UV.y goes 0 at floor throat -> 0.55 at boiling crest -> 1.0 at radial spilling skirt.
     */
    private fun buildFloorGeyserDome(segs: Int, rows: Int): FloatArray {
        val out = ArrayList<Float>(segs * rows * 6 * 8)
        for (r in 0 until rows) {
            val v0 = r.toFloat() / rows
            val v1 = (r + 1).toFloat() / rows
            fun profile(v: Float): Pair<Float, Float> {
                // Upward rising bell that crowns at v=0.55 and curls gracefully down into radial skirt at v=1.0
                val rad = 0.16f + v * 0.42f + sin(v * PI.toFloat()) * 0.08f
                val y = sin(v * PI.toFloat() * 0.88f).coerceAtLeast(0f) * (1.0f - v * 0.12f)
                return rad to y
            }
            val (rad0, y0) = profile(v0)
            val (rad1, y1) = profile(v1)
            for (s in 0 until segs) {
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                val a0 = u0 * 2f * PI.toFloat()
                val a1 = u1 * 2f * PI.toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                fun emit(rad: Float, cs: Float, sn: Float, y: Float, u: Float, v: Float) {
                    val ny = (0.85f - v * 0.45f).coerceAtLeast(0.25f)
                    out.add(cs * rad); out.add(y); out.add(sn * rad)
                    out.add(cs * 0.72f); out.add(ny); out.add(sn * 0.72f)
                    out.add(u); out.add(v)
                }
                emit(rad0, c0, s0, y0, u0, v0)
                emit(rad0, c1, s1, y0, u1, v0)
                emit(rad1, c1, s1, y1, u1, v1)
                emit(rad0, c0, s0, y0, u0, v0)
                emit(rad1, c1, s1, y1, u1, v1)
                emit(rad1, c0, s0, y1, u0, v1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Sculpted foaming Ritter dam-break hydraulic bore crest rushing through an open flooded water lock
     * (width X in [-0.5..0.5], forward surge Z in [0..1], foaming breaking wave crest Y peaking near z = 0.28).
     */
    private fun buildDoorwaySurgeCrest(cols: Int, rows: Int): FloatArray {
        val out = ArrayList<Float>(cols * rows * 6 * 8)
        fun pt(u: Float, v: Float): FloatArray {
            val s = (u - 0.5f) * 2f // -1..+1 across doorway width
            val edgeTaper = (1f - s * s * 0.35f).coerceAtLeast(0.25f)
            val widthSpread = 0.48f + v * 0.24f
            val x = s * widthSpread
            // Steep curling bore front near v=0.22..0.40 tapering down to floor water behind & ahead
            val boreWave = sin(v * PI.toFloat()).coerceAtLeast(0f) * (1.25f - v * 0.62f)
            val y = (boreWave * edgeTaper).coerceAtLeast(0.02f)
            val z = v
            return floatArrayOf(x, y, z)
        }
        for (r in 0 until rows) {
            val v0 = r.toFloat() / rows
            val v1 = (r + 1).toFloat() / rows
            for (c in 0 until cols) {
                val u0 = c.toFloat() / cols
                val u1 = (c + 1).toFloat() / cols
                val p00 = pt(u0, v0); val p10 = pt(u1, v0)
                val p11 = pt(u1, v1); val p01 = pt(u0, v1)
                fun emit(p: FloatArray, u: Float, v: Float) {
                    val nx = (u - 0.5f) * 0.45f
                    val ny = 0.78f
                    val nz = 0.55f - v * 0.3f
                    out.add(p[0]); out.add(p[1]); out.add(p[2])
                    out.add(nx); out.add(ny); out.add(nz)
                    out.add(u); out.add(v)
                }
                emit(p00, u0, v0); emit(p10, u1, v0); emit(p11, u1, v1)
                emit(p00, u0, v0); emit(p11, u1, v1); emit(p01, u0, v1)
            }
        }
        return out.toFloatArray()
    }
}
