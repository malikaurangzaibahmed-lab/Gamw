package com.example.game.engine

import com.example.data.model.BiomeType
import com.example.data.model.ControlInput
import com.example.data.model.GameEvent
import com.example.data.model.HudSnapshot
import com.example.data.model.InteractKind
import com.example.data.model.NearbyInteractPrompt
import com.example.data.model.PlayerActionState
import com.example.data.model.PlayerProfile
import com.example.data.model.RadarDot
import com.example.data.model.RadarDotKind
import com.example.data.model.RemotePlayer
import com.example.data.model.VehicleMode
import com.example.data.model.WeatherType
import com.example.data.model.WorldBeacon
import com.example.data.model.WorldBossState
import com.example.data.model.WorldConstants
import com.example.data.model.WorldLabel
import com.example.game.world.WorldNoise
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class VehicleEntity(
    val id: String,
    val mode: VehicleMode,
    var x: Double,
    var y: Double,
    var z: Double,
    var vx: Double = 0.0,
    var vy: Double = 0.0,
    var vz: Double = 0.0,
    var yaw: Float = 0f,
    var pitch: Float = 0f,
    var roll: Float = 0f,
    var wheelSpin: Float = 0f,
    var steerAngle: Float = 0f,
    var propSpin: Float = 0f,
    var throttle: Float = 0f,
    var accentHex: String = "#FF9F1C"
)

class SwarmEnemy(
    val id: Int,
    val isDrone: Boolean,
    var x: Double,
    var y: Double,
    var z: Double,
    var vx: Double = 0.0,
    var vy: Double = 0.0,
    var vz: Double = 0.0,
    var yaw: Float = 0f,
    var hp: Int,
    val maxHp: Int,
    var hitFlash: Float = 0f,
    var attackCooldown: Float = 0f,
    var bobPhase: Float = 0f
)

class BossEntity(
    val bossId: String,
    val name: String,
    val biome: BiomeType,
    var x: Double,
    var y: Double,
    var z: Double,
    var yaw: Float = 0f,
    var hp: Int = 2500,
    val maxHp: Int = 2500,
    var hitFlash: Float = 0f,
    var attackCooldown: Float = 3f,
    var slamTelegraph: Float = 0f
)

class ProjectileEntity(
    var x: Double,
    var y: Double,
    var z: Double,
    val vx: Double,
    val vy: Double,
    val vz: Double,
    val damage: Int,
    var lifeSec: Float = 1.8f,
    val yaw: Float = 0f,
    val pitch: Float = 0f
)

class ParticleEntity(
    var x: Double,
    var y: Double,
    var z: Double,
    var vx: Double,
    var vy: Double,
    var vz: Double,
    var r: Float,
    var g: Float,
    var b: Float,
    var a: Float,
    var size: Float,
    var life: Float,
    val maxLife: Float,
    val gravity: Float = 0f
)

class DamagePop(
    var x: Double,
    var y: Double,
    var z: Double,
    val text: String,
    val colorArgb: Int,
    var life: Float = 1.1f
)

interface SimulationCallbacks {
    fun onHarvest(wood: Long, stone: Long, crystal: Long, scrap: Long, fuel: Long, xp: Long)
    fun onEnemyDefeated(xp: Long, scrap: Long, crystal: Long)
    fun onBossDamaged(boss: BossEntity, newHp: Int, defeated: Boolean)
    fun onWaystoneDiscovered(waystoneId: String, name: String)
    fun onOpenCampfire()
    fun onOpenWaystoneMap()
    fun onEvent(event: GameEvent)
    fun onSfx(sfx: SimSfx)
}

enum class SimSfx {
    SLASH, PULSE, HARVEST, HIT, ENTER_VEHICLE, WARP, UPGRADE, FLARE
}

/**
 * Core fixed-timestep 3D open-world simulation with double-precision floating-origin coordinates.
 */
