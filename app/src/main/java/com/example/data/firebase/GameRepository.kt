package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.BiomeType
import com.example.data.model.PlayerProfile
import com.example.data.model.RemotePlayer
import com.example.data.model.WorldBeacon
import com.example.data.model.WorldBossState
import com.example.data.model.WorldConstants
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class GameRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    private fun sanitizeName(raw: String?): String {
        val clean = raw?.trim().orEmpty().ifBlank { "Atlas Pilot" }
        return clean.take(40)
    }

    private fun sanitizeHex(raw: String?, fallback: String = "#FF9F1C"): String {
        val regex = Regex("^#[0-9a-fA-F]{6}$")
        return if (raw != null && regex.matches(raw)) raw else fallback
    }

    fun observeProfile(): Flow<PlayerProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(PlayerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    val toLog = fe ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfile(): Result<PlayerProfile> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                val profile = snap.toObject(PlayerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (profile != null) return Result.success(profile)
            }
            val displayName = sanitizeName(auth.currentUser?.displayName ?: auth.currentUser?.email?.substringBefore("@"))
            val payload = mapOf(
                "userId" to uid,
                "displayName" to displayName,
                "avatarColorHex" to "#2EC4B6",
                "vehicleAccentHex" to "#FF9F1C",
                "level" to 1L,
                "xp" to 0L,
                "kills" to 0L,
                "bossesDefeated" to 0L,
                "wood" to 25L,
                "stone" to 25L,
                "crystal" to 8L,
                "scrap" to 15L,
                "fuel" to 100L,
                "weaponLevel" to 1L,
                "armorLevel" to 1L,
                "vehicleLevel" to 1L,
                "planeLevel" to 1L,
                "discoveredWaystones" to listOf("RIDGEVIEW"),
                "lastX" to 0.0,
                "lastY" to 18.0,
                "lastZ" to 0.0,
                "lastBiome" to BiomeType.HIGHLANDS.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(
                PlayerProfile(
                    id = uid,
                    userId = uid,
                    displayName = displayName
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfileProgress(profile: PlayerProfile): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val safeBiome = BiomeType.fromRaw(profile.lastBiome).name
            val payload = mapOf(
                "displayName" to sanitizeName(profile.displayName),
                "avatarColorHex" to sanitizeHex(profile.avatarColorHex, "#2EC4B6"),
                "vehicleAccentHex" to sanitizeHex(profile.vehicleAccentHex, "#FF9F1C"),
                "level" to profile.level.coerceIn(1L, 999L),
                "xp" to profile.xp.coerceIn(0L, 100_000_000L),
                "kills" to profile.kills.coerceIn(0L, 10_000_000L),
                "bossesDefeated" to profile.bossesDefeated.coerceIn(0L, 1_000_000L),
                "wood" to profile.wood.coerceIn(0L, 1_000_000L),
                "stone" to profile.stone.coerceIn(0L, 1_000_000L),
                "crystal" to profile.crystal.coerceIn(0L, 1_000_000L),
                "scrap" to profile.scrap.coerceIn(0L, 1_000_000L),
                "fuel" to profile.fuel.coerceIn(0L, 1_000_000L),
                "weaponLevel" to profile.weaponLevel.coerceIn(1L, 20L),
                "armorLevel" to profile.armorLevel.coerceIn(1L, 20L),
                "vehicleLevel" to profile.vehicleLevel.coerceIn(1L, 20L),
                "planeLevel" to profile.planeLevel.coerceIn(1L, 20L),
                "discoveredWaystones" to profile.discoveredWaystones.distinct().take(32),
                "lastX" to profile.lastX.coerceIn(-1_050_000.0, 1_050_000.0),
                "lastY" to profile.lastY.coerceIn(-400.0, 24_000.0),
                "lastZ" to profile.lastZ.coerceIn(-1_550_000.0, 1_550_000.0),
                "lastBiome" to safeBiome,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeSectorPlayers(sectorKey: String): Flow<List<RemotePlayer>> = flow {
        val uid = requireUserId()
        val path = "sectors/$sectorKey/players"
        emitAll(
            db.collection("sectors").document(sectorKey).collection("players")
                .whereEqualTo("sectorKey", sectorKey)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RemotePlayer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.uid != uid }
                }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    val toLog = fe ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun publishPresence(
        sectorKey: String,
        displayName: String,
        mode: String,
        accentHex: String,
        x: Double,
        y: Double,
        z: Double,
        vx: Double,
        vz: Double,
        yaw: Double,
        pitch: Double,
        roll: Double,
        hp: Int,
        maxHp: Int,
        actionState: String,
        isCreate: Boolean
    ): Result<Unit> {
        var docPath = "sectors/$sectorKey/players/${auth.currentUser?.uid ?: "unauth"}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("sectors").document(sectorKey).collection("players").document(uid)
            docPath = ref.path
            val common = mapOf(
                "displayName" to sanitizeName(displayName),
                "mode" to mode,
                "accentHex" to sanitizeHex(accentHex),
                "x" to x.coerceIn(-1_050_000.0, 1_050_000.0),
                "y" to y.coerceIn(-400.0, 24_000.0),
                "z" to z.coerceIn(-1_550_000.0, 1_550_000.0),
                "vx" to vx.coerceIn(-490.0, 490.0),
                "vz" to vz.coerceIn(-490.0, 490.0),
                "yaw" to yaw,
                "pitch" to pitch,
                "roll" to roll,
                "hp" to hp.coerceIn(0, 10000).toLong(),
                "maxHp" to maxHp.coerceIn(1, 10000).toLong(),
                "actionState" to actionState,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isCreate) {
                ref.set(common + mapOf("uid" to uid, "sectorKey" to sectorKey)).await()
            } else {
                try {
                    ref.update(common).await()
                } catch (_: FirebaseFirestoreException) {
                    ref.set(common + mapOf("uid" to uid, "sectorKey" to sectorKey)).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removePresence(sectorKey: String): Result<Unit> {
        var docPath = "sectors/$sectorKey/players/${auth.currentUser?.uid ?: "unauth"}"
        return try {
            val uid = auth.currentUser?.uid ?: return Result.success(Unit)
            val ref = db.collection("sectors").document(sectorKey).collection("players").document(uid)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeActiveBosses(): Flow<List<WorldBossState>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("bosses")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorldBossState::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    val toLog = fe ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, "bosses")
                    }
                    throw error
                }
        )
    }

    suspend fun applyBossDamage(
        bossId: String,
        biome: BiomeType,
        name: String,
        x: Double,
        z: Double,
        newHp: Long,
        maxHp: Long,
        defeatedIncrement: Boolean,
        attackerName: String
    ): Result<Unit> {
        val docPath = "bosses/$bossId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("bosses").document(bossId)
            val snap = ref.get().await()
            val safeHp = if (defeatedIncrement) maxHp else newHp.coerceIn(0L, maxHp)
            val phase = when {
                safeHp <= maxHp / 3 -> 3L
                safeHp <= (maxHp * 2) / 3 -> 2L
                else -> 1L
            }
            if (!snap.exists()) {
                ref.set(
                    mapOf(
                        "bossId" to bossId,
                        "biome" to biome.name,
                        "name" to name.take(60),
                        "x" to x,
                        "z" to z,
                        "hp" to safeHp,
                        "maxHp" to maxHp,
                        "phase" to phase,
                        "lastAttackerUid" to uid,
                        "lastAttackerName" to sanitizeName(attackerName),
                        "defeatedCount" to if (defeatedIncrement) 1L else 0L,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val curDefeats = (snap.getLong("defeatedCount") ?: 0L) + if (defeatedIncrement) 1L else 0L
                ref.update(
                    mapOf(
                        "hp" to safeHp,
                        "phase" to phase,
                        "lastAttackerUid" to uid,
                        "lastAttackerName" to sanitizeName(attackerName),
                        "defeatedCount" to curDefeats,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun observeBeacons(): Flow<List<WorldBeacon>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("beacons")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorldBeacon::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    val toLog = fe ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, "beacons")
                    }
                    throw error
                }
        )
    }

    suspend fun dropBeacon(
        ownerName: String,
        label: String,
        biome: BiomeType,
        colorHex: String,
        x: Double,
        y: Double,
        z: Double
    ): Result<String> {
        val id = "b_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val docPath = "beacons/$id"
        return try {
            val uid = requireUserId()
            db.collection("beacons").document(id).set(
                mapOf(
                    "ownerUid" to uid,
                    "ownerName" to sanitizeName(ownerName),
                    "label" to label.trim().ifBlank { "Rally Flare" }.take(48),
                    "biome" to biome.name,
                    "colorHex" to sanitizeHex(colorHex, "#2EC4B6"),
                    "x" to x.coerceIn(-WorldConstants.HALF_WIDTH_M, WorldConstants.HALF_WIDTH_M),
                    "y" to y.coerceIn(-400.0, 24_000.0),
                    "z" to z.coerceIn(-WorldConstants.HALF_HEIGHT_M, WorldConstants.HALF_HEIGHT_M),
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBeacon(beaconId: String): Result<Unit> {
        val docPath = "beacons/$beaconId"
        return try {
            requireUserId()
            db.collection("beacons").document(beaconId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
