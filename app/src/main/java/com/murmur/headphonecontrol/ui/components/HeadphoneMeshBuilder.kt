package com.murmur.headphonecontrol.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin procedural 3D headphone mesh generator inspired by the WH-1000XM5 silhouette.
 * No Sony logos or trademarks; geometry is centered near (0, 0, 0).
 *
 * Vertex layout (7 floats per vertex): [px, py, pz, nx, ny, nz, materialId]
 * Material IDs:
 *  0f = matte polycarbonate shell
 *  1f = plush leatherette cushion
 *  2f = satin brushed metal
 *  3f = recessed acoustic scrim
 */
object HeadphoneMeshBuilder {

    const val STRIDE_FLOATS = 7
    const val STRIDE_BYTES = STRIDE_FLOATS * 4

    const val MAT_SHELL = 0f
    const val MAT_CUSHION = 1f
    const val MAT_METAL = 2f
    const val MAT_SCRIM = 3f

    data class MeshData(
        val vertices: FloatArray,
        val indices: IntArray
    ) {
        val vertexCount: Int get() = vertices.size / STRIDE_FLOATS
        val indexCount: Int get() = indices.size
    }

    private data class Vec3(val x: Float, val y: Float, val z: Float) {
        operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
        operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
        operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
        fun length(): Float = sqrt(x * x + y * y + z * z)
        fun normalized(): Vec3 {
            val l = length()
            return if (l > 1e-6f) Vec3(x / l, y / l, z / l) else Vec3(0f, 1f, 0f)
        }
        fun cross(o: Vec3) = Vec3(
            y * o.z - z * o.y,
            z * o.x - x * o.z,
            x * o.y - y * o.x
        )
    }

    private class MeshBuffer {
        val verts = ArrayList<Float>(4096 * STRIDE_FLOATS)
        val tris = ArrayList<Int>(16384)

        fun addVertex(p: Vec3, n: Vec3, matId: Float): Int {
            val idx = verts.size / STRIDE_FLOATS
            val nn = n.normalized()
            verts.add(p.x); verts.add(p.y); verts.add(p.z)
            verts.add(nn.x); verts.add(nn.y); verts.add(nn.z)
            verts.add(matId)
            return idx
        }

        fun addTri(a: Int, b: Int, c: Int) {
            tris.add(a); tris.add(b); tris.add(c)
        }

        fun addQuad(i00: Int, i10: Int, i11: Int, i01: Int) {
            addTri(i00, i10, i11)
            addTri(i00, i11, i01)
        }

        fun mirrorPartX(src: MeshBuffer) {
            val base = verts.size / STRIDE_FLOATS
            val vCount = src.verts.size / STRIDE_FLOATS
            for (v in 0 until vCount) {
                val off = v * STRIDE_FLOATS
                verts.add(-src.verts[off])       // -px
                verts.add(src.verts[off + 1])    // py
                verts.add(src.verts[off + 2])    // pz
                verts.add(-src.verts[off + 3])   // -nx
                verts.add(src.verts[off + 4])    // ny
                verts.add(src.verts[off + 5])    // nz
                verts.add(src.verts[off + 6])    // matId
            }
            // Mirroring flips handedness -> swap i1 and i2 to keep CCW outward winding
            var t = 0
            while (t < src.tris.size) {
                tris.add(base + src.tris[t])
                tris.add(base + src.tris[t + 2])
                tris.add(base + src.tris[t + 1])
                t += 3
            }
        }

        fun append(src: MeshBuffer) {
            val base = verts.size / STRIDE_FLOATS
            verts.addAll(src.verts)
            for (i in src.tris) tris.add(base + i)
        }

        fun translateY(dy: Float) {
            var i = 1
            while (i < verts.size) {
                verts[i] += dy
                i += STRIDE_FLOATS
            }
        }

        fun toMeshData(): MeshData = MeshData(verts.toFloatArray(), tris.toIntArray())
    }

    fun buildXm5Mesh(): MeshData {
        val root = MeshBuffer()

        // 1. Continuous curved headband arch + underside crown cushion
        addHeadbandArch(root)
        addHeadbandCrownCushion(root)

        // 2. Right-side slider, swivel hinge, earcup shell, cushion, baffle, mic rings
        val rightSide = MeshBuffer()
        buildRightSideAssembly(rightSide)

        root.append(rightSide)
        root.mirrorPartX(rightSide)

        // Center vertically around Y = 0
        root.translateY(-0.04f)
        return root.toMeshData()
    }