class GameSimulation(
    val terrain: TerrainChunkManager = TerrainChunkManager(),
    @Volatile var callbacks: SimulationCallbacks? = null
) {
    // Floating origin keeps GPU vertex coords near (0,0) across the full 2000x3000km continent
    var originX: Double = 0.0
        private set
    var originZ: Double = 0.0
        private set

    // Player state
    var playerX: Double = 0.0
    var playerY: Double = 18.0
    var playerZ: Double = 22.0
    var playerVx: Double = 0.0
    var playerVy: Double = 0.0
    var playerVz: Double = 0.0
    var playerYaw: Float = PI.toFloat() // Facing -Z toward runway & vehicles on spawn
    var playerPitch: Float = 0f
    var playerRoll: Float = 0f
    var playerWalkCycle: Float = 0f
    var playerGrounded: Boolean = true
    var playerHp: Int = 100
    var playerMaxHp: Int = 100
    var playerStamina: Float = 1f
    var playerNitro: Float = 1f
    var playerFuel: Int = 100
    var meleeAnim: Float = 0f
    var meleeCombo: Int = 0
    var dodgeTimer: Float = 0f
    var fireCooldown: Float = 0f
    var attackCooldown: Float = 0f
    var invulnTimer: Float = 0f
    var hitFlash: Float = 0f

    // Player stats / upgrades synced from PlayerProfile
    var weaponLevel: Int = 1
    var armorLevel: Int = 1
    var vehicleLevel: Int = 1
    var planeLevel: Int = 1
    var displayName: String = "Atlas Pilot"
    var avatarColorHex: String = "#2EC4B6"
    var vehicleAccentHex: String = "#FF9F1C"
    var discoveredWaystones: MutableSet<String> = mutableSetOf("RIDGEVIEW")

    var activeMode: VehicleMode = VehicleMode.FOOT
    var activeVehicle: VehicleEntity? = null
    var driftActive: Boolean = false
    var nearStall: Boolean = false
    var actionState: PlayerActionState = PlayerActionState.IDLE

    // Camera state
    var camYaw: Float = PI.toFloat()
    var camPitch: Float = 0.24f
    var camDistance: Float = 9.5f
    var camPosX: Double = 0.0
    var camPosY: Double = 24.0
    var camPosZ: Double = 32.0
    var camLookX: Double = 0.0
    var camLookY: Double = 19.5
    var camLookZ: Double = 18.0
    var camFov: Float = 62f
    var shakeAmount: Float = 0f
    var showcaseMode: Boolean = true

    // World clock & weather
    var worldTimeSec: Double = 0.0
    var timeOfDay: Float = 0.38f // bright morning/midday sunlight on launch!
    var currentBiome: BiomeType = BiomeType.HIGHLANDS
    var currentWeather: WeatherType = WeatherType.CLEAR

    // Dynamic world objects
    val vehicles = mutableListOf<VehicleEntity>()
    val enemies = mutableListOf<SwarmEnemy>()
    val bosses = mutableListOf<BossEntity>()
    val projectiles = mutableListOf<ProjectileEntity>()
    val particles = mutableListOf<ParticleEntity>()
    val damagePops = mutableListOf<DamagePop>()
    val campfirePositions = listOf(
        Pair(14.0, 22.0),
        Pair(2408.0, 1808.0),
        Pair(-42010.0, 18010.0),
        Pair(22010.0, -78010.0),
        Pair(-88010.0, -125010.0)
    )

    // Remote multiplayer snapshots (read from lock-free volatile refs)
    @Volatile var remotePlayers: List<RemotePlayer> = emptyList()
    @Volatile var worldBeacons: List<WorldBeacon> = emptyList()
    @Volatile var pendingInput: ControlInput = ControlInput()

    // Atomic HUD snapshot for Compose overlay
    @Volatile var latestHud: HudSnapshot = HudSnapshot()

    // Projected labels updated by renderer every frame
    @Volatile var projectedLabels: List<WorldLabel> = emptyList()

    private var nextEnemyId = 1
    private var weatherSpawnAccum = 0f
    private var fireQueueAccum = 0f
    private var bossSyncAccum = 0f
    private val pendingBossSync = mutableMapOf<String, Pair<BossEntity, Boolean>>()

    // Queued one-shot actions
    @Volatile private var queuedMelee = false
    @Volatile private var queuedDodge = false
    @Volatile private var queuedJump = false
    @Volatile private var queuedInteract = false
    @Volatile private var queuedEject = false
    @Volatile private var camDeltaYawAccum = 0f
    @Volatile private var camDeltaPitchAccum = 0f
    private val inputLock = Any()

    init {
        val h0 = WorldNoise.heightAt(0.0, 0.0)
        playerY = h0

        // Spawn Starter Fleet right at Ridgeview Outpost beside the runway!
        vehicles.add(
            VehicleEntity(
                id = "suv_starter",
                mode = VehicleMode.SUV,
                x = -12.5, y = WorldNoise.heightAt(-12.5, 10.0), z = 10.0,
                yaw = PI.toFloat(),
                accentHex = "#FF9F1C"
            )
        )
        vehicles.add(
            VehicleEntity(
                id = "coupe_starter",
                mode = VehicleMode.COUPE,
                x = 12.5, y = WorldNoise.heightAt(12.5, 10.0), z = 10.0,
                yaw = PI.toFloat(),
                accentHex = "#2EC4B6"
            )
        )
        vehicles.add(
            VehicleEntity(
                id = "plane_starter",
                mode = VehicleMode.PLANE,
                x = 0.0, y = WorldNoise.heightAt(0.0, -18.0), z = -18.0,
                yaw = PI.toFloat(), // Lined up dead-center down the runway facing north (-Z)!
                accentHex = "#FFD166"
            )
        )

        // Initialize 5 regional Colossus bosses
        for ((meta, coords) in WorldConstants.BOSS_DEFS) {
            val (id, name, biome) = meta
            val (bx, bz) = coords
            bosses.add(
                BossEntity(
                    bossId = id,
                    name = name,
                    biome = biome,
                    x = bx,
                    y = WorldNoise.heightAt(bx, bz),
                    z = bz,
                    hp = 2500,
                    maxHp = 2500
                )
            )
        }

        // Seed a small lively patrol swarm south-west of outpost so combat is nearby when explored
        spawnSwarmWave(centerX = -85.0, centerZ = -95.0, count = 4)

        terrain.update(playerX, playerZ, originX, originZ)
    }

    fun applyProfile(profile: PlayerProfile) {
        displayName = profile.displayName
        avatarColorHex = profile.avatarColorHex
        vehicleAccentHex = profile.vehicleAccentHex
        weaponLevel = profile.weaponLevel.toInt().coerceAtLeast(1)
        armorLevel = profile.armorLevel.toInt().coerceAtLeast(1)
        vehicleLevel = profile.vehicleLevel.toInt().coerceAtLeast(1)
        planeLevel = profile.planeLevel.toInt().coerceAtLeast(1)
        playerMaxHp = 100 + (armorLevel - 1) * 25
        playerHp = min(playerHp, playerMaxHp).coerceAtLeast(playerMaxHp / 2)
        playerFuel = profile.fuel.toInt().coerceIn(0, 500)
        discoveredWaystones.addAll(profile.discoveredWaystones)
        vehicles.forEach { it.accentHex = vehicleAccentHex }
    }

    fun syncBossStatesFromCloud(states: List<WorldBossState>) {
        for (s in states) {
            val local = bosses.firstOrNull { it.bossId == s.bossId } ?: continue
            local.hp = s.hp.toInt().coerceIn(0, local.maxHp)
        }
    }

    fun queueCameraDrag(dx: Float, dy: Float) {
        synchronized(inputLock) {
            camDeltaYawAccum += dx
            camDeltaPitchAccum += dy
        }
    }

    fun queueJump() { queuedJump = true }
    fun queueMelee() { queuedMelee = true }
    fun queueDodge() { queuedDodge = true }
    fun queueInteract() { queuedInteract = true }
    fun queueEject() { queuedEject = true }

    fun spawnSwarmNearPlayer() {
        val fx = sin(playerYaw.toDouble())
        val fz = cos(playerYaw.toDouble())
        val cx = playerX + fx * 38.0
        val cz = playerZ + fz * 38.0
        spawnSwarmWave(cx, cz, 6)
        callbacks?.onSfx(SimSfx.FLARE)
        callbacks?.onEvent(GameEvent("Swarm Flare launched — 6 hostiles inbound!", isAlert = true))
    }

    fun summonVehicle(mode: VehicleMode) {
        val fx = sin(camYaw.toDouble())
        val fz = cos(camYaw.toDouble())
        val dist = if (mode == VehicleMode.PLANE) 14.0 else 7.5
        val sx = (playerX + fx * dist).coerceIn(-WorldConstants.HALF_WIDTH_M + 200, WorldConstants.HALF_WIDTH_M - 200)
        val sz = (playerZ + fz * dist).coerceIn(-WorldConstants.HALF_HEIGHT_M + 200, WorldConstants.HALF_HEIGHT_M - 200)
        val sy = max(WorldNoise.heightAt(sx, sz), WorldConstants.SEA_LEVEL + 0.5)
        val v = vehicles.firstOrNull { it.mode == mode && it !== activeVehicle }
            ?: VehicleEntity("v_${mode.name.lowercase()}", mode, sx, sy, sz, yaw = playerYaw, accentHex = vehicleAccentHex)
                .also { vehicles.add(it) }
        v.x = sx; v.y = sy; v.z = sz
        v.vx = 0.0; v.vy = 0.0; v.vz = 0.0
        v.yaw = playerYaw; v.pitch = 0f; v.roll = 0f; v.throttle = 0f
        v.accentHex = vehicleAccentHex
        callbacks?.onSfx(SimSfx.WARP)
        callbacks?.onEvent(GameEvent("${mode.label} delivered nearby!"))
    }

    fun teleportTo(x: Double, z: Double, label: String) {
        if (activeMode != VehicleMode.FOOT) {
            activeVehicle?.let {
                it.vx = 0.0; it.vy = 0.0; it.vz = 0.0; it.throttle = 0f
            }
            activeMode = VehicleMode.FOOT
            activeVehicle = null
        }
        playerX = x.coerceIn(-WorldConstants.HALF_WIDTH_M + 500, WorldConstants.HALF_WIDTH_M - 500)
        playerZ = z.coerceIn(-WorldConstants.HALF_HEIGHT_M + 500, WorldConstants.HALF_HEIGHT_M - 500)
        val h = max(WorldNoise.heightAt(playerX, playerZ), WorldConstants.SEA_LEVEL + 1.0)
        playerY = h + 1.0
        playerVx = 0.0; playerVy = 0.0; playerVz = 0.0
        recenterOriginIfNeeded(force = true)
        spawnBurst(playerX, playerY + 1.0, playerZ, 0.2f, 0.95f, 0.88f, 22, 8f)
        callbacks?.onSfx(SimSfx.WARP)
        callbacks?.onEvent(GameEvent("Warped to $label"))
    }

    fun healFull() {
        playerHp = playerMaxHp
        playerStamina = 1f
        playerNitro = 1f
        spawnBurst(playerX, playerY + 1.2, playerZ, 0.18f, 0.95f, 0.55f, 16, 4.5f)
    }

    fun refillFuel(amount: Int) {
        playerFuel = (playerFuel + amount).coerceAtMost(500)
    }

    private fun spawnSwarmWave(centerX: Double, centerZ: Double, count: Int) {
        for (i in 0 until count) {
            val angle = Random.nextDouble(0.0, PI * 2.0)
            val rad = Random.nextDouble(8.0, 26.0)
            val ex = centerX + cos(angle) * rad
            val ez = centerZ + sin(angle) * rad
            val ground = max(WorldNoise.heightAt(ex, ez), WorldConstants.SEA_LEVEL + 0.5)
            val isDrone = i % 3 == 2
            val maxHp = if (isDrone) 75 else 110
            enemies.add(
                SwarmEnemy(
                    id = nextEnemyId++,
                    isDrone = isDrone,
                    x = ex,
                    y = if (isDrone) ground + 6.5 else ground,
                    z = ez,
                    hp = maxHp,
                    maxHp = maxHp,
                    bobPhase = Random.nextFloat() * 6.28f
                )
            )
        }
        // Cap active swarm for silky mobile frame rate
        while (enemies.size > 18) enemies.removeAt(0)
    }

    fun step(rawDt: Float) {
        val dt = rawDt.coerceIn(0.001f, 0.05f)
        worldTimeSec += dt
        // Gentle ~6 minute full day-night cycle
        timeOfDay = ((timeOfDay + dt * 0.0028f) % 1f)

        val input = consumeInput()
        if (shakeAmount > 0f) shakeAmount = (shakeAmount - dt * 2.8f).coerceAtLeast(0f)
        if (hitFlash > 0f) hitFlash = (hitFlash - dt * 4f).coerceAtLeast(0f)
        if (invulnTimer > 0f) invulnTimer = (invulnTimer - dt).coerceAtLeast(0f)
        if (meleeAnim > 0f) meleeAnim = (meleeAnim - dt * 3.8f).coerceAtLeast(0f)
        if (fireCooldown > 0f) fireCooldown = (fireCooldown - dt).coerceAtLeast(0f)
        if (attackCooldown > 0f) attackCooldown = (attackCooldown - dt).coerceAtLeast(0f)

        if (showcaseMode) {
            // Sweeping cinematic drone orbit around Ridgeview Outpost for the live Title/Auth backdrop
            val angle = worldTimeSec * 0.16
            camPosX = cos(angle) * 34.0
            camPosZ = sin(angle) * 34.0 - 4.0
            val groundCam = WorldNoise.heightAt(camPosX, camPosZ)
            camPosY = max(groundCam + 8.0, 29.0 + sin(worldTimeSec * 0.35) * 3.0)
            camLookX = 0.0
            camLookY = 20.5
            camLookZ = -6.0
            camFov = 58f
            // Idle spin plane propeller gently
            vehicles.firstOrNull { it.mode == VehicleMode.PLANE }?.let { it.propSpin += dt * 420f }
            updateParticles(dt)
            spawnCampfireEmbers(dt)
            terrain.update(0.0, 0.0, originX, originZ)
            return
        }

        // Apply camera drag
        camYaw -= input.camDeltaYaw * 0.0055f
        camPitch = (camPitch + input.camDeltaPitch * 0.0042f).coerceIn(-0.22f, 1.05f)

        // Dispatch active locomotion mode
        when (activeMode) {
            VehicleMode.FOOT -> stepOnFoot(dt, input)
            VehicleMode.SUV, VehicleMode.COUPE -> stepGroundVehicle(dt, input)
            VehicleMode.PLANE -> stepPlane(dt, input)
            VehicleMode.GLIDER -> stepGlider(dt, input)
        }

        // Keep player inside the 2000km x 3000km continent bounds
        playerX = playerX.coerceIn(-WorldConstants.HALF_WIDTH_M + 200.0, WorldConstants.HALF_WIDTH_M - 200.0)
        playerZ = playerZ.coerceIn(-WorldConstants.HALF_HEIGHT_M + 200.0, WorldConstants.HALF_HEIGHT_M - 200.0)

        recenterOriginIfNeeded(force = false)
        terrain.update(playerX, playerZ, originX, originZ)
        terrain.updateRespawns(worldTimeSec)

        // Biome & Weather
        currentBiome = WorldNoise.biomeAt(playerX, playerZ)
        currentWeather = WorldNoise.weatherFor(currentBiome, worldTimeSec)
        spawnWeatherParticles(dt)
        spawnCampfireEmbers(dt)

        // Discover Waystones automatically when close
        for (ws in WorldConstants.WAYSTONES) {
            if (!discoveredWaystones.contains(ws.id)) {
                val dx = playerX - ws.x
                val dz = playerZ - ws.z
                if (dx * dx + dz * dz < 42.0 * 42.0) {
                    discoveredWaystones.add(ws.id)
                    callbacks?.onWaystoneDiscovered(ws.id, ws.name)
                    callbacks?.onSfx(SimSfx.UPGRADE)
                }
            }
        }

        // Combat & Entities
        if (input.fireHeld && fireCooldown <= 0f) {
            fireRangedPulse()
        }
        if (input.meleeQueued && activeMode == VehicleMode.FOOT && attackCooldown <= 0f) {
            performMeleeSlash()
        }

        updateProjectiles(dt)
        updateEnemies(dt)
        updateBosses(dt)
        updateParticles(dt)
        updateDamagePops(dt)
        updateCamera(dt)

        // Sync boss damage throttled
        bossSyncAccum += dt
        if (bossSyncAccum > 0.65f && pendingBossSync.isNotEmpty()) {
            bossSyncAccum = 0f
            val copy = pendingBossSync.values.toList()
            pendingBossSync.clear()
            for ((boss, defeated) in copy) {
                callbacks?.onBossDamaged(boss, boss.hp, defeated)
            }
        }

        // Check interactable prompt & handle interact press
        val prompt = findNearestInteractable()
        if (input.interactQueued) {
            if (activeMode == VehicleMode.SUV || activeMode == VehicleMode.COUPE || activeMode == VehicleMode.PLANE) {
                exitActiveVehicle()
            } else if (activeMode == VehicleMode.GLIDER) {
                activeMode = VehicleMode.FOOT
            } else if (prompt != null) {
                executeInteract(prompt)
            }
        }

        // Publish HUD snapshot
        buildHudSnapshot(prompt)
    }

    private fun consumeInput(): ControlInput {
        val base = pendingInput
        val dyaw: Float
        val dpitch: Float
        synchronized(inputLock) {
            dyaw = camDeltaYawAccum
            dpitch = camDeltaPitchAccum
            camDeltaYawAccum = 0f
            camDeltaPitchAccum = 0f
        }
        val j = queuedJump; queuedJump = false
        val m = queuedMelee; queuedMelee = false
        val d = queuedDodge; queuedDodge = false
        val it = queuedInteract; queuedInteract = false
        val ej = queuedEject; queuedEject = false
        return base.copy(
            camDeltaYaw = dyaw,
            camDeltaPitch = dpitch,
            jumpQueued = j,
            meleeQueued = m,
            dodgeQueued = d,
            interactQueued = it,
            ejectQueued = ej
        )
    }

    private fun stepOnFoot(dt: Float, input: ControlInput) {
        driftActive = false
        nearStall = false
        val fx = sin(camYaw.toDouble())
        val fz = cos(camYaw.toDouble())
        // Right vector in right-handed Y-up: F x Up
        val rx = -cos(camYaw.toDouble())
        val rz = sin(camYaw.toDouble())

        var ix = fx * (-input.moveY) + rx * input.moveX
        var iz = fz * (-input.moveY) + rz * input.moveX
        val len = sqrt(ix * ix + iz * iz)
        if (len > 1.0) { ix /= len; iz /= len }

        val sprinting = input.boostHeld && playerStamina > 0.08f && len > 0.1
        if (sprinting) playerStamina = (playerStamina - dt * 0.25f).coerceAtLeast(0f)
        else playerStamina = (playerStamina + dt * 0.22f).coerceAtMost(1f)

        val moveSpeed = when {
            dodgeTimer > 0f -> 19.0
            sprinting -> 14.2
            else -> 8.8
        }

        if (dodgeTimer > 0f) {
            dodgeTimer -= dt
            actionState = PlayerActionState.DODGE
            playerPitch = (dodgeTimer / 0.34f) * 1.1f
        } else {
            playerPitch = 0f
            if (input.dodgeQueued && playerStamina > 0.22f) {
                dodgeTimer = 0.34f
                invulnTimer = 0.42f
                playerStamina = (playerStamina - 0.25f).coerceAtLeast(0f)
                val dx = if (len > 0.1) ix else sin(playerYaw.toDouble())
                val dz = if (len > 0.1) iz else cos(playerYaw.toDouble())
                playerVx = dx * 18.0
                playerVz = dz * 18.0
                spawnBurst(playerX, playerY + 0.5, playerZ, 0.85f, 0.88f, 0.92f, 8, 4f)
            } else {
                val targetVx = ix * moveSpeed
                val targetVz = iz * moveSpeed
                val accel = if (playerGrounded) 11f else 4.5f
                playerVx += (targetVx - playerVx) * (accel * dt).coerceAtMost(1f)
                playerVz += (targetVz - playerVz) * (accel * dt).coerceAtMost(1f)
            }
        }

        val horizSpeed = sqrt(playerVx * playerVx + playerVz * playerVz)
        if (horizSpeed > 0.5 && dodgeTimer <= 0f) {
            val targetYaw = atan2(playerVx, playerVz).toFloat()
            playerYaw = lerpAngle(playerYaw, targetYaw, (dt * 12f).coerceAtMost(1f))
            playerWalkCycle += dt * (horizSpeed.toFloat() * 1.45f)
            actionState = if (sprinting) PlayerActionState.BOOST else PlayerActionState.MOVE
        } else if (meleeAnim > 0f) {
            actionState = PlayerActionState.ATTACK
        } else if (dodgeTimer <= 0f) {
            actionState = PlayerActionState.IDLE
        }

        // Jump or deploy wingsuit glider while airborne!
        if (input.jumpQueued) {
            if (playerGrounded) {
                playerVy = 11.2
                playerGrounded = false
                callbacks?.onSfx(SimSfx.HIT)
            } else if (playerY > WorldNoise.heightAt(playerX, playerZ) + 4.0) {
                activeMode = VehicleMode.GLIDER
                callbacks?.onSfx(SimSfx.ENTER_VEHICLE)
                return
            }
        }

        playerX += playerVx * dt
        playerZ += playerVz * dt

        val ground = WorldNoise.heightAt(playerX, playerZ)
        val inWater = ground < WorldConstants.SEA_LEVEL - 0.6 && playerY <= WorldConstants.SEA_LEVEL + 0.2
        if (inWater) {
            // Buoyant swim physics
            playerVy += (WorldConstants.SEA_LEVEL - 0.55 - playerY) * 10.0 * dt
            playerVy *= 0.88
            playerY += playerVy * dt
            playerGrounded = true
        } else {
            playerVy -= 26.0 * dt
            playerY += playerVy * dt
            if (playerY <= ground) {
                playerY = ground
                playerVy = 0.0
                playerGrounded = true
            } else {
                playerGrounded = false
            }
        }
        playerRoll = 0f
    }

    private fun stepGroundVehicle(dt: Float, input: ControlInput) {
        val v = activeVehicle ?: run { activeMode = VehicleMode.FOOT; return }
        nearStall = false
        val isCoupe = v.mode == VehicleMode.COUPE
        val upgradeMult = 1.0 + (vehicleLevel - 1) * 0.14
        val topSpeed = (if (isCoupe) 76.0 else 56.0) * upgradeMult // m/s (~274 km/h coupe, ~202 km/h SUV)
        val accelForce = (if (isCoupe) 32.0 else 24.0) * upgradeMult
        val gripBase = if (isCoupe) 7.5 else 6.0

        val fx = sin(v.yaw.toDouble())
        val fz = cos(v.yaw.toDouble())
        val rx = -cos(v.yaw.toDouble())
        val rz = sin(v.yaw.toDouble())

        var forwardSpeed = v.vx * fx + v.vz * fz
        var lateralSpeed = v.vx * rx + v.vz * rz

        val gas = if (input.throttleHeld) 1.0 else (-input.moveY).toDouble().coerceAtLeast(0.0)
        val brake = if (input.brakeHeld) 1.0 else (input.moveY).toDouble().coerceAtLeast(0.0)
        val boosting = input.boostHeld && playerNitro > 0.05f && (gas > 0.05 || forwardSpeed > 4.0)

        if (boosting) {
            playerNitro = (playerNitro - dt * 0.28f).coerceAtLeast(0f)
            forwardSpeed += 26.0 * dt * upgradeMult
            shakeAmount = max(shakeAmount, 0.08f)
            actionState = PlayerActionState.BOOST
        } else {
            playerNitro = (playerNitro + dt * 0.12f).coerceAtMost(1f)
            actionState = if (abs(forwardSpeed) > 1.0) PlayerActionState.MOVE else PlayerActionState.IDLE
        }

        if (gas > 0.02) {
            forwardSpeed += gas * accelForce * dt
        }
        if (brake > 0.02) {
            if (forwardSpeed > 2.0) forwardSpeed -= brake * 44.0 * dt
            else forwardSpeed -= brake * 18.0 * dt
        }
        // Aerodynamic drag & rolling friction
        val ground = WorldNoise.heightAt(v.x, v.z)
        val inWater = ground < WorldConstants.SEA_LEVEL - 0.5
        val drag = if (inWater) 2.2 else if (gas < 0.02) 0.55 else 0.12
        forwardSpeed *= (1.0 - drag * dt).coerceAtLeast(0.0)
        val maxNow = if (boosting) topSpeed * 1.32 else topSpeed
        forwardSpeed = forwardSpeed.coerceIn(-18.0, maxNow)

        // Steering response scales cleanly with speed
        val steerInput = input.moveX.coerceIn(-1f, 1f)
        v.steerAngle = lerp(v.steerAngle, -steerInput * 0.48f, (dt * 10f).coerceAtMost(1f))
        val speedFactor = (abs(forwardSpeed) / 14.0).coerceIn(0.0, 1.0)
        val dirSign = if (forwardSpeed >= -0.2) 1.0 else -1.0
        val drifting = input.driftHeld && abs(forwardSpeed) > 10.0
        driftActive = drifting
        val turnRate = (if (drifting) 2.65 else 1.85) * speedFactor * dirSign
        v.yaw -= (steerInput * turnRate * dt).toFloat()

        // Lateral friction (drift drops lateral grip for Forza-style power slides!)
        val grip = if (drifting) 1.4 else gripBase
        lateralSpeed *= (1.0 - grip * dt).coerceAtLeast(0.0)

        // Recompose world velocity using new heading
        val nfx = sin(v.yaw.toDouble())
        val nfz = cos(v.yaw.toDouble())
        val nrx = -cos(v.yaw.toDouble())
        val nrz = sin(v.yaw.toDouble())
        v.vx = nfx * forwardSpeed + nrx * lateralSpeed
        v.vz = nfz * forwardSpeed + nrz * lateralSpeed

        v.x += v.vx * dt
        v.z += v.vz * dt
        v.wheelSpin += (forwardSpeed * dt * 2.1).toFloat()

        // Vertical suspension + terrain jumps!
        val nextGround = max(WorldNoise.heightAt(v.x, v.z), WorldConstants.SEA_LEVEL - 0.3)
        v.vy -= 28.0 * dt
        v.y += v.vy * dt
        if (v.y <= nextGround) {
            if (v.vy < -10.0) {
                shakeAmount = max(shakeAmount, 0.25f)
                spawnBurst(v.x, nextGround + 0.3, v.z, 0.78f, 0.72f, 0.58f, 10, 6f)
            }
            v.y = nextGround
            v.vy = 0.0
        }

        // Suspension pitch & roll aligned to terrain slope + body lean in corners
        val tn = WorldNoise.normalAt(v.x, v.z, 2.2)
        val slopeFwd = (tn[0] * nfx + tn[2] * nfz).toFloat()
        val slopeRight = (tn[0] * nrx + tn[2] * nrz).toFloat()
        v.pitch = lerp(v.pitch, -slopeFwd * 0.7f - (if (gas > 0.2) 0.04f else 0f), (dt * 8f).coerceAtMost(1f))
        v.roll = lerp(v.roll, slopeRight * 0.7f + steerInput * (forwardSpeed / 55.0).toFloat() * 0.14f, (dt * 8f).coerceAtMost(1f))

        // Tires dust / drift sparks / nitro flame!
        if (abs(forwardSpeed) > 12.0 && v.y <= nextGround + 0.5 && Random.nextFloat() < 0.55f) {
            val dustR = if (drifting) 1.0f else 0.76f
            val dustG = if (drifting) 0.62f else 0.70f
            val dustB = if (drifting) 0.20f else 0.58f
            spawnParticle(
                v.x - nfx * 2.2 + (Random.nextDouble() - 0.5) * 1.6,
                v.y + 0.25,
                v.z - nfz * 2.2 + (Random.nextDouble() - 0.5) * 1.6,
                -v.vx * 0.15, Random.nextDouble(0.8, 2.6), -v.vz * 0.15,
                dustR, dustG, dustB, 0.65f, if (drifting) 2.8f else 4.2f, 0.45f
            )
        }
        if (boosting) {
            spawnParticle(
                v.x - nfx * 2.5, v.y + 0.6, v.z - nfz * 2.5,
                -nfx * 12.0, Random.nextDouble(-0.5, 0.8), -nfz * 12.0,
                0.2f, 0.92f, 1.0f, 0.9f, 3.6f, 0.22f
            )
        }

        // Hit enemies with car ramming!
        val speed = sqrt(v.vx * v.vx + v.vz * v.vz)
        if (speed > 9.0) {
            for (e in enemies) {
                val dx = e.x - v.x; val dz = e.z - v.z
                if (dx * dx + dz * dz < 11.0 && abs(e.y - v.y) < 3.5) {
                    damageEnemy(e, (speed * 2.6).toInt(), nfx * 14.0, nfz * 14.0)
                }
            }
        }

        // Keep player anchored inside vehicle
        playerX = v.x; playerY = v.y; playerZ = v.z
        playerVx = v.vx; playerVy = v.vy; playerVz = v.vz
        playerYaw = v.yaw; playerPitch = v.pitch; playerRoll = v.roll
        playerGrounded = v.y <= nextGround + 0.35

        // Gentle auto-align camera behind vehicle when driving
        if (abs(forwardSpeed) > 3.0 && input.camDeltaYaw == 0f) {
            camYaw = lerpAngle(camYaw, v.yaw, (dt * 3.6f).coerceAtMost(1f))
        }
    }

    private fun stepPlane(dt: Float, input: ControlInput) {
        val v = activeVehicle ?: run { activeMode = VehicleMode.FOOT; return }
        driftActive = false
        val upgradeMult = 1.0 + (planeLevel - 1) * 0.14

        // Throttle control
        if (input.throttleHeld) v.throttle = (v.throttle + dt * 0.85f).coerceAtMost(1f)
        if (input.brakeHeld) v.throttle = (v.throttle - dt * 0.95f).coerceAtLeast(0f)
        if (input.boostHeld && playerNitro > 0.05f) {
            playerNitro = (playerNitro - dt * 0.25f).coerceAtLeast(0f)
            v.throttle = 1f
        } else {
            playerNitro = (playerNitro + dt * 0.08f).coerceAtMost(1f)
        }

        // Instant bail-out to wingsuit glider!
        if (input.ejectQueued) {
            activeMode = VehicleMode.GLIDER
            activeVehicle = null
            playerX = v.x; playerY = v.y + 4.0; playerZ = v.z
            playerVx = v.vx * 0.85; playerVy = 4.0; playerVz = v.vz * 0.85
            playerYaw = v.yaw
            callbacks?.onSfx(SimSfx.ENTER_VEHICLE)
            callbacks?.onEvent(GameEvent("Ejected — Wingsuit deployed!"))
            return
        }

        // Pitch & Bank from joystick or dedicated pitch buttons
        val pitchCmd = (if (input.pitchUpHeld) -1f else if (input.pitchDownHeld) 1f else -input.moveY)
        val rollCmd = input.moveX.coerceIn(-1f, 1f)

        val ground = max(WorldNoise.heightAt(v.x, v.z), WorldConstants.SEA_LEVEL)
        val airborne = v.y > ground + 1.2

        v.pitch = lerp(v.pitch, -pitchCmd * 0.52f, (dt * 3.8f).coerceAtMost(1f))
        v.roll = lerp(v.roll, if (airborne) rollCmd * 0.72f else 0f, (dt * 4.2f).coerceAtMost(1f))
        v.yaw -= (if (airborne) rollCmd * 1.15f else rollCmd * 1.4f) * dt

        val maxAirspeed = (92.0 * upgradeMult) * (if (input.boostHeld && playerNitro > 0.08f) 1.3 else 1.0)
        val targetSpeed = v.throttle * maxAirspeed
        val curSpeed = sqrt(v.vx * v.vx + v.vz * v.vz)
        val newSpeed = lerp(curSpeed.toFloat(), targetSpeed.toFloat(), (dt * 1.2f).coerceAtMost(1f)).toDouble()

        val fx = sin(v.yaw.toDouble())
        val fz = cos(v.yaw.toDouble())
        v.vx = fx * newSpeed
        v.vz = fz * newSpeed

        // Aerodynamic lift & pitch climb
        val takeoffReady = newSpeed > 22.0
        nearStall = airborne && newSpeed < 20.0
        val climbRate = if (takeoffReady) sin(-v.pitch.toDouble()) * newSpeed * 0.85 else -6.0
        val liftBias = if (airborne && newSpeed > 24.0) 0.5 else if (airborne) -9.5 else 0.0
        v.vy = lerp(v.vy.toFloat(), (climbRate + liftBias).toFloat(), (dt * 3.2f).coerceAtMost(1f)).toDouble()
        if (!airborne && v.pitch < -0.08f && takeoffReady) {
            v.vy = max(v.vy, 9.0)
        }

        v.x += v.vx * dt
        v.z += v.vz * dt
        v.y += v.vy * dt
        v.y = v.y.coerceAtMost(1600.0)
        v.propSpin += (140f + v.throttle * 1450f) * dt

        val nextGround = max(WorldNoise.heightAt(v.x, v.z), WorldConstants.SEA_LEVEL)
        if (v.y <= nextGround) {
            if (v.vy < -18.0) {
                shakeAmount = max(shakeAmount, 0.45f)
                spawnBurst(v.x, nextGround + 0.5, v.z, 1.0f, 0.55f, 0.16f, 18, 9f)
            }
            v.y = nextGround
            v.vy = 0.0
            v.roll = lerp(v.roll, 0f, (dt * 6f).coerceAtMost(1f))
            if (v.pitch > 0.06f) v.pitch = 0f
        }

        // Wingtip contrails at high speed!
        if (airborne && newSpeed > 34.0 && Random.nextFloat() < 0.7f) {
            val rx = -cos(v.yaw.toDouble())
            val rz = sin(v.yaw.toDouble())
            spawnParticle(v.x + rx * 5.4, v.y + 2.1, v.z + rz * 5.4, 0.0, 0.0, 0.0, 0.92f, 0.96f, 1.0f, 0.42f, 2.2f, 0.55f)
            spawnParticle(v.x - rx * 5.4, v.y + 2.1, v.z - rz * 5.4, 0.0, 0.0, 0.0, 0.92f, 0.96f, 1.0f, 0.42f, 2.2f, 0.55f)
        }

        playerX = v.x; playerY = v.y; playerZ = v.z
        playerVx = v.vx; playerVy = v.vy; playerVz = v.vz
        playerYaw = v.yaw; playerPitch = v.pitch; playerRoll = v.roll
        playerGrounded = !airborne
        actionState = if (v.throttle > 0.75f) PlayerActionState.BOOST else PlayerActionState.MOVE

        if (input.camDeltaYaw == 0f) {
            camYaw = lerpAngle(camYaw, v.yaw, (dt * 4.2f).coerceAtMost(1f))
        }
    }

    private fun stepGlider(dt: Float, input: ControlInput) {
        driftActive = false
        nearStall = false
        val turn = input.moveX.coerceIn(-1f, 1f)
        playerYaw -= turn * 1.45f * dt
        playerRoll = lerp(playerRoll, turn * 0.55f, (dt * 6f).coerceAtMost(1f))
        playerPitch = lerp(playerPitch, -input.moveY * 0.35f, (dt * 5f).coerceAtMost(1f))

        val glideSpeed = if (input.boostHeld) 36.0 else 25.0
        val fx = sin(playerYaw.toDouble())
        val fz = cos(playerYaw.toDouble())
        playerVx = fx * glideSpeed
        playerVz = fz * glideSpeed

        // Canyon / Caldera thermal updrafts!
        val thermal = if (currentBiome == BiomeType.CALDERA || currentBiome == BiomeType.CANYON) 1.6 else 0.0
        val targetSink = -3.4 + thermal + input.moveY * 2.2
        playerVy = lerp(playerVy.toFloat(), targetSink.toFloat(), (dt * 3f).coerceAtMost(1f)).toDouble()

        playerX += playerVx * dt
        playerZ += playerVz * dt
        playerY += playerVy * dt

        val ground = max(WorldNoise.heightAt(playerX, playerZ), WorldConstants.SEA_LEVEL)
        if (playerY <= ground) {
            playerY = ground
            playerVy = 0.0
            playerRoll = 0f
            playerPitch = 0f
            activeMode = VehicleMode.FOOT
            playerGrounded = true
            spawnBurst(playerX, playerY + 0.3, playerZ, 0.85f, 0.88f, 0.90f, 10, 5f)
        }
        if (input.camDeltaYaw == 0f) camYaw = lerpAngle(camYaw, playerYaw, (dt * 3.5f).coerceAtMost(1f))
    }

    private fun performMeleeSlash() {
        meleeAnim = 1.0f
        attackCooldown = 0.30f
        meleeCombo = (meleeCombo + 1) % 3
        val dmg = 26 + weaponLevel * 12 + (if (meleeCombo == 2) 18 else 0)
        callbacks?.onSfx(SimSfx.SLASH)

        val fx = sin(playerYaw.toDouble())
        val fz = cos(playerYaw.toDouble())
        val sx = playerX + fx * 3.0
        val sz = playerZ + fz * 3.0
        spawnBurst(sx, playerY + 1.1, sz, 1.0f, 0.72f, 0.20f, 10, 7f)

        var hitSomething = false
        for (e in enemies) {
            val dx = e.x - sx; val dz = e.z - sz
            if (dx * dx + dz * dz < 22.0 && abs(e.y - playerY) < 4.5) {
                damageEnemy(e, dmg, fx * 9.0, fz * 9.0)
                hitSomething = true
            }
        }
        for (b in bosses) {
            val dx = b.x - sx; val dz = b.z - sz
            if (dx * dx + dz * dz < 140.0 && abs(b.y - playerY) < 16.0) {
                damageBoss(b, dmg)
                hitSomething = true
            }
        }
        if (hitSomething) shakeAmount = max(shakeAmount, 0.22f)
    }

    private fun fireRangedPulse() {
        fireCooldown = if (activeMode == VehicleMode.PLANE) 0.16f else 0.26f
        val dmg = 18 + weaponLevel * 9
        callbacks?.onSfx(SimSfx.PULSE)

        val yaw = if (activeMode == VehicleMode.FOOT) camYaw else playerYaw
        val pitch = if (activeMode == VehicleMode.FOOT) -camPitch * 0.65f else playerPitch
        val cp = cos(pitch.toDouble())
        val dx = sin(yaw.toDouble()) * cp
        val dy = sin(-pitch.toDouble())
        val dz = cos(yaw.toDouble()) * cp
        val speed = if (activeMode == VehicleMode.PLANE) 140.0 else 72.0

        projectiles.add(
            ProjectileEntity(
                x = playerX + dx * 2.4,
                y = playerY + (if (activeMode == VehicleMode.FOOT) 1.4 else 1.8) + dy * 1.5,
                z = playerZ + dz * 2.4,
                vx = dx * speed,
                vy = dy * speed,
                vz = dz * speed,
                damage = dmg,
                yaw = yaw,
                pitch = pitch
            )
        )
        if (projectiles.size > 40) projectiles.removeAt(0)
    }

    private fun updateProjectiles(dt: Float) {
        val it = projectiles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
            p.lifeSec -= dt
            var remove = p.lifeSec <= 0f || p.y < WorldNoise.heightAt(p.x, p.z)
            if (!remove) {
                for (e in enemies) {
                    val dx = e.x - p.x; val dy = (e.y + 0.8) - p.y; val dz = e.z - p.z
                    if (dx * dx + dy * dy + dz * dz < 6.5) {
                        damageEnemy(e, p.damage, p.vx * 0.08, p.vz * 0.08)
                        remove = true
                        break
                    }
                }
            }
            if (!remove) {
                for (b in bosses) {
                    val dx = b.x - p.x; val dy = (b.y + 8.0) - p.y; val dz = b.z - p.z
                    if (dx * dx + dy * dy + dz * dz < 88.0) {
                        damageBoss(b, p.damage)
                        remove = true
                        break
                    }
                }
            }
            if (remove) {
                spawnBurst(p.x, p.y, p.z, 0.25f, 0.95f, 0.88f, 6, 4.5f)
                it.remove()
            }
        }
    }

    private fun damageEnemy(e: SwarmEnemy, dmg: Int, kx: Double, kz: Double) {
        e.hp -= dmg
        e.hitFlash = 1.0f
        e.vx += kx
        e.vz += kz
        damagePops.add(DamagePop(e.x, e.y + 2.0, e.z, "-$dmg", 0xFFFFBF69.toInt()))
        spawnBurst(e.x, e.y + 0.9, e.z, 1.0f, 0.35f, 0.45f, 8, 5.5f)
        callbacks?.onSfx(SimSfx.HIT)
        if (e.hp <= 0) {
            enemies.remove(e)
            val xp = if (e.isDrone) 35L else 50L
            val scrap = if (e.isDrone) 6L else 4L
            val crystal = if (Random.nextFloat() < 0.35f) 2L else 0L
            spawnBurst(e.x, e.y + 1.0, e.z, 0.98f, 0.28f, 0.44f, 18, 8.5f)
            callbacks?.onEnemyDefeated(xp, scrap, crystal)
        }
    }

    private fun damageBoss(b: BossEntity, dmg: Int) {
        b.hp = (b.hp - dmg).coerceAtLeast(0)
        b.hitFlash = 1.0f
        damagePops.add(DamagePop(b.x, b.y + 15.0, b.z, "-$dmg", 0xFFEF476F.toInt()))
        spawnBurst(b.x, b.y + 9.0, b.z, 1.0f, 0.42f, 0.22f, 10, 7.5f)
        if (b.hp <= 0) {
            spawnBurst(b.x, b.y + 8.0, b.z, 1.0f, 0.85f, 0.20f, 40, 14f)
            callbacks?.onEvent(GameEvent("${b.name} defeated! +500 XP & +25 Crystal", isAlert = false))
            callbacks?.onSfx(SimSfx.UPGRADE)
            pendingBossSync[b.bossId] = b to true
            b.hp = b.maxHp // respawns for continued multiplayer raids
        } else {
            pendingBossSync[b.bossId] = b to false
        }
    }

    private fun updateEnemies(dt: Float) {
        val it = enemies.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.hitFlash > 0f) e.hitFlash = (e.hitFlash - dt * 5f).coerceAtLeast(0f)
            if (e.attackCooldown > 0f) e.attackCooldown -= dt
            e.bobPhase += dt * 4f

            val dx = playerX - e.x
            val dz = playerZ - e.z
            val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01)
            if (dist > 450.0) continue

            val dirX = dx / dist
            val dirZ = dz / dist
            val speed = if (e.isDrone) 12.0 else 8.2
            if (dist < 140.0) {
                e.vx += (dirX * speed - e.vx) * (dt * 3f).coerceAtMost(1f)
                e.vz += (dirZ * speed - e.vz) * (dt * 3f).coerceAtMost(1f)
                e.yaw = atan2(dirX, dirZ).toFloat()
            } else {
                e.vx *= 0.92; e.vz *= 0.92
            }

            e.x += e.vx * dt
            e.z += e.vz * dt
            val ground = max(WorldNoise.heightAt(e.x, e.z), WorldConstants.SEA_LEVEL + 0.3)
            e.y = if (e.isDrone) ground + 5.5 + sin(e.bobPhase) * 1.4 else ground

            if (dist < 3.4 && abs(playerY - e.y) < 3.2 && e.attackCooldown <= 0f && invulnTimer <= 0f) {
                e.attackCooldown = 1.35f
                val dmg = if (activeMode == VehicleMode.FOOT) 10 else 4
                playerHp = (playerHp - dmg).coerceAtLeast(0)
                hitFlash = 0.8f
                shakeAmount = max(shakeAmount, 0.25f)
                damagePops.add(DamagePop(playerX, playerY + 2.4, playerZ, "-$dmg", 0xFFEF476F.toInt()))
                if (playerHp <= 0) {
                    teleportTo(0.0, 22.0, "Ridgeview Outpost (Respawned)")
                    healFull()
                }
            }
        }
    }

    private fun updateBosses(dt: Float) {
        for (b in bosses) {
            if (b.hitFlash > 0f) b.hitFlash = (b.hitFlash - dt * 4f).coerceAtLeast(0f)
            val dx = playerX - b.x
            val dz = playerZ - b.z
            val dist = sqrt(dx * dx + dz * dz)
            if (dist > 320.0) continue
            b.yaw = atan2(dx, dz).toFloat()
            b.y = WorldNoise.heightAt(b.x, b.z)

            b.attackCooldown -= dt
            if (dist < 58.0 && b.attackCooldown <= 0f) {
                b.attackCooldown = 4.2f
                b.slamTelegraph = 1.0f
                spawnBurst(b.x, b.y + 1.5, b.z, 1.0f, 0.35f, 0.16f, 24, 14f)
                if (dist < 24.0 && invulnTimer <= 0f && abs(playerY - b.y) < 12.0) {
                    val dmg = if (activeMode == VehicleMode.FOOT) 18 else 8
                    playerHp = (playerHp - dmg).coerceAtLeast(0)
                    hitFlash = 1.0f
                    shakeAmount = 0.45f
                    damagePops.add(DamagePop(playerX, playerY + 2.8, playerZ, "-$dmg", 0xFFEF476F.toInt()))
                }
            }
            if (b.slamTelegraph > 0f) b.slamTelegraph = (b.slamTelegraph - dt * 1.4f).coerceAtLeast(0f)
        }
    }

    private fun findNearestInteractable(): NearbyInteractPrompt? {
        if (activeMode != VehicleMode.FOOT) {
            return NearbyInteractPrompt(
                id = "exit_vehicle",
                label = activeMode.label,
                actionLabel = if (activeMode == VehicleMode.PLANE) "Exit / Land" else "Exit",
                kind = InteractKind.VEHICLE_SUV
            )
        }

        var best: NearbyInteractPrompt? = null
        var bestDist2 = 8.5 * 8.5

        // Vehicles & aircraft first
        for (v in vehicles) {
            val dx = v.x - playerX; val dz = v.z - playerZ
            val d2 = dx * dx + dz * dz
            if (d2 < bestDist2) {
                bestDist2 = d2
                best = when (v.mode) {
                    VehicleMode.SUV -> NearbyInteractPrompt(v.id, "Rally SUV", "Drive", InteractKind.VEHICLE_SUV)
                    VehicleMode.COUPE -> NearbyInteractPrompt(v.id, "Apex Coupe", "Drive", InteractKind.VEHICLE_COUPE)
                    VehicleMode.PLANE -> NearbyInteractPrompt(v.id, "Bush Plane", "Fly", InteractKind.AIRCRAFT_PLANE)
                    else -> null
                }
            }
        }

        // Campfires
        for ((idx, pos) in campfirePositions.withIndex()) {
            val dx = pos.first - playerX; val dz = pos.second - playerZ
            val d2 = dx * dx + dz * dz
            if (d2 < 7.0 * 7.0 && d2 < bestDist2) {
                bestDist2 = d2
                best = NearbyInteractPrompt("camp_$idx", "Campfire", "Craft & Rest", InteractKind.CAMPFIRE)
            }
        }

        // Waystones
        for (ws in WorldConstants.WAYSTONES) {
            val dx = ws.x - playerX; val dz = ws.z - playerZ
            val d2 = dx * dx + dz * dz
            if (d2 < 8.5 * 8.5 && d2 < bestDist2) {
                bestDist2 = d2
                best = NearbyInteractPrompt(ws.id, ws.name, "Warp Map", InteractKind.WAYSTONE)
            }
        }

        // Nearby harvestable props
        val props = terrain.nearbyProps(playerX, playerZ, 7.5)
        for (p in props) {
            val dx = p.x - playerX; val dz = p.z - playerZ
            val d2 = dx * dx + dz * dz
            if (d2 < bestDist2) {
                bestDist2 = d2
                val (lbl, act) = when (p.kind) {
                    InteractKind.TREE -> "Timber" to "Harvest"
                    InteractKind.ROCK -> "Ore Vein" to "Mine"
                    InteractKind.CRYSTAL -> "Energy Crystal" to "Collect"
                    InteractKind.CRATE -> "Supply Crate" to "Open"
                    else -> "Node" to "Gather"
                }
                best = NearbyInteractPrompt(p.id, lbl, act, p.kind)
            }
        }

        return best
    }

    private fun executeInteract(prompt: NearbyInteractPrompt) {
        when (prompt.kind) {
            InteractKind.VEHICLE_SUV, InteractKind.VEHICLE_COUPE, InteractKind.AIRCRAFT_PLANE -> {
                val v = vehicles.firstOrNull { it.id == prompt.id } ?: return
                activeVehicle = v
                activeMode = v.mode
                camYaw = v.yaw
                playerX = v.x; playerY = v.y; playerZ = v.z
                callbacks?.onSfx(SimSfx.ENTER_VEHICLE)
                callbacks?.onEvent(GameEvent("Entered ${v.mode.label}"))
            }
            InteractKind.CAMPFIRE -> {
                healFull()
                callbacks?.onOpenCampfire()
            }
            InteractKind.WAYSTONE -> {
                callbacks?.onOpenWaystoneMap()
            }
            InteractKind.TREE, InteractKind.ROCK, InteractKind.CRYSTAL, InteractKind.CRATE -> {
                val prop = terrain.nearbyProps(playerX, playerZ, 8.5).firstOrNull { it.id == prompt.id } ?: return
                prop.harvested = true
                prop.respawnAtSec = worldTimeSec + 45.0
                callbacks?.onSfx(SimSfx.HARVEST)
                when (prop.kind) {
                    InteractKind.TREE -> {
                        spawnBurst(prop.x, prop.y + 2.0, prop.z, 0.45f, 0.72f, 0.28f, 12, 5.5f)
                        damagePops.add(DamagePop(prop.x, prop.y + 3.0, prop.z, "+6 Wood", 0xFF8AC926.toInt()))
                        callbacks?.onHarvest(6, 0, 0, 0, 0, 12)
                    }
                    InteractKind.ROCK -> {
                        spawnBurst(prop.x, prop.y + 1.2, prop.z, 0.72f, 0.75f, 0.78f, 12, 5.5f)
                        damagePops.add(DamagePop(prop.x, prop.y + 2.4, prop.z, "+5 Stone +2 Scrap", 0xFFD0D8E0.toInt()))
                        callbacks?.onHarvest(0, 5, 0, 2, 0, 15)
                    }
                    InteractKind.CRYSTAL -> {
                        spawnBurst(prop.x, prop.y + 2.0, prop.z, 0.18f, 0.95f, 0.88f, 14, 6.5f)
                        damagePops.add(DamagePop(prop.x, prop.y + 3.0, prop.z, "+3 Crystal", 0xFF6EF0E2.toInt()))
                        callbacks?.onHarvest(0, 0, 3, 0, 0, 25)
                    }
                    InteractKind.CRATE -> {
                        spawnBurst(prop.x, prop.y + 1.4, prop.z, 1.0f, 0.72f, 0.16f, 16, 6.5f)
                        damagePops.add(DamagePop(prop.x, prop.y + 2.6, prop.z, "+25 Fuel +6 Scrap", 0xFFFFBF69.toInt()))
                        refillFuel(25)
                        callbacks?.onHarvest(0, 0, 1, 6, 25, 30)
                    }
                    else -> {}
                }
            }
        }
    }

    private fun exitActiveVehicle() {
        val v = activeVehicle ?: return
        val rx = -cos(v.yaw.toDouble())
        val rz = sin(v.yaw.toDouble())
        playerX = v.x - rx * 3.2
        playerZ = v.z - rz * 3.2
        val ground = max(WorldNoise.heightAt(playerX, playerZ), WorldConstants.SEA_LEVEL)
        if (v.mode == VehicleMode.PLANE && v.y > ground + 6.0) {
            // Mid-air exit auto-deploys wingsuit!
            activeMode = VehicleMode.GLIDER
            playerY = v.y + 1.5
            playerVx = v.vx * 0.7
            playerVz = v.vz * 0.7
            playerVy = 2.0
            activeVehicle = null
            callbacks?.onEvent(GameEvent("Wingsuit deployed!"))
        } else {
            playerY = ground
            playerVx = 0.0; playerVy = 0.0; playerVz = 0.0
            activeMode = VehicleMode.FOOT
            activeVehicle = null
        }
        callbacks?.onSfx(SimSfx.ENTER_VEHICLE)
    }

    private fun recenterOriginIfNeeded(force: Boolean) {
        val dx = abs(playerX - originX)
        val dz = abs(playerZ - originZ)
        if (force || dx > 256.0 || dz > 256.0) {
            originX = playerX
            originZ = playerZ
        }
    }

    private fun updateCamera(dt: Float) {
        val targetDist = when (activeMode) {
            VehicleMode.FOOT -> 9.2f
            VehicleMode.SUV -> 11.2f
            VehicleMode.COUPE -> 10.2f
            VehicleMode.PLANE -> 17.5f
            VehicleMode.GLIDER -> 11.5f
        }
        camDistance = lerp(camDistance, targetDist, (dt * 4.5f).coerceAtMost(1f))

        val speed = sqrt(playerVx * playerVx + playerVz * playerVz).toFloat()
        val targetFov = when (activeMode) {
            VehicleMode.COUPE, VehicleMode.SUV -> (62f + (speed / 65f) * 16f).coerceIn(62f, 80f)
            VehicleMode.PLANE -> (64f + (speed / 95f) * 16f).coerceIn(64f, 82f)
            VehicleMode.GLIDER -> 68f
            VehicleMode.FOOT -> if (actionState == PlayerActionState.BOOST) 66f else 60f
        }
        camFov = lerp(camFov, targetFov, (dt * 4f).coerceAtMost(1f))

        val cp = cos(camPitch.toDouble())
        val sp = sin(camPitch.toDouble())
        val backX = -sin(camYaw.toDouble()) * cp * camDistance
        val backZ = -cos(camYaw.toDouble()) * cp * camDistance
        val backY = sp * camDistance + when (activeMode) {
            VehicleMode.PLANE -> 5.0
            VehicleMode.SUV -> 3.6
            VehicleMode.COUPE -> 2.8
            else -> 2.6
        }

        val desiredX = playerX + backX
        val desiredZ = playerZ + backZ
        val groundAtCam = WorldNoise.heightAt(desiredX, desiredZ)
        val desiredY = max(playerY + backY, groundAtCam + 1.8)

        val smooth = (dt * 9.5f).coerceAtMost(1f)
        camPosX += (desiredX - camPosX) * smooth
        camPosY += (desiredY - camPosY) * smooth
        camPosZ += (desiredZ - camPosZ) * smooth

        val shakeX = if (shakeAmount > 0.01f) (Random.nextDouble() - 0.5) * shakeAmount * 1.1 else 0.0
        val shakeY = if (shakeAmount > 0.01f) (Random.nextDouble() - 0.5) * shakeAmount * 1.1 else 0.0
        camPosX += shakeX
        camPosY += shakeY

        camLookX = playerX
        camLookY = playerY + (if (activeMode == VehicleMode.PLANE) 2.4 else 1.8)
        camLookZ = playerZ
    }

    private fun spawnCampfireEmbers(dt: Float) {
        if (Random.nextFloat() > dt * 8f) return
        val camp = campfirePositions.firstOrNull {
            val dx = it.first - camPosX; val dz = it.second - camPosZ
            dx * dx + dz * dz < 80.0 * 80.0
        } ?: return
        val cy = WorldNoise.heightAt(camp.first, camp.second)
        spawnParticle(
            camp.first + (Random.nextDouble() - 0.5) * 0.8,
            cy + 0.9,
            camp.second + (Random.nextDouble() - 0.5) * 0.8,
            (Random.nextDouble() - 0.5) * 0.5, Random.nextDouble(2.0, 4.2), (Random.nextDouble() - 0.5) * 0.5,
            1.0f, Random.nextFloat() * 0.4f + 0.5f, 0.14f, 0.9f, 2.2f, 0.8f
        )
    }

    private fun spawnWeatherParticles(dt: Float) {
        if (currentWeather == WeatherType.CLEAR) return
        weatherSpawnAccum += dt
        val interval = if (currentWeather == WeatherType.RAIN) 0.018f else 0.03f
        while (weatherSpawnAccum >= interval && particles.size < 220) {
            weatherSpawnAccum -= interval
            val px = playerX + (Random.nextDouble() - 0.5) * 58.0
            val pz = playerZ + (Random.nextDouble() - 0.5) * 58.0
            val py = playerY + Random.nextDouble(12.0, 26.0)
            when (currentWeather) {
                WeatherType.RAIN -> spawnParticle(px, py, pz, 1.5, -28.0, 0.5, 0.72f, 0.86f, 1.0f, 0.55f, 1.4f, 0.8f)
                WeatherType.SNOW -> spawnParticle(px, py, pz, (Random.nextDouble() - 0.5) * 2.5, -4.5, (Random.nextDouble() - 0.5) * 2.5, 0.96f, 0.98f, 1.0f, 0.85f, 2.4f, 2.5f)
                WeatherType.SANDSTORM -> spawnParticle(px, playerY + Random.nextDouble(1.0, 12.0), pz, 16.0, -0.5, 4.0, 0.86f, 0.62f, 0.34f, 0.48f, 5.2f, 1.2f)
                else -> {}
            }
        }
    }

    private fun spawnParticle(
        x: Double, y: Double, z: Double,
        vx: Double, vy: Double, vz: Double,
        r: Float, g: Float, b: Float, a: Float,
        size: Float, life: Float, gravity: Float = 0f
    ) {
        if (particles.size >= 240) particles.removeAt(0)
        particles.add(ParticleEntity(x, y, z, vx, vy, vz, r, g, b, a, size, life, life, gravity))
    }

    private fun spawnBurst(x: Double, y: Double, z: Double, r: Float, g: Float, b: Float, count: Int, speed: Float) {
        for (i in 0 until count) {
            val a = Random.nextDouble(0.0, PI * 2.0)
            val el = Random.nextDouble(-0.2, 1.0)
            val sp = Random.nextDouble(speed * 0.35, speed.toDouble())
            spawnParticle(
                x, y, z,
                cos(a) * sp, el * sp, sin(a) * sp,
                r, g, b, 0.95f,
                Random.nextFloat() * 2.4f + 1.8f,
                Random.nextFloat() * 0.45f + 0.3f,
                gravity = 12f
            )
        }
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            if (p.life <= 0f) { it.remove(); continue }
            p.vy -= p.gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
        }
    }

    private fun updateDamagePops(dt: Float) {
        val it = damagePops.iterator()
        while (it.hasNext()) {
            val pop = it.next()
            pop.life -= dt
            pop.y += dt * 2.2
            if (pop.life <= 0f) it.remove()
        }
    }

    private fun buildHudSnapshot(prompt: NearbyInteractPrompt?) {
        val speedMs = sqrt(playerVx * playerVx + playerVz * playerVz)
        val ground = max(WorldNoise.heightAt(playerX, playerZ), WorldConstants.SEA_LEVEL)
        val altM = (playerY - ground).coerceAtLeast(0.0).toInt()
        val throttlePct = activeVehicle?.let { (it.throttle * 100f).toInt() } ?: 0

        // Nearest boss within 240m shows Boss HP Bar
        val nearBoss = bosses.minByOrNull { (it.x - playerX) * (it.x - playerX) + (it.z - playerZ) * (it.z - playerZ) }
            ?.takeIf {
                val dx = it.x - playerX; val dz = it.z - playerZ
                dx * dx + dz * dz < 240.0 * 240.0
            }

        // Radar dots rotated into player camera heading
        val radarRange = 220.0
        val dots = mutableListOf<RadarDot>()
        val cosH = cos(camYaw.toDouble())
        val sinH = sin(camYaw.toDouble())
        fun addDot(wx: Double, wz: Double, kind: RadarDotKind) {
            val dx = wx - playerX
            val dz = wz - playerZ
            val d = sqrt(dx * dx + dz * dz)
            if (d > radarRange) return
            // Rotate relative to heading (+Z = up on radar)
            val rx = (-dx * cosH + dz * sinH) / radarRange
            val rz = (dx * sinH + dz * cosH) / radarRange
            dots.add(RadarDot(rx.toFloat().coerceIn(-0.95f, 0.95f), rz.toFloat().coerceIn(-0.95f, 0.95f), kind))
        }
        vehicles.forEach { if (it !== activeVehicle) addDot(it.x, it.z, RadarDotKind.VEHICLE) }
        enemies.forEach { addDot(it.x, it.z, RadarDotKind.ENEMY) }
        bosses.forEach { addDot(it.x, it.z, RadarDotKind.BOSS) }
        WorldConstants.WAYSTONES.forEach { addDot(it.x, it.z, RadarDotKind.WAYSTONE) }
        remotePlayers.forEach { addDot(it.x, it.z, RadarDotKind.PEER) }
        worldBeacons.forEach { addDot(it.x, it.z, RadarDotKind.BEACON) }

        latestHud = HudSnapshot(
            mode = activeMode,
            biome = currentBiome,
            weather = currentWeather,
            timeOfDay = timeOfDay,
            worldX = playerX,
            worldY = playerY,
            worldZ = playerZ,
            yawDeg = (((-Math.toDegrees(camYaw.toDouble())) % 360.0 + 360.0) % 360.0).toFloat(),
            speedKmh = (speedMs * 3.6).toInt(),
            altitudeM = altM,
            throttlePct = throttlePct,
            hp = playerHp,
            maxHp = playerMaxHp,
            stamina = playerStamina,
            nitro = playerNitro,
            fuel = playerFuel,
            activeSwarmCount = enemies.size,
            pitchDeg = Math.toDegrees(playerPitch.toDouble()).toFloat(),
            rollDeg = Math.toDegrees(playerRoll.toDouble()).toFloat(),
            nearStall = nearStall,
            grounded = playerGrounded,
            driftActive = driftActive,
            interactPrompt = prompt,
            nearbyBossName = nearBoss?.name,
            nearbyBossHp = nearBoss?.hp ?: 0,
            nearbyBossMaxHp = nearBoss?.maxHp ?: 0,
            sectorKey = WorldConstants.sectorKeyFor(playerX, playerZ),
            labels = projectedLabels,
            radarDots = dots
        )
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun lerpAngle(a: Float, b: Float, t: Float): Float {
        var diff = ((b - a + PI.toFloat()) % (2f * PI.toFloat())) - PI.toFloat()
        if (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
        return a + diff * t
    }
}
