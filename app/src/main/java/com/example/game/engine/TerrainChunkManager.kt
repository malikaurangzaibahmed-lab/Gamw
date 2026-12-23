package com.example.game.engine

import com.example.data.model.BiomeType
import com.example.data.model.InteractKind
import com.example.data.model.WorldConstants
import com.example.game.world.WorldNoise
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

class WorldProp(
    val id: String,
    val kind: InteractKind,
    val x: Double,
    val y: Double,
    val z: Double,
    val scale: Float,
    val rotY: Float,
    var harvested: Boolean = false,
    var respawnAtSec: Double = 0.0
)

class TerrainChunk(
    val cx: Int,
    val cz: Int,
    val originX: Double,
    val originZ: Double,
    val mesh: GlMesh,
    val props: List<WorldProp>
)

/**
 * Streams floating-origin procedural 3D terrain chunks and deterministic props around the player.
 * Uses double precision world origin subtraction before creating GL float vertices so coordinates
 * anywhere across the 2000km x 3000km continent stay razor-sharp with zero jitter.
 */
class TerrainChunkManager {
    companion object {
        const val CHUNK_SIZE_M = 128.0
        const val CHUNK_GRID = 16 // 8m vertex spacing -> crisp terrain silhouettes, low vertex budget
        const val DETAIL_RADIUS = 3 // 7x7 active chunks around player (~900m x 900m)
        const val MAX_CHUNKS_BUILT_PER_FRAME = 3
    }

    private val chunks = LinkedHashMap<Long, TerrainChunk>()
    private var lastOriginX = 0.0
    private var lastOriginZ = 0.0

    var outerRingMesh: GlMesh? = null
        private set
    private var outerCenterCx = Int.MIN_VALUE
    private var outerCenterCz = Int.MIN_VALUE

    private fun key(cx: Int, cz: Int): Long = (cx.toLong() shl 32) or (cz.toLong() and 0xFFFFFFFFL)

    fun update(playerX: Double, playerZ: Double, originX: Double, originZ: Double) {
        val originShifted = abs(originX - lastOriginX) > 0.01 || abs(originZ - lastOriginZ) > 0.01
        if (originShifted) {
            chunks.clear()
            outerCenterCx = Int.MIN_VALUE
            lastOriginX = originX
            lastOriginZ = originZ
        }

        val pcx = floor(playerX / CHUNK_SIZE_M).toInt()
        val pcz = floor(playerZ / CHUNK_SIZE_M).toInt()

        // Evict far chunks
        val it = chunks.entries.iterator()
        while (it.hasNext()) {
            val c = it.next().value
            if (abs(c.cx - pcx) > DETAIL_RADIUS + 1 || abs(c.cz - pcz) > DETAIL_RADIUS + 1) {
                it.remove()
            }
        }

        // Build missing chunks nearest-first, capped per frame to preserve 60fps
        val missing = mutableListOf<Pair<Int, Int>>()
        for (dz in -DETAIL_RADIUS..DETAIL_RADIUS) {
            for (dx in -DETAIL_RADIUS..DETAIL_RADIUS) {
                val cx = pcx + dx
                val cz = pcz + dz
                if (!chunks.containsKey(key(cx, cz))) {
                    missing.add(cx to cz)
                }
            }
        }
        missing.sortBy { (cx, cz) ->
            val dx = cx - pcx
            val dz = cz - pcz
            dx * dx + dz * dz
        }

        val limit = if (chunks.isEmpty()) 9 else MAX_CHUNKS_BUILT_PER_FRAME
        for (i in 0 until minOf(limit, missing.size)) {
            val (cx, cz) = missing[i]
            chunks[key(cx, cz)] = buildDetailChunk(cx, cz, originX, originZ)
        }

        // Broad low-res mountain horizon skirt (covers ~6.4km diameter!)
        val ocx = floor(playerX / 512.0).toInt()
        val ocz = floor(playerZ / 512.0).toInt()
        if (outerRingMesh == null || abs(ocx - outerCenterCx) >= 1 || abs(ocz - outerCenterCz) >= 1) {
            outerCenterCx = ocx
            outerCenterCz = ocz
            outerRingMesh = buildHorizonRing(ocx * 512.0, ocz * 512.0, originX, originZ)
        }
    }

    fun activeChunks(): Collection<TerrainChunk> = chunks.values