    /**
     * Builds a pair of sculpted floating true-wireless earbuds mirrored across X = 0,
     * centered near (0, 0, 0) at a bounding scale matching [buildXm5Mesh].
     */
    fun buildEarbudsMesh(): MeshData {
        val root = MeshBuffer()
        val rightBud = MeshBuffer()
        buildRightEarbudAssembly(rightBud)

        root.append(rightBud)
        root.mirrorPartX(rightBud)

        // Center vertically around Y = 0
        root.translateY(-0.04f)
        return root.toMeshData()
    }

    private fun buildRightEarbudAssembly(side: MeshBuffer) {
        val budCenter = Vec3(0.49f, 0.04f, 0.01f)
        val budOut = Vec3(0.76f, 0.16f, 0.63f).normalized()
        val refUp = Vec3(-0.12f, 0.98f, 0.14f).normalized()
        val budFwd = budOut.cross(refUp).normalized()
        val budUp = budFwd.cross(budOut).normalized()

        val rUp = 0.295f
        val rFwd = 0.235f
        val outerDepth = 0.145f
        val innerDepth = 0.165f

        fun shellSurface(s: Float, beta: Float): Vec3 {
            val ss = sin(s)
            val cc = cos(s)
            val w = 0.5f + 0.5f * cc
            val depth = innerDepth + (outerDepth - innerDepth) * w
            val axial = depth * cc * (1f + 0.32f * ss * ss)
            val ergo = 1f +
                0.085f * ss * sin(beta - 0.35f) +
                0.045f * ss * ss * cos(2f * beta + 0.3f)
            val rad = ss * ergo
            return budCenter +
                budUp * (rUp * rad * cos(beta)) +
                budFwd * (rFwd * rad * sin(beta)) +
                budOut * axial
        }

        fun shellNormal(s: Float, beta: Float): Vec3 {
            val eps = 0.002f
            val s0 = (s - eps).coerceAtLeast(0.0005f)
            val s1 = (s + eps).coerceAtMost((PI - 0.0005).toFloat())
            val tLat = shellSurface(s1, beta) - shellSurface(s0, beta)
            val tLon = shellSurface(s, beta + eps) - shellSurface(s, beta - eps)
            return tLat.cross(tLon).normalized()
        }

        // 1. Ergonomic contoured outer & concha polycarbonate shell (MAT_SHELL)
        addEarbudShell(side, budCenter, budOut, outerDepth, innerDepth, ::shellSurface, ::shellNormal)

        // 2. Circular/oval touch-sensor metallic accent ring on outer faceplate (MAT_METAL)
        addTouchAccentRing(side, ::shellSurface, ::shellNormal)

        // Secondary metallic ambient-mic grille bezel + recessed mesh on upper-forward shoulder
        addEarbudMicPort(side, shellSurface(1.15f, 0.65f), shellNormal(1.15f, 0.65f))

        // 3. Angled acoustic nozzle neck (MAT_SHELL), silicone ear tip (MAT_CUSHION), and scrim (MAT_SCRIM)
        val nozzleDir = (budOut * -0.68f + budFwd * 0.68f - budUp * 0.26f).normalized()
        val nozzleStart = budCenter - budOut * 0.055f + budFwd * 0.055f - budUp * 0.025f
        val nozzleTip = nozzleStart + nozzleDir * 0.185f

        addSweptBezierTube(
            out = side,
            p0 = nozzleStart,
            p1 = nozzleStart + nozzleDir * 0.06f,
            p2 = nozzleTip - nozzleDir * 0.06f,
            p3 = nozzleTip,
            rStart = 0.074f,
            rEnd = 0.058f,
            lenSegs = 8,
            radSegs = 24,
            matId = MAT_SHELL
        )

        val tipBase = nozzleTip - nozzleDir * 0.042f
        addSiliconeEarTip(side, tipBase, nozzleDir)
        addNozzleAcousticScrim(side, tipBase, nozzleDir)
    }

