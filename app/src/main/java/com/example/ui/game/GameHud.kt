package com.example.ui.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BiomeType
import com.example.data.model.HudSnapshot
import com.example.data.model.InteractKind
import com.example.data.model.RadarDotKind
import com.example.data.model.VehicleMode
import com.example.data.model.WeatherType
import com.example.ui.theme.AeroCyan
import com.example.ui.theme.BiomeCalderaColor
import com.example.ui.theme.BiomeCanyonColor
import com.example.ui.theme.BiomeCoastColor
import com.example.ui.theme.BiomeHighlandsColor
import com.example.ui.theme.BiomeTundraColor
import com.example.ui.theme.EmeraldHealth
import com.example.ui.theme.HairlineLight
import com.example.ui.theme.HorizonAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianGlass
import com.example.ui.theme.ObsidianGlassStrong
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SolarGold
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun WorldLabelsOverlay(hud: HudSnapshot) {
    val density = LocalDensity.current
    Box(modifier = Modifier.fillMaxSize()) {
        for (lbl in hud.labels) {
            val ox = (lbl.screenX - with(density) { 48.dp.toPx() }).roundToInt()
            val oy = (lbl.screenY - with(density) { 18.dp.toPx() }).roundToInt()
            if (lbl.isDamage) {
                Text(
                    text = lbl.text,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color(lbl.colorArgb),
                    modifier = Modifier.offset { IntOffset(ox, oy) }
                )
            } else {
                Surface(
                    color = Color(0xAA0B1218),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(lbl.colorArgb).copy(alpha = 0.7f)),
                    modifier = Modifier.offset { IntOffset(ox, oy) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = lbl.text,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color(lbl.colorArgb),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (lbl.subText.isNotBlank()) {
                            Text(
                                text = lbl.subText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GameHudOverlay(
    hud: HudSnapshot,
    playerLevel: Long,
    peerCount: Int,
    isMuted: Boolean,
    onInteract: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenCraft: () -> Unit,
    onOpenGarage: () -> Unit,
    onOpenSocial: () -> Unit,
    onToggleMute: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // --- TOP HUD BAR ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            // Left: Minimap Radar + Vital Bars
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                RadarMinimap(hud = hud, modifier = Modifier.size(72.dp).clickable { onOpenMap() }.testTag("radar_minimap"))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Biome & Weather badge
                    val biomeColor = when (hud.biome) {
                        BiomeType.COAST -> BiomeCoastColor
                        BiomeType.HIGHLANDS -> BiomeHighlandsColor
                        BiomeType.CANYON -> BiomeCanyonColor
                        BiomeType.TUNDRA -> BiomeTundraColor
                        BiomeType.CALDERA -> BiomeCalderaColor
                    }
                    Surface(
                        color = ObsidianGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineLight)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(biomeColor))
                            Text(
                                text = hud.biome.displayName.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                                maxLines = 1
                            )
                            val hour = ((hud.timeOfDay * 24f).toInt()) % 24
                            Icon(
                                imageVector = if (hour in 6..18) Icons.Filled.WbSunny else Icons.Filled.WbTwilight,
                                contentDescription = "Time",
                                tint = if (hour in 6..18) SolarGold else AeroCyan,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = String.format("%02d:00", hour),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    // HP / Nitro bars
                    Surface(
                        color = ObsidianGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HairlineLight),
                        modifier = Modifier.width(136.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("LV.$playerLevel  HP", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Text("${hud.hp}/${hud.maxHp}", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                            }
                            LinearProgressIndicator(
                                progress = { (hud.hp.toFloat() / hud.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                color = if (hud.hp < hud.maxHp * 0.3f) SignalCrimson else EmeraldHealth,
                                trackColor = Color(0x33FFFFFF)
                            )
                            LinearProgressIndicator(
                                progress = { if (hud.mode == VehicleMode.FOOT) hud.stamina else hud.nitro },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                color = if (hud.mode == VehicleMode.FOOT) SolarGold else AeroCyan,
                                trackColor = Color(0x28FFFFFF)
                            )
                        }
                    }

                    // Compact coordinates in km + weather warning
                    val kmX = hud.worldX / 1000.0
                    val kmZ = hud.worldZ / 1000.0
                    Text(
                        text = String.format("%.1f, %.1f km%s", kmX, kmZ, if (hud.weather != WeatherType.CLEAR) " · ${hud.weather.label}" else ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }
            }

            // Right: Action icon dock (all unsized IconButtons >= 48dp!)
            Surface(
                color = ObsidianGlass,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, HairlineLight)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenMap, modifier = Modifier.testTag("hud_map_button")) {
                        Icon(Icons.Filled.Map, contentDescription = "Atlas Map", tint = AeroCyan, modifier = Modifier.size(21.dp))
                    }
                    IconButton(onClick = onOpenCraft, modifier = Modifier.testTag("hud_craft_button")) {
                        Icon(Icons.Filled.Build, contentDescription = "Craft & Upgrades", tint = HorizonAmber, modifier = Modifier.size(21.dp))
                    }
                    IconButton(onClick = onOpenGarage, modifier = Modifier.testTag("hud_garage_button")) {
                        Icon(Icons.Filled.DirectionsCar, contentDescription = "Fleet & Livery", tint = TextPrimary, modifier = Modifier.size(21.dp))
                    }
                    IconButton(onClick = onOpenSocial, modifier = Modifier.testTag("hud_social_button")) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Groups, contentDescription = "Multiplayer", tint = AeroCyan, modifier = Modifier.size(21.dp))
                            if (peerCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-4).dp)
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(HorizonAmber),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("$peerCount", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold), color = ObsidianBg)
                                }
                            }
                        }
                    }
                    IconButton(onClick = onToggleMute, modifier = Modifier.testTag("hud_mute_button")) {
                        Icon(
                            if (isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            contentDescription = "Audio",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("hud_signout_button")) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out", tint = SignalCrimson, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        // --- BOSS BAR (when near a regional Colossus) ---
        AnimatedVisibility(
            visible = hud.nearbyBossName != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Surface(
                color = ObsidianGlassStrong,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.7f)),
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.7f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = (hud.nearbyBossName ?: "").uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            color = SignalCrimson
                        )
                        Text(
                            text = "${hud.nearbyBossHp} / ${hud.nearbyBossMaxHp}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (hud.nearbyBossMaxHp > 0) (hud.nearbyBossHp.toFloat() / hud.nearbyBossMaxHp).coerceIn(0f, 1f) else 0f
                        },
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                        color = SignalCrimson,
                        trackColor = Color(0x33FFFFFF)
                    )
                }
            }
        }

        // --- BOTTOM CENTER: CONTEXTUAL INTERACT + TELEMETRY ---
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Contextual Interact / Enter / Exit Vehicle button
            val prompt = hud.interactPrompt
            if (prompt != null) {
                val accent = when (prompt.kind) {
                    InteractKind.VEHICLE_SUV, InteractKind.VEHICLE_COUPE, InteractKind.AIRCRAFT_PLANE -> HorizonAmber
                    InteractKind.WAYSTONE, InteractKind.CRYSTAL -> AeroCyan
                    else -> SolarGold
                }
                Surface(
                    color = ObsidianGlassStrong,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.5.dp, accent),
                    modifier = Modifier
                        .height(48.dp)
                        .clickable { onInteract() }
                        .testTag("interact_prompt_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when (prompt.kind) {
                                InteractKind.AIRCRAFT_PLANE -> Icons.Filled.Flight
                                InteractKind.VEHICLE_SUV, InteractKind.VEHICLE_COUPE -> Icons.Filled.DirectionsCar
                                else -> Icons.Filled.MyLocation
                            },
                            contentDescription = prompt.actionLabel,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${prompt.actionLabel.uppercase()}  ·  ${prompt.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Motorsport / Cockpit Telemetry Readout (Driving / Flying / Gliding)
            if (hud.mode != VehicleMode.FOOT) {
                Surface(
                    color = ObsidianGlassStrong,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, HairlineLight)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${hud.speedKmh}",
                                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp),
                                color = if (hud.driftActive) SignalCrimson else HorizonAmber
                            )
                            Text("KM/H", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        if (hud.mode == VehicleMode.PLANE || hud.mode == VehicleMode.GLIDER) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${hud.altitudeM}m",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (hud.nearStall) SignalCrimson else AeroCyan
                                )
                                Text(if (hud.nearStall) "STALL!" else "ALT", style = MaterialTheme.typography.labelSmall, color = if (hud.nearStall) SignalCrimson else TextSecondary)
                            }
                            if (hud.mode == VehicleMode.PLANE) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${hud.throttlePct}%", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                                    Text("THR", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                            }
                        } else if (hud.driftActive) {
                            Text("DRIFT", style = MaterialTheme.typography.labelLarge, color = SignalCrimson)
                        }
                    }
                }
            } else if (hud.activeSwarmCount > 0) {
                Surface(
                    color = ObsidianGlass,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "SWARM ACTIVE · ${hud.activeSwarmCount}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = SignalCrimson,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RadarMinimap(hud: HudSnapshot, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.clip(CircleShape).background(ObsidianGlassStrong)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f - 2f

        // Range rings
        drawCircle(color = Color(0x28FFFFFF), radius = r * 0.55f, center = c, style = Stroke(1f))
        drawCircle(color = Color(0x552EC4B6), radius = r, center = c, style = Stroke(2.2f))

        // Entities
        for (dot in hud.radarDots) {
            val pt = Offset(c.x + dot.dx * (r - 6f), c.y - dot.dz * (r - 6f))
            val (col, rad) = when (dot.kind) {
                RadarDotKind.PEER -> AeroCyan to 4.5f
                RadarDotKind.ENEMY -> SignalCrimson to 3.5f
                RadarDotKind.BOSS -> SignalCrimson to 6.5f
                RadarDotKind.VEHICLE -> HorizonAmber to 4.5f
                RadarDotKind.WAYSTONE -> Color(0xFF6EF0E2) to 5f
                RadarDotKind.BEACON -> SolarGold to 5f
            }
            drawCircle(color = col, radius = rad, center = pt)
        }

        // Player arrow at center
        val arrow = Path().apply {
            moveTo(c.x, c.y - 6f)
            lineTo(c.x - 4.5f, c.y + 5f)
            lineTo(c.x + 4.5f, c.y + 5f)
            close()
        }
        drawPath(arrow, color = Color.White)
    }
}