    fun nearbyProps(x: Double, z: Double, radiusM: Double): List<WorldProp> {
        val pcx = floor(x / CHUNK_SIZE_M).toInt()
        val pcz = floor(z / CHUNK_SIZE_M).toInt()
        val out = mutableListOf<WorldProp>()
        val r2 = radiusM * radiusM
        for (dz in -1..1) {
            for (dx in -1..1) {
                val c = chunks[key(pcx + dx, pcz + dz)] ?: continue
                for (p in c.props) {
                    if (p.harvested) continue
                    val pdx = p.x - x
                    val pdz = p.z - z
                    if (pdx * pdx + pdz * pdz <= r2) out.add(p)
                }
            }
        }
        return out
    }

    fun updateRespawns(timeSec: Double) {
        for (c in chunks.values) {
            for (p in c.props) {
                if (p.harvested && timeSec >= p.respawnAtSec) {
                    p.harvested = false
                }
            }
        }
    }

    private fun buildDetailChunk(cx: Int, cz: Int, originX: Double, originZ: Double): TerrainChunk {
        val baseWx = cx * CHUNK_SIZE_M
        val baseWz = cz * CHUNK_SIZE_M
        val step = CHUNK_SIZE_M / CHUNK_GRID
        val cols = CHUNK_GRID + 1

        val hs = Array(cols) { DoubleArray(cols) }
        val ns = Array(cols) { Array(cols) { FloatArray(3) } }
        val cs = Array(cols) { Array(cols) { FloatArray(3) } }

        for (iz in 0 until cols) {
            val wz = baseWz + iz * step
            for (ix in 0 until cols) {
                val wx = baseWx + ix * step
                val h = WorldNoise.heightAt(wx, wz)
                val n = WorldNoise.normalAt(wx, wz, step * 0.65)
                val c = WorldNoise.colorAt(wx, wz, h, n[1])
                hs[iz][ix] = h
                ns[iz][ix] = n
                cs[iz][ix] = c
            }
        }

        val mb = MeshBuilder()
        for (iz in 0 until CHUNK_GRID) {
            for (ix in 0 until CHUNK_GRID) {
                val x0 = (baseWx + ix * step - originX).toFloat()
                val z0 = (baseWz + iz * step - originZ).toFloat()
                val x1 = x0 + step.toFloat()
                val z1 = z0 + step.toFloat()

                val y00 = hs[iz][ix].toFloat()
                val y10 = hs[iz][ix + 1].toFloat()
                val y01 = hs[iz + 1][ix].toFloat()
                val y11 = hs[iz + 1][ix + 1].toFloat()

                val n00 = ns[iz][ix]; val n10 = ns[iz][ix + 1]; val n01 = ns[iz + 1][ix]; val n11 = ns[iz + 1][ix + 1]
                val c00 = cs[iz][ix]; val c10 = cs[iz][ix + 1]; val c01 = cs[iz + 1][ix]; val c11 = cs[iz + 1][ix + 1]

                // Tri 1 (CCW facing +Y)
                mb.vert(x0, y00, z0, n00[0], n00[1], n00[2], c00[0], c00[1], c00[2])
                mb.vert(x0, y01, z1, n01[0], n01[1], n01[2], c01[0], c01[1], c01[2])
                mb.vert(x1, y10, z0, n10[0], n10[1], n10[2], c10[0], c10[1], c10[2])

                // Tri 2
                mb.vert(x1, y10, z0, n10[0], n10[1], n10[2], c10[0], c10[1], c10[2])
                mb.vert(x0, y01, z1, n01[0], n01[1], n01[2], c01[0], c01[1], c01[2])
                mb.vert(x1, y11, z1, n11[0], n11[1], n11[2], c11[0], c11[1], c11[2])
            }
        }

        // Deterministic prop scatter for trees, cacti, boulders, crystals, and supply crates
        val props = mutableListOf<WorldProp>()
        val cellCount = 4
        val cellStep = CHUNK_SIZE_M / cellCount
        for (czSub in 0 until cellCount) {
            for (cxSub in 0 until cellCount) {
                val gx = (cx * cellCount + cxSub).toLong()
                val gz = (cz * cellCount + czSub).toLong()
                val chance = WorldNoise.propSpawnChance(gx, gz)
                if (chance < 0.42) continue

                val ox = (WorldNoise.propSpawnChance(gx + 19L, gz - 3L) - 0.5) * cellStep * 0.7
                val oz = (WorldNoise.propSpawnChance(gx - 11L, gz + 29L) - 0.5) * cellStep * 0.7
                val wx = baseWx + (cxSub + 0.5) * cellStep + ox
                val wz = baseWz + (czSub + 0.5) * cellStep + oz

                // Keep runway, outpost pad, roads, and waystone clear
                if (abs(wx) < 34.0 && wz > -165.0 && wz < 135.0) continue
                if (WorldNoise.isOutpostPad(wx, wz)) continue
                if (WorldNoise.roadDistanceFactor(wx, wz) < 11.5) continue
                if (WorldConstants.WAYSTONES.any { sqrt((wx - it.x) * (wx - it.x) + (wz - it.z) * (wz - it.z)) < 20.0 }) continue

                val h = WorldNoise.heightAt(wx, wz)
                if (h < WorldConstants.SEA_LEVEL + 1.8) continue
                val n = WorldNoise.normalAt(wx, wz, 2.0)
                if (n[1] < 0.78f) continue

                val biome = WorldNoise.biomeAt(wx, wz)
                val roll = WorldNoise.propSpawnChance(gx + 101L, gz + 53L)
                val kind = when {
                    roll > 0.94 -> InteractKind.CRATE
                    roll > 0.85 -> InteractKind.CRYSTAL
                    roll > 0.70 -> InteractKind.ROCK
                    biome == BiomeType.CANYON -> InteractKind.TREE // rendered as cactus in canyon
                    biome == BiomeType.CALDERA -> if (roll > 0.40) InteractKind.ROCK else InteractKind.CRYSTAL
                    else -> InteractKind.TREE
                }
                val scale = (0.85 + WorldNoise.propSpawnChance(gx - 7L, gz + 17L) * 0.55).toFloat()
                val rotY = (WorldNoise.propSpawnChance(gx + 3L, gz - 23L) * 360.0).toFloat()
                props.add(
                    WorldProp(
                        id = "p_${gx}_${gz}",
                        kind = kind,
                        x = wx,
                        y = h - 0.15,
                        z = wz,
                        scale = scale,
                        rotY = rotY
                    )
                )
            }
        }

        return TerrainChunk(cx, cz, originX, originZ, mb.build(), props)
    }

