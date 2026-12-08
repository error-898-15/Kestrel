// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import com.kestrel.domain.model.IntegrationAccount

/**
 * Settings -> Integrations & Kestrel Auth (Phone + Android TV).
 * Connects TMDB, AniList, Trakt, MAL, Simkl, OMDb, TVDB, Fanart.tv & MDBList
 * for rich metadata, YouTube trailers, and automatic two-way rating sync.
 */
@Composable
fun IntegrationsAndAuthPage(
    isTv: Boolean = false,
    onBack: () -> Unit,
    viewModel: KestrelNextViewModel = hiltViewModel()
) {
    val accounts by viewModel.integrationAccounts.collectAsState()
    val ui by viewModel.integrationsUi.collectAsState()
    val colors = KestrelTheme.colors

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = if (isTv) 32.dp else 16.dp, vertical = if (isTv) 22.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = if (isTv) Modifier.tvFocusable() else Modifier) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Integrations & Kestrel Auth", color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Metadata, trailers & two-way rating sync across TMDB, AniList, Trakt & more", color = colors.textSecondary, fontSize = 12.sp)
                }
            }
        }

        ui.notice?.let { msg -> item { Text(msg, color = Color(0xFF4ADE80), fontSize = 13.sp) } }
        ui.error?.let { err -> item { Text(err, color = Color(0xFFF87171), fontSize = 13.sp) } }

        ui.activeDeviceAuth?.let { session ->
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceHigh)
                        .border(1.dp, colors.accent, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Kestrel Auth · ${session.service.displayName} Pairing", color = colors.textPrimary, fontWeight = FontWeight.Bold)
                    Text("Open ${session.verificationUrl} and enter code:", color = colors.textSecondary, fontSize = 13.sp)
                    Text(session.userCode, color = colors.accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = { viewModel.confirmIntegrationDeviceAuth() },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = if (isTv) Modifier.tvFocusable() else Modifier
                    ) {
                        Text("Confirm Device Authorization")
                    }
                }
            }
        }

        items(accounts, key = { it.service.name }) { acc ->
            IntegrationServiceCard(
                account = acc,
                isTv = isTv,
                onSaveCredentials = { key, token, user ->
                    viewModel.saveIntegrationCredentials(acc.service, key, token, user)
                },
                onStartDeviceAuth = { viewModel.startIntegrationDeviceAuth(acc.service) },
                onDisconnect = { viewModel.disconnectIntegration(acc.service) },
                onUpdateToggles = { ratings, history, meta, trailers ->
                    viewModel.updateIntegrationToggles(acc.service, ratings, history, meta, trailers)
                }
            )
        }
    }
}

@Composable
private fun IntegrationServiceCard(
    account: IntegrationAccount,
    isTv: Boolean,
    onSaveCredentials: (String, String, String) -> Unit,
    onStartDeviceAuth: () -> Unit,
    onDisconnect: () -> Unit,
    onUpdateToggles: (Boolean, Boolean, Boolean, Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    var apiKey by remember(account.service, account.apiKey) { mutableStateOf(account.apiKey) }
    var accessToken by remember(account.service, account.accessToken) { mutableStateOf(account.accessToken) }
    var expanded by remember { mutableStateOf(false) }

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
                Text(account.service.displayName, color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                val caps = buildList {
                    if (account.service.supportsMetadata) add("Metadata")
                    if (account.service.supportsTrailers) add("Trailers")
                    if (account.service.supportsRatingSync) add("Rating Sync")
                }.joinToString(" · ")
                Text(
                    if (account.isConnected) "Connected (${account.username}) · $caps" else "Not Connected · $caps",
                    color = if (account.isConnected) Color(0xFF4ADE80) else colors.textSecondary,
                    fontSize = 12.sp
                )
            }
            OutlinedButton(
                onClick = { expanded = !expanded },
                modifier = if (isTv) Modifier.tvFocusable() else Modifier
            ) {
                Text(if (expanded) "Close" else "Configure")
            }
        }

        if (expanded) {
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key / Client ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = accessToken,
                onValueChange = { accessToken = it },
                label = { Text("OAuth Access Token / Bearer Token (optional for read-only)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onSaveCredentials(apiKey, accessToken, account.username) },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    modifier = if (isTv) Modifier.tvFocusable() else Modifier
                ) {
                    Text("Save & Connect")
                }
                if (account.service.supportsDeviceAuth) {
                    OutlinedButton(
                        onClick = onStartDeviceAuth,
                        modifier = if (isTv) Modifier.tvFocusable() else Modifier
                    ) {
                        Text("TV Device Code")
                    }
                }
                if (account.isConnected) {
                    OutlinedButton(onClick = onDisconnect) {
                        Text("Disconnect", color = Color(0xFFF87171))
                    }
                }
            }

            if (account.service.supportsRatingSync) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-sync my Kestrel ratings", color = colors.textPrimary, fontSize = 13.sp)
                    Switch(
                        checked = account.autoSyncRatings,
                        onCheckedChange = {
                            onUpdateToggles(it, account.autoSyncWatchHistory, account.useForMetadata, account.useForTrailers)
                        }
                    )
                }
            }
            if (account.service.supportsTrailers) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Fetch official trailers", color = colors.textPrimary, fontSize = 13.sp)
                    Switch(
                        checked = account.useForTrailers,
                        onCheckedChange = {
                            onUpdateToggles(account.autoSyncRatings, account.autoSyncWatchHistory, account.useForMetadata, it)
                        }
                    )
                }
            }
        }
    }
}
