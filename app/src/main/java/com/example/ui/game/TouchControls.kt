package com.example.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Paragliding
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.TireRepair
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.ControlInput
import com.example.data.model.VehicleMode
import com.example.game.engine.GameSimulation
import com.example.ui.theme.AeroCyan
import com.example.ui.theme.HairlineLight
import com.example.ui.theme.HorizonAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianGlass
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SolarGold
import com.example.ui.theme.TextPrimary
import kotlin.math.hypot

/**
 * Full-screen camera drag layer sitting behind buttons/joysticks.
 */
@Composable
fun CameraDragLayer(
    sim: GameSimulation,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    sim.queueCameraDrag(dragAmount.x, dragAmount.y)
                }
            }
    )
}

/**
 * Left-thumb multi-touch virtual joystick (movement / car steering / plane pitch+roll).
 */
@Composable
fun VirtualJoystick(
    size: Dp = 132.dp,
    onMove: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val radiusPx = with(LocalDensity.current) { (size / 2 - 18.dp).toPx() }
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    var active by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(size)
            .testTag("virtual_joystick")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    active = true
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f

                    fun applyPos(pos: Offset) {
                        var dx = pos.x - cx
                        var dy = pos.y - cy
                        val dist = hypot(dx, dy)
                        if (dist > radiusPx && dist > 0f) {
                            dx = dx / dist * radiusPx
                            dy = dy / dist * radiusPx
                        }
                        knobX = dx
                        knobY = dy
                        onMove(dx / radiusPx, dy / radiusPx)
                    }

                    applyPos(down.position)
                    do {
                        val event = awaitPointerEvent()
                        val p = event.changes.firstOrNull { it.id == down.id }
                        if (p != null) {
                            p.consume()
                            applyPos(p.position)
                        }
                    } while (event.changes.any { it.id == down.id && it.pressed })

                    active = false
                    knobX = 0f
                    knobY = 0f
                    onMove(0f, 0f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            drawCircle(
                color = if (active) Color(0x520B1218) else Color(0x360B1218),
                radius = this.size.minDimension / 2f - 4f,
                center = center
            )
            drawCircle(
                color = if (active) HorizonAmber.copy(alpha = 0.72f) else Color(0x38FFFFFF),
                radius = this.size.minDimension / 2f - 4f,
                center = center,
                style = Stroke(width = 3f)
            )
            // Subtle directional ticks
            drawCircle(
                color = if (active) HorizonAmber else Color(0xCCFFFFFF),
                radius = 22.dp.toPx(),
                center = Offset(center.x + knobX, center.y + knobY)
            )
            drawCircle(
                color = Color(0x440B1218),
                radius = 12.dp.toPx(),
                center = Offset(center.x + knobX, center.y + knobY)
            )
        }
    }
}

@Composable
fun HoldActionButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    tag: String,
    onHoldChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 62.dp
) {
    var pressed by remember { mutableStateOf(false) }
    Surface(
        color = if (pressed) accent else ObsidianGlass,
        shape = CircleShape,
        border = BorderStroke(if (pressed) 2.dp else 1.2.dp, if (pressed) Color.White else accent.copy(alpha = 0.75f)),
        modifier = modifier
            .size(size.coerceAtLeast(48.dp))
            .testTag(tag)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onHoldChanged(true)
                    do {
                        val ev = awaitPointerEvent()
                        ev.changes.firstOrNull { it.id == down.id }?.consume()
                    } while (ev.changes.any { it.id == down.id && it.pressed })
                    pressed = false
                    onHoldChanged(false)
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (pressed) ObsidianBg else accent,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (pressed) ObsidianBg else TextPrimary
            )
        }
    }
}

@Composable
fun TapActionButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    tag: String,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 58.dp
) {
    var pressed by remember { mutableStateOf(false) }
    Surface(
        color = if (pressed) accent else ObsidianGlass,
        shape = CircleShape,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.8f)),
        modifier = modifier
            .size(size.coerceAtLeast(48.dp))
            .testTag(tag)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    onTap()
                    do {
                        val ev = awaitPointerEvent()
                    } while (ev.changes.any { it.id == down.id && it.pressed })
                    pressed = false
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (pressed) ObsidianBg else accent,
                modifier = Modifier.size(21.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (pressed) ObsidianBg else TextPrimary
            )
        }
    }
}

/**
 * Right-thumb mode-aware control cluster (On-Foot / Driving / Flying / Gliding).
 */
