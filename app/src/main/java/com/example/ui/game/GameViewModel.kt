package com.example.ui.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.GameRepository
import com.example.data.model.BiomeType
import com.example.data.model.GameEvent
import com.example.data.model.HudSnapshot
import com.example.data.model.PlayerProfile
import com.example.data.model.RemotePlayer
import com.example.data.model.UiState
import com.example.data.model.VehicleMode
import com.example.data.model.WaystoneDef
import com.example.data.model.WorldBeacon
import com.example.data.model.WorldBossState
import com.example.game.audio.ProceduralAudio
import com.example.game.engine.BossEntity
import com.example.game.engine.GameSimulation
import com.example.game.engine.SimSfx
import com.example.game.engine.SimulationCallbacks
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ActiveSheet {
    NONE, MAP, CRAFT, GARAGE, SOCIAL
}

data class CraftUpgradeItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val level: Int,
    val woodCost: Long,
    val stoneCost: Long,
    val crystalCost: Long,
    val scrapCost: Long
)

class GameViewModel(
    private val uid: String,
    private val repository: GameRepository
) : ViewModel(), SimulationCallbacks {

    val sim = GameSimulation().also {
        it.showcaseMode = false
        it.callbacks = this
    }
    val audio = ProceduralAudio()

    private val _profileState = MutableStateFlow<UiState<PlayerProfile>>(UiState.Loading)
    val profileState: StateFlow<UiState<PlayerProfile>> = _profileState.asStateFlow()

    private val _hudState = MutableStateFlow(HudSnapshot())
    val hudState: StateFlow<HudSnapshot> = _hudState.asStateFlow()

    private val _peers = MutableStateFlow<List<RemotePlayer>>(emptyList())
    val peers: StateFlow<List<RemotePlayer>> = _peers.asStateFlow()

    private val _bosses = MutableStateFlow<List<WorldBossState>>(emptyList())
    val bosses: StateFlow<List<WorldBossState>> = _bosses.asStateFlow()

    private val _beacons = MutableStateFlow<List<WorldBeacon>>(emptyList())
    val beacons: StateFlow<List<WorldBeacon>> = _beacons.asStateFlow()

    private val _activeSheet = MutableStateFlow(ActiveSheet.NONE)
    val activeSheet: StateFlow<ActiveSheet> = _activeSheet.asStateFlow()

    private val _toastEvent = MutableStateFlow<GameEvent?>(null)
    val toastEvent: StateFlow<GameEvent?> = _toastEvent.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private var currentProfile: PlayerProfile? = null
    private var currentSectorKey: String = ""
    private var hasCreatedPresenceInSector = false
    private var sectorJob: Job? = null
    private var profileSyncDirty = false
    private var glPostAction: ((() -> Unit) -> Unit)? = null

    init {
        startProfileBootstrap()
        startWorldObservers()
        startHudAndSyncLoops()
    }

    fun bindGlDispatcher(dispatch: (() -> Unit) -> Unit) {
        glPostAction = dispatch
    }

    private fun runOnSim(block: () -> Unit) {
        val d = glPostAction
        if (d != null) d(block) else block()
    }

    private fun startProfileBootstrap() {
        viewModelScope.launch {
            repository.ensureProfile()
                .onSuccess { p ->
                    currentProfile = p
                    _profileState.value = UiState.Success(p)
                    runOnSim { sim.applyProfile(p) }
                }
                .onFailure { e ->
                    _profileState.value = UiState.Error(e.localizedMessage ?: "Failed to load pilot profile")
                }

            repository.observeProfile()
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    _profileState.value = UiState.Error((fe ?: error).message ?: "Profile sync interrupted")
                }
                .collect { p ->
                    if (p != null) {
                        currentProfile = p
                        _profileState.value = UiState.Success(p)
                        runOnSim { sim.applyProfile(p) }
                    }
                }
        }
    }

    private fun startWorldObservers() {
        viewModelScope.launch {
            repository.observeActiveBosses()
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                }
                .collect { list ->
                    _bosses.value = list
                    runOnSim { sim.syncBossStatesFromCloud(list) }
                }
        }
        viewModelScope.launch {
            repository.observeBeacons()
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                }
                .collect { list ->
                    _beacons.value = list
                    sim.worldBeacons = list
                }
        }
    }

    private fun startHudAndSyncLoops() {
        // 20 Hz lightweight HUD polling from atomic HudSnapshot (keeps Compose silky without GL lock)
        viewModelScope.launch {
            while (isActive) {
                val snap = sim.latestHud
                _hudState.value = snap
                if (snap.sectorKey != currentSectorKey && snap.sectorKey.isNotBlank()) {
                    switchSector(snap.sectorKey)
                }
                delay(50L)
            }
        }

        // Throttled multiplayer presence publish (~2.5 Hz moving, ~0.4 Hz idle)
        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val snap = sim.latestHud
                val p = currentProfile
                if (p != null && currentSectorKey.isNotBlank()) {
                    val moving = snap.speedKmh > 1 || snap.altitudeM > 1
                    if (moving || tick % 6 == 0) {
                        val createFlag = !hasCreatedPresenceInSector
                        val res = repository.publishPresence(
                            sectorKey = currentSectorKey,
                            displayName = p.displayName,
                            mode = snap.mode.name,
                            accentHex = p.vehicleAccentHex,
                            x = snap.worldX,
                            y = snap.worldY,
                            z = snap.worldZ,
                            vx = sim.playerVx,
                            vz = sim.playerVz,
                            yaw = sim.playerYaw.toDouble(),
                            pitch = sim.playerPitch.toDouble(),
                            roll = sim.playerRoll.toDouble(),
                            hp = snap.hp,
                            maxHp = snap.maxHp,
                            actionState = sim.actionState.name,
                            isCreate = createFlag
                        )
                        if (res.isSuccess) hasCreatedPresenceInSector = true
                    }
                    // Save player progress periodically if changed
                    if (profileSyncDirty || tick % 24 == 0) {
                        profileSyncDirty = false
                        val updated = p.copy(
                            lastX = snap.worldX,
                            lastY = snap.worldY,
                            lastZ = snap.worldZ,
                            lastBiome = snap.biome.name,
                            fuel = snap.fuel.toLong()
                        )
                        currentProfile = updated
                        repository.updateProfileProgress(updated)
                    }
                }
                tick++
                delay(420L)
            }
        }
    }

    private fun switchSector(newSector: String) {
        val old = currentSectorKey
        currentSectorKey = newSector
        hasCreatedPresenceInSector = false
        sectorJob?.cancel()
        if (old.isNotBlank()) {
            viewModelScope.launch { repository.removePresence(old) }
        }
        sectorJob = viewModelScope.launch {
            repository.observeSectorPlayers(newSector)
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                }
                .collect { list ->
                    _peers.value = list
                    sim.remotePlayers = list
                }
        }
    }

    // --- UI Actions ---

    fun openSheet(sheet: ActiveSheet) { _activeSheet.value = sheet }
    fun closeSheet() { _activeSheet.value = ActiveSheet.NONE }
    fun dismissToast() { _toastEvent.value = null }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        audio.muted = next
    }

    fun warpToWaystone(ws: WaystoneDef) {
        _activeSheet.value = ActiveSheet.NONE
        runOnSim { sim.teleportTo(ws.x, ws.z, ws.name) }
    }

    fun summonVehicle(mode: VehicleMode) {
        _activeSheet.value = ActiveSheet.NONE
        runOnSim { sim.summonVehicle(mode) }
    }

    fun triggerSwarmFlare() {
        _activeSheet.value = ActiveSheet.NONE
        runOnSim { sim.spawnSwarmNearPlayer() }
    }

    fun craftMedkit() {
        val p = currentProfile ?: return
        if (p.wood < 4L || p.crystal < 1L) {
            emitToast("Need 4 Wood & 1 Crystal for Medkit", isAlert = true)
            return
        }
        mutateProfile(p.copy(wood = p.wood - 4L, crystal = p.crystal - 1L)) {
            runOnSim { sim.healFull() }
            audio.playHarvest()
            emitToast("Medkit used — Full HP & Stamina!")
        }
    }

    fun craftFuelCell() {
        val p = currentProfile ?: return
        if (p.scrap < 5L) {
            emitToast("Need 5 Scrap for Fuel Cell", isAlert = true)
            return
        }
        mutateProfile(p.copy(scrap = p.scrap - 5L, fuel = (p.fuel + 60L).coerceAtMost(500L))) {
            runOnSim { sim.refillFuel(60) }
            audio.playHarvest()
            emitToast("+60 Fuel Cell crafted!")
        }
    }

    fun craftUpgrade(id: String) {
        val p = currentProfile ?: return
        val item = buildUpgradeList(p).firstOrNull { it.id == id } ?: return
        if (p.wood < item.woodCost || p.stone < item.stoneCost || p.crystal < item.crystalCost || p.scrap < item.scrapCost) {
            emitToast("Not enough resources for ${item.title}", isAlert = true)
            return
        }
        val next = when (id) {
            "weapon" -> p.copy(weaponLevel = (p.weaponLevel + 1).coerceAtMost(20))
            "armor" -> p.copy(armorLevel = (p.armorLevel + 1).coerceAtMost(20))
            "vehicle" -> p.copy(vehicleLevel = (p.vehicleLevel + 1).coerceAtMost(20))
            "plane" -> p.copy(planeLevel = (p.planeLevel + 1).coerceAtMost(20))
            else -> return
        }.copy(
            wood = p.wood - item.woodCost,
            stone = p.stone - item.stoneCost,
            crystal = p.crystal - item.crystalCost,
            scrap = p.scrap - item.scrapCost
        )
        mutateProfile(next) {
            runOnSim { sim.applyProfile(next) }
            audio.playUpgrade()
            emitToast("${item.title} upgraded to Lv.${item.level + 1}!")
        }
    }

    fun setVehicleAccent(hex: String) {
        val p = currentProfile ?: return
        val next = p.copy(vehicleAccentHex = hex, avatarColorHex = hex)
        mutateProfile(next) {
            runOnSim { sim.applyProfile(next) }
            audio.playEnterVehicle()
            emitToast("Livery updated!")
        }
    }

    fun dropSkyBeacon(label: String) {
        val p = currentProfile ?: return
        val snap = sim.latestHud
        viewModelScope.launch {
            val res = repository.dropBeacon(
                ownerName = p.displayName,
                label = label.ifBlank { "${snap.biome.displayName} Rally" },
                biome = snap.biome,
                colorHex = p.vehicleAccentHex,
                x = snap.worldX,
                y = snap.worldY,
                z = snap.worldZ
            )
            res.onSuccess {
                audio.playFlare()
                emitToast("Sky Beacon Flare launched — visible to all pilots!")
            }.onFailure {
                emitToast("Could not place beacon: ${it.localizedMessage}", isAlert = true)
            }
        }
    }

    fun deleteBeacon(beaconId: String) {
        viewModelScope.launch {
            repository.deleteBeacon(beaconId).onSuccess {
                emitToast("Beacon recalled")
            }.onFailure {
                emitToast("Failed to recall beacon", isAlert = true)
            }
        }
    }

    fun buildUpgradeList(p: PlayerProfile): List<CraftUpgradeItem> = listOf(
        CraftUpgradeItem("weapon", "Pulse Blade & Cannon", "+12 melee / +9 ranged DMG", p.weaponLevel.toInt(), 6 * p.weaponLevel, 4 * p.weaponLevel, 2 * p.weaponLevel, 4 * p.weaponLevel),
        CraftUpgradeItem("armor", "Exosuit Armor", "+25 Max HP & defense", p.armorLevel.toInt(), 5 * p.armorLevel, 6 * p.armorLevel, 2 * p.armorLevel, 3 * p.armorLevel),
        CraftUpgradeItem("vehicle", "Vehicle Turbo Rig", "+14% SUV & Coupe speed", p.vehicleLevel.toInt(), 0, 4 * p.vehicleLevel, 2 * p.vehicleLevel, 6 * p.vehicleLevel),
        CraftUpgradeItem("plane", "Aero Prop & Wings", "+14% Bush Plane thrust", p.planeLevel.toInt(), 4 * p.planeLevel, 0, 3 * p.planeLevel, 6 * p.planeLevel),
    )

    private fun mutateProfile(next: PlayerProfile, onApplied: () -> Unit = {}) {
        currentProfile = next
        _profileState.value = UiState.Success(next)
        onApplied()
        viewModelScope.launch {
            repository.updateProfileProgress(next).onFailure {
                emitToast("Sync warning: progress saved locally for now", isAlert = true)
            }
        }
    }

    private fun addXpAndLevel(p: PlayerProfile, xpAdd: Long): PlayerProfile {
        val totalXp = p.xp + xpAdd
        val newLvl = (1L + totalXp / 250L).coerceAtMost(999L)
        if (newLvl > p.level) {
            emitToast("Level Up! Explorer Lv.$newLvl")
            audio.playUpgrade()
        }
        return p.copy(xp = totalXp, level = newLvl)
    }

    private fun emitToast(msg: String, isAlert: Boolean = false) {
        _toastEvent.value = GameEvent(msg, isAlert)
    }

    // --- SimulationCallbacks ---

    override fun onHarvest(wood: Long, stone: Long, crystal: Long, scrap: Long, fuel: Long, xp: Long) {
        val p = currentProfile ?: return
        val next = addXpAndLevel(
            p.copy(
                wood = p.wood + wood,
                stone = p.stone + stone,
                crystal = p.crystal + crystal,
                scrap = p.scrap + scrap,
                fuel = (p.fuel + fuel).coerceAtMost(500L)
            ),
            xp
        )
        currentProfile = next
        _profileState.value = UiState.Success(next)
        profileSyncDirty = true
    }

    override fun onEnemyDefeated(xp: Long, scrap: Long, crystal: Long) {
        val p = currentProfile ?: return
        val next = addXpAndLevel(
            p.copy(
                kills = p.kills + 1L,
                scrap = p.scrap + scrap,
                crystal = p.crystal + crystal
            ),
            xp
        )
        currentProfile = next
        _profileState.value = UiState.Success(next)
        profileSyncDirty = true
    }

    override fun onBossDamaged(boss: BossEntity, newHp: Int, defeated: Boolean) {
        val p = currentProfile ?: return
        viewModelScope.launch {
            repository.applyBossDamage(
                bossId = boss.bossId,
                biome = boss.biome,
                name = boss.name,
                x = boss.x,
                z = boss.z,
                newHp = newHp.toLong(),
                maxHp = boss.maxHp.toLong(),
                defeatedIncrement = defeated,
                attackerName = p.displayName
            )
        }
        if (defeated) {
            val next = addXpAndLevel(
                p.copy(bossesDefeated = p.bossesDefeated + 1L, crystal = p.crystal + 25L, scrap = p.scrap + 30L),
                500L
            )
            mutateProfile(next)
        }
    }

    override fun onWaystoneDiscovered(waystoneId: String, name: String) {
        val p = currentProfile ?: return
        if (p.discoveredWaystones.contains(waystoneId)) return
        val next = addXpAndLevel(
            p.copy(discoveredWaystones = (p.discoveredWaystones + waystoneId).distinct().take(32)),
            100L
        )
        mutateProfile(next) {
            emitToast("Waystone discovered: $name!")
        }
    }

    override fun onOpenCampfire() { _activeSheet.value = ActiveSheet.CRAFT }
    override fun onOpenWaystoneMap() { _activeSheet.value = ActiveSheet.MAP }
    override fun onEvent(event: GameEvent) { emitToast(event.message, event.isAlert) }

    override fun onSfx(sfx: SimSfx) {
        when (sfx) {
            SimSfx.SLASH -> audio.playSlash()
            SimSfx.PULSE -> audio.playPulse()
            SimSfx.HARVEST -> audio.playHarvest()
            SimSfx.HIT -> audio.playHit()
            SimSfx.ENTER_VEHICLE -> audio.playEnterVehicle()
            SimSfx.WARP -> audio.playWarp()
            SimSfx.UPGRADE -> audio.playUpgrade()
            SimSfx.FLARE -> audio.playFlare()
        }
    }

    suspend fun cleanupBeforeSignOut() {
        sectorJob?.cancel()
        if (currentSectorKey.isNotBlank()) {
            repository.removePresence(currentSectorKey)
        }
    }

    override fun onCleared() {
        super.onCleared()
        sectorJob?.cancel()
        audio.release()
    }
}
