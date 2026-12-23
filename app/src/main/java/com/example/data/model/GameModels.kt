package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class BiomeType(val displayName: String) {
    COAST("Azure Coast"),
    HIGHLANDS("Emerald Highlands"),
    CANYON("Crimson Canyon"),
    TUNDRA("Frostpeak Tundra"),
    CALDERA("Obsidian Caldera");

    companion object {
        fun fromRaw(raw: String?): BiomeType =
            entries.firstOrNull { it.name == raw } ?: HIGHLANDS
    }
}

enum class VehicleMode(val label: String) {
    FOOT("On Foot"),
    SUV("Rally SUV"),
    COUPE("Apex Coupe"),
    PLANE("Bush Plane"),
    GLIDER("Wingsuit");

    companion object {
        fun fromRaw(raw: String?): VehicleMode =
            entries.firstOrNull { it.name == raw } ?: FOOT
    }
}

enum class PlayerActionState {
    IDLE, MOVE, ATTACK, BOOST, DODGE;

    companion object {
        fun fromRaw(raw: String?): PlayerActionState =
            entries.firstOrNull { it.name == raw } ?: IDLE
    }
}

enum class WeatherType(val label: String) {
    CLEAR("Clear"),
    RAIN("Rain"),
    SANDSTORM("Dust Storm"),
    SNOW("Snowfall")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class PlayerProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Atlas Pilot",
    val avatarColorHex: String = "#2EC4B6",
    val vehicleAccentHex: String = "#FF9F1C",
    val level: Long = 1L,
    val xp: Long = 0L,
    val kills: Long = 0L,
    val bossesDefeated: Long = 0L,
    val wood: Long = 20L,
    val stone: Long = 20L,
    val crystal: Long = 5L,
    val scrap: Long = 10L,
    val fuel: Long = 100L,
    val weaponLevel: Long = 1L,
    val armorLevel: Long = 1L,
    val vehicleLevel: Long = 1L,
    val planeLevel: Long = 1L,
    val discoveredWaystones: List<String> = listOf("RIDGEVIEW"),
    val lastX: Double = 0.0,
    val lastY: Double = 18.0,
    val lastZ: Double = 0.0,
    val lastBiome: String = BiomeType.HIGHLANDS.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RemotePlayer(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "Explorer",
    val mode: String = VehicleMode.FOOT.name,
    val accentHex: String = "#FF9F1C",
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val vx: Double = 0.0,
    val vz: Double = 0.0,
    val yaw: Double = 0.0,
    val pitch: Double = 0.0,
    val roll: Double = 0.0,
    val hp: Long = 100L,
    val maxHp: Long = 100L,
    val actionState: String = PlayerActionState.IDLE.name,
    val sectorKey: String = "s_0_0",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorldBossState(
    @DocumentId val id: String = "",
    val bossId: String = "",
    val biome: String = BiomeType.HIGHLANDS.name,
    val name: String = "Colossus",
    val x: Double = 0.0,
    val z: Double = 0.0,
    val hp: Long = 2500L,
    val maxHp: Long = 2500L,
    val phase: Long = 1L,
    val lastAttackerUid: String = "",
    val lastAttackerName: String = "",
    val defeatedCount: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorldBeacon(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerName: String = "",
    val label: String = "Beacon",
    val biome: String = BiomeType.HIGHLANDS.name,
    val colorHex: String = "#2EC4B6",
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class WaystoneDef(
    val id: String,
    val name: String,
    val biome: BiomeType,
    val x: Double,
    val z: Double
)

data class ControlInput(
    val moveX: Float = 0f,
    val moveY: Float = 0f,
    val camDeltaYaw: Float = 0f,
    val camDeltaPitch: Float = 0f,
    val throttleHeld: Boolean = false,
    val brakeHeld: Boolean = false,
    val boostHeld: Boolean = false,
    val driftHeld: Boolean = false,
    val pitchUpHeld: Boolean = false,
    val pitchDownHeld: Boolean = false,
    val fireHeld: Boolean = false,
    val jumpQueued: Boolean = false,
    val meleeQueued: Boolean = false,
    val dodgeQueued: Boolean = false,
    val interactQueued: Boolean = false,
    val ejectQueued: Boolean = false
)

data class WorldLabel(
    val text: String,
    val subText: String = "",
    val screenX: Float,
    val screenY: Float,
    val colorArgb: Int,
    val isDamage: Boolean = false
)

data class NearbyInteractPrompt(
    val id: String,
    val label: String,
    val actionLabel: String,
    val kind: InteractKind
)

enum class InteractKind {
    VEHICLE_SUV, VEHICLE_COUPE, AIRCRAFT_PLANE,
    CAMPFIRE, WAYSTONE, TREE, ROCK, CRYSTAL, CRATE
}

data class HudSnapshot(
    val mode: VehicleMode = VehicleMode.FOOT,
    val biome: BiomeType = BiomeType.HIGHLANDS,
    val weather: WeatherType = WeatherType.CLEAR,
    val timeOfDay: Float = 0.36f, // 0..1 (0.25 sunrise, 0.5 noon, 0.75 sunset, 0.0 midnight)
    val worldX: Double = 0.0,
    val worldY: Double = 18.0,
    val worldZ: Double = 0.0,
    val yawDeg: Float = 0f,
    val speedKmh: Int = 0,
    val altitudeM: Int = 0,
    val throttlePct: Int = 0,
    val hp: Int = 100,
    val maxHp: Int = 100,
    val stamina: Float = 1f,
    val nitro: Float = 1f,
    val fuel: Int = 100,
    val activeSwarmCount: Int = 0,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val nearStall: Boolean = false,
    val grounded: Boolean = true,
    val driftActive: Boolean = false,
    val interactPrompt: NearbyInteractPrompt? = null,
    val nearbyBossName: String? = null,
    val nearbyBossHp: Int = 0,
    val nearbyBossMaxHp: Int = 0,
    val sectorKey: String = "s_0_0",
    val labels: List<WorldLabel> = emptyList(),
    val radarDots: List<RadarDot> = emptyList()
)

data class RadarDot(
    val dx: Float, // normalized -1..1 relative to heading
    val dz: Float,
    val kind: RadarDotKind
)

enum class RadarDotKind {
    PEER, ENEMY, BOSS, VEHICLE, WAYSTONE, BEACON
}

data class GameEvent(
    val message: String,
    val isAlert: Boolean = false,
    val id: Long = System.nanoTime()
)

object WorldConstants {
    // 2000 km west-east (-1000..+1000 km) x 3000 km north-south (-1500..+1500 km)
    const val HALF_WIDTH_M = 1_000_000.0
    const val HALF_HEIGHT_M = 1_500_000.0
    const val SEA_LEVEL = 4.0
    const val SECTOR_SIZE_M = 10_000.0

    val WAYSTONES = listOf(
        WaystoneDef("RIDGEVIEW", "Ridgeview Outpost", BiomeType.HIGHLANDS, 18.0, 26.0),
        WaystoneDef("AZURE_COVE", "Azure Cove Pier", BiomeType.COAST, 2400.0, 1800.0),
        WaystoneDef("RED_MESA", "Red Mesa Strip", BiomeType.CANYON, -42000.0, 18000.0),
        WaystoneDef("FROST_SUMMIT", "Frost Summit Spire", BiomeType.TUNDRA, 22000.0, -78000.0),
        WaystoneDef("OBSIDIAN_GATE", "Caldera Rim Gate", BiomeType.CALDERA, -88000.0, -125000.0),
        WaystoneDef("SOLAR_REACH", "Solar Reach Crossing", BiomeType.CANYON, 480000.0, 520000.0),
        WaystoneDef("NORTH_POLE", "Polar Watch", BiomeType.TUNDRA, -120000.0, -1120000.0),
        WaystoneDef("SOUTH_BAY", "Southern Arch", BiomeType.COAST, 640000.0, 1180000.0),
    )

    val BOSS_DEFS = listOf(
        Triple("boss_highlands", "Verdant Colossus", BiomeType.HIGHLANDS) to (340.0 to -290.0),
        Triple("boss_coast", "Tidal Leviathan", BiomeType.COAST) to (2650.0 to 1650.0),
        Triple("boss_canyon", "Dune Dreadnought", BiomeType.CANYON) to (-42300.0 to 17650.0),
        Triple("boss_tundra", "Glacier Titan", BiomeType.TUNDRA) to (22380.0 to -78340.0),
        Triple("boss_caldera", "Obsidian Wyrm", BiomeType.CALDERA) to (-88420.0 to -125360.0),
    )

    val LIVERY_COLORS = listOf(
        "#FF9F1C", // Horizon Amber
        "#2EC4B6", // Aero Cyan
        "#EF476F", // Signal Crimson
        "#FFD166", // Solar Gold
        "#3A86FF", // Cobalt
        "#8AC926", // Rally Lime
        "#F4F7FA", // Arctic White
    )

    fun sectorKeyFor(x: Double, z: Double): String {
        val sx = kotlin.math.floor(x / SECTOR_SIZE_M).toInt()
        val sz = kotlin.math.floor(z / SECTOR_SIZE_M).toInt()
        val sxStr = if (sx < 0) "m${-sx}" else "$sx"
        val szStr = if (sz < 0) "m${-sz}" else "$sz"
        return "s_${sxStr}_${szStr}"
    }
}