    private fun buildHorizonRing(centerX: Double, centerZ: Double, originX: Double, originZ: Double): GlMesh {
        val grid = 18
        val span = 4800.0
        val step = span / grid
        val startX = centerX - span * 0.5
        val startZ = centerZ - span * 0.5
        val cols = grid + 1

        val hs = Array(cols) { DoubleArray(cols) }
        val ns = Array(cols) { Array(cols) { FloatArray(3) } }
        val cs = Array(cols) { Array(cols) { FloatArray(3) } }
        for (iz in 0 until cols) {
            val wz = startZ + iz * step
            for (ix in 0 until cols) {
                val wx = startX + ix * step
                val h = WorldNoise.heightAt(wx, wz) - 2.2 // slightly drop so detail chunks sit cleanly above
                val n = WorldNoise.normalAt(wx, wz, 35.0)
                val c = WorldNoise.colorAt(wx, wz, h + 2.2, n[1])
                hs[iz][ix] = h
                ns[iz][ix] = n
                cs[iz][ix] = c
            }
        }

        val mb = MeshBuilder()
        for (iz in 0 until grid) {
            for (ix in 0 until grid) {
                val wxMid = startX + (ix + 0.5) * step
                val wzMid = startZ + (iz + 0.5) * step
                // Skip exact center hole covered by high-detail chunks
                if (abs(wxMid - originX) < 340.0 && abs(wzMid - originZ) < 340.0) continue

                val x0 = (startX + ix * step - originX).toFloat()
                val z0 = (startZ + iz * step - originZ).toFloat()
                val x1 = x0 + step.toFloat()
                val z1 = z0 + step.toFloat()

                val y00 = hs[iz][ix].toFloat()
                val y10 = hs[iz][ix + 1].toFloat()
                val y01 = hs[iz + 1][ix].toFloat()
                val y11 = hs[iz + 1][ix + 1].toFloat()

                val n00 = ns[iz][ix]; val n10 = ns[iz][ix + 1]; val n01 = ns[iz + 1][ix]; val n11 = ns[iz + 1][ix + 1]
                val c00 = cs[iz][ix]; val c10 = cs[iz][ix + 1]; val c01 = cs[iz + 1][ix]; val c11 = cs[iz + 1][ix + 1]

                mb.vert(x0, y00, z0, n00[0], n00[1], n00[2], c00[0], c00[1], c00[2])
                mb.vert(x0, y01, z1, n01[0], n01[1], n01[2], c01[0], c01[1], c01[2])
                mb.vert(x1, y10, z0, n10[0], n10[1], n10[2], c10[0], c10[1], c10[2])

                mb.vert(x1, y10, z0, n10[0], n10[1], n10[2], c10[0], c10[1], c10[2])
                mb.vert(x0, y01, z1, n01[0], n01[1], n01[2], c01[0], c01[1], c01[2])
                mb.vert(x1, y11, z1, n11[0], n11[1], n11[2], c11[0], c11[1], c11[2])
            }
        }
        return mb.build()
    }
}
