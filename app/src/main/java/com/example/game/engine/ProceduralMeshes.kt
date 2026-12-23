package com.example.game.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved vertex buffer: [x, y, z, nx, ny, nz, r, g, b] (9 floats / vertex).
 */
class GlMesh(val buffer: FloatBuffer, val vertexCount: Int) {
    companion object {
        const val FLOATS_PER_VERTEX = 9
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}

class MeshBuilder {
    private val data = FloatArrayList(1024)

    fun tri(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        r: Float, g: Float, b: Float
    ) {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
        nx /= len; ny /= len; nz /= len
        vert(ax, ay, az, nx, ny, nz, r, g, b)
        vert(bx, by, bz, nx, ny, nz, r, g, b)
        vert(cx, cy, cz, nx, ny, nz, r, g, b)
    }

    fun quad(
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float,
        dx: Float, dy: Float, dz: Float,
        r: Float, g: Float, b: Float
    ) {
        tri(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b)
        tri(ax, ay, az, cx, cy, cz, dx, dy, dz, r, g, b)
    }

    fun vert(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, r: Float, g: Float, b: Float) {
        data.add(x); data.add(y); data.add(z)
        data.add(nx); data.add(ny); data.add(nz)
        data.add(r); data.add(g); data.add(b)
    }

    fun box(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float) {
        val x0 = cx - sx * 0.5f; val x1 = cx + sx * 0.5f
        val y0 = cy - sy * 0.5f; val y1 = cy + sy * 0.5f
        val z0 = cz - sz * 0.5f; val z1 = cz + sz * 0.5f
        // Front (+Z)
        quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b)
        // Back (-Z)
        quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b)
        // Right (+X)
        quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b)
        // Left (-X)
        quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b)
        // Top (+Y)
        quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b)
        // Bottom (-Y)
        quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b)
    }

    fun cone(
        cx: Float, yBottom: Float, cz: Float,
        radius: Float, height: Float, segs: Int,
        r: Float, g: Float, b: Float
    ) {
        val tipY = yBottom + height
        for (i in 0 until segs) {
            val a0 = (i * 2.0 * PI / segs).toFloat()
            val a1 = ((i + 1) * 2.0 * PI / segs).toFloat()
            val x0 = cx + cos(a0) * radius; val z0 = cz + sin(a0) * radius
            val x1 = cx + cos(a1) * radius; val z1 = cz + sin(a1) * radius
            tri(x0, yBottom, z0, cx, tipY, cz, x1, yBottom, z1, r, g, b)
            tri(cx, yBottom, cz, x1, yBottom, z1, x0, yBottom, z0, r * 0.7f, g * 0.7f, b * 0.7f)
        }
    }

    fun cylinder(
        cx: Float, yBottom: Float, cz: Float,
        rBot: Float, rTop: Float, height: Float, segs: Int,
        r: Float, g: Float, b: Float
    ) {
        val yTop = yBottom + height
        for (i in 0 until segs) {
            val a0 = (i * 2.0 * PI / segs).toFloat()
            val a1 = ((i + 1) * 2.0 * PI / segs).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            quad(
                cx + c0 * rBot, yBottom, cz + s0 * rBot,
                cx + c1 * rBot, yBottom, cz + s1 * rBot,
                cx + c1 * rTop, yTop, cz + s1 * rTop,
                cx + c0 * rTop, yTop, cz + s0 * rTop,
                r, g, b
            )
            tri(cx, yTop, cz, cx + c0 * rTop, yTop, cz + s0 * rTop, cx + c1 * rTop, yTop, cz + s1 * rTop, r, g, b)
        }
    }

    fun wheelX(cx: Float, cy: Float, cz: Float, radius: Float, width: Float, segs: Int) {
        val hw = width * 0.5f
        for (i in 0 until segs) {
            val a0 = (i * 2.0 * PI / segs).toFloat()
            val a1 = ((i + 1) * 2.0 * PI / segs).toFloat()
            val y0 = cy + cos(a0) * radius; val z0 = cz + sin(a0) * radius
            val y1 = cy + cos(a1) * radius; val z1 = cz + sin(a1) * radius
            // Rubber tire tread
            quad(
                cx - hw, y0, z0, cx + hw, y0, z0,
                cx + hw, y1, z1, cx - hw, y1, z1,
                0.10f, 0.11f, 0.12f
            )
            // Alloy rim caps
            tri(cx + hw, cy, cz, cx + hw, y1, z1, cx + hw, y0, z0, 0.72f, 0.75f, 0.79f)
            tri(cx - hw, cy, cz, cx - hw, y0, z0, cx - hw, y1, z1, 0.72f, 0.75f, 0.79f)
        }
    }

    fun build(): GlMesh {
        val count = data.size / GlMesh.FLOATS_PER_VERTEX
        val bb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder())
        val fb = bb.asFloatBuffer()
        fb.put(data.raw, 0, data.size)
        fb.position(0)
        return GlMesh(fb, count)
    }
}

