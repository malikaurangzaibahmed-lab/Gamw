package com.example.game.world

import com.example.data.model.BiomeType
import com.example.data.model.WeatherType
import com.example.data.model.WorldConstants
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic double-precision procedural continent generator spanning 2000km x 3000km.
 * Every multiplayer client evaluates the exact same terrain height, biome, roads, and landmarks.
 */
object WorldNoise {

    private fun hash2(ix: Long, iz: Long): Double {
        var h = ix * 374761393L + iz * 668265263L + 1442695040888963407L
        h = (h xor (h ushr 13)) * 1274126177L
        h = h xor (h ushr 16)
        return ((h and 0xFFFFFFL).toDouble() / 16777215.0) * 2.0 - 1.0
    }

    private fun hash01(ix: Long, iz: Long): Double = hash2(ix, iz) * 0.5 + 0.5

    private fun fade(t: Double): Double = t * t * t * (t * (t * 6.0 - 15.0) + 10.0)

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    private fun clamp01(v: Double): Double = if (v < 0.0) 0.0 else if (v > 1.0) 1.0 else v

    private fun smoothstep(edge0: Double, edge1: Double, x: Double): Double {
        val t = clamp01((x - edge0) / (edge1 - edge0))
        return t * t * (3.0 - 2.0 * t)
    }

