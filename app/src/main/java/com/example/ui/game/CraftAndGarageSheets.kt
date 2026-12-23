package com.example.ui.game

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.PlayerProfile
import com.example.data.model.RemotePlayer
import com.example.data.model.VehicleMode
import com.example.data.model.WorldBeacon
import com.example.data.model.WorldBossState
import com.example.data.model.WorldConstants
import com.example.ui.theme.AeroCyan
import com.example.ui.theme.EmeraldHealth
import com.example.ui.theme.HairlineLight
import com.example.ui.theme.HorizonAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianGlassStrong
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SolarGold
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun CraftSheet(
    profile: PlayerProfile,
    upgrades: List<CraftUpgradeItem>,
    onCraftUpgrade: (String) -> Unit,
    onCraftMedkit: () -> Unit,
    onCraftFuel: () -> Unit,
    onTriggerSwarm: () -> Unit,
    onClose: () -> Unit
) {
    SheetFrame(title = "CAMPFIRE · CRAFT & UPGRADES", accent = HorizonAmber, onClose = onClose) {
        // Live Resource Ribbon
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ResourcePill("WOOD", profile.wood, Color(0xFF8AC926))
            ResourcePill("STONE", profile.stone, Color(0xFFA7B8C8))
            ResourcePill("CRYS", profile.crystal, AeroCyan)
            ResourcePill("SCRAP", profile.scrap, HorizonAmber)
            ResourcePill("FUEL", profile.fuel, SolarGold)
        }

        Spacer(Modifier.height(12.dp))

        // Quick Consumables & Swarm Flare
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onCraftMedkit,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldHealth, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("craft_medkit_button")
            ) {
                Icon(Icons.Filled.MedicalServices, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("MEDKIT", style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = onCraftFuel,
                colors = ButtonDefaults.buttonColors(containerColor = SolarGold, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("craft_fuel_button")
            ) {
                Icon(Icons.Filled.LocalGasStation, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("+60 FUEL", style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = onTriggerSwarm,
                colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = TextPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(48.dp).testTag("launch_swarm_button")
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("SWARM", style = MaterialTheme.typography.labelLarge)
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.height(220.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(upgrades) { item ->
                val canAfford = profile.wood >= item.woodCost &&
                    profile.stone >= item.stoneCost &&
                    profile.crystal >= item.crystalCost &&
                    profile.scrap >= item.scrapCost
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (canAfford) HorizonAmber.copy(alpha = 0.6f) else HairlineLight)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${item.title} · Lv.${item.level}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(item.subtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            val costText = buildList {
                                if (item.woodCost > 0) add("${item.woodCost}W")
                                if (item.stoneCost > 0) add("${item.stoneCost}St")
                                if (item.crystalCost > 0) add("${item.crystalCost}C")
                                if (item.scrapCost > 0) add("${item.scrapCost}Sc")
                            }.joinToString(" · ")
                            Text("Cost: $costText", style = MaterialTheme.typography.labelSmall, color = if (canAfford) SolarGold else SignalCrimson)
                        }
                        Button(
                            onClick = { onCraftUpgrade(item.id) },
                            enabled = canAfford,
                            colors = ButtonDefaults.buttonColors(containerColor = HorizonAmber, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp).testTag("upgrade_${item.id}_button")
                        ) {
                            Text("UPGRADE", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GarageSheet(
    profile: PlayerProfile,
    onSummonVehicle: (VehicleMode) -> Unit,
    onPickLivery: (String) -> Unit,
    onClose: () -> Unit
) {
    SheetFrame(title = "FLEET & LIVERY GARAGE", accent = AeroCyan, onClose = onClose) {
        Text("CALL VEHICLE OR AIRCRAFT TO YOUR LOCATION", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FleetCard("Rally SUV", "Off-road 4×4 · Drift", Icons.Filled.DirectionsCar, HorizonAmber, Modifier.weight(1f), "summon_suv") {
                onSummonVehicle(VehicleMode.SUV)
            }
            FleetCard("Apex Coupe", "275+ km/h Street", Icons.Filled.DirectionsCar, AeroCyan, Modifier.weight(1f), "summon_coupe") {
                onSummonVehicle(VehicleMode.COUPE)
            }
            FleetCard("Bush Plane", "Airfield & Sky", Icons.Filled.Flight, SolarGold, Modifier.weight(1f), "summon_plane") {
                onSummonVehicle(VehicleMode.PLANE)
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("PAINT & SUIT ACCENT", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            WorldConstants.LIVERY_COLORS.forEach { hex ->
                val c = try { Color(android.graphics.Color.parseColor(hex)) } catch (_: Exception) { HorizonAmber }
                val selected = profile.vehicleAccentHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (selected) Color.White else Color.Transparent)
                        .clickable { onPickLivery(hex) }
                        .padding(if (selected) 4.dp else 6.dp)
                        .clip(CircleShape)
                        .background(c)
                        .testTag("livery_${hex.removePrefix("#")}")
                )
            }
        }
    }
}

@Composable
fun SocialSheet(
    myUid: String,
    sectorKey: String,
    peers: List<RemotePlayer>,
    bosses: List<WorldBossState>,
    beacons: List<WorldBeacon>,
    onDeleteBeacon: (String) -> Unit,
    onClose: () -> Unit
) {
    SheetFrame(title = "LIVE WORLD · SECTOR $sectorKey", accent = AeroCyan, onClose = onClose) {
        LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("NEARBY PLAYERS (${peers.size})", style = MaterialTheme.typography.labelLarge, color = AeroCyan)
            }
            if (peers.isEmpty()) {
                item {
                    Text("No other pilots in this 10km sector yet. Drop a Sky Beacon from the Atlas Map to rally friends!", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            } else {
                items(peers) { rp ->
                    Surface(color = ObsidianSurface, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, HairlineLight)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(rp.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("${VehicleMode.fromRaw(rp.mode).label} · ${(rp.x / 1000).toInt()}, ${(rp.z / 1000).toInt()} km", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            Text("HP ${rp.hp}", style = MaterialTheme.typography.labelMedium, color = EmeraldHealth)
                        }
                    }
                }
            }

            if (beacons.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("ACTIVE SKY BEACONS (${beacons.size})", style = MaterialTheme.typography.labelLarge, color = SolarGold)
                }
                items(beacons) { b ->
                    Surface(color = ObsidianSurface, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SolarGold.copy(alpha = 0.4f))) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(b.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("by ${b.ownerName} · ${(b.x / 1000).toInt()}, ${(b.z / 1000).toInt()} km", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            if (b.ownerUid == myUid && b.id.isNotBlank()) {
                                IconButton(onClick = { onDeleteBeacon(b.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Recall beacon", tint = SignalCrimson)
                                }
                            }
                        }
                    }
                }
            }

            if (bosses.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("WORLD BOSS RAIDS", style = MaterialTheme.typography.labelLarge, color = SignalCrimson)
                }
                items(bosses) { boss ->
                    Surface(color = ObsidianSurface, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.4f))) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(boss.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("Last hit: ${boss.lastAttackerName} · Defeated ${boss.defeatedCount}×", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            Text("${boss.hp}/${boss.maxHp}", style = MaterialTheme.typography.labelMedium, color = SignalCrimson)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FleetCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.65f)),
        modifier = modifier.clickable { onClick() }.testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(6.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
    }
}

@Composable
private fun ResourcePill(label: String, count: Long, color: Color) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("$count", style = MaterialTheme.typography.labelLarge, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
    }
}

@Composable
private fun SheetFrame(
    title: String,
    accent: Color,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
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
                .padding(18.dp)
                .fillMaxWidth(0.92f)
                .clickable(enabled = false) {}
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = accent)
                    IconButton(onClick = onClose, modifier = Modifier.testTag("close_sheet_button")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextPrimary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}
