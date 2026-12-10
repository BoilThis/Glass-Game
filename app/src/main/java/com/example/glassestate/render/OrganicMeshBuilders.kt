package com.example.glassestate.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-LOD procedural 3D mesh builders for Glass Estate:
 * - Living ocean fauna & flora (reef fish, manta rays, swaying giant kelp, seagrass, multi-species corals, anemones, seabed dunes)
 * - Sculpted interior furniture & fixtures (curved cantilever chairs, gooseneck faucets, ceramic vases, glassware sets, pendant clusters, branching indoor trees, hex connector hubs)
 * - Volumetric ocean inrush & refined glass fracture meshes (exterior suction funnel, closed 360° parabolic water tube, jagged residual frame teeth, 3 additional crystal shard silhouettes)
 */
object OrganicMeshBuilders {

    private fun emitTri(
        out: ArrayList<Float>,
        a: FloatArray, b: FloatArray, c: FloatArray,
        uA: Float = 0f, vA: Float = 0f,
        uB: Float = 1f, vB: Float = 0f,
        uC: Float = 0.5f, vC: Float = 1f
    ) {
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
        v(a, uA, vA); v(b, uB, vB); v(c, uC, vC)
    }

    private fun emitQuadAuto(
        out: ArrayList<Float>,
        p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray,
        u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f
    ) {
        emitTri(out, p0, p1, p2, u0, v0, u1, v0, u1, v1)
        emitTri(out, p0, p2, p3, u0, v0, u1, v1, u0, v1)
    }

    private fun emitDoubleSidedQuad(
        out: ArrayList<Float>,
        p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray,
        u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f
    ) {
        emitQuadAuto(out, p0, p1, p2, p3, u0, v0, u1, v1)
        emitQuadAuto(out, p1, p0, p3, p2, u1, v0, u0, v1)
    }

    private fun emitTaperedTube(
        out: ArrayList<Float>,
        pts: List<FloatArray>,
        radii: List<Float>,
        segs: Int,
        vStart: Float = 0f,
        vEnd: Float = 1f
    ) {
        val ringCount = pts.size
        if (ringCount < 2) return
        val rings = Array(ringCount) { Array(segs) { FloatArray(3) } }
        val norms = Array(ringCount) { Array(segs) { FloatArray(3) } }

        for (i in 0 until ringCount) {
            val p = pts[i]
            val prev = pts[(i - 1).coerceAtLeast(0)]
            val next = pts[(i + 1).coerceAtMost(ringCount - 1)]
            var tx = next[0] - prev[0]
            var ty = next[1] - prev[1]
            var tz = next[2] - prev[2]
            val tl = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
            tx /= tl; ty /= tl; tz /= tl

            // Stable orthonormal frame (right, bitangent)
            val refX = if (abs(ty) < 0.92f) 0f else 1f
            val refY = if (abs(ty) < 0.92f) 1f else 0f
            val refZ = 0f
            var rx = ty * refZ - tz * refY
            var ry = tz * refX - tx * refZ
            var rz = tx * refY - ty * refX
            val rl = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
            rx /= rl; ry /= rl; rz /= rl
            val bx = ty * rz - tz * ry
            val by = tz * rx - tx * rz
            val bz = tx * ry - ty * rx

            val rad = radii[i]
            for (s in 0 until segs) {
                val a = (s.toDouble() / segs) * 2.0 * PI
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                val nx = rx * ca + bx * sa
                val ny = ry * ca + by * sa
                val nz = rz * ca + bz * sa
                norms[i][s] = floatArrayOf(nx, ny, nz)
                rings[i][s] = floatArrayOf(p[0] + nx * rad, p[1] + ny * rad, p[2] + nz * rad)
            }
        }

        fun emitV(p: FloatArray, n: FloatArray, u: Float, v: Float) {
            out.add(p[0]); out.add(p[1]); out.add(p[2])
            out.add(n[0]); out.add(n[1]); out.add(n[2])
            out.add(u); out.add(v)
        }

        for (i in 0 until ringCount - 1) {
            val v0 = vStart + (vEnd - vStart) * (i.toFloat() / (ringCount - 1))
            val v1 = vStart + (vEnd - vStart) * ((i + 1).toFloat() / (ringCount - 1))
            for (s in 0 until segs) {
                val sn = (s + 1) % segs
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                emitV(rings[i][s], norms[i][s], u0, v0)
                emitV(rings[i][sn], norms[i][sn], u1, v0)
                emitV(rings[i + 1][sn], norms[i + 1][sn], u1, v1)
                emitV(rings[i][s], norms[i][s], u0, v0)
                emitV(rings[i + 1][sn], norms[i + 1][sn], u1, v1)
                emitV(rings[i + 1][s], norms[i + 1][s], u0, v1)
            }
        }
    }

    private fun emitBox(
        out: ArrayList<Float>,
        cx: Float, cy: Float, cz: Float,
        hx: Float, hy: Float, hz: Float
    ) {
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        emitQuadAuto(out, floatArrayOf(x0, y0, z1), floatArrayOf(x1, y0, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x0, y1, z1))
        emitQuadAuto(out, floatArrayOf(x1, y0, z0), floatArrayOf(x0, y0, z0), floatArrayOf(x0, y1, z0), floatArrayOf(x1, y1, z0))
        emitQuadAuto(out, floatArrayOf(x1, y0, z1), floatArrayOf(x1, y0, z0), floatArrayOf(x1, y1, z0), floatArrayOf(x1, y1, z1))
        emitQuadAuto(out, floatArrayOf(x0, y0, z0), floatArrayOf(x0, y0, z1), floatArrayOf(x0, y1, z1), floatArrayOf(x0, y1, z0))
        emitQuadAuto(out, floatArrayOf(x0, y1, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x1, y1, z0), floatArrayOf(x0, y1, z0))
        emitQuadAuto(out, floatArrayOf(x0, y0, z0), floatArrayOf(x1, y0, z0), floatArrayOf(x1, y0, z1), floatArrayOf(x0, y0, z1))
    }

    // Exact normalized unit-box flat-top hexagon vertices matching MeshLibrary.buildHexPane()!
    private val HEX_VX = floatArrayOf(0.50f, 0.25f, -0.25f, -0.50f, -0.25f, 0.25f)
    private val HEX_VY = floatArrayOf(0.00f, 0.50f, 0.50f, 0.00f, -0.50f, -0.50f)

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Samples the exact 6-sided flat-top hexagon perimeter matching MeshLibrary.buildHexPane().
     * Using 24 radial segments (4 per edge) hits all 6 crisp hex corners cleanly with zero twist.
     */
    private fun sampleFlatTopHex(u: Float, inset: Float = 0.975f): Pair<Float, Float> {
        val wrapped = ((u % 1f) + 1f) % 1f
        val edgePos = wrapped * 6f
        val edgeIdx = edgePos.toInt().coerceIn(0, 5)
        val t = edgePos - edgeIdx
        val next = (edgeIdx + 1) % 6
        val hx = (HEX_VX[edgeIdx] + (HEX_VX[next] - HEX_VX[edgeIdx]) * t) * inset
        val hy = (HEX_VY[edgeIdx] + (HEX_VY[next] - HEX_VY[edgeIdx]) * t) * inset
        return hx to hy
    }

    // =========================================================================
    // 1. HEX-LOCKED VOLUMETRIC OCEAN INRUSH & REFINED GLASS FRACTURE MESHES
    // =========================================================================