@Composable
fun ModeActionCluster(
    mode: VehicleMode,
    sim: GameSimulation,
    inputRef: () -> ControlInput,
    updateInput: (ControlInput) -> Unit,
    modifier: Modifier = Modifier
) {
    when (mode) {
        VehicleMode.FOOT -> {
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    HoldActionButton(
                        icon = Icons.Filled.GpsFixed,
                        label = "PULSE",
                        accent = AeroCyan,
                        tag = "fire_pulse_button",
                        onHoldChanged = { updateInput(inputRef().copy(fireHeld = it)) },
                        size = 58.dp
                    )
                    TapActionButton(
                        icon = Icons.Filled.DirectionsRun,
                        label = "DODGE",
                        accent = SolarGold,
                        tag = "dodge_button",
                        onTap = { sim.queueDodge() },
                        size = 56.dp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TapActionButton(
                        icon = Icons.Filled.ArrowUpward,
                        label = "JUMP",
                        accent = AeroCyan,
                        tag = "jump_button",
                        onTap = { sim.queueJump() },
                        size = 58.dp
                    )
                    TapActionButton(
                        icon = Icons.Filled.SportsMartialArts,
                        label = "SLASH",
                        accent = HorizonAmber,
                        tag = "melee_button",
                        onTap = { sim.queueMelee() },
                        size = 72.dp
                    )
                }
            }
        }

        VehicleMode.SUV, VehicleMode.COUPE -> {
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    HoldActionButton(
                        icon = Icons.Filled.TireRepair,
                        label = "DRIFT",
                        accent = SignalCrimson,
                        tag = "drift_button",
                        onHoldChanged = { updateInput(inputRef().copy(driftHeld = it)) },
                        size = 58.dp
                    )
                    HoldActionButton(
                        icon = Icons.Filled.Bolt,
                        label = "NITRO",
                        accent = AeroCyan,
                        tag = "nitro_button",
                        onHoldChanged = { updateInput(inputRef().copy(boostHeld = it)) },
                        size = 62.dp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    HoldActionButton(
                        icon = Icons.Filled.ArrowDownward,
                        label = "BRAKE",
                        accent = SignalCrimson,
                        tag = "brake_button",
                        onHoldChanged = { updateInput(inputRef().copy(brakeHeld = it)) },
                        size = 62.dp
                    )
                    HoldActionButton(
                        icon = Icons.Filled.Speed,
                        label = "GAS",
                        accent = HorizonAmber,
                        tag = "gas_button",
                        onHoldChanged = { updateInput(inputRef().copy(throttleHeld = it)) },
                        size = 76.dp
                    )
                }
            }
        }

        VehicleMode.PLANE -> {
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TapActionButton(
                        icon = Icons.Filled.Paragliding,
                        label = "EJECT",
                        accent = SolarGold,
                        tag = "eject_button",
                        onTap = { sim.queueEject() },
                        size = 56.dp
                    )
                    HoldActionButton(
                        icon = Icons.Filled.GpsFixed,
                        label = "FIRE",
                        accent = SignalCrimson,
                        tag = "plane_fire_button",
                        onHoldChanged = { updateInput(inputRef().copy(fireHeld = it)) },
                        size = 56.dp
                    )
                    HoldActionButton(
                        icon = Icons.Filled.ElectricBolt,
                        label = "BOOST",
                        accent = AeroCyan,
                        tag = "plane_boost_button",
                        onHoldChanged = { updateInput(inputRef().copy(boostHeld = it)) },
                        size = 60.dp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    HoldActionButton(
                        icon = Icons.Filled.ArrowDownward,
                        label = "THROT-",
                        accent = SignalCrimson,
                        tag = "throttle_down_button",
                        onHoldChanged = { updateInput(inputRef().copy(brakeHeld = it)) },
                        size = 60.dp
                    )
                    HoldActionButton(
                        icon = Icons.Filled.ArrowUpward,
                        label = "THROT+",
                        accent = HorizonAmber,
                        tag = "throttle_up_button",
                        onHoldChanged = { updateInput(inputRef().copy(throttleHeld = it)) },
                        size = 74.dp
                    )
                }
            }
        }

        VehicleMode.GLIDER -> {
            Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HoldActionButton(
                    icon = Icons.Filled.FlashOn,
                    label = "DIVE",
                    accent = HorizonAmber,
                    tag = "glider_boost_button",
                    onHoldChanged = { updateInput(inputRef().copy(boostHeld = it)) },
                    size = 66.dp
                )
            }
        }
    }
}