    fun valueNoise(x: Double, z: Double): Double {
        val ix = floor(x).toLong()
        val iz = floor(z).toLong()
        val fx = fade(x - ix.toDouble())
        val fz = fade(z - iz.toDouble())
        val a = hash01(ix, iz)
        val b = hash01(ix + 1L, iz)
        val c = hash01(ix, iz + 1L)
        val d = hash01(ix + 1L, iz + 1L)
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fz)
    }

    fun fbm(x: Double, z: Double, octaves: Int = 4): Double {
        var sum = 0.0
        var amp = 0.5
        var freq = 1.0
        var norm = 0.0
        for (i in 0 until octaves) {
            sum += amp * valueNoise(x * freq, z * freq)
            norm += amp
            freq *= 2.03
            amp *= 0.5
        }
        return sum / norm
    }

    fun ridgeNoise(x: Double, z: Double, octaves: Int = 3): Double {
        var sum = 0.0
        var amp = 0.5
        var freq = 1.0
        var norm = 0.0
        for (i in 0 until octaves) {
            val n = 1.0 - abs(valueNoise(x * freq, z * freq) * 2.0 - 1.0)
            sum += amp * n * n
            norm += amp
            freq *= 2.07
            amp *= 0.5
        }
        return sum / norm
    }

    /**
     * Temperature 0 (freezing north) .. 1 (hot south/caldera).
     */
    fun temperatureAt(x: Double, z: Double): Double {
        val latNorm = clamp01((z + WorldConstants.HALF_HEIGHT_M) / (2.0 * WorldConstants.HALF_HEIGHT_M))
        val macro = fbm(x * 0.000018 + 11.3, z * 0.000018 - 4.7, 3)
        // Slight warm pocket near caldera NW landmark and cool pocket near frost summit
        val distFrost = hypot(x - 22000.0, z + 78000.0)
        val frostBias = -0.55 * exp(-(distFrost * distFrost) / (52000.0 * 52000.0))
        val distCaldera = hypot(x + 88000.0, z + 125000.0)
        val calderaBias = 0.65 * exp(-(distCaldera * distCaldera) / (46000.0 * 46000.0))
        return clamp01(0.22 + latNorm * 0.56 + (macro - 0.5) * 0.35 + frostBias + calderaBias)
    }

    /**
     * Moisture 0 (arid canyon/desert) .. 1 (lush coast/highlands).
     */
    fun moistureAt(x: Double, z: Double): Double {
        val macro = fbm(x * 0.000022 - 7.1, z * 0.000022 + 9.4, 3)
        val distCanyon = hypot(x + 42000.0, z - 18000.0)
        val canyonBias = -0.60 * exp(-(distCanyon * distCanyon) / (56000.0 * 56000.0))
        val distCoast = hypot(x - 2400.0, z - 1800.0)
        val coastBias = 0.45 * exp(-(distCoast * distCoast) / (9000.0 * 9000.0))
        return clamp01(macro + canyonBias + coastBias)
    }

    fun biomeAt(x: Double, z: Double): BiomeType {
        val distOrigin = hypot(x, z)
        if (distOrigin < 480.0) return BiomeType.HIGHLANDS

        val distCoastLandmark = hypot(x - 2400.0, z - 1800.0)
        if (distCoastLandmark < 1500.0) return BiomeType.COAST

        val distCaldera = hypot(x + 88000.0, z + 125000.0)
        if (distCaldera < 28000.0) return BiomeType.CALDERA

        val distFrost = hypot(x - 22000.0, z + 78000.0)
        if (distFrost < 26000.0) return BiomeType.TUNDRA

        val distCanyon = hypot(x + 42000.0, z - 18000.0)
        if (distCanyon < 30000.0) return BiomeType.CANYON

        val h = rawElevation(x, z)
        val temp = temperatureAt(x, z)
        val moist = moistureAt(x, z)

        return when {
            h < WorldConstants.SEA_LEVEL + 4.5 -> BiomeType.COAST
            temp < 0.30 || (h > 92.0 && temp < 0.55) -> BiomeType.TUNDRA
            temp > 0.72 && moist < 0.36 && h > 36.0 -> BiomeType.CALDERA
            moist < 0.40 && temp > 0.42 -> BiomeType.CANYON
            else -> BiomeType.HIGHLANDS
        }
    }

    private fun hypot(dx: Double, dz: Double): Double = sqrt(dx * dx + dz * dz)

    /**
     * Scenic sweeping road network connecting Ridgeview Outpost south toward Azure Cove & valleys.
     * Returns 0.0 on road centerline .. 1.0 outside road.
     */
    fun roadDistanceFactor(x: Double, z: Double): Double {
        // Primary scenic north-south highway curving gracefully
        val curveX = sin(z * 0.0014) * 140.0 + sin(z * 0.00038) * 320.0
        val dMain = abs(x - curveX)
        // Secondary coastal spur leading from (0, 60) toward Azure Cove (2400, 1800)
        val dSpur = if (z > -200.0 && z < 3200.0 && x > -200.0 && x < 3400.0) {
            val targetZ = 60.0 + (x / 2400.0) * 1740.0 + sin(x * 0.0022) * 85.0
            abs(z - targetZ)
        } else 999.0
        return min(dMain, dSpur)
    }

    fun isRunway(x: Double, z: Double): Boolean {
        return abs(x) <= 9.5 && z >= -145.0 && z <= 115.0
    }

    fun isOutpostPad(x: Double, z: Double): Boolean {
        return hypot(x - 10.0, z - 12.0) < 42.0
    }

    private fun rawElevation(x: Double, z: Double): Double {
        val continent = fbm(x * 0.000012 + 3.2, z * 0.000012 + 8.1, 3)
        val hills = fbm(x * 0.0011, z * 0.0011, 4)
        val peaks = ridgeNoise(x * 0.00048 + 5.0, z * 0.00048 - 2.4, 3)
        val detail = fbm(x * 0.0065, z * 0.0065, 2) - 0.5

        var h = (continent - 0.25) * 42.0 + hills * 34.0 + peaks * peaks * 78.0 + detail * 4.2

        // Coastal lagoon & sparkling sea near Azure Cove waypoint (2400, 1800)
        val coastDist = hypot(x - 2400.0, z - 1800.0)
        val seaBasin = smoothstep(2600.0, 420.0, coastDist)
        h = lerp(h, 0.5 + detail * 1.4, seaBasin * 0.88)

        // Small dramatic volcanic crater near Obsidian Caldera landmark
        val calderaDist = hypot(x + 88000.0, z + 125000.0)
        if (calderaDist < 1200.0) {
            val rim = exp(-((calderaDist - 360.0) * (calderaDist - 360.0)) / (180.0 * 180.0)) * 58.0
            val pit = exp(-(calderaDist * calderaDist) / (230.0 * 230.0)) * -14.0
            h += rim + pit
        }

        // Dramatic edge ocean drop-off near continent borders (2000x3000km)
        val edgeX = min(WorldConstants.HALF_WIDTH_M - abs(x), 80_000.0) / 80_000.0
        val edgeZ = min(WorldConstants.HALF_HEIGHT_M - abs(z), 80_000.0) / 80_000.0
        val edgeMask = clamp01(min(edgeX, edgeZ))
        h = lerp(-12.0, h, smoothstep(0.0, 1.0, edgeMask))

        return h
    }

    fun heightAt(x: Double, z: Double): Double {
        var h = rawElevation(x, z)

        // Gentle scenic blend near Ridgeview Outpost (0, 0) for runway & vehicles
        val dOrigin = hypot(x, z)
        if (dOrigin < 340.0) {
            val flat = smoothstep(340.0, 115.0, dOrigin)
            h = lerp(h, 18.0, flat)
            // Keep runway strip dead-flat for crisp takeoffs/landings
            if (abs(x) < 28.0 && z > -185.0 && z < 155.0) {
                val rBlend = smoothstep(28.0, 12.0, abs(x)) *
                    smoothstep(-185.0, -145.0, z) * smoothstep(155.0, 115.0, z)
                h = lerp(h, 18.0, rBlend)
            }
        }

        // Flatten around each Waystone slightly so spires sit cleanly
        for (ws in WorldConstants.WAYSTONES) {
            if (ws.id == "RIDGEVIEW") continue
            val d = hypot(x - ws.x, z - ws.z)
            if (d < 95.0) {
                val target = if (ws.biome == BiomeType.COAST) 7.5 else max(12.0, h)
                h = lerp(h, target, smoothstep(95.0, 26.0, d) * 0.75)
            }
        }

        // Flatten boss arenas slightly so combat & vehicles feel great
        for (entry in WorldConstants.BOSS_DEFS) {
            val (bx, bz) = entry.second
            val d = hypot(x - bx, z - bz)
            if (d < 85.0) {
                val arenaH = if (entry.first.third == BiomeType.COAST) 7.5 else max(16.0, rawElevation(bx, bz))
                h = lerp(h, arenaH, smoothstep(85.0, 32.0, d) * 0.85)
            }
        }

        // Smooth scenic road grade
        val dRoad = roadDistanceFactor(x, z)
        if (dRoad < 12.0 && h > WorldConstants.SEA_LEVEL + 0.5) {
            val roadTarget = h - (h % 0.6) * 0.2
            h = lerp(h, max(WorldConstants.SEA_LEVEL + 1.2, roadTarget), smoothstep(12.0, 4.5, dRoad) * 0.55)
        }

        return h
    }

    fun normalAt(x: Double, z: Double, step: Double = 2.0): FloatArray {
        val hL = heightAt(x - step, z)
        val hR = heightAt(x + step, z)
        val hD = heightAt(x, z - step)
        val hU = heightAt(x, z + step)
        val nx = (hL - hR).toFloat()
        val ny = (2.0 * step).toFloat()
        val nz = (hD - hU).toFloat()
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.0001f)
        return floatArrayOf(nx / len, ny / len, nz / len)
    }

    /**
     * Returns RGB (0..1) terrain color blending biome, elevation, slope, roads, and runway.
     */
    fun colorAt(x: Double, z: Double, h: Double, ny: Float): FloatArray {
        // Asphalt runway at Ridgeview Outpost
        if (isRunway(x, z)) {
            val isCenterDash = abs(x) < 0.45 && (((z + 1000.0).toInt() % 14) < 7)
            val isEdge = abs(x) > 8.2 && abs(x) < 9.1
            val isThreshold = (z < -130.0 || z > 100.0) && (abs(x) < 7.8) && ((((x + 12.0) * 1.1).toInt() % 2) == 0)
            return when {
                isThreshold || isEdge -> floatArrayOf(0.95f, 0.78f, 0.22f)
                isCenterDash -> floatArrayOf(0.92f, 0.94f, 0.96f)
                else -> floatArrayOf(0.18f, 0.20f, 0.23f)
            }
        }

        // Paved concrete outpost pad
        if (isOutpostPad(x, z) && h > 17.5 && abs(x) > 9.5) {
            return floatArrayOf(0.28f, 0.31f, 0.34f)
        }

        // Highway asphalt with crisp centerline
        val dRoad = roadDistanceFactor(x, z)
        if (dRoad < 5.6 && h > WorldConstants.SEA_LEVEL + 0.8) {
            val isLine = dRoad < 0.32 && ((((x + z) * 0.22).toInt() and 1) == 0)
            return if (isLine) floatArrayOf(0.98f, 0.76f, 0.20f) else floatArrayOf(0.20f, 0.22f, 0.25f)
        }

        val slope = 1f - ny
        val biome = biomeAt(x, z)
        val nDetail = (fbm(x * 0.04, z * 0.04, 2) - 0.5).toFloat() * 0.09f

        // Shoreline sand / shallow seabed
        if (h < WorldConstants.SEA_LEVEL + 3.0) {
            return floatArrayOf(
                (0.84f + nDetail).coerceIn(0f, 1f),
                (0.76f + nDetail).coerceIn(0f, 1f),
                (0.56f + nDetail).coerceIn(0f, 1f)
            )
        }

        val base = when (biome) {
            BiomeType.COAST -> {
                if (slope > 0.28f) floatArrayOf(0.52f, 0.50f, 0.45f)
                else floatArrayOf(0.28f, 0.62f, 0.34f)
            }
            BiomeType.HIGHLANDS -> {
                when {
                    h > 88.0 -> floatArrayOf(0.86f, 0.90f, 0.95f)
                    slope > 0.30f -> floatArrayOf(0.45f, 0.44f, 0.41f)
                    h > 48.0 -> floatArrayOf(0.22f, 0.44f, 0.23f)
                    else -> floatArrayOf(0.27f, 0.56f, 0.26f)
                }
            }
            BiomeType.CANYON -> {
                val band = sin(h * 0.42).toFloat() * 0.08f
                if (slope > 0.25f) floatArrayOf(0.68f + band, 0.32f + band * 0.5f, 0.20f)
                else floatArrayOf(0.82f + band, 0.57f + band * 0.5f, 0.31f)
            }
            BiomeType.TUNDRA -> {
                when {
                    slope > 0.36f -> floatArrayOf(0.40f, 0.46f, 0.54f)
                    h < 22.0 -> floatArrayOf(0.58f, 0.72f, 0.82f)
                    else -> floatArrayOf(0.89f, 0.93f, 0.97f)
                }
            }
            BiomeType.CALDERA -> {
                val ember = if (h < 18.0 && valueNoise(x * 0.05, z * 0.05) > 0.74) 1f else 0f
                if (ember > 0.5f) floatArrayOf(0.98f, 0.38f, 0.10f)
                else if (slope > 0.28f) floatArrayOf(0.16f, 0.14f, 0.15f)
                else floatArrayOf(0.24f, 0.21f, 0.22f)
            }
        }

        // Shoulder blend next to asphalt road
        if (dRoad < 8.5 && h > WorldConstants.SEA_LEVEL + 0.8) {
            val t = smoothstep(8.5, 5.6, dRoad).toFloat()
            return floatArrayOf(
                base[0] * (1f - t) + 0.48f * t,
                base[1] * (1f - t) + 0.44f * t,
                base[2] * (1f - t) + 0.36f * t
            )
        }

        return floatArrayOf(
            (base[0] + nDetail).coerceIn(0.05f, 0.98f),
            (base[1] + nDetail).coerceIn(0.05f, 0.98f),
            (base[2] + nDetail).coerceIn(0.05f, 0.98f)
        )
    }

    /**
     * Deterministic weather front cycling slowly over time per biome.
     */
    fun weatherFor(biome: BiomeType, timeSec: Double): WeatherType {
        val wave = sin(timeSec * 0.011) * cos(timeSec * 0.0043 + 1.2)
        if (wave < 0.28) return WeatherType.CLEAR
        return when (biome) {
            BiomeType.COAST, BiomeType.HIGHLANDS -> WeatherType.RAIN
            BiomeType.CANYON -> WeatherType.SANDSTORM
            BiomeType.TUNDRA -> WeatherType.SNOW
            BiomeType.CALDERA -> if (wave > 0.55) WeatherType.SANDSTORM else WeatherType.CLEAR
        }
    }

    fun propSpawnChance(ix: Long, iz: Long): Double = hash01(ix * 31L + 7L, iz * 17L - 13L)

    fun mapRgbFor(x: Double, z: Double): Int {
        val h = heightAt(x, z)
        if (h <= WorldConstants.SEA_LEVEL) {
            val depth = ((WorldConstants.SEA_LEVEL - h) / 14.0).coerceIn(0.0, 1.0)
            val r = (24 - depth * 12).toInt().coerceIn(0, 255)
            val g = (146 - depth * 80).toInt().coerceIn(0, 255)
            val b = (210 - depth * 65).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val n = normalAt(x, z, 250.0)
        val c = colorAt(x, z, h, n[1])
        val shade = (0.72f + (n[1] * 0.28f) + (h / 180.0).toFloat() * 0.25f).coerceIn(0.45f, 1.15f)
        val r = (c[0] * shade * 255f).toInt().coerceIn(0, 255)
        val g = (c[1] * shade * 255f).toInt().coerceIn(0, 255)
        val b = (c[2] * shade * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
