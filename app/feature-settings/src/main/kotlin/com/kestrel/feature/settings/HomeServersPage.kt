// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.HomeServerType

/**
 * Settings -> Home Servers (Phone + Android TV).
 * Connect Jellyfin, Emby, Plex, Komga/Kavita, and WebDAV servers via Password, Token,
 * LAN Auto-Discovery, or TV Quick Connect / PIN pairing.
 */
@Composable
fun HomeServersPage(
    isTv: Boolean = false,
    onBack: () -> Unit,
    viewModel: KestrelNextViewModel = hiltViewModel()
) {
    val servers by viewModel.homeServers.collectAsState()
    val ui by viewModel.homeServerUi.collectAsState()
    val colors = KestrelTheme.colors

    var selectedType by remember { mutableStateOf(HomeServerType.JELLYFIN) }
    var serverName by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("http://192.168.1.10:8096") }
    var username by remember { mutableStateOf("") }
    var passwordOrToken by remember { mutableStateOf("") }
    var useTokenDirectly by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = if (isTv) 32.dp else 16.dp, vertical = if (isTv) 22.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = if (isTv) Modifier.tvFocusable() else Modifier) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Home Servers", color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Jellyfin, Emby, Plex, Komga/Kavita & WebDAV", color = colors.textSecondary, fontSize = 12.sp)
                    }
                }
                OutlinedButton(
                    onClick = { viewModel.scanLanServers() },
                    enabled = !ui.isScanningLan,
                    modifier = if (isTv) Modifier.tvFocusable() else Modifier
                ) {
                    Icon(Icons.Outlined.Radar, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (ui.isScanningLan) "Scanning..." else "Scan LAN")
                }
            }
        }

        ui.notice?.let { msg -> item { Text(msg, color = Color(0xFF4ADE80), fontSize = 13.sp) } }
        ui.error?.let { err -> item { Text(err, color = Color(0xFFF87171), fontSize = 13.sp) } }

        // Discovered LAN servers
        if (ui.discoveredLan.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Discovered on Local Network", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    ui.discoveredLan.forEach { found ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceLow)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                .then(if (isTv) Modifier.tvFocusable() else Modifier)
                                .clickable {
                                    selectedType = found.type
                                    serverName = found.name
                                    serverUrl = found.address
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${found.name} (${found.type.displayName})", color = colors.textPrimary)
                            Text(found.address, color = colors.accent, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Add Server Form
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceLow)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Add Media Server", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(HomeServerType.entries) { type ->
                        val active = selectedType == type
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) colors.accent else colors.surface)
                                .then(if (isTv) Modifier.tvFocusable() else Modifier)
                                .clickable {
                                    selectedType = type
                                    serverUrl = "http://192.168.1.10:${type.defaultPort}"
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(type.displayName, color = if (active) Color.White else colors.textPrimary, fontSize = 12.sp)
                        }
                    }
                }

                OutlinedTextField(
                    value = serverName,
                    onValueChange = { serverName = it },
                    label = { Text("Server Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Server Address (http://IP:PORT or https://domain)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = passwordOrToken,
                    onValueChange = { passwordOrToken = it },
                    label = { Text(if (useTokenDirectly || selectedType == HomeServerType.PLEX) "API / Access Token" else "Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            viewModel.addHomeServer(serverName, selectedType, serverUrl, username, passwordOrToken, useTokenDirectly)
                        },
                        enabled = !ui.isConnecting,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = if (isTv) Modifier.tvFocusable() else Modifier
                    ) {
                        Text(if (ui.isConnecting) "Connecting..." else "Connect Server")
                    }
                    if (selectedType == HomeServerType.JELLYFIN || selectedType == HomeServerType.PLEX) {
                        OutlinedButton(
                            onClick = { viewModel.startQuickConnect(selectedType, serverUrl) },
                            modifier = if (isTv) Modifier.tvFocusable() else Modifier
                        ) {
                            Text("Quick Connect / TV PIN")
                        }
                    }
                }

                ui.activeQuickConnect?.let { qc ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Enter Code on Server: ${qc.code}", color = colors.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        qc.verificationUrl?.let { Text("Approve at: $it", color = colors.textSecondary, fontSize = 12.sp) }
                        Button(
                            onClick = { viewModel.completeQuickConnect(serverName, selectedType, serverUrl) },
                            modifier = if (isTv) Modifier.tvFocusable() else Modifier
                        ) {
                            Text("I've Approved the Code")
                        }
                    }
                }
            }
        }

        // Connected Servers List
        items(servers, key = { it.id }) { srv ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceLow)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(srv.name, color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${srv.type.displayName} · ${srv.baseUrl} · ${srv.lastLatencyMs ?: 0}ms",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = srv.isEnabled, onCheckedChange = { viewModel.toggleServer(srv.id, it) })
                        IconButton(onClick = { viewModel.removeServer(srv.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", tint = Color(0xFFF87171))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Direct Play", color = colors.textSecondary, fontSize = 13.sp)
                    Switch(
                        checked = srv.preferDirectPlay,
                        onCheckedChange = { viewModel.updateServerPlayback(srv.id, it, srv.maxBitrateMbps) }
                    )
                    Text("Max ${srv.maxBitrateMbps} Mbps", color = colors.textSecondary, fontSize = 12.sp)
                }
                if (srv.libraries.isNotEmpty()) {
                    Text("Active Libraries", color = colors.textSecondary, fontSize = 12.sp)
                    srv.libraries.forEach { lib ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${lib.name} (${lib.collectionType})", color = colors.textPrimary, fontSize = 13.sp)
                            Switch(
                                checked = lib.isEnabled,
                                onCheckedChange = { viewModel.toggleServerLibrary(srv.id, lib.id, it) }
                            )
                        }
                    }
                }
            }
        }
    }
}
