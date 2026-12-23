package com.example.ui.game

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.HudSnapshot
import com.example.data.model.RemotePlayer
import com.example.data.model.WaystoneDef
import com.example.data.model.WorldBeacon
import com.example.data.model.WorldConstants
import com.example.game.world.WorldNoise
import com.example.ui.theme.AeroCyan
import com.example.ui.theme.HairlineLight
import com.example.ui.theme.HorizonAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianGlassStrong
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SolarGold
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AtlasMapSheet(
    hud: HudSnapshot,
    peers: List<RemotePlayer>,
    beacons: List<WorldBeacon>,
    discoveredWaystones: List<String>,
    onWarp: (WaystoneDef) -> Unit,
    onDropBeacon: (String) -> Unit,
    onClose: () -> Unit
) {
    var mapBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var beaconLabel by remember { mutableStateOf("") }

    // Generate true procedural 2000x3000km continent preview from the exact WorldNoise seed!
    LaunchedEffect(Unit) {
        val bmp = withContext(Dispatchers.Default) {
            val w = 120
            val h = 180
            val pixels = IntArray(w * h)
            for (py in 0 until h) {
                val wz = -WorldConstants.HALF_HEIGHT_M + (py.toDouble() / (h - 1)) * (2.0 * WorldConstants.HALF_HEIGHT_M)
                for (px in 0 until w) {
                    val wx = -WorldConstants.HALF_WIDTH_M + (px.toDouble() / (w - 1)) * (2.0 * WorldConstants.HALF_WIDTH_M)
                    pixels[py * w + px] = WorldNoise.mapRgbFor(wx, wz)
                }
            }
            Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
        mapBitmap = bmp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable { onClose() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = ObsidianGlassStrong,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, HairlineLight),
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(0.95f)
                .clickable(enabled = false) {}
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("ATLAS CONTINENT MAP", style = MaterialTheme.typography.headlineMedium, color = HorizonAmber)
                        Text("2,000 × 3,000 km · Sector ${hud.sectorKey}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("close_map_button")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close map", tint = TextPrimary)
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Procedural biome continent map
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianSurface)
                    ) {
                        mapBitmap?.let {
                            Image(
                                bitmap = it,
                                contentDescription = "Procedural 2000x3000km continent map",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            fun toPt(wx: Double, wz: Double): Offset {
                                val nx = ((wx + WorldConstants.HALF_WIDTH_M) / (2.0 * WorldConstants.HALF_WIDTH_M)).toFloat()
                                val nz = ((wz + WorldConstants.HALF_HEIGHT_M) / (2.0 * WorldConstants.HALF_HEIGHT_M)).toFloat()
                                return Offset(nx * size.width, nz * size.height)
                            }
                            WorldConstants.WAYSTONES.forEach { ws ->
                                drawCircle(AeroCyan, 5.dp.toPx(), toPt(ws.x, ws.z))
                            }
                            WorldConstants.BOSS_DEFS.forEach { (_, coords) ->
                                drawCircle(SignalCrimson, 6.dp.toPx(), toPt(coords.first, coords.second))
                            }
                            beacons.forEach { b ->
                                drawCircle(SolarGold, 4.5.dp.toPx(), toPt(b.x, b.z))
                            }
                            peers.forEach { p ->
                                drawCircle(Color.Cyan, 4.5.dp.toPx(), toPt(p.x, p.z))
                            }
                            val me = toPt(hud.worldX, hud.worldZ)
                            drawCircle(Color.White, 6.5.dp.toPx(), me)
                            drawCircle(HorizonAmber, 4.dp.toPx(), me)
                        }
                    }

                    // Waystone fast-travel list + beacon flare drop
                    Column(modifier = Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("FAST-TRAVEL WAYSTONES", style = MaterialTheme.typography.labelLarge, color = AeroCyan)
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false).height(220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(WorldConstants.WAYSTONES) { ws ->
                                val discovered = discoveredWaystones.contains(ws.id) || ws.id == "RIDGEVIEW"
                                Surface(
                                    color = if (discovered) ObsidianSurface else Color(0x55131D26),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (discovered) AeroCyan.copy(alpha = 0.5f) else HairlineLight),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onWarp(ws) }
                                        .testTag("warp_${ws.id.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ws.name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                                            Text(
                                                "${ws.biome.displayName} · ${(ws.x / 1000).toInt()}, ${(ws.z / 1000).toInt()} km",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary
                                            )
                                        }
                                        Icon(Icons.Filled.LocationOn, contentDescription = "Warp", tint = if (discovered) AeroCyan else HorizonAmber, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = beaconLabel,
                            onValueChange = { if (it.length <= 40) beaconLabel = it },
                            label = { Text("Sky Beacon Label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("beacon_label_input")
                        )
                        Button(
                            onClick = {
                                onDropBeacon(beaconLabel)
                                beaconLabel = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = HorizonAmber, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("drop_beacon_button")
                        ) {
                            Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("DROP BEACON FLARE", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
