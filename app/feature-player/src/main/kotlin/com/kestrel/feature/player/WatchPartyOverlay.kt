// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelCrystalGlass
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.WatchPartyChatMessage
import com.kestrel.domain.model.WatchPartyParticipant
import com.kestrel.domain.model.WatchPartySharedStream
import com.kestrel.domain.model.WatchPartyUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Right-side docked Watch Party drawer with Party Management & Live Chat tabs.
 * Supports creating a 6-character room, joining a friend's room, 8-seat presence,
 * host-only playback lock, stream sharing, and real-time chat.
 */
@Composable
fun WatchPartySidePanel(
    state: WatchPartyUiState,
    onClose: () -> Unit,
    onCreateParty: (roomName: String, isPublic: Boolean) -> Unit,
    onJoinParty: (String) -> Unit,
    onLeaveParty: () -> Unit,
    onToggleHostOnlyControl: (Boolean) -> Unit,
    onToggleShareMyStream: (Boolean) -> Unit,
    onApplySharedStream: (WatchPartySharedStream) -> Unit,
    onSendChat: (String) -> Unit,
    onOpenedChatTab: () -> Unit,
    onRefreshPublicRooms: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Party, 1 = Chat
    var joinCodeInput by remember { mutableStateOf("") }
    var partyNameInput by remember { mutableStateOf("") }
    var isPublicParty by remember { mutableStateOf(true) }
    var expandedPublicRoomCode by remember { mutableStateOf<String?>(null) }
    var copiedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!state.isInParty) onRefreshPublicRooms()
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) onOpenedChatTab()
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
            .background(Color(0xEE111216))
            .kestrelCrystalGlass(cornerRadius = 24.dp, elevated = true)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        // Header Row: "Watch party" + "Close" pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Watch party",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text("Close", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Segmented Tabs: Party | Chat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .padding(3.dp)
        ) {
            WatchPartyTabPill(
                label = "Party",
                badgeCount = 0,
                selected = selectedTab == 0,
                modifier = Modifier.weight(1f),
                onClick = { selectedTab = 0 }
            )
            WatchPartyTabPill(
                label = "Chat",
                badgeCount = if (selectedTab == 1) 0 else state.unreadChatCount,
                selected = selectedTab == 1,
                modifier = Modifier.weight(1f),
                onClick = { selectedTab = 1 }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (!state.isInParty) {
            // Zero-State: Host Public/Private Party with custom name, Join with code, or browse Live Public Parties
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "create_party_header") {
                    Text(
                        text = "Host a Public party for everyone to join & chat, or a Private party for invited friends only.",
                        fontSize = 12.5.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        lineHeight = 17.sp
                    )
                }

                item(key = "party_name_field") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Party Name",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            BasicTextField(
                                value = partyNameInput,
                                onValueChange = { partyNameInput = it.take(36) },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (partyNameInput.isEmpty()) {
                                        Text(
                                            text = "e.g. Anime Night / Movie Squad",
                                            color = Color.White.copy(alpha = 0.38f),
                                            fontSize = 13.sp
                                        )
                                    }
                                    inner()
                                }
                            )
                        }
                    }
                }

                item(key = "visibility_toggle") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isPublicParty) colors.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                .border(
                                    width = 1.dp,
                                    color = if (isPublicParty) colors.accent else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { isPublicParty = true }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = if (isPublicParty) colors.accent else Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Public",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPublicParty) Color.White else Color.White.copy(alpha = 0.7f)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (!isPublicParty) colors.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                .border(
                                    width = 1.dp,
                                    color = if (!isPublicParty) colors.accent else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { isPublicParty = false }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = if (!isPublicParty) colors.accent else Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Private",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!isPublicParty) Color.White else Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }
                }

                item(key = "create_party_cta") {
                    Button(
                        onClick = { onCreateParty(partyNameInput.trim(), isPublicParty) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        )
                    ) {
                        Icon(
                            imageVector = if (isPublicParty) Icons.Outlined.Public else Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPublicParty) "Start Public Party" else "Start Private Party",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                item(key = "join_divider") {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                }

                item(key = "join_code_box") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Join with Party Code", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = joinCodeInput,
                                onValueChange = { next ->
                                    joinCodeInput = next.uppercase().filter { it.isLetterOrDigit() }.take(6)
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 4.sp
                                ),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (joinCodeInput.isEmpty()) {
                                        Text("e.g. WCHM5V", color = Color.White.copy(alpha = 0.35f), fontSize = 14.sp)
                                    }
                                    inner()
                                }
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (joinCodeInput.length == 6) colors.accent else Color.White.copy(alpha = 0.14f))
                                    .clickable(enabled = joinCodeInput.length == 6) {
                                        onJoinParty(joinCodeInput)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text("Join", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }

                item(key = "public_rooms_header") {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    Spacer(modifier = Modifier.height(6.dp))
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
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Live Public Parties (${state.publicRooms.size})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        if (state.isLoadingPublicRooms) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.accent
                            )
                        } else {
                            IconButton(
                                onClick = onRefreshPublicRooms,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh Public Parties",
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (state.publicRooms.isEmpty()) {
                    item(key = "public_rooms_empty") {
                        Text(
                            text = if (state.isLoadingPublicRooms) {
                                "Checking live public rooms..."
                            } else {
                                "No live public parties yet. Start one above and others can join!"
                            },
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            lineHeight = 17.sp
                        )
                    }
                } else {
                    items(state.publicRooms, key = { it.roomCode }) { room ->
                        val isExpanded = expandedPublicRoomCode == room.roomCode
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = if (isExpanded) 0.11f else 0.06f))
                                .border(
                                    1.dp,
                                    if (isExpanded) colors.accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    expandedPublicRoomCode = if (isExpanded) null else room.roomCode
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = room.roomName.ifBlank { "${room.hostName}'s Party" },
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Host: ${room.hostName}${if (!room.watchingTitle.isNullOrBlank()) " • ${room.watchingTitle}" else ""}",
                                        fontSize = 11.sp,
                                        color = Color.White.copy(alpha = 0.6f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.accent.copy(alpha = 0.22f))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = room.roomCode,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.sp,
                                        color = colors.accent
                                    )
                                }
                            }
                            if (isExpanded) {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Group,
                                            contentDescription = null,
                                            tint = colors.statusSuccess,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "${room.memberCount} of ${room.maxSeats} watching",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.accent)
                                            .clickable { onJoinParty(room.roomCode) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "Join & Chat",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.onAccent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                state.statusMessage?.takeIf { it.isNotBlank() }?.let { statusText ->
                    item(key = "status_msg") {
                        Text(statusText, fontSize = 12.sp, color = colors.accent)
                    }
                }
            }
        } else if (selectedTab == 0) {
            // PARTY TAB (Shows Room Name + Public/Private badge + 6-char code + live members)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "party_code") {
                    val code = state.roomCode.orEmpty()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Room name + Public/Private pill
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = state.roomName.ifBlank { "Watch Party" },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (state.isPublic) colors.accent.copy(alpha = 0.22f)
                                        else Color.White.copy(alpha = 0.12f)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.isPublic) Icons.Outlined.Public else Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = if (state.isPublic) colors.accent else Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (state.isPublic) "Public" else "Private",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (state.isPublic) colors.accent else Color.White
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (copiedNotice) "Code copied!" else "Party code",
                                fontSize = 12.5.sp,
                                color = if (copiedNotice) colors.statusSuccess else Color.White.copy(alpha = 0.65f)
                            )
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Kestrel Watch Party", code))
                                    copiedNotice = true
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy Party Code",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        // 6-Character Boxed Tiles: W C H M 5 V
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            code.padEnd(6, ' ').take(6).forEach { ch ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ch.toString(),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                // Seat Indicator Row: "1 of 8 seats" + 8 dots
                item(key = "seats_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${state.participants.size} of ${state.maxSeats} seats",
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.68f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(state.maxSeats) { idx ->
                                val filled = idx < state.participants.size
                                Box(
                                    modifier = Modifier
                                        .width(if (filled) 14.dp else 8.dp)
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(if (filled) Color.White else Color.White.copy(alpha = 0.22f))
                                )
                            }
                        }
                    }
                }

                // Participants List
                items(state.participants, key = { it.userId }) { member ->
                    ParticipantRow(
                        member = member,
                        isLocal = member.userId == state.localUserId
                    )
                }

                // "+ Invite a friend" Row
                item(key = "invite_friend") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val shareText = "Join my Kestrel Watch Party! Open Kestrel -> Settings -> Watch Party and enter code: ${state.roomCode}"
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(intent, "Invite to Watch Party"))
                                }
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Text("Invite a friend", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.88f))
                    }
                }

                // Shared Stream Card (for Guests when Host shares stream)
                val hostSharedStream = state.sharedStream
                if (!state.isHost && hostSharedStream != null) {
                    item(key = "shared_stream") {
                        val stream = hostSharedStream
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.accent.copy(alpha = 0.18f))
                                .border(1.dp, colors.accent.copy(alpha = 0.50f), RoundedCornerShape(14.dp))
                                .clickable { onApplySharedStream(stream) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.accent)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Play Host's Shared Stream", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text(stream.title, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                item(key = "divider_controls") {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                }

                // Host Controls Toggles
                item(key = "host_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        WatchPartyToggleRow(
                            title = "Only I can control playback",
                            subtitle = "Others can still pause or rewind for themselves.",
                            checked = state.onlyHostCanControl,
                            enabled = state.isHost,
                            onCheckedChange = onToggleHostOnlyControl
                        )
                        WatchPartyToggleRow(
                            title = "Share my stream",
                            subtitle = "Friends can play your link instead of picking their own.",
                            checked = state.shareMyStream,
                            enabled = state.isHost,
                            onCheckedChange = onToggleShareMyStream
                        )
                    }
                }

                // Leave Party Button
                item(key = "leave_party") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .clickable(onClick = onLeaveParty)
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Leave party", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
        } else {
            // CHAT TAB (Real-time peer-to-peer Watch Party chat)
            WatchPartyChatSection(
                messages = state.messages,
                localUserId = state.localUserId,
                onSendMessage = onSendChat
            )
        }
    }
}