    private fun addEarbudShell(
        out: MeshBuffer,
        center: Vec3,
        budOut: Vec3,
        outerDepth: Float,
        innerDepth: Float,
        surfaceAt: (Float, Float) -> Vec3,
        normalAt: (Float, Float) -> Vec3
    ) {
        val latSegs = 28
        val lonSegs = 40

        val outerApex = out.addVertex(center + budOut * outerDepth, budOut, MAT_SHELL)
        val innerApex = out.addVertex(center - budOut * innerDepth, budOut * -1f, MAT_SHELL)

        val rings = Array(latSegs) { i ->
            val s = ((i + 1).toFloat() / (latSegs + 1)) * PI.toFloat()
            IntArray(lonSegs) { j ->
                val beta = (2.0 * PI * j / lonSegs).toFloat()
                out.addVertex(surfaceAt(s, beta), normalAt(s, beta), MAT_SHELL)
            }
        }

        // Outer pole fan
        for (j in 0 until lonSegs) {
            val jNext = (j + 1) % lonSegs
            out.addTri(outerApex, rings[0][j], rings[0][jNext])
        }

        // Body quads
        for (i in 0 until latSegs - 1) {
            for (j in 0 until lonSegs) {
                val jNext = (j + 1) % lonSegs
                out.addQuad(rings[i][j], rings[i + 1][j], rings[i + 1][jNext], rings[i][jNext])
            }
        }

        // Inner pole fan
        val lastRing = rings.last()
        for (j in 0 until lonSegs) {
            val jNext = (j + 1) % lonSegs
            out.addTri(lastRing[j], innerApex, lastRing[jNext])
        }
    }

    private fun addTouchAccentRing(
        out: MeshBuffer,
        surfaceAt: (Float, Float) -> Vec3,
        normalAt: (Float, Float) -> Vec3
    ) {
        val majorSegs = 44
        val minorSegs = 14
        val sRing = 0.68f
        val tubeOut = 0.011f
        val tubeRad = 0.015f
        val eps = 0.002f

        val grid = Array(majorSegs) { i ->
            val beta = (2.0 * PI * i / majorSegs).toFloat()
            val surfNorm = normalAt(sRing, beta)
            val ringCenter = surfaceAt(sRing, beta) + surfNorm * 0.003f
            val tangent = (surfaceAt(sRing, beta + eps) - surfaceAt(sRing, beta - eps)).normalized()
            val radialOut = tangent.cross(surfNorm).normalized()

            IntArray(minorSegs) { j ->
                val v = (2.0 * PI * j / minorSegs).toFloat()
                val cv = cos(v)
                val sv = sin(v)
                val pos = ringCenter + radialOut * (tubeRad * cv) + surfNorm * (tubeOut * sv)
                val norm = (radialOut * (cv / tubeRad) + surfNorm * (sv / tubeOut)).normalized()
                out.addVertex(pos, norm, MAT_METAL)
            }
        }

        for (i in 0 until majorSegs) {
            val iNext = (i + 1) % majorSegs
            for (j in 0 until minorSegs) {
                val jNext = (j + 1) % minorSegs
                out.addTri(grid[i][j], grid[iNext][j], grid[iNext][jNext])
                out.addTri(grid[i][j], grid[iNext][jNext], grid[i][jNext])
            }
        }
    }

    private fun addEarbudMicPort(
        out: MeshBuffer,
        surfacePt: Vec3,
        surfNorm: Vec3
    ) {
        val bStart = surfacePt - surfNorm * 0.008f
        val bEnd = surfacePt + surfNorm * 0.006f
        addSweptBezierTube(
            out = out,
            p0 = bStart, p1 = surfacePt, p2 = surfacePt, p3 = bEnd,
            rStart = 0.030f, rEnd = 0.024f,
            lenSegs = 3, radSegs = 16, matId = MAT_METAL
        )

        val axisA = initialPerp(surfNorm)
        val axisB = surfNorm.cross(axisA).normalized()
        val segs = 16
        val discCenter = bEnd + surfNorm * 0.001f
        val centerIdx = out.addVertex(discCenter, surfNorm, MAT_SCRIM)
        val ring = IntArray(segs) { j ->
            val phi = (2.0 * PI * j / segs).toFloat()
            val pos = discCenter + (axisA * cos(phi) + axisB * sin(phi)) * 0.017f
            out.addVertex(pos, surfNorm, MAT_SCRIM)
        }
        for (j in 0 until segs) {
            val jNext = (j + 1) % segs
            out.addTri(centerIdx, ring[j], ring[jNext])
        }
    }

