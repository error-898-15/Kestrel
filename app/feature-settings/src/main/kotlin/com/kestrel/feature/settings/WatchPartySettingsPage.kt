// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.CrystalGlassCard
import com.kestrel.core.designsystem.CrystalGlassCircleButton
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.domain.model.PublicWatchPartyRoom
import com.kestrel.domain.model.WatchPartyUiState

@Composable
fun WatchPartySettingsPage(
    partyState: WatchPartyUiState,
    savedRelayUrl: String,
    onBack: () -> Unit,
    onJoinParty: (String) -> Unit,
    onCreateParty: (roomName: String, isPublic: Boolean) -> Unit,
    onLeaveParty: () -> Unit,
    onRefreshPublicRooms: () -> Unit,
    onSendChat: (String) -> Unit,
    onSaveRelayUrl: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    val context = LocalContext.current
    val navClearance = kestrelNavClearance()
    var codeInput by remember { mutableStateOf("") }
    var partyNameInput by remember { mutableStateOf("") }
    var hostIsPublic by remember { mutableStateOf(true) }
    var expandedPublicCode by remember { mutableStateOf<String?>(null) }
    var chatInput by remember { mutableStateOf("") }
    var copiedCode by remember { mutableStateOf(false) }
    var relayInput by remember(savedRelayUrl) { mutableStateOf(savedRelayUrl) }
    var relaySavedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshPublicRooms()
    }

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
                    Text("Host Public or Private rooms, browse live codes & chat", fontSize = 12.5.sp, color = colors.textSecondary)
                }
            }
        }

        // ACTIVE PARTY CARD + LIVE CHAT RIGHT HERE
        if (partyState.isInParty) {
            item(key = "wp_active") {
                val roomCode = partyState.roomCode.orEmpty()
                CrystalGlassCard(elevated = true, tintOverride = colors.accent) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = partyState.roomName.ifBlank { "Active Watch Party" },
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${partyState.participants.size} of ${partyState.maxSeats} people in this party",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (partyState.isPublic) colors.accent.copy(alpha = 0.20f)
                                        else colors.surfaceHigh
                                    )
                                    .border(
                                        0.8.dp,
                                        if (partyState.isPublic) colors.accent else colors.borderSubtle,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (partyState.isPublic) Icons.Outlined.Public else Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = if (partyState.isPublic) colors.accent else colors.textSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (partyState.isPublic) "Public" else "Private",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (partyState.isPublic) colors.accent else colors.textPrimary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = roomCode.chunked(1).joinToString("  "),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.textPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Kestrel Watch Party", roomCode))
                                        copiedCode = true
                                    }
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy Code", tint = colors.accent)
                                }
                                IconButton(
                                    onClick = {
                                        val shareText = "Join my Kestrel Watch Party \"${partyState.roomName.ifBlank { "Watch Party" }}\" with code: $roomCode"
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(intent, "Share Party Code"))
                                        }
                                    }
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = "Share Code", tint = colors.textPrimary)
                                }
                            }
                        }
                        if (copiedCode) {
                            Text("Party code copied to clipboard!", fontSize = 11.5.sp, color = colors.statusSuccess)
                        }

                        // Live Members Row
                        if (partyState.participants.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                partyState.participants.take(6).forEach { member ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.surfaceHigh.copy(alpha = 0.75f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = if (member.isHost) "${member.displayName} (Host)" else member.displayName,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.textPrimary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.5f))

                        // Built-in Live Chat inside Party Lobby
                        Text("Live Party Chat", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.canvas.copy(alpha = 0.55f))
                                .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (partyState.messages.isEmpty()) {
                                Text(
                                    text = "Say hello! Everyone in this room sees messages live.",
                                    fontSize = 12.sp,
                                    color = colors.textMuted
                                )
                            } else {
                                partyState.messages.takeLast(8).forEach { msg ->
                                    val isMe = msg.senderId == partyState.localUserId
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isMe) colors.accent.copy(alpha = 0.22f) else colors.surfaceHigh)
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = if (isMe) "You" else msg.senderName,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isMe) colors.accent else colors.textSecondary
                                            )
                                            Text(
                                                text = msg.text,
                                                fontSize = 12.5.sp,
                                                color = colors.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = chatInput,
                                    onValueChange = { chatInput = it.take(240) },
                                    singleLine = true,
                                    placeholder = { Text("Type a message...", fontSize = 12.sp, color = colors.textMuted) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(if (chatInput.isNotBlank()) colors.accent else colors.surfaceHigh)
                                        .clickable(enabled = chatInput.isNotBlank()) {
                                            onSendChat(chatInput)
                                            chatInput = ""
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.Send,
                                        contentDescription = "Send",
                                        tint = if (chatInput.isNotBlank()) colors.onAccent else colors.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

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

        // HOST NEW PARTY CARD (Party Name + Public / Private Toggle!)
        item(key = "wp_host") {
            CrystalGlassCard(elevated = true) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Create a Watch Party", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    OutlinedTextField(
                        value = partyNameInput,
                        onValueChange = { partyNameInput = it.take(40) },
                        singleLine = true,
                        label = { Text("Party Name", fontSize = 12.sp) },
                        placeholder = { Text("e.g. Anime Night, Naruto Watch Party...", color = colors.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        )
                    )

                    // Public vs Private Room Mode Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PartyVisibilityChoiceCard(
                            title = "Public",
                            subtitle = "Visible live to all users",
                            icon = Icons.Outlined.Public,
                            selected = hostIsPublic,
                            onClick = { hostIsPublic = true },
                            modifier = Modifier.weight(1f)
                        )
                        PartyVisibilityChoiceCard(
                            title = "Private",
                            subtitle = "Invite code only",
                            icon = Icons.Outlined.Lock,
                            selected = !hostIsPublic,
                            onClick = { hostIsPublic = false },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Button(
                        onClick = {
                            onCreateParty(partyNameInput.trim(), hostIsPublic)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                    ) {
                        Icon(
                            imageVector = if (hostIsPublic) Icons.Outlined.Public else Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (hostIsPublic) "Host Public Party" else "Host Private Party",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // JOIN BY CODE CARD
        item(key = "wp_join") {
            CrystalGlassCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Join with Party Code", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Text(
                        text = "Enter a private invite code or any public party code to join & chat live.",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { next ->
                                codeInput = next.uppercase().filter { it.isLetterOrDigit() }.take(6)
                            },
                            singleLine = true,
                            placeholder = { Text("6-char code (e.g. WCHM5V)", color = colors.textMuted, fontSize = 13.sp) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary
                            )
                        )
                        Button(
                            onClick = { onJoinParty(codeInput) },
                            enabled = codeInput.length == 6,
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                        ) {
                            Text("Join", fontWeight = FontWeight.Bold)
                        }
                    }
                    partyState.statusMessage?.takeIf { it.isNotBlank() }?.let { statusText ->
                        Text(statusText, fontSize = 12.sp, color = colors.accent)
                    }
                }
            }
        }

        // LIVE PUBLIC WATCH PARTIES DIRECTORY (Tap any party to view member count & join!)
        item(key = "wp_public_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Public, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    Column {
                        Text("Live Public Parties", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text("Tap a party name to see live member count & join", fontSize = 11.5.sp, color = colors.textSecondary)
                    }
                }
                if (partyState.isLoadingPublicRooms) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.accent)
                } else {
                    IconButton(onClick = onRefreshPublicRooms) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh Public Parties", tint = colors.accent)
                    }
                }
            }
        }

        if (partyState.publicRooms.isEmpty()) {
            item(key = "wp_public_empty") {
                CrystalGlassCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No live public parties right now", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Text(
                            text = "Host a Public Party above and it will appear live here for everyone to join & chat!",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        } else {
            items(partyState.publicRooms, key = { "pub_${it.roomCode}" }) { room ->
                val isExpanded = expandedPublicCode == room.roomCode
                val isCurrentRoom = partyState.roomCode == room.roomCode
                PublicPartyRoomCard(
                    room = room,
                    expanded = isExpanded,
                    isJoined = isCurrentRoom,
                    onToggleExpand = {
                        expandedPublicCode = if (isExpanded) null else room.roomCode
                    },
                    onJoin = {
                        onJoinParty(room.roomCode)
                    }
                )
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
                        text = "Public & Private Watch Parties work automatically with the built-in relay, or enter your GitHub Cloudflare Worker wss:// URL.",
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
                            onRefreshPublicRooms()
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

@Composable
private fun PartyVisibilityChoiceCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.surfaceHigh.copy(alpha = 0.65f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.accent else colors.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colors.accent else colors.textPrimary
            )
        }
        Text(
            text = subtitle,
            fontSize = 11.sp,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PublicPartyRoomCard(
    room: PublicWatchPartyRoom,
    expanded: Boolean,
    isJoined: Boolean,
    onToggleExpand: () -> Unit,
    onJoin: () -> Unit
) {
    val colors = KestrelTheme.colors
    CrystalGlassCard(
        elevated = expanded || isJoined,
        tintOverride = if (expanded || isJoined) colors.accent else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = room.roomName.ifBlank { "Public Watch Party" },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("Host: ${room.hostName}")
                                if (room.mediaTitle.isNotBlank()) append(" • ${room.mediaTitle}")
                            },
                            fontSize = 11.5.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(colors.accent.copy(alpha = 0.16f))
                        .border(0.8.dp, colors.accent.copy(alpha = 0.50f), RoundedCornerShape(9.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = room.roomCode,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.accent,
                        letterSpacing = 1.2.sp
                    )
                }
            }

            // Clicking the party name reveals live member count & Join button!
            if (expanded) {
                HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.45f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Group,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${room.memberCount} / ${room.maxSeats} users currently in party",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                    }
                    Button(
                        onClick = onJoin,
                        enabled = !isJoined,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        )
                    ) {
                        Text(
                            text = if (isJoined) "Joined" else "Join & Chat",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