    /**
     * Swirling exterior ocean suction vortex funnel extending OUTSIDE a broken outer hex:
     * - Outer ocean mouth (v=0, z=-1.75): wide circular swirling vortex
     * - Shattered hex throat (v=1, z=+0.02): locks EXACTLY onto the 6-sided flat-top hexagon
     *   perimeter (inset 0.975) so it never bleeds onto neighboring intact hex frames!
     */
    fun buildExteriorSuctionFunnel(segs: Int = 24, rings: Int = 14): FloatArray {
        val out = ArrayList<Float>(segs * rings * 6 * 8)
        fun samplePt(u: Float, v: Float): Pair<FloatArray, FloatArray> {
            val ang = u * 2f * PI.toFloat()
            val (hx, hy) = sampleFlatTopHex(u, 0.975f)
            // Twist smoothly unwinds to 0 right before the hex frame so throat edges lock crisp!
            val outerWeight = (1f - v) * (1f - v)
            val twist = outerWeight * 1.35f
            val vortexRad = 0.49f + outerWeight * 0.92f
            val vx = cos(ang + twist) * vortexRad
            val vy = sin(ang + twist) * vortexRad

            val hexLock = smoothStep(0.32f, 0.96f, v)
            val px = vx + (hx - vx) * hexLock
            val py = vy + (hy - vy) * hexLock
            val pz = -1.72f + v * 1.74f

            val rLen = sqrt(px * px + py * py).coerceAtLeast(1e-4f)
            val nx = -(px / rLen) * 0.78f
            val ny = -(py / rLen) * 0.78f
            val nz = 0.62f
            return floatArrayOf(px, py, pz) to floatArrayOf(nx, ny, nz)
        }

        fun emitV(p: FloatArray, n: FloatArray, u: Float, v: Float) {
            out.add(p[0]); out.add(p[1]); out.add(p[2])
            out.add(n[0]); out.add(n[1]); out.add(n[2])
            out.add(u); out.add(v)
        }

        for (r in 0 until rings) {
            val v0 = r.toFloat() / rings
            val v1 = (r + 1).toFloat() / rings
            for (s in 0 until segs) {
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                val (p00, n00) = samplePt(u0, v0)
                val (p10, n10) = samplePt(u1, v0)
                val (p11, n11) = samplePt(u1, v1)
                val (p01, n01) = samplePt(u0, v1)
                emitV(p00, n00, u0, v0); emitV(p10, n10, u1, v0); emitV(p11, n11, u1, v1)
                emitV(p00, n00, u0, v0); emitV(p11, n11, u1, v1); emitV(p01, n01, u0, v1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * DECOUPLED HEX-TO-ROUND 3D VOLUMETRIC BREACH STREAM PRISM:
     * - Local XY is strictly the unit cross-section [-0.5..+0.5] (scaled by exact hex aperture in VS!)
     * - Local Z is normalized stream progress v in [0..1] (bent along exact Torricelli parabola in VS!)
     * - At v=0 (the shattered hex bezel): EXACT 6-sided flat-top hexagon matching buildHexPane()!
     * - As v progresses 0 -> 1: smoothly rounds under gravity & surface tension into an arching jet!
     */
    fun buildBreachJetTube(radialSegs: Int = 24, lengthRings: Int = 20): FloatArray {
        val out = ArrayList<Float>(radialSegs * lengthRings * 6 * 8)
        fun ringPt(u: Float, v: Float): Pair<FloatArray, FloatArray> {
            val (hx, hy) = sampleFlatTopHex(u, 0.975f)
            val ang = u * 2f * PI.toFloat()
            val pinch = sin(v.coerceAtMost(0.55f) * PI.toFloat() / 0.55f) * 0.055f
            val rRound = 0.44f - pinch + v * v * 0.16f
            val rx = cos(ang) * rRound
            val ry = sin(ang) * rRound

            // Exact crisp 6-sided hexagon at the broken frame -> smoothly rounds as it arcs into room
            val roundMorph = smoothStep(0.06f, 0.56f, v)
            val px = hx + (rx - hx) * roundMorph
            val py = hy + (ry - hy) * roundMorph

            val nLen = sqrt(px * px + py * py).coerceAtLeast(1e-4f)
            val nx = px / nLen
            val ny = py / nLen
            return floatArrayOf(px, py, v) to floatArrayOf(nx, ny, 0f)
        }

        fun emitV(p: FloatArray, n: FloatArray, u: Float, v: Float) {
            out.add(p[0]); out.add(p[1]); out.add(p[2])
            out.add(n[0]); out.add(n[1]); out.add(n[2])
            out.add(u); out.add(v)
        }

        for (r in 0 until lengthRings) {
            val v0 = r.toFloat() / lengthRings
            val v1 = (r + 1).toFloat() / lengthRings
            for (s in 0 until radialSegs) {
                val u0 = s.toFloat() / radialSegs
                val u1 = (s + 1).toFloat() / radialSegs
                val (p00, n00) = ringPt(u0, v0)
                val (p10, n10) = ringPt(u1, v0)
                val (p11, n11) = ringPt(u1, v1)
                val (p01, n01) = ringPt(u0, v1)
                emitV(p00, n00, u0, v0); emitV(p10, n10, u1, v0); emitV(p11, n11, u1, v1)
                emitV(p00, n00, u0, v0); emitV(p11, n11, u1, v1); emitV(p01, n01, u0, v1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Translucent rushing water core filling the exact 6-sided flat-top hexagon opening so looking
     * straight head-on into a shattered hex shows solid, churning ocean water & foam instead of a hollow gap!
     * UV.x = angular perimeter coordinate (0..1), UV.y = radial distance from center (0=center -> 1=hex rim).
     */
    fun buildHexApertureCore(segs: Int = 24, rings: Int = 6): FloatArray {
        val out = ArrayList<Float>(segs * rings * 6 * 8)
        fun samplePt(u: Float, radFrac: Float): Pair<FloatArray, FloatArray> {
            val (hx, hy) = sampleFlatTopHex(u, 0.975f)
            val px = hx * radFrac
            val py = hy * radFrac
            // Slight inward pressurized hydrostatic dome bulge right at the hex throat!
            val pz = 0.01f + (1f - radFrac * radFrac) * 0.14f
            val nx = px * 0.45f
            val ny = py * 0.45f
            val nz = 0.92f
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
            return floatArrayOf(px, py, pz) to floatArrayOf(nx / nl, ny / nl, nz / nl)
        }

        fun emitV(p: FloatArray, n: FloatArray, u: Float, v: Float) {
            out.add(p[0]); out.add(p[1]); out.add(p[2])
            out.add(n[0]); out.add(n[1]); out.add(n[2])
            out.add(u); out.add(v)
        }

        for (r in 0 until rings) {
            val f0 = r.toFloat() / rings
            val f1 = (r + 1).toFloat() / rings
            for (s in 0 until segs) {
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                val (p00, n00) = samplePt(u0, f0)
                val (p10, n10) = samplePt(u1, f0)
                val (p11, n11) = samplePt(u1, f1)
                val (p01, n01) = samplePt(u0, f1)
                emitV(p00, n00, u0, f0); emitV(p10, n10, u1, f0); emitV(p11, n11, u1, f1)
                emitV(p00, n00, u0, f0); emitV(p11, n11, u1, f1); emitV(p01, n01, u0, f1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Exact flat-top hex skylight waterfall cascade: locks to the 6-sided ceiling hex frame at y=0
     * and smoothly rounds into a roaring vertical falling column down to y=-1.
     */
    fun buildCeilingHexCascade(segs: Int = 24, rows: Int = 16): FloatArray {
        val out = ArrayList<Float>(segs * rows * 6 * 8)
        fun samplePt(u: Float, v: Float): Pair<FloatArray, FloatArray> {
            val (hx, hz) = sampleFlatTopHex(u, 0.975f)
            val ang = u * 2f * PI.toFloat()
            val rRound = 0.43f - sin(v * PI.toFloat()) * 0.06f + v * v * 0.16f
            val rx = cos(ang) * rRound
            val rz = sin(ang) * rRound
            val morph = smoothStep(0.06f, 0.55f, v)
            val px = hx + (rx - hx) * morph
            val pz = hz + (rz - hz) * morph
            val nl = sqrt(px * px + pz * pz).coerceAtLeast(1e-4f)
            return floatArrayOf(px, -v, pz) to floatArrayOf(px / nl, 0.14f, pz / nl)
        }

        fun emitV(p: FloatArray, n: FloatArray, u: Float, v: Float) {
            out.add(p[0]); out.add(p[1]); out.add(p[2])
            out.add(n[0]); out.add(n[1]); out.add(n[2])
            out.add(u); out.add(v)
        }

        for (r in 0 until rows) {
            val v0 = r.toFloat() / rows
            val v1 = (r + 1).toFloat() / rows
            for (s in 0 until segs) {
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                val (p00, n00) = samplePt(u0, v0)
                val (p10, n10) = samplePt(u1, v0)
                val (p11, n11) = samplePt(u1, v1)
                val (p01, n01) = samplePt(u0, v1)
                emitV(p00, n00, u0, v0); emitV(p10, n10, u1, v0); emitV(p11, n11, u1, v1)
                emitV(p00, n00, u0, v0); emitV(p11, n11, u1, v1); emitV(p01, n01, u0, v1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Persistent jagged broken glass teeth clinging inside the 6-sided titanium bezel of a
     * shattered hexagonal pane (local XY flat-top hex [-0.5..0.5], thickness Z in [-0.46..0.46]).
     */
    fun buildShatteredHexRim(): FloatArray {
        val out = ArrayList<Float>(180 * 8)
        val vx = floatArrayOf(0.50f, 0.25f, -0.25f, -0.50f, -0.25f, 0.25f)
        val vy = floatArrayOf(0.00f, 0.50f, 0.50f, 0.00f, -0.50f, -0.50f)
        val hz = 0.44f
        // Deterministic asymmetric jagged tooth tips jutting inward from each hex edge
        val toothDepth = floatArrayOf(0.18f, 0.13f, 0.22f, 0.15f, 0.20f, 0.14f)
        val toothBias = floatArrayOf(0.36f, 0.62f, 0.44f, 0.58f, 0.34f, 0.64f)

        for (i in 0 until 6) {
            val n = (i + 1) % 6
            val ax = vx[i]; val ay = vy[i]
            val bx = vx[n]; val by = vy[n]
            val t = toothBias[i]
            val midX = ax + (bx - ax) * t
            val midY = ay + (by - ay) * t
            // Point jagged shard tip inward toward (0,0)
            val d = toothDepth[i]
            val tipX = midX * (1f - d * 2.1f)
            val tipY = midY * (1f - d * 2.1f)

            // Secondary micro-tooth on same edge
            val t2 = (t + 0.32f) % 0.85f + 0.08f
            val m2x = ax + (bx - ax) * t2
            val m2y = ay + (by - ay) * t2
            val tip2X = m2x * (1f - d * 1.15f)
            val tip2Y = m2y * (1f - d * 1.15f)

            // Main jagged crystal tooth (front, back, and bevel thickness faces)
            val pA0 = floatArrayOf(ax, ay, hz); val pB0 = floatArrayOf(bx, by, hz)
            val pT0 = floatArrayOf(tipX, tipY, hz * 0.72f)
            val pA1 = floatArrayOf(ax, ay, -hz); val pB1 = floatArrayOf(bx, by, -hz)
            val pT1 = floatArrayOf(tipX, tipY, -hz * 0.72f)
            emitTri(out, pA0, pB0, pT0, ax + 0.5f, ay + 0.5f, bx + 0.5f, by + 0.5f, tipX + 0.5f, tipY + 0.5f)
            emitTri(out, pB1, pA1, pT1, bx + 0.5f, by + 0.5f, ax + 0.5f, ay + 0.5f, tipX + 0.5f, tipY + 0.5f)
            emitQuadAuto(out, pA0, pT0, pT1, pA1)
            emitQuadAuto(out, pT0, pB0, pB1, pT1)

            // Secondary jagged tooth for organic broken profile
            val sA = floatArrayOf(ax + (bx - ax) * 0.15f, ay + (by - ay) * 0.15f, hz * 0.85f)
            val sB = floatArrayOf(ax + (bx - ax) * 0.82f, ay + (by - ay) * 0.82f, hz * 0.85f)
            val sT = floatArrayOf(tip2X, tip2Y, 0f)
            emitTri(out, sA, sB, sT, 0.1f, 0.1f, 0.9f, 0.1f, 0.5f, 0.35f)
            emitTri(out, sB, sA, sT, 0.9f, 0.1f, 0.1f, 0.1f, 0.5f, 0.35f)
        }
        return out.toFloatArray()
    }

    /** Persistent jagged broken glass teeth clinging inside shattered rectangular interior door/partition frames. */
    fun buildShatteredRectRim(): FloatArray {
        val out = ArrayList<Float>(160 * 8)
        val hz = 0.42f
        val corners = arrayOf(
            floatArrayOf(-0.5f, -0.5f),
            floatArrayOf(0.5f, -0.5f),
            floatArrayOf(0.5f, 0.5f),
            floatArrayOf(-0.5f, 0.5f)
        )
        for (e in 0 until 4) {
            val c0 = corners[e]; val c1 = corners[(e + 1) % 4]
            val teeth = 3
            for (k in 0 until teeth) {
                val f0 = k.toFloat() / teeth
                val f1 = (k + 1).toFloat() / teeth
                val fm = (f0 + f1) * 0.5f + ((k % 2) - 0.5f) * 0.08f
                val ax = c0[0] + (c1[0] - c0[0]) * f0
                val ay = c0[1] + (c1[1] - c0[1]) * f0
                val bx = c0[0] + (c1[0] - c0[0]) * f1
                val by = c0[1] + (c1[1] - c0[1]) * f1
                val mx = c0[0] + (c1[0] - c0[0]) * fm
                val my = c0[1] + (c1[1] - c0[1]) * fm
                val inset = 0.11f + ((e + k * 2) % 3) * 0.045f
                val tx = mx * (1f - inset * 1.6f)
                val ty = my * (1f - inset * 1.6f)
                val pA0 = floatArrayOf(ax, ay, hz); val pB0 = floatArrayOf(bx, by, hz); val pT0 = floatArrayOf(tx, ty, hz * 0.6f)
                val pA1 = floatArrayOf(ax, ay, -hz); val pB1 = floatArrayOf(bx, by, -hz); val pT1 = floatArrayOf(tx, ty, -hz * 0.6f)
                emitTri(out, pA0, pB0, pT0, ax + 0.5f, ay + 0.5f, bx + 0.5f, by + 0.5f, tx + 0.5f, ty + 0.5f)
                emitTri(out, pB1, pA1, pT1, bx + 0.5f, by + 0.5f, ax + 0.5f, ay + 0.5f, tx + 0.5f, ty + 0.5f)
                emitQuadAuto(out, pA0, pT0, pT1, pA1)
                emitQuadAuto(out, pT0, pB0, pB1, pT1)
            }
        }
        return out.toFloatArray()
    }

    /** Shard Variant 1: Irregular 5-sided beveled glass plate splinter. */
    fun buildPolyShard(): FloatArray {
        val out = ArrayList<Float>(48 * 8)
        val t = 0.06f
        val pts = arrayOf(
            floatArrayOf(-0.48f, -0.24f),
            floatArrayOf(0.18f, -0.44f),
            floatArrayOf(0.52f, 0.06f),
            floatArrayOf(0.14f, 0.48f),
            floatArrayOf(-0.36f, 0.32f)
        )
        val cF = floatArrayOf(0f, 0f, t)
        val cB = floatArrayOf(0f, 0f, -t)
        for (i in pts.indices) {
            val n = (i + 1) % pts.size
            val aF = floatArrayOf(pts[i][0], pts[i][1], t)
            val bF = floatArrayOf(pts[n][0], pts[n][1], t)
            val aB = floatArrayOf(pts[i][0], pts[i][1], -t)
            val bB = floatArrayOf(pts[n][0], pts[n][1], -t)
            emitTri(out, cF, aF, bF)
            emitTri(out, cB, bB, aB)
            emitQuadAuto(out, aF, aB, bB, bF)
        }
        return out.toFloatArray()
    }

    /** Shard Variant 2: Chunky diced tempered-glass cube crystal. */
    fun buildCubeShard(): FloatArray {
        val out = ArrayList<Float>(36 * 8)
        emitBox(out, 0f, 0f, 0f, 0.28f, 0.24f, 0.16f)
        return out.toFloatArray()
    }

    /** Shard Variant 3: Long razor-sharp elongated glass dagger wedge. */
    fun buildWedgeShard(): FloatArray {
        val out = ArrayList<Float>(30 * 8)
        val t = 0.055f
        val aF = floatArrayOf(-0.18f, -0.68f, t); val bF = floatArrayOf(0.24f, -0.42f, t); val cF = floatArrayOf(0.04f, 0.78f, t * 0.4f)
        val aB = floatArrayOf(-0.18f, -0.68f, -t); val bB = floatArrayOf(0.24f, -0.42f, -t); val cB = floatArrayOf(0.04f, 0.78f, -t * 0.4f)
        emitTri(out, aF, bF, cF)
        emitTri(out, cB, bB, aB)
        emitQuadAuto(out, aF, aB, bB, bF)
        emitQuadAuto(out, bF, bB, cB, cF)
        emitQuadAuto(out, cF, cB, aB, aF)
        return out.toFloatArray()
    }

    // =========================================================================
    // 2. LIVING OCEAN FAUNA & FLORA MESHES (GPU-ANIMATED VERTICES!)
    // =========================================================================

    /**
     * Streamlined 3D Tropical Reef Fish (+Z = nose, -Z = forked caudal tail, +Y = dorsal fin).
     * Local Z runs +0.52 (nose) -> -0.58 (tail tips) so GPU tail-swim wave bends rear half smoothly!
     */
    fun buildReefFish(): FloatArray {
        val out = ArrayList<Float>(240 * 8)
        // Sculpted fusiform body profile rings from nose (+Z) to tail peduncle (-Z)
        val zSteps = floatArrayOf(0.50f, 0.34f, 0.14f, -0.08f, -0.26f, -0.38f)
        val rxSteps = floatArrayOf(0.015f, 0.095f, 0.13f, 0.105f, 0.052f, 0.022f)
        val rySteps = floatArrayOf(0.022f, 0.18f, 0.27f, 0.24f, 0.11f, 0.055f)
        val segs = 10

        fun bodyPt(ri: Int, s: Int): FloatArray {
            val a = (s.toDouble() / segs) * 2.0 * PI
            return floatArrayOf(
                cos(a).toFloat() * rxSteps[ri],
                sin(a).toFloat() * rySteps[ri],
                zSteps[ri]
            )
        }
        for (ri in 0 until zSteps.size - 1) {
            val v0 = ri.toFloat() / (zSteps.size - 1)
            val v1 = (ri + 1).toFloat() / (zSteps.size - 1)
            for (s in 0 until segs) {
                val sn = (s + 1) % segs
                emitQuadAuto(out, bodyPt(ri, s), bodyPt(ri, sn), bodyPt(ri + 1, sn), bodyPt(ri + 1, s), s.toFloat() / segs, v0, (s + 1f) / segs, v1)
            }
        }
        // Forked crescent caudal tail fin (extends to z = -0.62)
        val tBaseTop = floatArrayOf(0f, 0.048f, -0.36f)
        val tBaseBot = floatArrayOf(0f, -0.048f, -0.36f)
        val tNotch = floatArrayOf(0f, 0f, -0.49f)
        val tTipTop = floatArrayOf(0f, 0.24f, -0.62f)
        val tTipBot = floatArrayOf(0f, -0.22f, -0.60f)
        emitDoubleSidedQuad(out, tBaseTop, tTipTop, tNotch, tBaseBot, 0f, 0.7f, 1f, 1f)
        emitDoubleSidedQuad(out, tBaseBot, tNotch, tTipBot, tBaseBot, 0f, 0.7f, 1f, 1f)

        // Swept dorsal crest fin & ventral fin
        emitDoubleSidedQuad(
            out,
            floatArrayOf(0f, 0.24f, 0.16f),
            floatArrayOf(0f, 0.42f, -0.06f),
            floatArrayOf(0f, 0.28f, -0.28f),
            floatArrayOf(0f, 0.11f, -0.25f)
        )
        emitDoubleSidedQuad(
            out,
            floatArrayOf(0f, -0.21f, 0.02f),
            floatArrayOf(0f, -0.34f, -0.14f),
            floatArrayOf(0f, -0.16f, -0.28f),
            floatArrayOf(0f, -0.10f, -0.22f)
        )
        // Twin swept pectoral fins
        for (side in floatArrayOf(-1f, 1f)) {
            emitDoubleSidedQuad(
                out,
                floatArrayOf(side * 0.10f, -0.04f, 0.18f),
                floatArrayOf(side * 0.28f, -0.08f, 0.04f),
                floatArrayOf(side * 0.20f, -0.12f, -0.08f),
                floatArrayOf(side * 0.08f, -0.07f, 0.02f)
            )
        }
        return out.toFloatArray()
    }

    /**
     * Graceful Wide-Winged Manta Ray (+Z = forward, X in [-1.15..+1.15] = sweeping pectoral wings).
     * GPU animation ripples Y as a smooth sinusoidal wave along abs(aPos.x)!
     */
    fun buildMantaRay(): FloatArray {
        val out = ArrayList<Float>(180 * 8)
        val wingSteps = 6
        fun wingSection(side: Float, t: Float): Array<FloatArray> {
            // t = 0 at spine -> 1 at wingtip
            val x = side * t * 1.15f
            val leadZ = 0.48f - t * 0.54f
            val trailZ = -0.38f + t * 0.18f
            val thick = (1f - t * 0.88f) * 0.12f
            val midZ = (leadZ + trailZ) * 0.5f + 0.06f
            val liftY = sin(t * PI.toFloat()) * 0.04f
            return arrayOf(
                floatArrayOf(x, liftY, leadZ),
                floatArrayOf(x, liftY + thick, midZ),
                floatArrayOf(x, liftY, trailZ),
                floatArrayOf(x, liftY - thick * 0.7f, midZ)
            )
        }
        for (side in floatArrayOf(-1f, 1f)) {
            for (i in 0 until wingSteps) {
                val t0 = i.toFloat() / wingSteps
                val t1 = (i + 1).toFloat() / wingSteps
                val s0 = wingSection(side, t0)
                val s1 = wingSection(side, t1)
                // Upper wing surface (2 strips) + lower wing surface (2 strips)
                if (side > 0f) {
                    emitQuadAuto(out, s0[0], s1[0], s1[1], s0[1])
                    emitQuadAuto(out, s0[1], s1[1], s1[2], s0[2])
                    emitQuadAuto(out, s0[2], s1[2], s1[3], s0[3])
                    emitQuadAuto(out, s0[3], s1[3], s1[0], s0[0])
                } else {
                    emitQuadAuto(out, s1[0], s0[0], s0[1], s1[1])
                    emitQuadAuto(out, s1[1], s0[1], s0[2], s1[2])
                    emitQuadAuto(out, s1[2], s0[2], s0[3], s1[3])
                    emitQuadAuto(out, s1[3], s0[3], s0[0], s1[0])
                }
            }
            // Twin forward cephalic horn lobes
            emitDoubleSidedQuad(
                out,
                floatArrayOf(side * 0.16f, 0.01f, 0.44f),
                floatArrayOf(side * 0.22f, -0.02f, 0.66f),
                floatArrayOf(side * 0.14f, -0.04f, 0.64f),
                floatArrayOf(side * 0.11f, -0.02f, 0.42f)
            )
        }
        // Long tapering whip tail extending to z = -1.35
        emitTaperedTube(
            out,
            listOf(
                floatArrayOf(0f, 0f, -0.34f),
                floatArrayOf(0f, -0.01f, -0.68f),
                floatArrayOf(0f, -0.02f, -1.04f),
                floatArrayOf(0f, -0.03f, -1.38f)
            ),
            listOf(0.038f, 0.024f, 0.013f, 0.005f),
            segs = 6
        )
        return out.toFloatArray()
    }

    /**
     * High-LOD Giant Ocean Kelp Forest Cluster (y from 0 at seabed holdfast up to 1.0 at canopy tips).
     * Features 7 S-curved stalks, spherical pneumatocyst gas bladders at leaf nodes, and multi-segment
     * undulating ruffled kelp ribbons. UV.y encodes normalized height [0..1] for GPU ocean-current sway!
     */
    fun buildKelpCluster(): FloatArray {
        val out = ArrayList<Float>(1400 * 8)
        // Root holdfast gnarled base mound
        val holdfastPts = listOf(
            floatArrayOf(0f, 0f, 0f),
            floatArrayOf(0f, 0.045f, 0f),
            floatArrayOf(0f, 0.09f, 0f)
        )
        emitTaperedTube(out, holdfastPts, listOf(0.24f, 0.16f, 0.07f), segs = 7, vStart = 0f, vEnd = 0.06f)

        val stalkOffsets = arrayOf(
            floatArrayOf(0.00f, 0.00f, 1.00f, 0.0f),
            floatArrayOf(-0.22f, 0.15f, 0.90f, 1.1f),
            floatArrayOf(0.21f, -0.16f, 0.94f, 2.3f),
            floatArrayOf(-0.15f, -0.21f, 0.78f, 3.5f),
            floatArrayOf(0.18f, 0.19f, 0.84f, 4.6f),
            floatArrayOf(-0.06f, 0.25f, 0.72f, 5.4f),
            floatArrayOf(0.25f, 0.04f, 0.68f, 0.6f)
        )
        for (st in stalkOffsets) {
            val ox = st[0]; val oz = st[1]; val maxH = st[2]; val angBase = st[3]
            val segs = 9
            val pts = ArrayList<FloatArray>(segs + 1)
            val rads = ArrayList<Float>(segs + 1)
            for (i in 0..segs) {
                val f = i.toFloat() / segs
                val curveX = ox + sin(f * 4.2f + angBase) * 0.13f * f
                val curveZ = oz + cos(f * 3.6f + angBase) * 0.13f * f
                pts += floatArrayOf(curveX, f * maxH, curveZ)
                rads += (0.024f * (1f - f * 0.58f))
            }
            emitTaperedTube(out, pts, rads, segs = 5, vStart = 0f, vEnd = maxH)

            // Spherical pneumatocyst gas bladders + 3-segment undulating ruffled kelp ribbons
            for (i in 1 until segs) {
                val p = pts[i]
                val f = i.toFloat() / segs
                val vNode = (f * maxH).coerceIn(0f, 1f)
                val leafAng = angBase + i * 2.25f
                val dx = cos(leafAng); val dz = sin(leafAng)
                val px = -dz; val pz = dx

                // Small gas-bladder bulb at the blade base
                val bx = p[0] + dx * 0.032f
                val by = p[1] + 0.012f
                val bz = p[2] + dz * 0.032f
                emitTaperedTube(
                    out,
                    listOf(
                        floatArrayOf(p[0], p[1], p[2]),
                        floatArrayOf(bx, by, bz),
                        floatArrayOf(bx + dx * 0.030f, by + 0.014f, bz + dz * 0.030f)
                    ),
                    listOf(0.012f, 0.032f, 0.010f),
                    segs = 5,
                    vStart = vNode,
                    vEnd = (vNode + 0.03f).coerceAtMost(1f)
                )

                // 3-segment undulating ruffled kelp blade
                val leafLen = 0.28f + (1f - f * 0.65f) * 0.16f
                val wBase = 0.068f
                val s0x = bx + dx * 0.025f; val s0y = by + 0.012f; val s0z = bz + dz * 0.025f
                val segCount = 3
                var prevL = floatArrayOf(s0x + px * 0.016f, s0y, s0z + pz * 0.016f)
                var prevR = floatArrayOf(s0x - px * 0.016f, s0y, s0z - pz * 0.016f)
                var prevV = vNode
                for (k in 1..segCount) {
                    val kt = k.toFloat() / segCount
                    val reach = leafLen * kt
                    val archY = sin(kt * PI.toFloat() * 0.85f) * 0.07f - kt * kt * 0.035f
                    val ruffle = sin(kt * 8.5f + i * 1.7f) * 0.026f
                    val w = wBase * sin(kt * PI.toFloat() * 0.88f).coerceAtLeast(0.18f)
                    val cx = s0x + dx * reach
                    val cy = s0y + archY
                    val cz = s0z + dz * reach
                    val curV = (vNode + kt * 0.14f).coerceAtMost(1f)
                    if (k < segCount) {
                        val curL = floatArrayOf(cx + px * w, cy + ruffle, cz + pz * w)
                        val curR = floatArrayOf(cx - px * w, cy - ruffle, cz - pz * w)
                        emitDoubleSidedQuad(out, prevL, prevR, curR, curL, 0f, prevV, 1f, curV)
                        prevL = curL; prevR = curR; prevV = curV
                    } else {
                        val tip = floatArrayOf(cx, cy, cz)
                        emitTri(out, prevL, prevR, tip, 0f, prevV, 1f, prevV, 0.5f, curV)
                        emitTri(out, prevR, prevL, tip, 1f, prevV, 0f, prevV, 0.5f, curV)
                    }
                }
            }
        }
        return out.toFloatArray()
    }

    /** Dense 19-blade curved 4-segment seabed seagrass meadow tuft (y in [0..1], UV.y encodes sway weight). */
    fun buildSeagrassTuft(): FloatArray {
        val out = ArrayList<Float>(760 * 8)
        val bladeCount = 19
        for (i in 0 until bladeCount) {
            val ang = i * 2.39996f + (i % 4) * 0.14f // golden-angle natural clump distribution
            val ringFrac = sqrt((i + 0.5f) / bladeCount)
            val r0 = 0.04f + ringFrac * 0.34f
            val ox = cos(ang) * r0
            val oz = sin(ang) * r0
            val leanDir = ang + sin(i * 1.9f) * 0.45f
            val leanAmt = 0.18f + (i % 5) * 0.055f
            val leanX = cos(leanDir) * leanAmt
            val leanZ = sin(leanDir) * leanAmt
            val twistAng = leanDir + 0.45f * sin(i * 2.3f)
            val px = -sin(twistAng) * (0.036f + (i % 3) * 0.009f)
            val pz = cos(twistAng) * (0.036f + (i % 3) * 0.009f)
            val h = 0.62f + (i % 5) * 0.11f

            val steps = 4
            var prevL = floatArrayOf(ox + px, 0f, oz + pz)
            var prevR = floatArrayOf(ox - px, 0f, oz - pz)
            var prevV = 0f
            for (s in 1..steps) {
                val t = s.toFloat() / steps
                val bend = t * t
                val cx = ox + leanX * bend
                val cz = oz + leanZ * bend
                val cy = h * (t - 0.10f * t * t * t)
                val taper = (1f - t * 0.85f).coerceAtLeast(0.08f)
                if (s < steps) {
                    val curL = floatArrayOf(cx + px * taper, cy, cz + pz * taper)
                    val curR = floatArrayOf(cx - px * taper, cy, cz - pz * taper)
                    emitDoubleSidedQuad(out, prevL, prevR, curR, curL, 0f, prevV, 1f, t)
                    prevL = curL; prevR = curR; prevV = t
                } else {
                    val tip = floatArrayOf(cx, cy, cz)
                    emitTri(out, prevL, prevR, tip, 0f, prevV, 1f, prevV, 0.5f, 1f)
                    emitTri(out, prevR, prevL, tip, 1f, prevV, 0f, prevV, 0.5f, 1f)
                }
            }
        }
        return out.toFloatArray()
    }

    /** Branching multi-forked Staghorn Reef Coral Colony (y in [0..1]). */
    fun buildCoralStaghorn(): FloatArray {
        val out = ArrayList<Float>(580 * 8)
        val branches = arrayOf(
            listOf(floatArrayOf(0f, 0f, 0f), floatArrayOf(0.03f, 0.34f, 0.02f), floatArrayOf(0.10f, 0.68f, 0.08f), floatArrayOf(0.16f, 0.98f, 0.14f)),
            listOf(floatArrayOf(0.03f, 0.34f, 0.02f), floatArrayOf(-0.16f, 0.60f, 0.12f), floatArrayOf(-0.28f, 0.88f, 0.22f)),
            listOf(floatArrayOf(0.02f, 0.24f, -0.02f), floatArrayOf(0.24f, 0.50f, -0.14f), floatArrayOf(0.38f, 0.78f, -0.22f)),
            listOf(floatArrayOf(-0.02f, 0.18f, 0.04f), floatArrayOf(-0.26f, 0.42f, -0.18f), floatArrayOf(-0.42f, 0.66f, -0.28f)),
            listOf(floatArrayOf(0.10f, 0.68f, 0.08f), floatArrayOf(-0.04f, 0.86f, -0.10f), floatArrayOf(-0.08f, 1.02f, -0.18f)),
            listOf(floatArrayOf(0.24f, 0.50f, -0.14f), floatArrayOf(0.34f, 0.68f, 0.10f), floatArrayOf(0.42f, 0.84f, 0.22f)),
            listOf(floatArrayOf(-0.16f, 0.60f, 0.12f), floatArrayOf(-0.04f, 0.78f, 0.32f))
        )
        for (br in branches) {
            val rads = br.indices.map { i ->
                val f = i.toFloat() / (br.size - 1).coerceAtLeast(1)
                0.088f * (1f - f * 0.62f)
            }
            emitTaperedTube(out, br, rads, segs = 6)
        }
        return out.toFloatArray()
    }

    /** Sculpted organic grooved Brain Coral Dome (y in [0..0.7]). */
    fun buildCoralBrain(): FloatArray {
        val lonS = 16; val latS = 8
        val out = ArrayList<Float>(lonS * latS * 6 * 8)
        fun pt(lat: Double, lon: Double): FloatArray {
            val cl = cos(lat)
            val bx = (cl * cos(lon)).toFloat()
            val by = sin(lat).toFloat().coerceAtLeast(0f)
            val bz = (cl * sin(lon)).toFloat()
            val groove = 1f + 0.09f * sin(lon * 8.0 + sin(lat * 6.0) * 2.2).toFloat() * cos(lat * 5.0).toFloat()
            return floatArrayOf(bx * 0.52f * groove, by * 0.44f * groove, bz * 0.52f * groove)
        }
        for (iy in 0 until latS) {
            val lat0 = (iy.toDouble() / latS) * PI * 0.5
            val lat1 = ((iy + 1).toDouble() / latS) * PI * 0.5
            for (ix in 0 until lonS) {
                val lon0 = (ix.toDouble() / lonS) * 2.0 * PI
                val lon1 = ((ix + 1).toDouble() / lonS) * 2.0 * PI
                emitQuadAuto(out, pt(lat0, lon0), pt(lat0, lon1), pt(lat1, lon1), pt(lat1, lon0))
            }
        }
        return out.toFloatArray()
    }

    /** Layered lacy Gorgonian Sea-Fan Coral (broad undulating ribbed lattice fan). */
    fun buildCoralFan(): FloatArray {
        val out = ArrayList<Float>(300 * 8)
        val ribs = 7
        for (r in 0 until ribs) {
            val t = (r.toFloat() / (ribs - 1)) * 2f - 1f // -1..+1 fan angle
            val ang = t * 1.05f
            val h = 0.94f - abs(t) * 0.22f
            val pts = listOf(
                floatArrayOf(0f, 0f, 0f),
                floatArrayOf(sin(ang) * 0.24f, h * 0.34f, sin(t * 4f) * 0.05f),
                floatArrayOf(sin(ang) * 0.52f, h * 0.68f, cos(t * 3f) * 0.07f),
                floatArrayOf(sin(ang) * 0.72f, h, sin(t * 5f) * 0.09f)
            )
            emitTaperedTube(out, pts, listOf(0.042f, 0.032f, 0.022f, 0.012f), segs = 5)
            // Delicate fanning web blades connecting adjacent ribs
            if (r < ribs - 1) {
                val tn = ((r + 1).toFloat() / (ribs - 1)) * 2f - 1f
                val angN = tn * 1.05f
                val hN = 0.94f - abs(tn) * 0.22f
                emitDoubleSidedQuad(
                    out,
                    floatArrayOf(sin(ang) * 0.24f, h * 0.34f, sin(t * 4f) * 0.05f),
                    floatArrayOf(sin(angN) * 0.24f, hN * 0.34f, sin(tn * 4f) * 0.05f),
                    floatArrayOf(sin(angN) * 0.66f, hN * 0.90f, sin(tn * 5f) * 0.08f),
                    floatArrayOf(sin(ang) * 0.66f, h * 0.90f, sin(t * 5f) * 0.08f),
                    0f, 0.3f, 1f, 0.95f
                )
            }
        }
        return out.toFloatArray()
    }

    /** Radiant Bioluminescent Sea Anemone Crown (12 curving soft-glowing tentacles). */
    fun buildAnemoneCluster(): FloatArray {
        val out = ArrayList<Float>(360 * 8)
        for (i in 0 until 12) {
            val a = (i.toFloat() / 12f) * 2f * PI.toFloat()
            val inner = (i and 1) == 0
            val reach = if (inner) 0.26f else 0.44f
            val h = if (inner) 0.58f else 0.42f
            val ca = cos(a); val sa = sin(a)
            val pts = listOf(
                floatArrayOf(ca * 0.07f, 0f, sa * 0.07f),
                floatArrayOf(ca * reach * 0.55f, h * 0.58f, sa * reach * 0.55f),
                floatArrayOf(ca * reach, h, sa * reach)
            )
            emitTaperedTube(out, pts, listOf(0.055f, 0.040f, 0.018f), segs = 5, vStart = 0f, vEnd = 1f)
        }
        return out.toFloatArray()
    }

    /** Rolling organic sandy ocean seabed reef shelf mound. */
    fun buildSeabedMound(): FloatArray {
        val div = 10
        val out = ArrayList<Float>(div * div * 6 * 8)
        fun pt(ix: Int, iz: Int): FloatArray {
            val u = ix.toFloat() / div - 0.5f
            val v = iz.toFloat() / div - 0.5f
            val r2 = (u * u + v * v) * 4f
            val dome = (1f - r2).coerceAtLeast(0f)
            val ripple = sin(u * 14f + v * 6f) * 0.045f + cos(v * 11f - u * 5f) * 0.035f
            return floatArrayOf(u, dome * dome * 0.55f + ripple * dome, v)
        }
        for (ix in 0 until div) {
            for (iz in 0 until div) {
                emitQuadAuto(out, pt(ix, iz), pt(ix, iz + 1), pt(ix + 1, iz + 1), pt(ix + 1, iz))
            }
        }
        return out.toFloatArray()
    }

    // =========================================================================
    // 3. HIGH-LOD LUXURY INTERIOR & ARCHITECTURAL COMPOSITE MESHES
    // =========================================================================

    /** Sculpted curved-shell designer dining / lounge chair (4 splayed legs + seat + contoured wraparound backrest). */
    fun buildLoungeChair(): FloatArray {
        val out = ArrayList<Float>(380 * 8)
        // 4 sleek tapered splayed legs (y: 0 -> 0.44)
        for (sx in floatArrayOf(-1f, 1f)) {
            for (sz in floatArrayOf(-1f, 1f)) {
                emitTaperedTube(
                    out,
                    listOf(floatArrayOf(sx * 0.24f, 0f, sz * 0.24f), floatArrayOf(sx * 0.19f, 0.44f, sz * 0.19f)),
                    listOf(0.022f, 0.028f),
                    segs = 6
                )
            }
        }
        // Contoured rounded seat pad (y = 0.44..0.52)
        emitBox(out, 0f, 0.48f, 0.01f, 0.26f, 0.045f, 0.25f)
        // Curved wraparound shell backrest & armrests sweeping 200° around -Z
        val arcSegs = 10
        val rOut = 0.28f; val rIn = 0.23f
        val yBot = 0.48f; val yTop = 0.94f
        for (i in 0 until arcSegs) {
            val f0 = i.toFloat() / arcSegs
            val f1 = (i + 1).toFloat() / arcSegs
            val a0 = (-0.55f + f0 * 1.10f) * PI.toFloat() - PI.toFloat() * 0.5f
            val a1 = (-0.55f + f1 * 1.10f) * PI.toFloat() - PI.toFloat() * 0.5f
            // Taper height smoothly down at armrest tips
            val h0 = yBot + (yTop - yBot) * (0.52f + 0.48f * sin(f0 * PI.toFloat()))
            val h1 = yBot + (yTop - yBot) * (0.52f + 0.48f * sin(f1 * PI.toFloat()))
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val oB0 = floatArrayOf(c0 * rOut, yBot, s0 * rOut)
            val oB1 = floatArrayOf(c1 * rOut, yBot, s1 * rOut)
            val oT1 = floatArrayOf(c1 * rOut, h1, s1 * rOut)
            val oT0 = floatArrayOf(c0 * rOut, h0, s0 * rOut)
            val iB0 = floatArrayOf(c0 * rIn, yBot, s0 * rIn)
            val iB1 = floatArrayOf(c1 * rIn, yBot, s1 * rIn)
            val iT1 = floatArrayOf(c1 * rIn, h1, s1 * rIn)
            val iT0 = floatArrayOf(c0 * rIn, h0, s0 * rIn)
            emitQuadAuto(out, oB0, oB1, oT1, oT0)
            emitQuadAuto(out, iB1, iB0, iT0, iT1)
            emitQuadAuto(out, oT0, oT1, iT1, iT0)
        }
        return out.toFloatArray()
    }

    /** Graceful 180° curved luxury gooseneck faucet spout (for sinks & freestanding soaking tubs). */
    fun buildCurvedFaucet(): FloatArray {
        val out = ArrayList<Float>(200 * 8)
        val pts = ArrayList<FloatArray>(14)
        val rads = ArrayList<Float>(14)
        // Base escutcheon ring + vertical riser + smooth 180° arc down to aerator tip
        pts += floatArrayOf(0f, 0f, 0f); rads += 0.14f
        pts += floatArrayOf(0f, 0.05f, 0f); rads += 0.068f
        pts += floatArrayOf(0f, 0.48f, 0f); rads += 0.052f
        val arcSteps = 9
        for (i in 0..arcSteps) {
            val a = (i.toFloat() / arcSteps) * PI.toFloat()
            val y = 0.52f + sin(a) * 0.34f
            val z = (1f - cos(a)) * 0.28f
            pts += floatArrayOf(0f, y, z)
            rads += 0.048f
        }
        pts += floatArrayOf(0f, 0.44f, 0.56f); rads += 0.056f
        emitTaperedTube(out, pts, rads, segs = 10)
        return out.toFloatArray()
    }

    /** Sculpted fluted ceramic amphora vase + fanning sculptural palm stems. */
    fun buildBotanicalVase(): FloatArray {
        val out = ArrayList<Float>(280 * 8)
        val pts = listOf(
            floatArrayOf(0f, 0f, 0f),
            floatArrayOf(0f, 0.14f, 0f),
            floatArrayOf(0f, 0.34f, 0f),
            floatArrayOf(0f, 0.50f, 0f),
            floatArrayOf(0f, 0.62f, 0f)
        )
        emitTaperedTube(out, pts, listOf(0.18f, 0.27f, 0.25f, 0.13f, 0.16f), segs = 12)
        // 5 graceful fanning architectural botanical stems arching from the vase mouth
        for (i in 0 until 5) {
            val a = (i.toFloat() / 5f) * 2f * PI.toFloat() + 0.4f
            val dx = cos(a); val dz = sin(a)
            val px = -dz * 0.06f; val pz = dx * 0.06f
            val p0 = floatArrayOf(dx * 0.04f, 0.56f, dz * 0.04f)
            val p1L = floatArrayOf(dx * 0.22f + px, 0.86f, dz * 0.22f + pz)
            val p1R = floatArrayOf(dx * 0.22f - px, 0.86f, dz * 0.22f - pz)
            val pTip = floatArrayOf(dx * 0.36f, 0.98f, dz * 0.36f)
            emitTri(out, p0, p1L, pTip)
            emitTri(out, p0, pTip, p1R)
            emitTri(out, p0, pTip, p1L)
            emitTri(out, p0, p1R, pTip)
        }
        return out.toFloatArray()
    }

    /** Luxury dining & coffee-table styling cluster: sculpted platter, tall wine decanter & twin stemmed glasses. */
    fun buildTablewareSet(): FloatArray {
        val out = ArrayList<Float>(300 * 8)
        // Low oval centerpiece tray
        emitTaperedTube(
            out,
            listOf(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0.04f, 0f), floatArrayOf(0f, 0.07f, 0f)),
            listOf(0.34f, 0.44f, 0.42f),
            segs = 14
        )
        // Tall sculptural wine carafe/decanter
        emitTaperedTube(
            out,
            listOf(
                floatArrayOf(-0.12f, 0.04f, -0.05f),
                floatArrayOf(-0.12f, 0.16f, -0.05f),
                floatArrayOf(-0.12f, 0.32f, -0.05f),
                floatArrayOf(-0.12f, 0.46f, -0.05f),
                floatArrayOf(-0.12f, 0.54f, -0.05f)
            ),
            listOf(0.11f, 0.13f, 0.055f, 0.048f, 0.062f),
            segs = 10
        )
        // Twin stemmed crystal wine glasses
        for ((gx, gz) in listOf(0.14f to -0.08f, 0.16f to 0.12f)) {
            emitTaperedTube(
                out,
                listOf(
                    floatArrayOf(gx, 0.04f, gz),
                    floatArrayOf(gx, 0.06f, gz),
                    floatArrayOf(gx, 0.19f, gz),
                    floatArrayOf(gx, 0.25f, gz),
                    floatArrayOf(gx, 0.36f, gz)
                ),
                listOf(0.058f, 0.015f, 0.015f, 0.068f, 0.054f),
                segs = 10
            )
        }
        return out.toFloatArray()
    }

    /** Architectural 3-globe tiered luxury chandelier / kitchen island pendant cluster. */
    fun buildPendantCluster(): FloatArray {
        val out = ArrayList<Float>(280 * 8)
        // Ceiling canopy bar + 3 staggered drop stems & sculptural lantern bells
        emitBox(out, 0f, 0.48f, 0f, 0.48f, 0.03f, 0.08f)
        val pendants = arrayOf(
            floatArrayOf(-0.34f, -0.22f, 0.0f),
            floatArrayOf(0.0f, -0.38f, 0.0f),
            floatArrayOf(0.34f, -0.26f, 0.0f)
        )
        for (p in pendants) {
            emitTaperedTube(
                out,
                listOf(floatArrayOf(p[0], 0.46f, p[2]), floatArrayOf(p[0], p[1] + 0.14f, p[2])),
                listOf(0.014f, 0.014f),
                segs = 6
            )
            emitTaperedTube(
                out,
                listOf(
                    floatArrayOf(p[0], p[1] + 0.15f, p[2]),
                    floatArrayOf(p[0], p[1] + 0.08f, p[2]),
                    floatArrayOf(p[0], p[1] - 0.02f, p[2]),
                    floatArrayOf(p[0], p[1] - 0.12f, p[2])
                ),
                listOf(0.045f, 0.105f, 0.125f, 0.075f),
                segs = 10
            )
        }
        return out.toFloatArray()
    }

    /** Chamfered hexagonal structural titanium node hub for tunnel/mansion exoskeleton ribs. */
    fun buildHexHubNode(): FloatArray {
        val out = ArrayList<Float>(96 * 8)
        emitTaperedTube(
            out,
            listOf(
                floatArrayOf(0f, -0.35f, 0f),
                floatArrayOf(0f, -0.18f, 0f),
                floatArrayOf(0f, 0.18f, 0f),
                floatArrayOf(0f, 0.35f, 0f)
            ),
            listOf(0.34f, 0.50f, 0.50f, 0.34f),
            segs = 6
        )
        return out.toFloatArray()
    }

    /**
     * Upgraded High-LOD Architectural Indoor Olive / Ficus Tree Crown:
     * Multi-branching forked limbs + 16 angled layered leaf-frond fans instead of blobby spheres!
     */
    fun buildBranchingIndoorTree(): FloatArray {
        val out = ArrayList<Float>(720 * 8)
        val limbs = arrayOf(
            floatArrayOf(0.0f, 0.46f, 0.0f, 0.30f),
            floatArrayOf(-0.28f, 0.24f, 0.22f, 0.26f),
            floatArrayOf(0.30f, 0.28f, -0.18f, 0.27f),
            floatArrayOf(-0.22f, 0.16f, -0.26f, 0.24f),
            floatArrayOf(0.24f, 0.18f, 0.26f, 0.25f),
            floatArrayOf(0.04f, 0.36f, -0.24f, 0.22f),
            floatArrayOf(-0.08f, 0.38f, 0.24f, 0.22f)
        )
        for ((idx, lm) in limbs.withIndex()) {
            val cx = lm[0]; val cy = lm[1]; val cz = lm[2]; val r = lm[3]
            // Sculpted branch arm from center trunk (-0.28) out to crown cluster
            emitTaperedTube(
                out,
                listOf(floatArrayOf(0f, -0.32f, 0f), floatArrayOf(cx * 0.55f, cy * 0.45f, cz * 0.55f), floatArrayOf(cx, cy, cz)),
                listOf(0.036f, 0.024f, 0.014f),
                segs = 5
            )
            // 6 radiating organic olive/ficus leaf fronds per limb tip
            for (k in 0 until 6) {
                val a = (k.toFloat() / 6f) * 2f * PI.toFloat() + idx * 0.7f
                val dx = cos(a); val dz = sin(a)
                val px = -dz * r * 0.44f; val pz = dx * r * 0.44f
                val lift = 0.06f + (k % 2) * 0.09f
                val p0 = floatArrayOf(cx, cy - 0.03f, cz)
                val pML = floatArrayOf(cx + dx * r * 0.55f + px, cy + lift, cz + dz * r * 0.55f + pz)
                val pMR = floatArrayOf(cx + dx * r * 0.55f - px, cy + lift, cz + dz * r * 0.55f - pz)
                val pT = floatArrayOf(cx + dx * r * 1.15f, cy + lift - 0.05f, cz + dz * r * 1.15f)
                emitTri(out, p0, pML, pT, 0f, 0f, 0.5f, 0.6f, 1f, 1f)
                emitTri(out, p0, pT, pMR, 0f, 0f, 1f, 1f, 0.5f, 0.6f)
                emitTri(out, p0, pT, pML, 0f, 0f, 1f, 1f, 0.5f, 0.6f)
                emitTri(out, p0, pMR, pT, 0f, 0f, 0.5f, 0.6f, 1f, 1f)
            }
        }
        return out.toFloatArray()
    }

    // =========================================================================
    // 4. HIGH-LOD GEOLOGY & ADVANCED MARINE FLORA MESHES
    // =========================================================================

    /**
     * Sculpted Organic Weathered Limestone Reef Cliff with broad seabed buttresses,
     * multi-directional erosion facets, natural craggy ridges, and gentle overhangs (y in [-0.5..+0.5])
     * — free of unnatural repeating horizontal rings.
     */
    fun buildStratifiedReefCliff(): FloatArray {
        val segs = 16
        val rings = 10
        val out = ArrayList<Float>(segs * (rings + 2) * 6 * 8)

        fun ringPt(ri: Int, s: Int): FloatArray {
            val v = ri.toFloat() / rings // 0 = base, 1 = summit
            val a = (s.toDouble() / segs) * 2.0 * PI
            val ca = cos(a).toFloat()
            val sa = sin(a).toFloat()

            // Broad flared seabed buttress tapering organically toward a craggy eroded summit
            val baseFlare = (1f - v) * (1f - v) * 0.20f
            val mainTaper = 0.54f * (1f - v * 0.48f) + baseFlare
            // Multi-directional angular buttresses & diagonal karst fractures (zero horizontal striping)
            val lobes = sin(a * 3.0 + 0.65).toFloat() * 0.115f * (1f - v * 0.25f) +
                cos(a * 5.0 - v * 2.2 + 0.4).toFloat() * 0.062f +
                sin(a * 2.0 + v * 3.8).toFloat() * 0.052f +
                cos(a * 7.0 + v * 2.9).toFloat() * 0.026f
            val brow = smoothStep(0.58f, 0.80f, v) * (1f - smoothStep(0.84f, 1.0f, v)) *
                (0.055f + 0.045f * ca)
            val rad = (mainTaper + lobes + brow).coerceAtLeast(0.13f)

            val yWarp = (sin(a * 3.0 + 1.1).toFloat() * 0.045f + cos(a * 2.0 - 0.5).toFloat() * 0.030f) *
                sin(v * PI.toFloat())
            val y = -0.50f + v * 1.00f + yWarp
            val skewX = sin(v * 2.4f + 0.5f) * 0.08f
            val skewZ = cos(v * 2.1f - 0.3f) * 0.07f
            return floatArrayOf(ca * rad + skewX, y, sa * rad * 0.86f + skewZ)
        }

        for (ri in 0 until rings) {
            val v0 = ri.toFloat() / rings
            val v1 = (ri + 1).toFloat() / rings
            for (s in 0 until segs) {
                val sn = (s + 1) % segs
                val u0 = s.toFloat() / segs
                val u1 = (s + 1).toFloat() / segs
                emitQuadAuto(out, ringPt(ri, s), ringPt(ri, sn), ringPt(ri + 1, sn), ringPt(ri + 1, s), u0, v0, u1, v1)
            }
        }
        // Organic sloped summit crown & solid seabed base cap
        val topCenter = floatArrayOf(0.04f, 0.53f, -0.03f)
        val botCenter = floatArrayOf(0f, -0.50f, 0f)
        for (s in 0 until segs) {
            val sn = (s + 1) % segs
            emitTri(out, ringPt(rings, s), ringPt(rings, sn), topCenter, 0f, 0f, 1f, 0f, 0.5f, 1f)
            emitTri(out, ringPt(0, sn), ringPt(0, s), botCenter, 0f, 0f, 1f, 0f, 0.5f, 1f)
        }
        return out.toFloatArray()
    }

    /**
     * Sweeping Natural Underwater Limestone Arch spanning X in [-0.50..+0.50], rising from twin
     * flared piers at y = 0 up to y = 0.72 at the eroded rock keystone.
     */
    fun buildReefArch(): FloatArray {
        val archSteps = 14
        val radialSegs = 9
        val out = ArrayList<Float>(archSteps * radialSegs * 6 * 8)

        val rings = Array(archSteps + 1) { Array(radialSegs) { FloatArray(3) } }
        for (i in 0..archSteps) {
            val t = i.toFloat() / archSteps // 0 -> 1 across arch span
            val ang = t * PI.toFloat()
            val cx = -cos(ang) * 0.48f
            val cy = sin(ang) * 0.68f
            val cz = sin(t * 2f * PI.toFloat()) * 0.055f

            // Tangent along arch curve
            var tx = sin(ang) * 0.48f
            var ty = cos(ang) * 0.68f
            val tl = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-4f)
            tx /= tl; ty /= tl
            // Radial outward normal in XY plane
            val nx = -ty
            val ny = tx

            // Thicker weathered base piers tapering toward keystone
            val pierFlare = 1f - sin(ang) * 0.34f
            val radY = (0.145f * pierFlare + sin(t * 17f) * 0.018f)
            val radZ = (0.19f * pierFlare + cos(t * 13f) * 0.022f)

            for (s in 0 until radialSegs) {
                val a = (s.toDouble() / radialSegs) * 2.0 * PI
                val ca = cos(a).toFloat()
                val sa = sin(a).toFloat()
                val crag = 1f + 0.16f * sin(a * 3.0 + t * 9.0).toFloat() + 0.09f * cos(a * 5.0 - t * 6.0).toFloat()
                val offN = ca * radY * crag
                val offZ = sa * radZ * crag
                val py = (cy + ny * offN).coerceAtLeast(0f)
                rings[i][s] = floatArrayOf(cx + nx * offN, py, cz + offZ)
            }
        }

        for (i in 0 until archSteps) {
            val v0 = i.toFloat() / archSteps
            val v1 = (i + 1).toFloat() / archSteps
            for (s in 0 until radialSegs) {
                val sn = (s + 1) % radialSegs
                val u0 = s.toFloat() / radialSegs
                val u1 = (s + 1).toFloat() / radialSegs
                emitQuadAuto(out, rings[i][s], rings[i][sn], rings[i + 1][sn], rings[i + 1][s], u0, v0, u1, v1)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Interlocking Cluster of 7 Hexagonal Volcanic Basalt Columns with staggered heights,
     * slight tectonic lean, and beveled fractured flat tops (y in [0..1]).
     */
    fun buildBasaltCluster(): FloatArray {
        val out = ArrayList<Float>(7 * 18 * 6 * 8)
        // (cx, cz, radius, height, tiltX, tiltZ)
        val cols = arrayOf(
            floatArrayOf(0.00f, 0.00f, 0.175f, 1.00f, 0.02f, -0.01f),
            floatArrayOf(0.24f, 0.12f, 0.155f, 0.80f, 0.04f, 0.02f),
            floatArrayOf(-0.24f, 0.14f, 0.160f, 0.72f, -0.03f, 0.03f),
            floatArrayOf(0.02f, 0.27f, 0.145f, 0.56f, 0.01f, 0.05f),
            floatArrayOf(-0.23f, -0.15f, 0.155f, 0.64f, -0.04f, -0.03f),
            floatArrayOf(0.22f, -0.17f, 0.150f, 0.48f, 0.04f, -0.04f),
            floatArrayOf(-0.02f, -0.27f, 0.140f, 0.38f, -0.01f, -0.05f)
        )
        for (c in cols) {
            val cx = c[0]; val cz = c[1]; val rad = c[2]; val h = c[3]
            val tx = c[4]; val tz = c[5]
            val bevelH = (h - 0.045f).coerceAtLeast(0.10f)
            val topRad = rad * 0.86f
            val basePts = Array(6) { i ->
                val a = (i * PI / 3.0) + 0.18
                floatArrayOf(cx + cos(a).toFloat() * rad * 1.04f, 0f, cz + sin(a).toFloat() * rad * 1.04f)
            }
            val shoulderPts = Array(6) { i ->
                val a = (i * PI / 3.0) + 0.18
                floatArrayOf(cx + tx + cos(a).toFloat() * rad, bevelH, cz + tz + sin(a).toFloat() * rad)
            }
            val capPts = Array(6) { i ->
                val a = (i * PI / 3.0) + 0.18
                val tiltY = (cos(a).toFloat() * 0.018f + sin(a).toFloat() * 0.014f)
                floatArrayOf(cx + tx * 1.04f + cos(a).toFloat() * topRad, h + tiltY, cz + tz * 1.04f + sin(a).toFloat() * topRad)
            }
            val capCenter = floatArrayOf(cx + tx * 1.04f, h + 0.008f, cz + tz * 1.04f)
            for (i in 0 until 6) {
                val n = (i + 1) % 6
                val u0 = i / 6f; val u1 = (i + 1) / 6f
                emitQuadAuto(out, basePts[i], basePts[n], shoulderPts[n], shoulderPts[i], u0, 0f, u1, 0.9f)
                emitQuadAuto(out, shoulderPts[i], shoulderPts[n], capPts[n], capPts[i], u0, 0.9f, u1, 1f)
                emitTri(out, capPts[i], capPts[n], capCenter, u0, 0f, u1, 0f, 0.5f, 1f)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Nestled Cluster of 6 Weathered Ocean Boulders for foreground reef ledges and under-floor glass gardens.
     */
    fun buildBoulderCluster(): FloatArray {
        val out = ArrayList<Float>(6 * 8 * 5 * 6 * 8)
        // (cx, cy, cz, rx, ry, rz, seed)
        val stones = arrayOf(
            floatArrayOf(0.00f, 0.18f, 0.00f, 0.34f, 0.24f, 0.30f, 0.4f),
            floatArrayOf(-0.28f, 0.12f, 0.14f, 0.24f, 0.16f, 0.22f, 1.7f),
            floatArrayOf(0.28f, 0.14f, -0.10f, 0.25f, 0.18f, 0.21f, 3.1f),
            floatArrayOf(0.14f, 0.09f, 0.24f, 0.18f, 0.12f, 0.17f, 4.5f),
            floatArrayOf(-0.18f, 0.10f, -0.22f, 0.20f, 0.13f, 0.18f, 5.8f),
            floatArrayOf(0.36f, 0.07f, 0.14f, 0.14f, 0.09f, 0.13f, 2.2f)
        )
        val lonS = 8; val latS = 5
        for (st in stones) {
            val cx = st[0]; val cy = st[1]; val cz = st[2]
            val rx = st[3]; val ry = st[4]; val rz = st[5]; val sd = st[6]
            fun pt(lat: Double, lon: Double): FloatArray {
                val cl = cos(lat).toFloat()
                val sl = sin(lat).toFloat()
                val ca = cos(lon).toFloat()
                val sa = sin(lon).toFloat()
                val bump = 1f + 0.14f * sin(lon * 3.0 + sd).toFloat() * cos(lat * 2.0).toFloat() +
                    0.08f * cos(lon * 5.0 - lat * 3.0 + sd).toFloat()
                val py = (cy + sl * ry * bump).coerceAtLeast(0f)
                return floatArrayOf(cx + cl * ca * rx * bump, py, cz + cl * sa * rz * bump)
            }
            for (iy in 0 until latS) {
                val lat0 = -PI * 0.35 + (iy.toDouble() / latS) * (PI * 0.85)
                val lat1 = -PI * 0.35 + ((iy + 1).toDouble() / latS) * (PI * 0.85)
                for (ix in 0 until lonS) {
                    val lon0 = (ix.toDouble() / lonS) * 2.0 * PI
                    val lon1 = ((ix + 1).toDouble() / lonS) * 2.0 * PI
                    emitQuadAuto(out, pt(lat0, lon0), pt(lat0, lon1), pt(lat1, lon1), pt(lat1, lon0))
                }
            }
        }
        return out.toFloatArray()
    }

    /**
     * Tiered Scalloped Acropora Table Coral Colony: sturdy reef stalk supporting 3 overlapping
     * ruffled saucer shelves with wavy radial edges (y in [0..0.75]).
     */
    fun buildCoralTable(): FloatArray {
        val out = ArrayList<Float>(520 * 8)
        // Central calcified reef pedestal stem
        emitTaperedTube(
            out,
            listOf(
                floatArrayOf(0f, 0f, 0f),
                floatArrayOf(0.02f, 0.22f, -0.01f),
                floatArrayOf(-0.02f, 0.44f, 0.02f),
                floatArrayOf(0f, 0.62f, 0f)
            ),
            listOf(0.16f, 0.11f, 0.085f, 0.055f),
            segs = 8
        )
        // 3 staggered scalloped saucer shelves: (cx, cy, cz, radius, thick, phase)
        val plates = arrayOf(
            floatArrayOf(-0.08f, 0.30f, 0.06f, 0.36f, 0.045f, 0.2f),
            floatArrayOf(0.10f, 0.48f, -0.06f, 0.46f, 0.048f, 1.9f),
            floatArrayOf(-0.03f, 0.64f, 0.03f, 0.32f, 0.040f, 3.7f)
        )
        val segs = 16
        for (pl in plates) {
            val cx = pl[0]; val cy = pl[1]; val cz = pl[2]
            val rad = pl[3]; val th = pl[4]; val ph = pl[5]
            val topCenter = floatArrayOf(cx, cy + th * 0.5f, cz)
            val botCenter = floatArrayOf(cx, cy - th * 1.15f, cz)
            fun rimPt(s: Int, yOff: Float): FloatArray {
                val a = (s.toDouble() / segs) * 2.0 * PI
                val scallop = 1f + 0.14f * sin(a * 7.0 + ph).toFloat() + 0.06f * cos(a * 11.0 - ph).toFloat()
                val rippleY = sin(a * 7.0 + ph).toFloat() * 0.028f + 0.025f
                return floatArrayOf(
                    cx + cos(a).toFloat() * rad * scallop,
                    cy + yOff + rippleY,
                    cz + sin(a).toFloat() * rad * scallop
                )
            }
            for (s in 0 until segs) {
                val sn = (s + 1) % segs
                val t0 = rimPt(s, th * 0.55f)
                val t1 = rimPt(sn, th * 0.55f)
                val b0 = rimPt(s, -th * 0.45f)
                val b1 = rimPt(sn, -th * 0.45f)
                val u0 = s.toFloat() / segs; val u1 = (s + 1).toFloat() / segs
                emitTri(out, topCenter, t1, t0, 0.5f, 0.5f, u1, 1f, u0, 1f)
                emitTri(out, botCenter, b0, b1, 0.5f, 0.5f, u0, 0f, u1, 0f)
                emitQuadAuto(out, b0, b1, t1, t0, u0, 0f, u1, 1f)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Clustered Fluted Hollow Ocean Tube Sponges: 5 organically leaned tubular chimneys
     * with ribbed exterior barrels, rounded lip collars, and deep inner cavities (y in [0..1]).
     */
    fun buildTubeSponge(): FloatArray {
        val out = ArrayList<Float>(720 * 8)
        // (ox, oz, height, radius, leanX, leanZ)
        val tubes = arrayOf(
            floatArrayOf(0.00f, 0.00f, 1.00f, 0.135f, 0.06f, 0.04f),
            floatArrayOf(-0.20f, 0.12f, 0.78f, 0.115f, -0.14f, 0.09f),
            floatArrayOf(0.19f, -0.10f, 0.84f, 0.120f, 0.13f, -0.08f),
            floatArrayOf(-0.12f, -0.19f, 0.62f, 0.100f, -0.10f, -0.12f),
            floatArrayOf(0.16f, 0.18f, 0.54f, 0.095f, 0.12f, 0.11f)
        )
        val segs = 10
        val rings = 6
        for (tb in tubes) {
            val ox = tb[0]; val oz = tb[1]; val h = tb[2]
            val baseR = tb[3]; val lx = tb[4]; val lz = tb[5]
            fun outerPt(ri: Int, s: Int): FloatArray {
                val f = ri.toFloat() / rings
                val a = (s.toDouble() / segs) * 2.0 * PI
                val belly = 0.78f + sin(f * PI.toFloat() * 0.85f) * 0.34f
                val flute = 1f + 0.11f * sin(a * 5.0 + f * 3.0).toFloat()
                val r = baseR * belly * flute
                val cx = ox + lx * f * f
                val cz = oz + lz * f * f
                return floatArrayOf(cx + cos(a).toFloat() * r, f * h, cz + sin(a).toFloat() * r)
            }
            for (ri in 0 until rings) {
                val v0 = ri.toFloat() / rings; val v1 = (ri + 1).toFloat() / rings
                for (s in 0 until segs) {
                    val sn = (s + 1) % segs
                    val u0 = s.toFloat() / segs; val u1 = (s + 1).toFloat() / segs
                    emitQuadAuto(out, outerPt(ri, s), outerPt(ri, sn), outerPt(ri + 1, sn), outerPt(ri + 1, s), u0, v0, u1, v1)
                }
            }
            // Lip collar + recessed inner osculum cavity
            val topCx = ox + lx; val topCz = oz + lz
            val innerR = baseR * 0.56f
            val innerY = h * 0.55f
            for (s in 0 until segs) {
                val sn = (s + 1) % segs
                val a0 = (s.toDouble() / segs) * 2.0 * PI
                val a1 = (sn.toDouble() / segs) * 2.0 * PI
                val o0 = outerPt(rings, s)
                val o1 = outerPt(rings, sn)
                val iTop0 = floatArrayOf(topCx + cos(a0).toFloat() * innerR, h - 0.02f, topCz + sin(a0).toFloat() * innerR)
                val iTop1 = floatArrayOf(topCx + cos(a1).toFloat() * innerR, h - 0.02f, topCz + sin(a1).toFloat() * innerR)
                val iBot0 = floatArrayOf(topCx * 0.8f + cos(a0).toFloat() * innerR * 0.65f, innerY, topCz * 0.8f + sin(a0).toFloat() * innerR * 0.65f)
                val iBot1 = floatArrayOf(topCx * 0.8f + cos(a1).toFloat() * innerR * 0.65f, innerY, topCz * 0.8f + sin(a1).toFloat() * innerR * 0.65f)
                emitQuadAuto(out, o0, o1, iTop1, iTop0, 0f, 0.9f, 1f, 1f)
                emitQuadAuto(out, iTop0, iTop1, iBot1, iBot0, 0f, 0.2f, 1f, 0.8f)
            }
        }
        return out.toFloatArray()
    }

    /**
     * Feathery Pinnate Ocean Sea Fern: 6 gracefully arching central stems adorned with paired
     * opposing leaflet pinnae. UV.y encodes normalized height [0..1] for GPU current-sway animation!
     */
    fun buildSeaFern(): FloatArray {
        val out = ArrayList<Float>(900 * 8)
        val frondCount = 6
        for (fIdx in 0 until frondCount) {
            val baseAng = (fIdx.toFloat() / frondCount) * 2f * PI.toFloat() + 0.25f
            val dirX = cos(baseAng); val dirZ = sin(baseAng)
            val perpX = -dirZ; val perpZ = dirX
            val maxH = 0.78f + (fIdx % 3) * 0.11f
            val archReach = 0.34f + (fIdx % 2) * 0.10f

            val stemSegs = 7
            val pts = ArrayList<FloatArray>(stemSegs + 1)
            val rads = ArrayList<Float>(stemSegs + 1)
            for (i in 0..stemSegs) {
                val t = i.toFloat() / stemSegs
                val r = archReach * t * t
                val y = maxH * (t - 0.12f * t * t * t)
                pts += floatArrayOf(dirX * r, y, dirZ * r)
                rads += (0.018f * (1f - t * 0.70f))
            }
            emitTaperedTube(out, pts, rads, segs = 4, vStart = 0f, vEnd = 1f)

            // Paired feathery pinnate leaflets radiating outward from each stem node
            for (i in 1 until stemSegs) {
                val t = i.toFloat() / stemSegs
                val p = pts[i]
                val nextP = pts[i + 1]
                val fwdX = nextP[0] - p[0]
                val fwdY = nextP[1] - p[1]
                val fwdZ = nextP[2] - p[2]
                val leafLen = (0.20f * sin(t * PI.toFloat() * 0.92f)).coerceAtLeast(0.055f)
                val leafW = leafLen * 0.26f
                val v0 = t.coerceIn(0f, 1f)
                val v1 = (t + 0.10f).coerceAtMost(1f)

                for (side in floatArrayOf(-1f, 1f)) {
                    val baseA = floatArrayOf(p[0], p[1], p[2])
                    val midA = floatArrayOf(
                        p[0] + perpX * side * leafLen * 0.55f + fwdX * 0.35f,
                        p[1] + fwdY * 0.35f + leafW * 0.45f,
                        p[2] + perpZ * side * leafLen * 0.55f + fwdZ * 0.35f
                    )
                    val midB = floatArrayOf(
                        p[0] + perpX * side * leafLen * 0.55f + fwdX * 0.10f,
                        p[1] + fwdY * 0.10f - leafW * 0.35f,
                        p[2] + perpZ * side * leafLen * 0.55f + fwdZ * 0.10f
                    )
                    val tip = floatArrayOf(
                        p[0] + perpX * side * leafLen + fwdX * 0.65f,
                        p[1] + fwdY * 0.55f - 0.015f,
                        p[2] + perpZ * side * leafLen + fwdZ * 0.65f
                    )
                    emitTri(out, baseA, midA, tip, 0f, v0, 0.5f, v0, 1f, v1)
                    emitTri(out, baseA, tip, midB, 0f, v0, 1f, v1, 0.5f, v0)
                    emitTri(out, baseA, tip, midA, 0f, v0, 1f, v1, 0.5f, v0)
                    emitTri(out, baseA, midB, tip, 0f, v0, 0.5f, v0, 1f, v1)
                }
            }
        }
        return out.toFloatArray()
    }

    /**
     * Sculpted 3D Green Sea Turtle (+Z = head/forward, -Z = tail, X in [-0.88..+0.88] = wide
     * hydrofoil front flippers matching GPU uAnimMode = 4 figure-eight flipper propulsion).
     */
    fun buildSeaTurtle(): FloatArray {
        val out = ArrayList<Float>(640 * 8)

        // 1. Domed carapace upper shell + gently curved plastron underside
        val lonSegs = 12
        val latRings = 4
        fun shellPt(ri: Int, s: Int, upper: Boolean): FloatArray {
            val frac = ri.toFloat() / latRings // 0 = rim, 1 = apex
            val a = (s.toDouble() / lonSegs) * 2.0 * PI
            val ca = cos(a).toFloat()
            val sa = sin(a).toFloat()
            val radial = cos(frac * PI.toFloat() * 0.5f)
            // Teardrop oval carapace: wider toward front shoulders, gently tapered toward rear
            val widthMod = if (sa > 0f) 1.0f + 0.08f * sa else 1.0f + 0.16f * sa
            val x = ca * radial * 0.31f * widthMod
            val z = sa * radial * 0.42f - 0.02f
            val scuteRidge = if (upper) (1f - abs(ca)) * 0.022f * sin(frac * PI.toFloat()) else 0f
            val y = if (upper) {
                sin(frac * PI.toFloat() * 0.5f) * 0.155f + scuteRidge
            } else {
                -sin(frac * PI.toFloat() * 0.5f) * 0.068f
            }
            return floatArrayOf(x, y, z)
        }

        for (ri in 0 until latRings) {
            for (s in 0 until lonSegs) {
                val sn = (s + 1) % lonSegs
                // Carapace top
                emitQuadAuto(
                    out,
                    shellPt(ri, s, true),
                    shellPt(ri, sn, true),
                    shellPt(ri + 1, sn, true),
                    shellPt(ri + 1, s, true)
                )
                // Plastron underside (reversed winding)
                emitQuadAuto(
                    out,
                    shellPt(ri, sn, false),
                    shellPt(ri, s, false),
                    shellPt(ri + 1, s, false),
                    shellPt(ri + 1, sn, false)
                )
            }
        }

        // 2. Sculpted neck & rounded head extending toward +Z
        val headPts = listOf(
            floatArrayOf(0f, 0.025f, 0.32f),
            floatArrayOf(0f, 0.045f, 0.43f),
            floatArrayOf(0f, 0.055f, 0.53f),
            floatArrayOf(0f, 0.040f, 0.61f),
            floatArrayOf(0f, 0.024f, 0.64f)
        )
        emitTaperedTube(out, headPts, listOf(0.085f, 0.068f, 0.082f, 0.058f, 0.022f), segs = 8)

        // 3. Swept hydrofoil front flippers (|x| from 0.24 out to 0.88, z > -0.14)
        for (side in floatArrayOf(-1f, 1f)) {
            val steps = 5
            val fX = floatArrayOf(0.22f, 0.40f, 0.58f, 0.74f, 0.88f, 0.94f)
            val fZLead = floatArrayOf(0.26f, 0.24f, 0.16f, 0.05f, -0.04f, -0.09f)
            val fZTrail = floatArrayOf(0.06f, 0.02f, -0.05f, -0.10f, -0.12f, -0.11f)
            val fY = floatArrayOf(0.00f, 0.015f, 0.020f, 0.012f, 0.002f, -0.005f)
            val fThick = floatArrayOf(0.040f, 0.032f, 0.024f, 0.016f, 0.010f, 0.005f)

            for (i in 0 until steps) {
                val x0 = side * fX[i]; val x1 = side * fX[i + 1]
                val l0 = floatArrayOf(x0, fY[i], fZLead[i])
                val l1 = floatArrayOf(x1, fY[i + 1], fZLead[i + 1])
                val t0 = floatArrayOf(x0, fY[i] - 0.006f, fZTrail[i])
                val t1 = floatArrayOf(x1, fY[i + 1] - 0.006f, fZTrail[i + 1])
                val midTop0 = floatArrayOf(x0, fY[i] + fThick[i], (fZLead[i] + fZTrail[i]) * 0.5f)
                val midTop1 = floatArrayOf(x1, fY[i + 1] + fThick[i + 1], (fZLead[i + 1] + fZTrail[i + 1]) * 0.5f)
                val midBot0 = floatArrayOf(x0, fY[i] - fThick[i] * 0.65f, (fZLead[i] + fZTrail[i]) * 0.5f)
                val midBot1 = floatArrayOf(x1, fY[i + 1] - fThick[i + 1] * 0.65f, (fZLead[i + 1] + fZTrail[i + 1]) * 0.5f)

                if (side > 0f) {
                    emitQuadAuto(out, l0, l1, midTop1, midTop0)
                    emitQuadAuto(out, midTop0, midTop1, t1, t0)
                    emitQuadAuto(out, l1, l0, midBot0, midBot1)
                    emitQuadAuto(out, midBot1, midBot0, t0, t1)
                } else {
                    emitQuadAuto(out, l1, l0, midTop0, midTop1)
                    emitQuadAuto(out, midTop1, midTop0, t0, t1)
                    emitQuadAuto(out, l0, l1, midBot1, midBot0)
                    emitQuadAuto(out, midBot0, midBot1, t1, t0)
                }
            }

            // 4. Trailing rear steering flippers (z < -0.32)
            val rBaseL = floatArrayOf(side * 0.14f, 0.01f, -0.34f)
            val rBaseT = floatArrayOf(side * 0.07f, -0.01f, -0.42f)
            val rTipL = floatArrayOf(side * 0.30f, 0.00f, -0.54f)
            val rTipT = floatArrayOf(side * 0.18f, -0.01f, -0.59f)
            emitDoubleSidedQuad(out, rBaseL, rTipL, rTipT, rBaseT)
        }

        // Small tapered tail
        emitTaperedTube(
            out,
            listOf(floatArrayOf(0f, 0f, -0.40f), floatArrayOf(0f, -0.01f, -0.52f)),
            listOf(0.036f, 0.010f),
            segs = 5
        )
        return out.toFloatArray()
    }

    /**
     * Continuous 3D Ocean Seabed Terrain (local X, Z in [-0.5..+0.5], Y in [-0.14..+1.0]).
     * Stays smoothly depressed under the central Glass Estate footprint and rises gently into
     * rolling sunlit underwater sandy canyon dunes & outer reef slopes on all 360° flanks.
     */
    fun buildContinuousSeabedTerrain(gridX: Int = 56, gridZ: Int = 72): FloatArray {
        val out = ArrayList<Float>(gridX * gridZ * 6 * 8)

        fun heightAt(nx: Float, nz: Float): Float {
            // Estate corridor lies roughly inside |nx| < 0.125 and nz in [-0.36..+0.36]
            val dx = (abs(nx) - 0.125f).coerceAtLeast(0f) / 0.375f
            val dz = (abs(nz) - 0.355f).coerceAtLeast(0f) / 0.145f
            val outsideFactor = smoothStep(0.0f, 0.78f, sqrt(dx * dx + dz * dz * 0.72f))

            // Rolling broad seabed dunes + organic ridges
            val dunes = sin(nx * 19.0f + nz * 11.5f) * 0.095f +
                cos(nx * 13.5f - nz * 23.0f) * 0.078f +
                sin(nx * 31.0f - nz * 17.0f) * 0.035f +
                cos(nx * 9.0f + nz * 29.0f) * 0.042f

            // Gentle canyon bowl rising softly around the perimeter so the estate sits in a natural reef valley
            val canyonSlope = outsideFactor * (0.48f + 0.32f * outsideFactor)
            val gentleFloorUndulation = (1f - outsideFactor) * (dunes * 0.24f - 0.03f)
            val outerRelief = outsideFactor * (dunes * 1.45f)
            return (canyonSlope + gentleFloorUndulation + outerRelief).coerceIn(-0.14f, 1.05f)
        }

        val vertsX = gridX + 1
        val vertsZ = gridZ + 1
        val pos = Array(vertsX) { Array(vertsZ) { FloatArray(3) } }
        val norm = Array(vertsX) { Array(vertsZ) { FloatArray(3) } }
        val eps = 0.008f

        for (ix in 0 until vertsX) {
            val u = ix.toFloat() / gridX
            val nx = u - 0.5f
            for (iz in 0 until vertsZ) {
                val v = iz.toFloat() / gridZ
                val nz = v - 0.5f
                val h = heightAt(nx, nz)
                pos[ix][iz] = floatArrayOf(nx, h, nz)

                // Analytical smooth finite-difference normal (accounting for approximate world scale ratio)
                val hx = (heightAt(nx + eps, nz) - heightAt(nx - eps, nz)) / (2f * eps) * (4.4f / 156f)
                val hz = (heightAt(nx, nz + eps) - heightAt(nx, nz - eps)) / (2f * eps) * (4.4f / 286f)
                val len = sqrt(hx * hx + 1f + hz * hz)
                norm[ix][iz] = floatArrayOf(-hx / len, 1f / len, -hz / len)
            }
        }

        fun emitV(ix: Int, iz: Int) {
            val p = pos[ix][iz]
            val n = norm[ix][iz]
            out.add(p[0]); out.add(p[1]); out.add(p[2])
            out.add(n[0]); out.add(n[1]); out.add(n[2])
            out.add(ix.toFloat() / gridX * 14f); out.add(iz.toFloat() / gridZ * 24f)
        }

        for (ix in 0 until gridX) {
            for (iz in 0 until gridZ) {
                emitV(ix, iz); emitV(ix, iz + 1); emitV(ix + 1, iz + 1)
                emitV(ix, iz); emitV(ix + 1, iz + 1); emitV(ix + 1, iz)
            }
        }
        return out.toFloatArray()
    }
}