    private fun addSiliconeEarTip(
        out: MeshBuffer,
        tipBase: Vec3,
        dir: Vec3
    ) {
        val axisA = initialPerp(dir)
        val axisB = dir.cross(axisA).normalized()

        // Closed cross-section profile (radial offset, axial offset along nozzle dir)
        val profileR = floatArrayOf(
            0.056f, 0.055f, 0.054f, 0.054f,
            0.058f, 0.068f, 0.082f, 0.097f,
            0.113f, 0.128f, 0.140f, 0.147f,
            0.148f, 0.143f, 0.133f, 0.122f,
            0.112f, 0.108f, 0.100f, 0.086f,
            0.070f, 0.058f
        )
        val profileZ = floatArrayOf(
            0.000f, 0.035f, 0.075f, 0.112f,
            0.125f, 0.134f, 0.135f, 0.128f,
            0.114f, 0.094f, 0.069f, 0.042f,
            0.015f, -0.010f, -0.030f, -0.036f,
            -0.030f, -0.014f, 0.004f, 0.016f,
            0.012f, 0.002f
        )

        val profCount = profileR.size
        val phiSegs = 36

        val grid = Array(profCount) { i ->
            val iPrev = (i - 1 + profCount) % profCount
            val iNext = (i + 1) % profCount
            val dr = profileR[iNext] - profileR[iPrev]
            val dz = profileZ[iNext] - profileZ[iPrev]
            val r = profileR[i]
            val z = profileZ[i]

            IntArray(phiSegs) { j ->
                val phi = (2.0 * PI * j / phiSegs).toFloat()
                val cp = cos(phi)
                val sp = sin(phi)
                val radial = axisA * cp + axisB * sp
                val tPhi = axisA * (-sp) + axisB * cp
                val pos = tipBase + radial * r + dir * z
                val tProf = radial * dr + dir * dz
                val norm = tProf.cross(tPhi).normalized()
                out.addVertex(pos, norm, MAT_CUSHION)
            }
        }

        for (i in 0 until profCount) {
            val iNext = (i + 1) % profCount
            for (j in 0 until phiSegs) {
                val jNext = (j + 1) % phiSegs
                out.addQuad(grid[i][j], grid[iNext][j], grid[iNext][jNext], grid[i][jNext])
            }
        }
    }

    private fun addNozzleAcousticScrim(
        out: MeshBuffer,
        tipBase: Vec3,
        dir: Vec3
    ) {
        val axisA = initialPerp(dir)
        val axisB = dir.cross(axisA).normalized()
        val segs = 24

        // Recessed mesh disc inside the nozzle bore
        val discCenter = tipBase + dir * 0.090f
        val centerIdx = out.addVertex(discCenter, dir, MAT_SCRIM)
        val ring = IntArray(segs) { j ->
            val phi = (2.0 * PI * j / segs).toFloat()
            val pos = tipBase + dir * 0.094f + (axisA * cos(phi) + axisB * sin(phi)) * 0.0545f
            out.addVertex(pos, dir, MAT_SCRIM)
        }
        for (j in 0 until segs) {
            val jNext = (j + 1) % segs
            out.addTri(centerIdx, ring[j], ring[jNext])
        }

        // Inner dark acoustic bore sleeve lining between scrim and tip mouth
        val boreR = 0.0535f
        val z0 = 0.092f
        val z1 = 0.116f
        val r0 = IntArray(segs) { j ->
            val phi = (2.0 * PI * j / segs).toFloat()
            val radial = axisA * cos(phi) + axisB * sin(phi)
            out.addVertex(tipBase + dir * z0 + radial * boreR, radial * -1f, MAT_SCRIM)
        }
        val r1 = IntArray(segs) { j ->
            val phi = (2.0 * PI * j / segs).toFloat()
            val radial = axisA * cos(phi) + axisB * sin(phi)
            out.addVertex(tipBase + dir * z1 + radial * boreR, radial * -1f, MAT_SCRIM)
        }
        for (j in 0 until segs) {
            val jNext = (j + 1) % segs
            out.addQuad(r0[j], r1[j], r1[jNext], r0[jNext])
        }
    }

    private fun addHeadbandArch(out: MeshBuffer) {
        val lenSegs = 36
        val radSegs = 20
        val maxAngle = (76.0 * PI / 180.0).toFloat()
        val rx = 0.725f
        val ry = 0.80f
        val cy = -0.02f

        val rings = Array(lenSegs + 1) { s ->
            val u = -1f + 2f * s / lenSegs
            val theta = u * maxAngle
            val sinT = sin(theta)
            val cosT = cos(theta)
            val center = Vec3(rx * sinT, cy + ry * cosT, 0f)
            val nIn = Vec3(-ry * sinT, -rx * cosT, 0f).normalized()
            val binorm = Vec3(0f, 0f, 1f)

            val u2 = u * u
            val rThick = 0.036f - 0.007f * u2
            val rWidth = 0.072f - 0.034f * u2

            IntArray(radSegs) { p ->
                val phi = (2.0 * PI * p / radSegs).toFloat()
                val cp = cos(phi)
                val sp = sin(phi)
                val pos = center + nIn * (rThick * cp) + binorm * (rWidth * sp)
                val norm = (nIn * (cp / rThick) + binorm * (sp / rWidth)).normalized()
                out.addVertex(pos, norm, MAT_SHELL)
            }
        }

        stitchClosedTube(out, rings, capStart = true, capEnd = true, matId = MAT_SHELL)
    }