@Composable
private fun WatchPartyTabPill(
    label: String,
    badgeCount: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.62f)
        )
        if (badgeCount > 0) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(badgeCount.toString(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

@Composable
private fun ParticipantRow(
    member: WatchPartyParticipant,
    isLocal: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(member.avatarColorHex)),
            contentAlignment = Alignment.Center
        ) {
            if (!member.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = rememberKestrelImageRequest(member.avatarUrl, emptyMap(), 76, 76),
                    contentDescription = member.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                Text(
                    text = member.displayName.take(1).uppercase(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isLocal) "${member.displayName} (You)" else member.displayName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                if (member.isHost) {
                    Text("Host", fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.65f), fontWeight = FontWeight.Medium)
                }
            }
            Text(member.statusText, fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun WatchPartyToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(subtitle, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.56f), lineHeight = 15.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
    }
}

@Composable
private fun WatchPartyChatSection(
    messages: List<WatchPartyChatMessage>,
    localUserId: String,
    onSendMessage: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("No messages yet", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.85f))
                    Text(
                        text = "Only people in this party can see the chat.",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.50f),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val isMine = msg.senderId == localUserId
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
                        ) {
                            Text(
                                text = if (isMine) timeFormatter.format(Date(msg.timestampMs))
                                else "${msg.senderName} • ${timeFormatter.format(Date(msg.timestampMs))}",
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.48f),
                                modifier = Modifier.padding(bottom = 3.dp, start = 4.dp, end = 4.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (isMine) Color.White else Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = msg.text,
                                    fontSize = 13.5.sp,
                                    color = if (isMine) Color.Black else Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Message Composer Pill + Up-Arrow Send Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (draft.isEmpty()) {
                            Text("Message", color = Color.White.copy(alpha = 0.45f), fontSize = 14.sp)
                        }
                        inner()
                    }
                )
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (draft.isNotBlank()) Color.White else Color.White.copy(alpha = 0.16f))
                    .clickable(enabled = draft.isNotBlank()) {
                        onSendMessage(draft)
                        draft = ""
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.ArrowUpward,
                    contentDescription = "Send",
                    tint = if (draft.isNotBlank()) Color.Black else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
