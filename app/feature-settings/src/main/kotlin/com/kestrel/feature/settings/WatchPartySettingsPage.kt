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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.CrystalGlassCard
import com.kestrel.core.designsystem.CrystalGlassCircleButton
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.domain.model.WatchPartyUiState

@Composable
fun WatchPartySettingsPage(
    partyState: WatchPartyUiState,
    savedRelayUrl: String,
    onBack: () -> Unit,
    onJoinParty: (String) -> Unit,
    onCreateParty: () -> Unit,
    onLeaveParty: () -> Unit,
    onSaveRelayUrl: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    var codeInput by remember { mutableStateOf("") }
    var relayInput by remember(savedRelayUrl) { mutableStateOf(savedRelayUrl) }
    var relaySavedNotice by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = navClearance + 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "wp_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CrystalGlassCircleButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary,
                    onClick = onBack
                )
                Column {
                    Text("Watch Party", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Text("Join friends with a party code & chat live", fontSize = 12.5.sp, color = colors.textSecondary)
                }
            }
        }

        if (partyState.isInParty) {
            item(key = "wp_active") {
                CrystalGlassCard(elevated = true, tintOverride = colors.accent) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Active Watch Party", fontSize = 13.sp, color = colors.accent, fontWeight = FontWeight.Bold)
                        Text(
                            text = partyState.roomCode.orEmpty().chunked(1).joinToString("  "),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "${partyState.participants.size} of ${partyState.maxSeats} seats • Open any video to watch & chat together",
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                        Button(
                            onClick = onLeaveParty,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.statusError, contentColor = colors.onAccent),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Leave Party", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item(key = "wp_join") {
            CrystalGlassCard(elevated = true) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Join a Party", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Text(
                        text = "Enter the 6-character code shared by your friend, then open any movie or episode to sync & chat.",
                        fontSize = 12.5.sp,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { next ->
                            codeInput = next.uppercase().filter { it.isLetterOrDigit() }.take(6)
                        },
                        singleLine = true,
                        placeholder = { Text("Enter 6-character code (e.g. WCHM5V)", color = colors.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onJoinParty(codeInput) },
                            enabled = codeInput.length == 6,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                        ) {
                            Text("Join Party", fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceHigh.copy(alpha = 0.72f))
                                .border(1.dp, colors.borderStrong, RoundedCornerShape(14.dp))
                                .clickable(onClick = onCreateParty),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Outlined.Group, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                Text("Host Room", fontWeight = FontWeight.SemiBold, color = colors.textPrimary, fontSize = 13.5.sp)
                            }
                        }
                    }
                    partyState.statusMessage?.takeIf { it.isNotBlank() }?.let { statusText ->
                        Text(statusText, fontSize = 12.sp, color = colors.accent)
                    }
                }
            }
        }

        // Optional Custom GitHub / Cloudflare Worker WebSocket Relay
        item(key = "wp_relay") {
            CrystalGlassCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Link, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                        Text("Custom WebSocket Relay (Optional)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    }
                    Text(
                        text = "Works automatically using the built-in free relay. Leave blank for default, or enter your own GitHub-deployed Cloudflare Worker wss:// URL.",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = relayInput,
                        onValueChange = {
                            relayInput = it
                            relaySavedNotice = false
                        },
                        singleLine = true,
                        placeholder = { Text("wss://your-kestrel-relay.workers.dev", color = colors.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        )
                    )
                    Button(
                        onClick = {
                            onSaveRelayUrl(relayInput)
                            relaySavedNotice = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceHigh, contentColor = colors.textPrimary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (relaySavedNotice) "Relay Saved" else "Save Relay Server", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