    private fun addHeadbandCrownCushion(out: MeshBuffer) {
        val lenSegs = 24
        val radSegs = 14
        val maxAngle = (60.0 * PI / 180.0).toFloat()
        val rx = 0.725f
        val ry = 0.80f
        val cy = -0.02f

        val rings = Array(lenSegs + 1) { s ->
            val u = -1f + 2f * s / lenSegs
            val theta = u * maxAngle
            val sinT = sin(theta)
            val cosT = cos(theta)
            val nIn = Vec3(-ry * sinT, -rx * cosT, 0f).normalized()
            val binorm = Vec3(0f, 0f, 1f)
            val center = Vec3(rx * sinT, cy + ry * cosT, 0f) + nIn * 0.024f

            val fade = (1f - u * u * u * u).coerceIn(0.28f, 1f)
            val rThick = 0.028f * fade
            val rWidth = 0.056f * fade

            IntArray(radSegs) { p ->
                val phi = (2.0 * PI * p / radSegs).toFloat()
                val cp = cos(phi)
                val sp = sin(phi)
                val pos = center + nIn * (rThick * cp) + binorm * (rWidth * sp)
                val norm = (nIn * (cp / rThick) + binorm * (sp / rWidth)).normalized()
                out.addVertex(pos, norm, MAT_CUSHION)
            }
        }

        stitchClosedTube(out, rings, capStart = true, capEnd = true, matId = MAT_CUSHION)
    }

    private fun buildRightSideAssembly(side: MeshBuffer) {
        // Right tip of headband (theta = +76 deg)
        val tipTheta = (76.0 * PI / 180.0).toFloat()
        val tipCenter = Vec3(0.725f * sin(tipTheta), -0.02f + 0.80f * cos(tipTheta), 0f)
        val tipDir = Vec3(0.725f * cos(tipTheta), -0.80f * sin(tipTheta), 0f).normalized()

        // Metallic collar cap at headband tip
        val collarStart = tipCenter - tipDir * 0.012f
        val collarEnd = tipCenter + tipDir * 0.036f
        addSweptBezierTube(
            out = side,
            p0 = collarStart, p1 = collarStart + tipDir * 0.016f,
            p2 = collarEnd - tipDir * 0.016f, p3 = collarEnd,
            rStart = 0.041f, rEnd = 0.038f,
            lenSegs = 4, radSegs = 16, matId = MAT_METAL
        )

        // Stepless cylindrical metallic slider stem descending toward earcup hinge
        val stemStart = tipCenter + tipDir * 0.015f
        val stemEnd = Vec3(stemStart.x + 0.026f, -0.055f, 0f)
        addSweptBezierTube(
            out = side,
            p0 = stemStart, p1 = stemStart + Vec3(0.01f, -0.07f, 0f),
            p2 = stemEnd + Vec3(-0.005f, 0.06f, 0f), p3 = stemEnd,
            rStart = 0.028f, rEnd = 0.028f,
            lenSegs = 6, radSegs = 16, matId = MAT_METAL
        )

        // Earcup basis: tilted slightly inward at bottom (-10 deg Z) & toed slightly forward (+7 deg Y)
        val cupCenter = Vec3(0.585f, -0.355f, 0f)
        val cantRad = (-10.0 * PI / 180.0).toFloat()
        val toeRad = (7.0 * PI / 180.0).toFloat()

        val cupOut = rotateY(rotateZ(Vec3(1f, 0f, 0f), cantRad), toeRad).normalized()
        val cupUp = rotateY(rotateZ(Vec3(0f, 1f, 0f), cantRad), toeRad).normalized()
        val cupFwd = cupOut.cross(cupUp).normalized()

        // Matte tapered single-pivot swivel arm linking slider rod into upper-outer earcup shell
        val armStart = Vec3(stemEnd.x, stemEnd.y + 0.018f, 0f)
        val armTarget = cupCenter + cupUp * 0.135f + cupOut * 0.095f
        addSweptBezierTube(
            out = side,
            p0 = armStart,
            p1 = Vec3(armStart.x + 0.012f, armStart.y - 0.065f, 0f),
            p2 = armTarget + Vec3(0.035f, 0.075f, 0.01f),
            p3 = armTarget,
            rStart = 0.038f, rEnd = 0.046f,
            lenSegs = 10, radSegs = 16, matId = MAT_SHELL
        )

        // Sculpted dome-oval earcup shell
        val rUp = 0.375f
        val rFwd = 0.285f
        val domeDepth = 0.165f
        addEarcupDome(side, cupCenter, cupOut, cupUp, cupFwd, rUp, rFwd, domeDepth)

        // Dual subtle metallic mic port bezels on upper-rear & lower-front earcup shoulder
        addMicBezel(side, cupCenter, cupOut, cupUp, cupFwd, rUp, rFwd, domeDepth, betaDeg = 122f)
        addMicBezel(side, cupCenter, cupOut, cupUp, cupFwd, rUp, rFwd, domeDepth, betaDeg = -58f)

        // Plush pillowed oval ear cushion mounted flush to inner shell rim
        addOvalEarCushion(
            out = side,
            cupCenter = cupCenter - cupOut * 0.052f,
            cupOut = cupOut, cupUp = cupUp, cupFwd = cupFwd,
            ringUp = rUp - 0.048f, ringFwd = rFwd - 0.042f,
            tubeOut = 0.080f, tubeRad = 0.068f
        )

        // Dark recessed acoustic scrim inside earcup cavity
        addRecessedBaffle(
            out = side,
            cupCenter = cupCenter - cupOut * 0.025f,
            cupOut = cupOut, cupUp = cupUp, cupFwd = cupFwd,
            rUp = rUp - 0.065f, rFwd = rFwd - 0.06f
        )
    }