private class FloatArrayList(initial: Int) {
    var raw = FloatArray(initial)
    var size = 0
    fun add(v: Float) {
        if (size >= raw.size) raw = raw.copyOf(raw.size * 2)
        raw[size++] = v
    }
}

/**
 * Library of crisp procedural 3D meshes built once on GL thread creation.
 */
class ProceduralMeshes {
    val playerBody: GlMesh
    val gliderWing: GlMesh
    val suvBody: GlMesh
    val coupeBody: GlMesh
    val wheel: GlMesh
    val planeBody: GlMesh
    val propeller: GlMesh
    val pineTree: GlMesh
    val cactus: GlMesh
    val rock: GlMesh
    val crystal: GlMesh
    val crate: GlMesh
    val campfire: GlMesh
    val waystone: GlMesh
    val hangar: GlMesh
    val controlTower: GlMesh
    val swarmCrawler: GlMesh
    val swarmDrone: GlMesh
    val bossColossus: GlMesh
    val projectile: GlMesh
    val skyCube: GlMesh
    val beaconPillar: GlMesh
    val unitPlane: GlMesh

    init {
        playerBody = MeshBuilder().apply {
            // Boots & legs
            box(-0.18f, 0.42f, 0f, 0.22f, 0.84f, 0.24f, 0.16f, 0.20f, 0.26f)
            box(0.18f, 0.42f, 0f, 0.22f, 0.84f, 0.24f, 0.16f, 0.20f, 0.26f)
            // Armored jacket torso
            box(0f, 1.15f, 0f, 0.60f, 0.72f, 0.34f, 0.92f, 0.95f, 0.98f)
            // Backpack thruster pack
            box(0f, 1.18f, -0.24f, 0.40f, 0.48f, 0.20f, 0.20f, 0.24f, 0.30f)
            // Shoulders & arms
            box(-0.42f, 1.16f, 0f, 0.20f, 0.62f, 0.22f, 0.82f, 0.86f, 0.92f)
            box(0.42f, 1.16f, 0f, 0.20f, 0.62f, 0.22f, 0.82f, 0.86f, 0.92f)
            // Helmet + tinted visor
            box(0f, 1.72f, 0f, 0.38f, 0.38f, 0.38f, 0.95f, 0.96f, 0.98f)
            box(0f, 1.73f, 0.19f, 0.30f, 0.16f, 0.06f, 0.08f, 0.14f, 0.20f)
        }.build()

        gliderWing = MeshBuilder().apply {
            // Swept wingsuit delta wing
            quad(-2.8f, 0.1f, -0.7f, 0f, 0.25f, 0.85f, 0f, 0.18f, -0.55f, -2.8f, 0.05f, -1.0f, 0.96f, 0.98f, 1f)
            quad(0f, 0.25f, 0.85f, 2.8f, 0.1f, -0.7f, 2.8f, 0.05f, -1.0f, 0f, 0.18f, -0.55f, 0.96f, 0.98f, 1f)
            box(0f, 0.12f, 0.1f, 0.22f, 0.16f, 1.5f, 0.18f, 0.22f, 0.28f)
        }.build()

        suvBody = MeshBuilder().apply {
            // Lower armored skirt
            box(0f, 0.72f, 0f, 2.15f, 0.42f, 4.75f, 0.16f, 0.19f, 0.23f)
            // Main sculpted SUV chassis (tinted by livery!)
            box(0f, 1.12f, 0f, 2.08f, 0.74f, 4.55f, 0.95f, 0.96f, 0.98f)
            // Cabin greenhouse
            box(0f, 1.78f, -0.35f, 1.88f, 0.68f, 2.75f, 0.92f, 0.94f, 0.97f)
            // Tinted windshield + side glass wrap
            box(0f, 1.76f, -0.35f, 1.92f, 0.46f, 2.45f, 0.08f, 0.12f, 0.18f)
            // Roof rack & expedition bars
            box(0f, 2.16f, -0.55f, 1.55f, 0.10f, 1.85f, 0.14f, 0.16f, 0.18f)
            // Spare wheel on rear door
            box(0f, 1.28f, -2.36f, 0.78f, 0.78f, 0.26f, 0.12f, 0.13f, 0.15f)
            // Bullbar front bumper
            box(0f, 0.78f, 2.42f, 1.85f, 0.34f, 0.22f, 0.18f, 0.20f, 0.22f)
            // Glowing headlights
            box(-0.72f, 1.12f, 2.30f, 0.42f, 0.20f, 0.08f, 1.0f, 0.95f, 0.72f)
            box(0.72f, 1.12f, 2.30f, 0.42f, 0.20f, 0.08f, 1.0f, 0.95f, 0.72f)
            // Crimson taillights
            box(-0.76f, 1.16f, -2.30f, 0.38f, 0.18f, 0.08f, 0.98f, 0.18f, 0.24f)
            box(0.76f, 1.16f, -2.30f, 0.38f, 0.18f, 0.08f, 0.98f, 0.18f, 0.24f)
        }.build()

        coupeBody = MeshBuilder().apply {
            // Wide aero floor splitter
            box(0f, 0.44f, 0f, 2.08f, 0.22f, 4.65f, 0.12f, 0.14f, 0.17f)
            // Low wedge supercar body
            box(0f, 0.74f, 0f, 2.02f, 0.50f, 4.45f, 0.96f, 0.97f, 0.99f)
            // Front hood slope
            box(0f, 0.78f, 1.48f, 1.88f, 0.34f, 1.40f, 0.94f, 0.95f, 0.97f)
            // Sleek canopy glass
            box(0f, 1.16f, -0.22f, 1.66f, 0.42f, 2.10f, 0.07f, 0.11f, 0.16f)
            // GT Rear Wing
            box(-0.62f, 1.24f, -2.02f, 0.10f, 0.36f, 0.22f, 0.14f, 0.16f, 0.18f)
            box(0.62f, 1.24f, -2.02f, 0.10f, 0.36f, 0.22f, 0.14f, 0.16f, 0.18f)
            box(0f, 1.42f, -2.06f, 1.98f, 0.08f, 0.42f, 0.12f, 0.14f, 0.16f)
            // Headlights & Taillight bar
            box(-0.68f, 0.78f, 2.24f, 0.42f, 0.12f, 0.08f, 0.95f, 0.98f, 1.0f)
            box(0.68f, 0.78f, 2.24f, 0.42f, 0.12f, 0.08f, 0.95f, 0.98f, 1.0f)
            box(0f, 0.84f, -2.24f, 1.72f, 0.10f, 0.08f, 1.0f, 0.16f, 0.26f)
        }.build()

        wheel = MeshBuilder().apply {
            wheelX(0f, 0f, 0f, 0.48f, 0.36f, 12)
        }.build()

        planeBody = MeshBuilder().apply {
            // Sleek tapered fuselage
            box(0f, 1.35f, 0.45f, 1.35f, 1.15f, 4.4f, 0.96f, 0.96f, 0.98f)
            box(0f, 1.32f, -2.75f, 0.80f, 0.72f, 2.8f, 0.92f, 0.94f, 0.96f)
            // Engine cowling nose
            box(0f, 1.28f, 2.85f, 1.05f, 0.88f, 0.95f, 0.18f, 0.21f, 0.25f)
            // Cockpit panoramic glass
            box(0f, 1.98f, 0.70f, 1.24f, 0.56f, 1.95f, 0.09f, 0.16f, 0.24f)
            // High bush wings (wide span!)
            box(0f, 2.15f, 0.55f, 11.4f, 0.16f, 1.65f, 0.95f, 0.96f, 0.98f)
            // Wingtip accents
            box(-5.55f, 2.16f, 0.55f, 0.45f, 0.20f, 1.68f, 0.15f, 0.18f, 0.22f)
            box(5.55f, 2.16f, 0.55f, 0.45f, 0.20f, 1.68f, 0.15f, 0.18f, 0.22f)
            // Tail stabilizers
            box(0f, 1.48f, -3.95f, 3.8f, 0.12f, 0.95f, 0.94f, 0.95f, 0.97f)
            box(0f, 2.38f, -3.85f, 0.16f, 1.85f, 1.25f, 0.94f, 0.95f, 0.97f)
            // Landing gear struts + tundra wheels
            box(-0.95f, 0.65f, 0.8f, 0.14f, 1.15f, 0.18f, 0.22f, 0.25f, 0.28f)
            box(0.95f, 0.65f, 0.8f, 0.14f, 1.15f, 0.18f, 0.22f, 0.25f, 0.28f)
            wheelX(-1.05f, 0.34f, 0.8f, 0.36f, 0.26f, 10)
            wheelX(1.05f, 0.34f, 0.8f, 0.36f, 0.26f, 10)
            wheelX(0f, 0.22f, -3.75f, 0.20f, 0.16f, 8)
        }.build()

        propeller = MeshBuilder().apply {
            box(0f, 0f, 0f, 2.95f, 0.20f, 0.08f, 0.14f, 0.15f, 0.17f)
            box(-1.35f, 0f, 0.01f, 0.32f, 0.22f, 0.09f, 1.0f, 0.72f, 0.12f)
            box(1.35f, 0f, 0.01f, 0.32f, 0.22f, 0.09f, 1.0f, 0.72f, 0.12f)
            box(0f, 0f, 0.12f, 0.34f, 0.34f, 0.30f, 0.85f, 0.88f, 0.92f)
        }.build()

        pineTree = MeshBuilder().apply {
            cylinder(0f, 0f, 0f, 0.42f, 0.28f, 3.6f, 7, 0.42f, 0.27f, 0.16f)
            cone(0f, 2.8f, 0f, 2.9f, 4.4f, 7, 0.14f, 0.40f, 0.18f)
            cone(0f, 5.2f, 0f, 2.2f, 3.8f, 7, 0.18f, 0.49f, 0.22f)
            cone(0f, 7.2f, 0f, 1.4f, 2.9f, 7, 0.22f, 0.57f, 0.26f)
        }.build()

        cactus = MeshBuilder().apply {
            cylinder(0f, 0f, 0f, 0.38f, 0.32f, 4.2f, 7, 0.24f, 0.55f, 0.26f)
            box(0.65f, 2.1f, 0f, 0.9f, 0.42f, 0.42f, 0.24f, 0.55f, 0.26f)
            cylinder(0.95f, 2.0f, 0f, 0.26f, 0.22f, 1.6f, 6, 0.26f, 0.59f, 0.28f)
            box(-0.62f, 1.6f, 0f, 0.82f, 0.38f, 0.38f, 0.24f, 0.55f, 0.26f)
            cylinder(-0.88f, 1.5f, 0f, 0.24f, 0.20f, 1.3f, 6, 0.26f, 0.59f, 0.28f)
        }.build()

        rock = MeshBuilder().apply {
            box(0f, 0.9f, 0f, 2.4f, 1.8f, 2.1f, 0.48f, 0.49f, 0.52f)
            box(0.75f, 0.6f, 0.55f, 1.5f, 1.2f, 1.4f, 0.40f, 0.42f, 0.45f)
            box(-0.65f, 1.2f, -0.3f, 1.3f, 1.5f, 1.2f, 0.55f, 0.56f, 0.58f)
        }.build()

        crystal = MeshBuilder().apply {
            cone(0f, 0f, 0f, 0.85f, 3.6f, 5, 0.18f, 0.88f, 0.84f)
            cone(0.7f, 0f, 0.3f, 0.55f, 2.4f, 5, 0.28f, 0.95f, 0.92f)
            cone(-0.6f, 0f, -0.4f, 0.52f, 2.0f, 5, 0.14f, 0.72f, 0.96f)
        }.build()

        crate = MeshBuilder().apply {
            box(0f, 0.75f, 0f, 1.55f, 1.5f, 1.55f, 0.82f, 0.56f, 0.14f)
            box(0f, 0.75f, 0f, 1.62f, 0.24f, 1.62f, 0.20f, 0.24f, 0.28f)
            box(0f, 1.52f, 0f, 0.9f, 0.10f, 0.9f, 0.18f, 0.92f, 0.82f)
        }.build()

        campfire = MeshBuilder().apply {
            // Stone ring
            for (i in 0 until 8) {
                val a = (i * 2.0 * PI / 8.0).toFloat()
                box(cos(a) * 1.1f, 0.22f, sin(a) * 1.1f, 0.52f, 0.42f, 0.48f, 0.46f, 0.47f, 0.50f)
            }
            // Logs
            box(0f, 0.32f, 0f, 1.5f, 0.24f, 0.24f, 0.38f, 0.24f, 0.12f)
            box(0f, 0.38f, 0f, 0.24f, 0.24f, 1.5f, 0.34f, 0.21f, 0.10f)
            // Bright flame core
            cone(0f, 0.35f, 0f, 0.55f, 1.65f, 6, 1.0f, 0.62f, 0.12f)
            cone(0f, 0.35f, 0f, 0.32f, 1.10f, 5, 1.0f, 0.92f, 0.38f)
        }.build()

        waystone = MeshBuilder().apply {
            // Stepped pedestal
            cylinder(0f, 0f, 0f, 4.2f, 3.6f, 0.7f, 8, 0.32f, 0.36f, 0.42f)
            cylinder(0f, 0.7f, 0f, 2.8f, 2.2f, 0.6f, 8, 0.26f, 0.30f, 0.36f)
            // Tall glowing obelisk
            cone(0f, 1.3f, 0f, 1.25f, 9.8f, 4, 0.18f, 0.22f, 0.28f)
            // Energy bands
            box(0f, 4.4f, 0f, 1.9f, 0.36f, 1.9f, 0.18f, 0.88f, 0.82f)
            box(0f, 6.8f, 0f, 1.4f, 0.36f, 1.4f, 0.18f, 0.88f, 0.82f)
            box(0f, 11.4f, 0f, 0.9f, 0.9f, 0.9f, 0.35f, 0.98f, 0.92f)
        }.build()

        hangar = MeshBuilder().apply {
            // Open steel airfield hangar
            box(-7.5f, 3.8f, 0f, 0.8f, 7.6f, 14f, 0.34f, 0.39f, 0.44f)
            box(7.5f, 3.8f, 0f, 0.8f, 7.6f, 14f, 0.34f, 0.39f, 0.44f)
            box(0f, 3.8f, -6.8f, 15.8f, 7.6f, 0.8f, 0.28f, 0.33f, 0.38f)
            box(0f, 7.9f, 0f, 16.4f, 0.85f, 14.8f, 0.96f, 0.62f, 0.12f)
        }.build()

        controlTower = MeshBuilder().apply {
            box(0f, 7.5f, 0f, 4.2f, 15f, 4.2f, 0.72f, 0.75f, 0.79f)
            box(0f, 16.2f, 0f, 6.6f, 2.8f, 6.6f, 0.12f, 0.20f, 0.28f)
            box(0f, 18.0f, 0f, 7.4f, 0.7f, 7.4f, 0.96f, 0.62f, 0.12f)
            cylinder(0f, 18.3f, 0f, 0.2f, 0.1f, 5.2f, 6, 0.88f, 0.90f, 0.92f)
            box(0f, 23.6f, 0f, 0.5f, 0.5f, 0.5f, 1.0f, 0.22f, 0.30f)
        }.build()

        swarmCrawler = MeshBuilder().apply {
            box(0f, 0.65f, 0f, 1.55f, 0.75f, 1.85f, 0.18f, 0.12f, 0.22f)
            box(0f, 1.12f, 0.42f, 0.95f, 0.42f, 0.95f, 0.94f, 0.22f, 0.42f)
            // Legs
            box(-1.05f, 0.35f, 0.55f, 0.55f, 0.24f, 0.24f, 0.28f, 0.18f, 0.32f)
            box(1.05f, 0.35f, 0.55f, 0.55f, 0.24f, 0.24f, 0.28f, 0.18f, 0.32f)
            box(-1.05f, 0.35f, -0.55f, 0.55f, 0.24f, 0.24f, 0.28f, 0.18f, 0.32f)
            box(1.05f, 0.35f, -0.55f, 0.55f, 0.24f, 0.24f, 0.28f, 0.18f, 0.32f)
        }.build()

        swarmDrone = MeshBuilder().apply {
            box(0f, 0f, 0f, 1.4f, 0.45f, 1.4f, 0.20f, 0.22f, 0.28f)
            box(-1.35f, 0.1f, 0f, 1.2f, 0.12f, 0.45f, 0.96f, 0.24f, 0.42f)
            box(1.35f, 0.1f, 0f, 1.2f, 0.12f, 0.45f, 0.96f, 0.24f, 0.42f)
            box(0f, 0f, 0.72f, 0.48f, 0.28f, 0.20f, 1.0f, 0.85f, 0.18f)
        }.build()

        bossColossus = MeshBuilder().apply {
            // Massive armored biome titan
            box(-2.1f, 3.2f, 0f, 2.4f, 6.4f, 2.6f, 0.22f, 0.24f, 0.28f)
            box(2.1f, 3.2f, 0f, 2.4f, 6.4f, 2.6f, 0.22f, 0.24f, 0.28f)
            box(0f, 9.2f, 0f, 7.6f, 6.2f, 4.6f, 0.26f, 0.28f, 0.34f)
            // Glowing core crystal in chest
            box(0f, 9.4f, 2.4f, 2.4f, 2.4f, 0.6f, 1.0f, 0.32f, 0.22f)
            // Huge shoulder spikes & arms
            box(-5.2f, 8.8f, 0.4f, 2.5f, 7.4f, 2.6f, 0.30f, 0.32f, 0.38f)
            box(5.2f, 8.8f, 0.4f, 2.5f, 7.4f, 2.6f, 0.30f, 0.32f, 0.38f)
            cone(-4.6f, 12.2f, 0f, 1.5f, 3.6f, 5, 0.96f, 0.36f, 0.20f)
            cone(4.6f, 12.2f, 0f, 1.5f, 3.6f, 5, 0.96f, 0.36f, 0.20f)
            // Crowned head
            box(0f, 14.0f, 0.5f, 3.6f, 3.2f, 3.4f, 0.20f, 0.22f, 0.28f)
            box(0f, 14.2f, 2.3f, 2.6f, 0.7f, 0.3f, 1.0f, 0.85f, 0.22f)
        }.build()

        projectile = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.42f, 0.42f, 1.35f, 0.28f, 0.98f, 0.92f)
        }.build()

        beaconPillar = MeshBuilder().apply {
            cylinder(0f, 0f, 0f, 0.65f, 0.38f, 260f, 6, 1f, 1f, 1f)
        }.build()

        skyCube = MeshBuilder().apply {
            val s = 1f
            box(0f, 0f, 0f, s * 2f, s * 2f, s * 2f, 1f, 1f, 1f)
        }.build()

        unitPlane = MeshBuilder().apply {
            quad(-1f, 0f, -1f, -1f, 0f, 1f, 1f, 0f, 1f, 1f, 0f, -1f, 1f, 1f, 1f)
        }.build()
    }
}
