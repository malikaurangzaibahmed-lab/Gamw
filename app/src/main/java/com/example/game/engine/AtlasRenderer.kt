package com.example.game.engine

import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.data.model.BiomeType
import com.example.data.model.InteractKind
import com.example.data.model.VehicleMode
import com.example.data.model.WeatherType
import com.example.data.model.WorldConstants
import com.example.data.model.WorldLabel
import com.example.game.world.WorldNoise
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hardware-accelerated OpenGL ES 2.0/3.0 renderer for Atlas Horizon.
 * Draws dynamic sky dome, chunked multi-biome terrain, horizon skirt, animated specular water,
 * Ridgeview Outpost airfield, vehicles, aircraft, player, remote peers, swarms, bosses,
 * beacon sky pillars, projectiles, and particles — plus projects 2D labels for the Compose HUD.
 */
class AtlasRenderer(private val sim: GameSimulation) : GLSurfaceView.Renderer {

    private lateinit var meshes: ProceduralMeshes

    private var worldProg = 0
    private var skyProg = 0
    private var waterProg = 0
    private var particleProg = 0

    // World uniform/attr locations
    private var wMvp = 0; private var wModel = 0; private var wTint = 0; private var wEmissive = 0
    private var wCamPos = 0; private var wSunDir = 0; private var wSunColor = 0
    private var wSkyAmb = 0; private var wGroundAmb = 0; private var wFogColor = 0; private var wFogDensity = 0
    private var wHlPos = 0; private var wHlDir = 0; private var wHlStrength = 0
    private var wPos = 0; private var wNorm = 0; private var wCol = 0

    // Sky locs
    private var sVp = 0; private var sZen = 0; private var sHor = 0; private var sSunDir = 0; private var sSunCol = 0; private var sNight = 0; private var sPos = 0

    // Water locs
    private var waMvp = 0; private var waModel = 0; private var waCam = 0; private var waSunDir = 0; private var waSunCol = 0; private var waFogCol = 0; private var waFogDens = 0; private var waTime = 0; private var waOrig = 0; private var waPos = 0

    // Particle locs
    private var pMvp = 0; private var pScale = 0; private var pPos = 0; private var pCol = 0; private var pSize = 0
    private var particleBuf: FloatBuffer? = null

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val vpNoTrans = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val scratchVec = FloatArray(4)
    private val scratchOut = FloatArray(4)