    private fun addEarcupDome(
        out: MeshBuffer,
        center: Vec3,
        cupOut: Vec3,
        cupUp: Vec3,
        cupFwd: Vec3,
        rUp: Float,
        rFwd: Float,
        domeDepth: Float
    ) {
        val latSegs = 20
        val lonSegs = 36
        val maxS = (PI * 0.5 + 0.14).toFloat()

        fun profile(s: Float): Pair<Float, Float> {
            return if (s <= (PI * 0.5).toFloat()) {
                val ss = sin(s)
                val cc = cos(s)
                val rad = ss
                val axial = domeDepth * cc * (1f + 0.34f * ss * ss)
                rad to axial
            } else {
                val extra = s - (PI * 0.5).toFloat()
                val rad = 1f - extra * 0.28f
                val axial = -extra * 0.19f
                rad to axial
            }
        }

        // Outer pole apex
        val apexIdx = out.addVertex(center + cupOut * domeDepth, cupOut, MAT_SHELL)

        val rings = Array(latSegs) { i ->
            val t = (i + 1).toFloat() / latSegs
            val s = t * maxS
            val (rad, axial) = profile(s)
            val eps = 0.002f
            val (r0, w0) = profile((s - eps).coerceAtLeast(0f))
            val (r1, w1) = profile(s + eps)
            val dr = r1 - r0
            val dw = w1 - w0

            IntArray(lonSegs) { j ->
                val beta = (2.0 * PI * j / lonSegs).toFloat()
                val cb = cos(beta)
                val sb = sin(beta)
                val radialVec = cupUp * (rUp * rad * cb) + cupFwd * (rFwd * rad * sb)
                val pos = center + radialVec + cupOut * axial

                val tLat = (cupUp * (rUp * dr * cb) + cupFwd * (rFwd * dr * sb) + cupOut * dw)
                val tLon = (cupUp * (-rUp * sb) + cupFwd * (rFwd * cb))
                val norm = tLat.cross(tLon).normalized()
                out.addVertex(pos, norm, MAT_SHELL)
            }
        }

        // Apex fan
        for (j in 0 until lonSegs) {
            val jNext = (j + 1) % lonSegs
            out.addTri(apexIdx, rings[0][j], rings[0][jNext])
        }

        // Rings
        for (i in 0 until latSegs - 1) {
            for (j in 0 until lonSegs) {
                val jNext = (j + 1) % lonSegs
                out.addQuad(rings[i][j], rings[i + 1][j], rings[i + 1][jNext], rings[i][jNext])
            }
        }
    }

