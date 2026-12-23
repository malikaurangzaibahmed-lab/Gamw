package com.example.ui.game

import android.opengl.GLSurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.GameRepository
import com.example.data.firebase.signOut
import com.example.data.model.ControlInput
import com.example.data.model.PlayerProfile
import com.example.data.model.UiState
import com.example.game.engine.AtlasRenderer
import com.example.ui.theme.AeroCyan
import com.example.ui.theme.ObsidianGlassStrong
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay

@Composable
fun GameScreen(
    currentUserId: String,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val vm: GameViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            addInitializer(GameViewModel::class) {
                GameViewModel(
                    uid = currentUserId,
                    repository = GameRepository(context.applicationContext)
                )
            }
        }
    )

    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val hud by vm.hudState.collectAsStateWithLifecycle()
    val peers by vm.peers.collectAsStateWithLifecycle()
    val bosses by vm.bosses.collectAsStateWithLifecycle()
    val beacons by vm.beacons.collectAsStateWithLifecycle()
    val activeSheet by vm.activeSheet.collectAsStateWithLifecycle()
    val toast by vm.toastEvent.collectAsStateWithLifecycle()
    val isMuted by vm.isMuted.collectAsStateWithLifecycle()

    var glView by remember { mutableStateOf<GLSurfaceView?>(null) }
    var currentInput by remember { mutableStateOf(ControlInput()) }

    fun pushInput(next: ControlInput) {
        currentInput = next
        vm.sim.pendingInput = next
    }

    // Lifecycle pause/resume for GLSurfaceView
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView?.onResume()
                Lifecycle.Event.ON_PAUSE -> glView?.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Auto-clear toast banner
    LaunchedEffect(toast?.id) {
        if (toast != null) {
            delay(2800L)
            vm.dismissToast()
        }
    }

    // Handle back button gracefully when sheets are open
    BackHandler(enabled = activeSheet != ActiveSheet.NONE) {
        vm.closeSheet()
    }

    val profile = (profileState as? UiState.Success)?.data ?: PlayerProfile(userId = currentUserId)

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Hardware-accelerated OpenGL ES 3D Viewport
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    preserveEGLContextOnPause = true
                    setRenderer(AtlasRenderer(vm.sim))
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    vm.bindGlDispatcher { block -> this.queueEvent(block) }
                    glView = this
                }
            }
        )

        // 2. Projected 3D world labels & damage pops
        WorldLabelsOverlay(hud = hud)

        // 3. Full-screen camera drag surface
        CameraDragLayer(sim = vm.sim)

        // 4. Adaptive HUD overlay
        GameHudOverlay(
            hud = hud,
            playerLevel = profile.level,
            peerCount = peers.size,
            isMuted = isMuted,
            onInteract = { vm.sim.queueInteract() },
            onOpenMap = { vm.openSheet(ActiveSheet.MAP) },
            onOpenCraft = { vm.openSheet(ActiveSheet.CRAFT) },
            onOpenGarage = { vm.openSheet(ActiveSheet.GARAGE) },
            onOpenSocial = { vm.openSheet(ActiveSheet.SOCIAL) },
            onToggleMute = { vm.toggleMute() },
            onSignOut = {
                signOut(
                    credentialManager = credentialManager,
                    scope = scope,
                    beforeSignOut = { vm.cleanupBeforeSignOut() },
                    onSignOutComplete = onSignedOut
                )
            }
        )

        // 5. Left-thumb virtual joystick & Right-thumb mode action cluster
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            VirtualJoystick(
                onMove = { mx, my ->
                    pushInput(currentInput.copy(moveX = mx, moveY = my))
                },
                modifier = Modifier.align(Alignment.BottomStart)
            )
            ModeActionCluster(
                mode = hud.mode,
                sim = vm.sim,
                inputRef = { currentInput },
                updateInput = { pushInput(it) },
                modifier = Modifier.align(Alignment.BottomEnd)
            )
        }

        // 6. Transient Event Banner
        AnimatedVisibility(
            visible = toast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 66.dp)
        ) {
            toast?.let { ev ->
                Surface(
                    color = ObsidianGlassStrong,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, if (ev.isAlert) SignalCrimson else AeroCyan)
                ) {
                    Text(
                        text = ev.message,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // 7. Interactive Modal Sheets
        when (activeSheet) {
            ActiveSheet.MAP -> AtlasMapSheet(
                hud = hud,
                peers = peers,
                beacons = beacons,
                discoveredWaystones = profile.discoveredWaystones,
                onWarp = { vm.warpToWaystone(it) },
                onDropBeacon = { vm.dropSkyBeacon(it) },
                onClose = { vm.closeSheet() }
            )
            ActiveSheet.CRAFT -> CraftSheet(
                profile = profile,
                upgrades = vm.buildUpgradeList(profile),
                onCraftUpgrade = { vm.craftUpgrade(it) },
                onCraftMedkit = { vm.craftMedkit() },
                onCraftFuel = { vm.craftFuelCell() },
                onTriggerSwarm = { vm.triggerSwarmFlare() },
                onClose = { vm.closeSheet() }
            )
            ActiveSheet.GARAGE -> GarageSheet(
                profile = profile,
                onSummonVehicle = { vm.summonVehicle(it) },
                onPickLivery = { vm.setVehicleAccent(it) },
                onClose = { vm.closeSheet() }
            )
            ActiveSheet.SOCIAL -> SocialSheet(
                myUid = currentUserId,
                sectorKey = hud.sectorKey,
                peers = peers,
                bosses = bosses,
                beacons = beacons,
                onDeleteBeacon = { vm.deleteBeacon(it) },
                onClose = { vm.closeSheet() }
            )
            ActiveSheet.NONE -> {}
        }
    }
}