    private var viewW = 1
    private var viewH = 1
    private var lastFrameNs = 0L

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.45f, 0.72f, 0.92f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)

        meshes = ProceduralMeshes()

        worldProg = GlShaders.compileProgram(GlShaders.WORLD_VERT, GlShaders.WORLD_FRAG, "world")
        wMvp = GLES20.glGetUniformLocation(worldProg, "uMVP")
        wModel = GLES20.glGetUniformLocation(worldProg, "uModel")
        wTint = GLES20.glGetUniformLocation(worldProg, "uColorTint")
        wEmissive = GLES20.glGetUniformLocation(worldProg, "uEmissive")
        wCamPos = GLES20.glGetUniformLocation(worldProg, "uCamPos")
        wSunDir = GLES20.glGetUniformLocation(worldProg, "uSunDir")
        wSunColor = GLES20.glGetUniformLocation(worldProg, "uSunColor")
        wSkyAmb = GLES20.glGetUniformLocation(worldProg, "uSkyAmbient")
        wGroundAmb = GLES20.glGetUniformLocation(worldProg, "uGroundAmbient")
        wFogColor = GLES20.glGetUniformLocation(worldProg, "uFogColor")
        wFogDensity = GLES20.glGetUniformLocation(worldProg, "uFogDensity")
        wHlPos = GLES20.glGetUniformLocation(worldProg, "uHeadlightPos")
        wHlDir = GLES20.glGetUniformLocation(worldProg, "uHeadlightDir")
        wHlStrength = GLES20.glGetUniformLocation(worldProg, "uHeadlightStrength")
        wPos = GLES20.glGetAttribLocation(worldProg, "aPos")
        wNorm = GLES20.glGetAttribLocation(worldProg, "aNormal")
        wCol = GLES20.glGetAttribLocation(worldProg, "aColor")

        skyProg = GlShaders.compileProgram(GlShaders.SKY_VERT, GlShaders.SKY_FRAG, "sky")
        sVp = GLES20.glGetUniformLocation(skyProg, "uVPNoTrans")
        sZen = GLES20.glGetUniformLocation(skyProg, "uZenithColor")
        sHor = GLES20.glGetUniformLocation(skyProg, "uHorizonColor")
        sSunDir = GLES20.glGetUniformLocation(skyProg, "uSunDir")
        sSunCol = GLES20.glGetUniformLocation(skyProg, "uSunColor")
        sNight = GLES20.glGetUniformLocation(skyProg, "uNightFactor")
        sPos = GLES20.glGetAttribLocation(skyProg, "aPos")

        waterProg = GlShaders.compileProgram(GlShaders.WATER_VERT, GlShaders.WATER_FRAG, "water")
        waMvp = GLES20.glGetUniformLocation(waterProg, "uMVP")
        waModel = GLES20.glGetUniformLocation(waterProg, "uModel")
        waCam = GLES20.glGetUniformLocation(waterProg, "uCamPos")
        waSunDir = GLES20.glGetUniformLocation(waterProg, "uSunDir")
        waSunCol = GLES20.glGetUniformLocation(waterProg, "uSunColor")
        waFogCol = GLES20.glGetUniformLocation(waterProg, "uFogColor")
        waFogDens = GLES20.glGetUniformLocation(waterProg, "uFogDensity")
        waTime = GLES20.glGetUniformLocation(waterProg, "uTime")
        waOrig = GLES20.glGetUniformLocation(waterProg, "uOriginOffset")
        waPos = GLES20.glGetAttribLocation(waterProg, "aPos")

        particleProg = GlShaders.compileProgram(GlShaders.PARTICLE_VERT, GlShaders.PARTICLE_FRAG, "particle")
        pMvp = GLES20.glGetUniformLocation(particleProg, "uMVP")
        pScale = GLES20.glGetUniformLocation(particleProg, "uPointScale")
        pPos = GLES20.glGetAttribLocation(particleProg, "aPos")
        pCol = GLES20.glGetAttribLocation(particleProg, "aColor")
        pSize = GLES20.glGetAttribLocation(particleProg, "aSize")

        val bb = ByteBuffer.allocateDirect(260 * 8 * 4).order(ByteOrder.nativeOrder())
        particleBuf = bb.asFloatBuffer()
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewW, viewH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        sim.step(dt)

        val ox = sim.originX
        val oz = sim.originZ
        val camX = (sim.camPosX - ox).toFloat()
        val camY = sim.camPosY.toFloat()
        val camZ = (sim.camPosZ - oz).toFloat()
        val lookX = (sim.camLookX - ox).toFloat()
        val lookY = sim.camLookY.toFloat()
        val lookZ = (sim.camLookZ - oz).toFloat()

        Matrix.perspectiveM(projMatrix, 0, sim.camFov, viewW.toFloat() / viewH.toFloat(), 0.5f, 3400f)
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Compute dynamic sun/moon, sky & fog ramp from timeOfDay & weather
        val sunAngle = (sim.timeOfDay - 0.25f) * 2f * PI.toFloat()
        val sunY = sin(sunAngle)
        val sunX = cos(sunAngle) * 0.72f
        val sunZ = 0.42f
        val dayFactor = ((sunY + 0.12f) / 0.5f).coerceIn(0f, 1f)
        val duskFactor = (1f - abs(sunY - 0.06f) / 0.28f).coerceIn(0f, 1f)
        val nightFactor = (1f - dayFactor).coerceIn(0f, 1f)

        var fogR = mix(0.04f, 0.68f, dayFactor)
        var fogG = mix(0.07f, 0.80f, dayFactor)
        var fogB = mix(0.14f, 0.94f, dayFactor)
        // Warm golden hour glow
        fogR = mix(fogR, 0.95f, duskFactor * 0.45f)
        fogG = mix(fogG, 0.56f, duskFactor * 0.35f)
        fogB = mix(fogB, 0.36f, duskFactor * 0.45f)
        var fogDensity = 0.00058f

        when (sim.currentWeather) {
            WeatherType.RAIN -> { fogR *= 0.72f; fogG *= 0.78f; fogB *= 0.85f; fogDensity = 0.00115f }
            WeatherType.SANDSTORM -> { fogR = mix(fogR, 0.86f, 0.65f); fogG = mix(fogG, 0.60f, 0.65f); fogB = mix(fogB, 0.34f, 0.65f); fogDensity = 0.0019f }
            WeatherType.SNOW -> { fogR = mix(fogR, 0.88f, 0.5f); fogG = mix(fogG, 0.92f, 0.5f); fogB = mix(fogB, 0.98f, 0.5f); fogDensity = 0.0013f }
            WeatherType.CLEAR -> {}
        }

        val zenR = mix(0.02f, 0.14f, dayFactor)
        val zenG = mix(0.04f, 0.42f, dayFactor)
        val zenB = mix(0.12f, 0.82f, dayFactor)

        val sunColR = mix(0.28f, 1.0f, dayFactor)
        val sunColG = mix(0.36f, mix(0.96f, 0.68f, duskFactor), dayFactor)
        val sunColB = mix(0.58f, mix(0.86f, 0.42f, duskFactor), dayFactor)

        val skyAmbR = mix(0.10f, 0.46f, dayFactor)
        val skyAmbG = mix(0.14f, 0.58f, dayFactor)
        val skyAmbB = mix(0.26f, 0.72f, dayFactor)

        val gndAmbR = mix(0.06f, 0.24f, dayFactor)
        val gndAmbG = mix(0.06f, 0.22f, dayFactor)
        val gndAmbB = mix(0.09f, 0.18f, dayFactor)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // 1. Sky Dome
        drawSkyDome(zenR, zenG, zenB, fogR, fogG, fogB, sunX, maxOf(sunY, -0.25f), sunZ, sunColR, sunColG, sunColB, nightFactor)

        // 2. World Geometry Pass
        GLES20.glUseProgram(worldProg)
        GLES20.glUniform3f(wCamPos, camX, camY, camZ)
        GLES20.glUniform3f(wSunDir, sunX, maxOf(sunY, 0.08f), sunZ)
        GLES20.glUniform3f(wSunColor, sunColR, sunColG, sunColB)
        GLES20.glUniform3f(wSkyAmb, skyAmbR, skyAmbG, skyAmbB)
        GLES20.glUniform3f(wGroundAmb, gndAmbR, gndAmbG, gndAmbB)
        GLES20.glUniform3f(wFogColor, fogR, fogG, fogB)
        GLES20.glUniform1f(wFogDensity, fogDensity)

        // Headlight spotlight when driving/flying at dusk or night
        val av = sim.activeVehicle
        if (av != null && nightFactor > 0.15f) {
            val hfx = sin(av.yaw.toDouble()).toFloat()
            val hfz = cos(av.yaw.toDouble()).toFloat()
            GLES20.glUniform3f(wHlPos, (av.x - ox).toFloat() + hfx * 2.2f, av.y.toFloat() + 1.4f, (av.z - oz).toFloat() + hfz * 2.2f)
            GLES20.glUniform3f(wHlDir, hfx, -0.15f, hfz)
            GLES20.glUniform1f(wHlStrength, nightFactor)
        } else {
            GLES20.glUniform1f(wHlStrength, 0f)
        }

        GLES20.glEnableVertexAttribArray(wPos)
        GLES20.glEnableVertexAttribArray(wNorm)
        GLES20.glEnableVertexAttribArray(wCol)

        // Draw broad outer horizon ring + active terrain chunks
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        Matrix.setIdentityM(modelMatrix, 0)
        sim.terrain.outerRingMesh?.let { drawMesh(it, 1f, 1f, 1f, 0f) }
        for (chunk in sim.terrain.activeChunks()) {
            drawMesh(chunk.mesh, 1f, 1f, 1f, 0f)
        }
        GLES20.glEnable(GLES20.GL_CULL_FACE)

        // Draw Ridgeview Outpost hangar & control tower
        if (abs(ox) < 900.0 && abs(oz) < 900.0) {
            val oh = WorldNoise.heightAt(-24.0, -4.0).toFloat()
            drawPlaced(meshes.hangar, (-24.0 - ox).toFloat(), oh, (-4.0 - oz).toFloat(), 90f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)
            val th = WorldNoise.heightAt(-24.0, -28.0).toFloat()
            drawPlaced(meshes.controlTower, (-24.0 - ox).toFloat(), th, (-28.0 - oz).toFloat(), 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)
        }

        // Draw nearby deterministic props (trees, cacti, boulders, crystals, crates)
        for (chunk in sim.terrain.activeChunks()) {
            for (p in chunk.props) {
                if (p.harvested) continue
                val px = (p.x - ox).toFloat(); val pz = (p.z - oz).toFloat()
                if (abs(px - camX) > 320f || abs(pz - camZ) > 320f) continue
                val mesh = when (p.kind) {
                    InteractKind.TREE -> if (WorldNoise.biomeAt(p.x, p.z) == BiomeType.CANYON) meshes.cactus else meshes.pineTree
                    InteractKind.ROCK -> meshes.rock
                    InteractKind.CRYSTAL -> meshes.crystal
                    InteractKind.CRATE -> meshes.crate
                    else -> meshes.rock
                }
                val em = if (p.kind == InteractKind.CRYSTAL) 0.55f else if (p.kind == InteractKind.CRATE) 0.15f else 0f
                drawPlaced(mesh, px, p.y.toFloat(), pz, p.rotY, 0f, 0f, p.scale, 1f, 1f, 1f, em)
            }
        }

        // Campfires
        for ((cx, cz) in sim.campfirePositions) {
            if (abs(cx - ox) > 600.0 || abs(cz - oz) > 600.0) continue
            val ch = WorldNoise.heightAt(cx, cz).toFloat()
            drawPlaced(meshes.campfire, (cx - ox).toFloat(), ch, (cz - oz).toFloat(), 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0.35f)
        }

        // Waystones
        for (ws in WorldConstants.WAYSTONES) {
            if (abs(ws.x - ox) > 900.0 || abs(ws.z - oz) > 900.0) continue
            val wh = WorldNoise.heightAt(ws.x, ws.z).toFloat()
            drawPlaced(meshes.waystone, (ws.x - ox).toFloat(), wh, (ws.z - oz).toFloat(), (sim.worldTimeSec * 12.0).toFloat(), 0f, 0f, 1f, 1f, 1f, 1f, 0.42f)
        }

        // Vehicles & Aircraft
        for (v in sim.vehicles) {
            drawVehicle(v, ox, oz)
        }

        // Local Player (visible on-foot or soaring in wingsuit glider)
        if (sim.activeMode == VehicleMode.FOOT || sim.activeMode == VehicleMode.GLIDER) {
            val rgb = parseHexRgb(sim.avatarColorHex)
            val px = (sim.playerX - ox).toFloat()
            val py = sim.playerY.toFloat()
            val pz = (sim.playerZ - oz).toFloat()
            val yawDeg = Math.toDegrees(sim.playerYaw.toDouble()).toFloat()
            val pitchDeg = Math.toDegrees(sim.playerPitch.toDouble()).toFloat()
            val rollDeg = Math.toDegrees(sim.playerRoll.toDouble()).toFloat()
            val bob = if (sim.activeMode == VehicleMode.FOOT && sim.actionState != com.example.data.model.PlayerActionState.IDLE) {
                abs(sin(sim.playerWalkCycle)) * 0.14f
            } else 0f
            val flash = if (sim.hitFlash > 0.1f) 1f else 0f
            drawPlaced(meshes.playerBody, px, py + bob, pz, yawDeg, pitchDeg, rollDeg, 1f,
                mix(rgb[0], 1f, flash), mix(rgb[1], 0.2f, flash), mix(rgb[2], 0.2f, flash), flash * 0.6f)
            if (sim.activeMode == VehicleMode.GLIDER) {
                drawPlaced(meshes.gliderWing, px, py + 1.8f, pz, yawDeg, pitchDeg, rollDeg, 1f, 0.18f, 0.88f, 0.84f, 0.25f)
            }
        }

        // Remote Multiplayer Peers!
        val labels = mutableListOf<WorldLabel>()
        for (rp in sim.remotePlayers) {
            val dx = rp.x - ox
            val dz = rp.z - oz
            if (abs(dx) > 1500.0 || abs(dz) > 1500.0) continue
            val rgb = parseHexRgb(rp.accentHex)
            val yDeg = Math.toDegrees(rp.yaw).toFloat()
            val pDeg = Math.toDegrees(rp.pitch).toFloat()
            val rDeg = Math.toDegrees(rp.roll).toFloat()
            when (VehicleMode.fromRaw(rp.mode)) {
                VehicleMode.SUV -> drawPlaced(meshes.suvBody, dx.toFloat(), rp.y.toFloat(), dz.toFloat(), yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.1f)
                VehicleMode.COUPE -> drawPlaced(meshes.coupeBody, dx.toFloat(), rp.y.toFloat(), dz.toFloat(), yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.1f)
                VehicleMode.PLANE -> {
                    drawPlaced(meshes.planeBody, dx.toFloat(), rp.y.toFloat(), dz.toFloat(), yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.1f)
                    drawPlaced(meshes.propeller, dx.toFloat(), rp.y.toFloat() + 1.28f, dz.toFloat(), yDeg, pDeg, (sim.worldTimeSec * 900.0).toFloat(), 1f, 1f, 1f, 1f, 0f)
                }
                VehicleMode.GLIDER -> {
                    drawPlaced(meshes.playerBody, dx.toFloat(), rp.y.toFloat(), dz.toFloat(), yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.1f)
                    drawPlaced(meshes.gliderWing, dx.toFloat(), rp.y.toFloat() + 1.8f, dz.toFloat(), yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.25f)
                }
                VehicleMode.FOOT -> drawPlaced(meshes.playerBody, dx.toFloat(), rp.y.toFloat(), dz.toFloat(), yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.12f)
            }
            projectLabel(dx.toFloat(), rp.y.toFloat() + 3.4f, dz.toFloat(), rp.displayName, VehicleMode.fromRaw(rp.mode).label, 0xFF6EF0E2.toInt())?.let { labels.add(it) }
        }

        // Enemy Swarms
        for (e in sim.enemies) {
            val ex = (e.x - ox).toFloat(); val ez = (e.z - oz).toFloat()
            val fl = if (e.hitFlash > 0.1f) 1f else 0f
            val mesh = if (e.isDrone) meshes.swarmDrone else meshes.swarmCrawler
            drawPlaced(mesh, ex, e.y.toFloat(), ez, Math.toDegrees(e.yaw.toDouble()).toFloat(), 0f, 0f, 1f,
                mix(1f, 1f, fl), mix(1f, 1f, fl), mix(1f, 1f, fl), fl * 0.8f)
        }

        // World Colossus Bosses
        for (b in sim.bosses) {
            val bx = (b.x - ox).toFloat(); val bz = (b.z - oz).toFloat()
            if (abs(bx - camX) > 650f || abs(bz - camZ) > 650f) continue
            val tint = when (b.biome) {
                BiomeType.COAST -> floatArrayOf(0.32f, 0.78f, 0.96f)
                BiomeType.HIGHLANDS -> floatArrayOf(0.45f, 0.88f, 0.42f)
                BiomeType.CANYON -> floatArrayOf(0.95f, 0.56f, 0.26f)
                BiomeType.TUNDRA -> floatArrayOf(0.76f, 0.90f, 1.0f)
                BiomeType.CALDERA -> floatArrayOf(0.98f, 0.36f, 0.22f)
            }
            val fl = if (b.hitFlash > 0.1f) 0.75f else 0f
            drawPlaced(meshes.bossColossus, bx, b.y.toFloat(), bz, Math.toDegrees(b.yaw.toDouble()).toFloat(), 0f, 0f, 1.0f,
                mix(tint[0], 1f, fl), mix(tint[1], 1f, fl), mix(tint[2], 1f, fl), 0.18f + fl * 0.6f)
            projectLabel(bx, b.y.toFloat() + 18.5f, bz, b.name, "${b.hp}/${b.maxHp}", 0xFFEF476F.toInt())?.let { labels.add(it) }
        }

        // Projectiles
        for (p in sim.projectiles) {
            drawPlaced(meshes.projectile, (p.x - ox).toFloat(), p.y.toFloat(), (p.z - oz).toFloat(),
                Math.toDegrees(p.yaw.toDouble()).toFloat(), Math.toDegrees(p.pitch.toDouble()).toFloat(), 0f, 1f, 0.3f, 1f, 0.92f, 1f)
        }

        // Shared Sky Beacon Pillars
        for (b in sim.worldBeacons) {
            val bx = (b.x - ox).toFloat(); val bz = (b.z - oz).toFloat()
            if (abs(bx - camX) > 2200f || abs(bz - camZ) > 2200f) continue
            val rgb = parseHexRgb(b.colorHex)
            drawPlaced(meshes.beaconPillar, bx, b.y.toFloat(), bz, 0f, 0f, 0f, 1f, rgb[0], rgb[1], rgb[2], 0.95f)
            projectLabel(bx, b.y.toFloat() + 16f, bz, b.label, b.ownerName, Color.parseColor(b.colorHex))?.let { labels.add(it) }
        }

        // Floating damage pops
        if (!sim.showcaseMode) {
            for (pop in sim.damagePops) {
                projectLabel((pop.x - ox).toFloat(), pop.y.toFloat(), (pop.z - oz).toFloat(), pop.text, "", pop.colorArgb, isDamage = true)?.let { labels.add(it) }
            }
        }
        sim.projectedLabels = labels

        GLES20.glDisableVertexAttribArray(wPos)
        GLES20.glDisableVertexAttribArray(wNorm)
        GLES20.glDisableVertexAttribArray(wCol)

        // 3. Translucent Animated Water Plane
        drawWaterPlane(camX, camY, camZ, ox, oz, sunX, maxOf(sunY, 0.08f), sunZ, sunColR, sunColG, sunColB, fogR, fogG, fogB, fogDensity)

        // 4. Particles (dust, drift sparks, embers, contrails, rain, snow, explosions)
        drawParticles(ox, oz)
    }

    private fun drawVehicle(v: VehicleEntity, ox: Double, oz: Double) {
        val vx = (v.x - ox).toFloat()
        val vy = v.y.toFloat()
        val vz = (v.z - oz).toFloat()
        val yDeg = Math.toDegrees(v.yaw.toDouble()).toFloat()
        val pDeg = Math.toDegrees(v.pitch.toDouble()).toFloat()
        val rDeg = Math.toDegrees(v.roll.toDouble()).toFloat()
        val rgb = parseHexRgb(v.accentHex)

        when (v.mode) {
            VehicleMode.SUV -> {
                drawPlaced(meshes.suvBody, vx, vy, vz, yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.06f)
                drawVehicleWheels(vx, vy, vz, yDeg, pDeg, rDeg, v.wheelSpin, v.steerAngle, 1.08f, 0.48f, 1.48f, -1.42f, 1.0f)
            }
            VehicleMode.COUPE -> {
                drawPlaced(meshes.coupeBody, vx, vy, vz, yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.08f)
                drawVehicleWheels(vx, vy, vz, yDeg, pDeg, rDeg, v.wheelSpin, v.steerAngle, 1.02f, 0.36f, 1.42f, -1.36f, 0.78f)
            }
            VehicleMode.PLANE -> {
                drawPlaced(meshes.planeBody, vx, vy, vz, yDeg, pDeg, rDeg, 1f, rgb[0], rgb[1], rgb[2], 0.08f)
                // Propeller placed at nose (+3.38 local Z, +1.28 local Y)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, vx, vy, vz)
                Matrix.rotateM(modelMatrix, 0, yDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, pDeg, 1f, 0f, 0f)
                Matrix.rotateM(modelMatrix, 0, rDeg, 0f, 0f, 1f)
                Matrix.translateM(modelMatrix, 0, 0f, 1.28f, 3.38f)
                Matrix.rotateM(modelMatrix, 0, v.propSpin, 0f, 0f, 1f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                drawMesh(meshes.propeller, 1f, 1f, 1f, 0f)
            }
            else -> {}
        }
    }

    private fun drawVehicleWheels(
        vx: Float, vy: Float, vz: Float,
        yawDeg: Float, pitchDeg: Float, rollDeg: Float,
        spin: Float, steerRad: Float,
        trackX: Float, wheelY: Float, frontZ: Float, rearZ: Float, scale: Float
    ) {
        val offsets = arrayOf(
            floatArrayOf(-trackX, wheelY, frontZ, 1f),
            floatArrayOf(trackX, wheelY, frontZ, 1f),
            floatArrayOf(-trackX, wheelY, rearZ, 0f),
            floatArrayOf(trackX, wheelY, rearZ, 0f)
        )
        val spinDeg = Math.toDegrees(spin.toDouble()).toFloat()
        val steerDeg = Math.toDegrees(steerRad.toDouble()).toFloat()
        for (o in offsets) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, vx, vy, vz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, rollDeg, 0f, 0f, 1f)
            Matrix.translateM(modelMatrix, 0, o[0], o[1], o[2])
            if (o[3] > 0.5f) Matrix.rotateM(modelMatrix, 0, steerDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, spinDeg, 1f, 0f, 0f)
            Matrix.scaleM(modelMatrix, 0, scale, scale, scale)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            drawMesh(meshes.wheel, 1f, 1f, 1f, 0f)
        }
    }

    private fun drawPlaced(
        mesh: GlMesh, x: Float, y: Float, z: Float,
        yawDeg: Float, pitchDeg: Float, rollDeg: Float, scale: Float,
        tr: Float, tg: Float, tb: Float, emissive: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (yawDeg != 0f) Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        if (pitchDeg != 0f) Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        if (rollDeg != 0f) Matrix.rotateM(modelMatrix, 0, rollDeg, 0f, 0f, 1f)
        if (scale != 1f) Matrix.scaleM(modelMatrix, 0, scale, scale, scale)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        drawMesh(mesh, tr, tg, tb, emissive)
    }

    private fun drawMesh(mesh: GlMesh, tr: Float, tg: Float, tb: Float, emissive: Float) {
        if (mesh.vertexCount == 0) return
        if (modelMatrix[0] == 1f && modelMatrix[5] == 1f && modelMatrix[10] == 1f && modelMatrix[12] == 0f && modelMatrix[13] == 0f && modelMatrix[14] == 0f) {
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        }
        GLES20.glUniformMatrix4fv(wMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(wModel, 1, false, modelMatrix, 0)
        GLES20.glUniform3f(wTint, tr, tg, tb)
        GLES20.glUniform1f(wEmissive, emissive)

        val buf = mesh.buffer
        buf.position(0)
        GLES20.glVertexAttribPointer(wPos, 3, GLES20.GL_FLOAT, false, GlMesh.STRIDE_BYTES, buf)
        buf.position(3)
        GLES20.glVertexAttribPointer(wNorm, 3, GLES20.GL_FLOAT, false, GlMesh.STRIDE_BYTES, buf)
        buf.position(6)
        GLES20.glVertexAttribPointer(wCol, 3, GLES20.GL_FLOAT, false, GlMesh.STRIDE_BYTES, buf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
    }

    private fun drawSkyDome(
        zenR: Float, zenG: Float, zenB: Float,
        horR: Float, horG: Float, horB: Float,
        sunX: Float, sunY: Float, sunZ: Float,
        sunR: Float, sunG: Float, sunB: Float,
        nightFactor: Float
    ) {
        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glUseProgram(skyProg)
        System.arraycopy(viewMatrix, 0, vpNoTrans, 0, 16)
        vpNoTrans[12] = 0f; vpNoTrans[13] = 0f; vpNoTrans[14] = 0f
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, vpNoTrans, 0)
        GLES20.glUniformMatrix4fv(sVp, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(sZen, zenR, zenG, zenB)
        GLES20.glUniform3f(sHor, horR, horG, horB)
        GLES20.glUniform3f(sSunDir, sunX, sunY, sunZ)
        GLES20.glUniform3f(sSunCol, sunR, sunG, sunB)
        GLES20.glUniform1f(sNight, nightFactor)
        GLES20.glEnableVertexAttribArray(sPos)
        meshes.skyCube.buffer.position(0)
        GLES20.glVertexAttribPointer(sPos, 3, GLES20.GL_FLOAT, false, GlMesh.STRIDE_BYTES, meshes.skyCube.buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, meshes.skyCube.vertexCount)
        GLES20.glDisableVertexAttribArray(sPos)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(true)
    }

    private fun drawWaterPlane(
        camX: Float, camY: Float, camZ: Float,
        ox: Double, oz: Double,
        sunX: Float, sunY: Float, sunZ: Float,
        sunR: Float, sunG: Float, sunB: Float,
        fogR: Float, fogG: Float, fogB: Float, fogDensity: Float
    ) {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(false)

        GLES20.glUseProgram(waterProg)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camX, WorldConstants.SEA_LEVEL.toFloat(), camZ)
        Matrix.scaleM(modelMatrix, 0, 2600f, 1f, 2600f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(waMvp, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(waModel, 1, false, modelMatrix, 0)
        GLES20.glUniform3f(waCam, camX, camY, camZ)
        GLES20.glUniform3f(waSunDir, sunX, sunY, sunZ)
        GLES20.glUniform3f(waSunCol, sunR, sunG, sunB)
        GLES20.glUniform3f(waFogCol, fogR, fogG, fogB)
        GLES20.glUniform1f(waFogDens, fogDensity)
        GLES20.glUniform1f(waTime, sim.worldTimeSec.toFloat())
        GLES20.glUniform2f(waOrig, (ox % 500.0).toFloat(), (oz % 500.0).toFloat())

        GLES20.glEnableVertexAttribArray(waPos)
        meshes.unitPlane.buffer.position(0)
        GLES20.glVertexAttribPointer(waPos, 3, GLES20.GL_FLOAT, false, GlMesh.STRIDE_BYTES, meshes.unitPlane.buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, meshes.unitPlane.vertexCount)
        GLES20.glDisableVertexAttribArray(waPos)

        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawParticles(ox: Double, oz: Double) {
        val list = sim.particles
        if (list.isEmpty()) return
        val buf = particleBuf ?: return
        buf.clear()
        val count = minOf(list.size, 250)
        for (i in 0 until count) {
            val p = list[i]
            val fade = (p.life / p.maxLife).coerceIn(0f, 1f)
            buf.put((p.x - ox).toFloat())
            buf.put(p.y.toFloat())
            buf.put((p.z - oz).toFloat())
            buf.put(p.r)
            buf.put(p.g)
            buf.put(p.b)
            buf.put(p.a * fade)
            buf.put(p.size)
        }
        buf.flip()

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(particleProg)
        GLES20.glUniformMatrix4fv(pMvp, 1, false, vpMatrix, 0)
        GLES20.glUniform1f(pScale, viewH * 0.14f)

        GLES20.glEnableVertexAttribArray(pPos)
        GLES20.glEnableVertexAttribArray(pCol)
        GLES20.glEnableVertexAttribArray(pSize)
        val stride = 8 * 4
        buf.position(0)
        GLES20.glVertexAttribPointer(pPos, 3, GLES20.GL_FLOAT, false, stride, buf)
        buf.position(3)
        GLES20.glVertexAttribPointer(pCol, 4, GLES20.GL_FLOAT, false, stride, buf)
        buf.position(7)
        GLES20.glVertexAttribPointer(pSize, 1, GLES20.GL_FLOAT, false, stride, buf)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, count)

        GLES20.glDisableVertexAttribArray(pPos)
        GLES20.glDisableVertexAttribArray(pCol)
        GLES20.glDisableVertexAttribArray(pSize)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun projectLabel(
        x: Float, y: Float, z: Float,
        text: String, sub: String, colorArgb: Int, isDamage: Boolean = false
    ): WorldLabel? {
        scratchVec[0] = x; scratchVec[1] = y; scratchVec[2] = z; scratchVec[3] = 1f
        Matrix.multiplyMV(scratchOut, 0, vpMatrix, 0, scratchVec, 0)
        val w = scratchOut[3]
        if (w <= 0.1f) return null
        val ndcX = scratchOut[0] / w
        val ndcY = scratchOut[1] / w
        if (ndcX < -1.05f || ndcX > 1.05f || ndcY < -1.05f || ndcY > 1.05f) return null
        return WorldLabel(
            text = text,
            subText = sub,
            screenX = (ndcX * 0.5f + 0.5f) * viewW,
            screenY = (1f - (ndcY * 0.5f + 0.5f)) * viewH,
            colorArgb = colorArgb,
            isDamage = isDamage
        )
    }

    private fun parseHexRgb(hex: String): FloatArray {
        return try {
            val c = Color.parseColor(hex)
            floatArrayOf(Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
        } catch (_: Exception) {
            floatArrayOf(1f, 0.62f, 0.11f)
        }
    }

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