    private fun addMicBezel(
        out: MeshBuffer,
        center: Vec3,
        cupOut: Vec3,
        cupUp: Vec3,
        cupFwd: Vec3,
        rUp: Float,
        rFwd: Float,
        domeDepth: Float,
        betaDeg: Float
    ) {
        val s = 0.92f
        val ss = sin(s)
        val cc = cos(s)
        val axial = domeDepth * cc * (1f + 0.34f * ss * ss)
        val beta = (betaDeg * PI / 180.0).toFloat()
        val cb = cos(beta)
        val sb = sin(beta)

        val surfacePt = center + cupUp * (rUp * ss * cb) + cupFwd * (rFwd * ss * sb) + cupOut * axial
        val surfNorm = (cupUp * (cb / rUp) + cupFwd * (sb / rFwd) + cupOut * (0.8f / domeDepth)).normalized()

        val bStart = surfacePt - surfNorm * 0.008f
        val bEnd = surfacePt + surfNorm * 0.006f
        addSweptBezierTube(
            out = out,
            p0 = bStart, p1 = surfacePt, p2 = surfacePt, p3 = bEnd,
            rStart = 0.022f, rEnd = 0.017f,
            lenSegs = 2, radSegs = 12, matId = MAT_METAL
        )
    }

    private fun addOvalEarCushion(
        out: MeshBuffer,
        cupCenter: Vec3,
        cupOut: Vec3,
        cupUp: Vec3,
        cupFwd: Vec3,
        ringUp: Float,
        ringFwd: Float,
        tubeOut: Float,
        tubeRad: Float
    ) {
        val majorSegs = 36
        val minorSegs = 18

        val grid = Array(majorSegs) { i ->
            val u = (2.0 * PI * i / majorSegs).toFloat()
            val cu = cos(u)
            val su = sin(u)
            val ringCenter = cupCenter + cupUp * (ringUp * cu) + cupFwd * (ringFwd * su)
            val tangent = (cupUp * (-ringUp * su) + cupFwd * (ringFwd * cu)).normalized()
            val radialOut = tangent.cross(cupOut).normalized()

            IntArray(minorSegs) { j ->
                val v = (2.0 * PI * j / minorSegs).toFloat()
                val cv = cos(v)
                val sv = sin(v)
                val pos = ringCenter + radialOut * (tubeRad * cv) + cupOut * (tubeOut * sv)
                val norm = (radialOut * (cv / tubeRad) + cupOut * (sv / tubeOut)).normalized()
                out.addVertex(pos, norm, MAT_CUSHION)
            }
        }

        for (i in 0 until majorSegs) {
            val iNext = (i + 1) % majorSegs
            for (j in 0 until minorSegs) {
                val jNext = (j + 1) % minorSegs
                out.addTri(grid[i][j], grid[iNext][j], grid[iNext][jNext])
                out.addTri(grid[i][j], grid[iNext][jNext], grid[i][jNext])
            }
        }
    }

    private fun addRecessedBaffle(
        out: MeshBuffer,
        cupCenter: Vec3,
        cupOut: Vec3,
        cupUp: Vec3,
        cupFwd: Vec3,
        rUp: Float,
        rFwd: Float
    ) {
        val segs = 24
        val inwardNorm = cupOut * -1f
        val centerIdx = out.addVertex(cupCenter - cupOut * 0.018f, inwardNorm, MAT_SCRIM)
        val ring = IntArray(segs) { j ->
            val beta = (2.0 * PI * j / segs).toFloat()
            val pos = cupCenter + cupUp * (rUp * cos(beta)) + cupFwd * (rFwd * sin(beta))
            out.addVertex(pos, inwardNorm, MAT_SCRIM)
        }
        for (j in 0 until segs) {
            val jNext = (j + 1) % segs
            out.addTri(centerIdx, ring[jNext], ring[j])
        }
    }

    private fun addSweptBezierTube(
        out: MeshBuffer,
        p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3,
        rStart: Float, rEnd: Float,
        lenSegs: Int, radSegs: Int,
        matId: Float
    ) {
        var prevT = bezierTangent(p0, p1, p2, p3, 0f).normalized()
        var prevN = initialPerp(prevT)

        val rings = Array(lenSegs + 1) { s ->
            val t = s.toFloat() / lenSegs
            val center = bezierPoint(p0, p1, p2, p3, t)
            val tang = bezierTangent(p0, p1, p2, p3, t).normalized()
            val norm = parallelTransport(prevN, prevT, tang)
            val binorm = norm.cross(tang).normalized()
            prevT = tang
            prevN = norm

            val r = rStart + (rEnd - rStart) * t
            IntArray(radSegs) { p ->
                val phi = (2.0 * PI * p / radSegs).toFloat()
                val dir = norm * cos(phi) + binorm * sin(phi)
                out.addVertex(center + dir * r, dir, matId)
            }
        }

        stitchClosedTube(out, rings, capStart = true, capEnd = true, matId = matId)
    }

    private fun stitchClosedTube(
        out: MeshBuffer,
        rings: Array<IntArray>,
        capStart: Boolean,
        capEnd: Boolean,
        matId: Float
    ) {
        val len = rings.size
        val rad = rings[0].size
        for (s in 0 until len - 1) {
            for (p in 0 until rad) {
                val pNext = (p + 1) % rad
                out.addQuad(rings[s][p], rings[s + 1][p], rings[s + 1][pNext], rings[s][pNext])
            }
        }
        if (capStart) addFlatCap(out, rings.first(), flip = false, matId = matId)
        if (capEnd) addFlatCap(out, rings.last(), flip = true, matId = matId)
    }

    private fun addFlatCap(out: MeshBuffer, ring: IntArray, flip: Boolean, matId: Float) {
        var sx = 0f; var sy = 0f; var sz = 0f
        for (idx in ring) {
            val o = idx * STRIDE_FLOATS
            sx += out.verts[o]; sy += out.verts[o + 1]; sz += out.verts[o + 2]
        }
        val inv = 1f / ring.size
        val center = Vec3(sx * inv, sy * inv, sz * inv)

        val o0 = ring[0] * STRIDE_FLOATS
        val o1 = ring[1] * STRIDE_FLOATS
        val p0 = Vec3(out.verts[o0], out.verts[o0 + 1], out.verts[o0 + 2])
        val p1 = Vec3(out.verts[o1], out.verts[o1 + 1], out.verts[o1 + 2])
        val rawN = (p0 - center).cross(p1 - center).normalized()
        val capN = if (flip) rawN * -1f else rawN

        val centerIdx = out.addVertex(center, capN, matId)
        val capVerts = IntArray(ring.size) { k ->
            val o = ring[k] * STRIDE_FLOATS
            out.addVertex(Vec3(out.verts[o], out.verts[o + 1], out.verts[o + 2]), capN, matId)
        }
        for (k in ring.indices) {
            val kNext = (k + 1) % ring.size
            if (flip) out.addTri(centerIdx, capVerts[kNext], capVerts[k])
            else out.addTri(centerIdx, capVerts[k], capVerts[kNext])
        }
    }

    private fun bezierPoint(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val u = 1f - t
        return p0 * (u * u * u) + p1 * (3f * u * u * t) + p2 * (3f * u * t * t) + p3 * (t * t * t)
    }

    private fun bezierTangent(p0: Vec3, p1: Vec3, p2: Vec3, p3: Vec3, t: Float): Vec3 {
        val u = 1f - t
        return (p1 - p0) * (3f * u * u) + (p2 - p1) * (6f * u * t) + (p3 - p2) * (3f * t * t)
    }

    private fun initialPerp(t: Vec3): Vec3 {
        val ref = if (abs(t.z) < 0.85f) Vec3(0f, 0f, 1f) else Vec3(1f, 0f, 0f)
        return ref.cross(t).normalized()
    }

    private fun parallelTransport(prevN: Vec3, prevT: Vec3, nextT: Vec3): Vec3 {
        val axis = prevT.cross(nextT)
        val len = axis.length()
        if (len < 1e-5f) return prevN
        val k = axis * (1f / len)
        val dot = (prevT.x * nextT.x + prevT.y * nextT.y + prevT.z * nextT.z).coerceIn(-1f, 1f)
        val angle = kotlin.math.acos(dot)
        val ca = cos(angle)
        val sa = sin(angle)
        // Rodrigues' rotation formula
        val kCrossN = k.cross(prevN)
        val kDotN = k.x * prevN.x + k.y * prevN.y + k.z * prevN.z
        return (prevN * ca + kCrossN * sa + k * (kDotN * (1f - ca))).normalized()
    }

    private fun rotateZ(v: Vec3, rad: Float): Vec3 {
        val c = cos(rad); val s = sin(rad)
        return Vec3(v.x * c - v.y * s, v.x * s + v.y * c, v.z)
    }

    private fun rotateY(v: Vec3, rad: Float): Vec3 {
        val c = cos(rad); val s = sin(rad)
        return Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c)
    }
}
