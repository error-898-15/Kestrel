// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.watchparty

import com.kestrel.domain.model.PublicWatchPartyRoom
import com.kestrel.domain.model.UserProfile
import com.kestrel.domain.model.WatchPartyChatMessage
import com.kestrel.domain.model.WatchPartyConnectionStatus
import com.kestrel.domain.model.WatchPartyParticipant
import com.kestrel.domain.model.WatchPartyPlaybackCommand
import com.kestrel.domain.model.WatchPartySharedStream
import com.kestrel.domain.model.WatchPartyUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class WirePacket(
    val type: String, // JOIN | LEAVE | HEARTBEAT | SYNC | CHAT | POLICY | STREAM
    val roomCode: String,
    val senderId: String,
    val senderName: String,
    val senderAvatarUrl: String? = null,
    val senderColorHex: Long = 0xFFE53935L,
    val isHost: Boolean = false,
    val roomName: String? = null,
    val isPublic: Boolean? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val onlyHostCanControl: Boolean? = null,
    val shareMyStream: Boolean? = null,
    val chatText: String? = null,
    val messageId: String? = null,
    val sharedStream: WatchPartySharedStream? = null,
    val sentAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
private data class NtfyEnvelope(
    val event: String = "",
    val message: String = "",
    val time: Long = 0L
)

@Serializable
private data class PublicDirectoryAnnouncement(
    val action: String = "UPSERT", // UPSERT | REMOVE
    val roomCode: String,
    val roomName: String = "",
    val hostName: String = "Host",
    val mediaTitle: String = "",
    val memberCount: Int = 1,
    val maxSeats: Int = 8,
    val isPublic: Boolean = true,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
private data class WorkerPublicRoomsResponse(
    val rooms: List<PublicWatchPartyRoom> = emptyList()
)

/**
 * Real-time multi-device Watch Party synchronization, live public lobby directory, and chat manager.
 *
 * - Public Rooms: Published live with party name + active member count via either the
 *   GitHub-deployed Cloudflare Worker (/public-rooms) OR built-in ntfy public lobby topic
 *   so every user can browse active public rooms, inspect member count, join, and chat live!
 * - Private Rooms: Invite-only 6-character code NEVER broadcast to any public directory.
 */
@Singleton
class WatchPartySyncManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    companion object {
        private const val NTFY_PUBLIC_LOBBY_TOPIC = "kestrel_wp_public_lobby_v1"
        private const val PUBLIC_ROOM_TTL_MS = 85_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val random = SecureRandom()
    private val commandNonce = AtomicLong(0L)
    private val localUserId = "u_${UUID.randomUUID().toString().take(8)}"

    private val _state = MutableStateFlow(WatchPartyUiState(localUserId = localUserId))
    val state: StateFlow<WatchPartyUiState> = _state.asStateFlow()

    @Volatile
    private var activeWebSocket: WebSocket? = null
    @Volatile
    private var customRelayBaseUrl: String = ""
    @Volatile
    private var localProfile: UserProfile = UserProfile(id = localUserId, name = "Guest")

    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var lastSyncedSentAtMs = 0L

    fun configureRelayUrl(url: String) {
        customRelayBaseUrl = url.trim().trimEnd('/')
    }

    fun generateRoomCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    fun createParty(
        profile: UserProfile,
        roomName: String = "",
        isPublic: Boolean = false,
        currentStream: WatchPartySharedStream? = null,
        initialPositionMs: Long = 0L,
        initialPlaying: Boolean = false
    ): String {
        val code = generateRoomCode()
        val resolvedName = roomName.trim().take(40).ifBlank {
            "${profile.name.ifBlank { "Guest" }}'s Party"
        }
        connectToRoom(
            rawCode = code,
            profile = profile,
            asHost = true,
            roomName = resolvedName,
            isPublic = isPublic,
            initialStream = currentStream,
            initialPositionMs = initialPositionMs,
            initialPlaying = initialPlaying
        )
        return code
    }

    fun joinParty(
        rawCode: String,
        profile: UserProfile,
        knownRoomName: String = "",
        knownIsPublic: Boolean = false
    ): Boolean {
        val clean = sanitizeRoomCode(rawCode)
        if (clean.length != 6) {
            _state.update { it.copy(statusMessage = "Enter a valid 6-character party code") }
            return false
        }
        connectToRoom(
            rawCode = clean,
            profile = profile,
            asHost = false,
            roomName = knownRoomName,
            isPublic = knownIsPublic,
            initialStream = null,
            initialPositionMs = 0L,
            initialPlaying = false
        )
        return true
    }

    /**
     * Fetches currently active live Public Watch Parties (with room name, host, code & member count).
     * Private rooms are NEVER included.
     */
    fun refreshPublicRooms() {
        scope.launch {
            _state.update { it.copy(isLoadingPublicRooms = true) }
            val fetched = runCatching {
                if (isUsingCustomRelay()) {
                    fetchPublicRoomsFromWorker()
                } else {
                    fetchPublicRoomsFromNtfyLobby()
                }
            }.getOrDefault(emptyList())

            // Always include our own active public room locally if we are hosting one
            val cur = _state.value
            val merged = LinkedHashMap<String, PublicWatchPartyRoom>()
            fetched.forEach { room ->
                if (room.roomCode.length == 6) {
                    merged[room.roomCode] = room
                }
            }
            if (cur.isInParty && cur.isPublic && cur.roomCode != null) {
                val ownCode = cur.roomCode!!
                merged[ownCode] = PublicWatchPartyRoom(
                    roomCode = ownCode,
                    roomName = cur.roomName.ifBlank { "Public Watch Party" },
                    hostName = cur.participants.firstOrNull { it.isHost }?.displayName ?: localProfile.name.ifBlank { "Host" },
                    mediaTitle = cur.sharedStream?.title.orEmpty(),
                    memberCount = cur.participants.size.coerceAtLeast(1),
                    maxSeats = cur.maxSeats,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            }

            val sorted = merged.values
                .sortedWith(compareByDescending<PublicWatchPartyRoom> { it.memberCount }.thenByDescending { it.updatedAtEpochMs })
                .take(40)

            _state.update {
                it.copy(
                    publicRooms = sorted,
                    isLoadingPublicRooms = false
                )
            }
        }
    }

    private fun connectToRoom(
        rawCode: String,
        profile: UserProfile,
        asHost: Boolean,
        roomName: String,
        isPublic: Boolean,
        initialStream: WatchPartySharedStream?,
        initialPositionMs: Long,
        initialPlaying: Boolean
    ) {
        disconnectInternal(sendLeave = false)
        val roomCode = sanitizeRoomCode(rawCode)
        localProfile = profile

        val selfParticipant = WatchPartyParticipant(
            userId = localUserId,
            displayName = profile.name.ifBlank { "Guest" },
            avatarUrl = profile.avatarUrl,
            avatarColorHex = profile.avatarColorHex,
            isHost = asHost,
            statusText = "Watching",
            lastSeenEpochMs = System.currentTimeMillis()
        )

        val existingPublicRooms = _state.value.publicRooms
        _state.value = WatchPartyUiState(
            roomCode = roomCode,
            roomName = roomName,
            isPublic = isPublic,
            localUserId = localUserId,
            isHost = asHost,
            connectionStatus = WatchPartyConnectionStatus.CONNECTING,
            statusMessage = when {
                asHost && isPublic -> "Public party \"$roomName\" is live!"
                asHost -> "Private party \"$roomName\" created (invite only)"
                else -> "Joining party $roomCode..."
            },
            participants = listOf(selfParticipant),
            sharedStream = initialStream,
            publicRooms = existingPublicRooms
        )

        openSocket(roomCode) {
            sendPacket(
                WirePacket(
                    type = "JOIN",
                    roomCode = roomCode,
                    senderId = localUserId,
                    senderName = selfParticipant.displayName,
                    senderAvatarUrl = selfParticipant.avatarUrl,
                    senderColorHex = selfParticipant.avatarColorHex,
                    isHost = asHost,
                    roomName = if (asHost) roomName else null,
                    isPublic = if (asHost) isPublic else null,
                    isPlaying = initialPlaying,
                    positionMs = initialPositionMs,
                    onlyHostCanControl = if (asHost) _state.value.onlyHostCanControl else null,
                    shareMyStream = if (asHost) _state.value.shareMyStream else null,
                    sharedStream = if (asHost && _state.value.shareMyStream) initialStream else null
                )
            )
            if (asHost && isPublic) {
                publishPublicDirectoryEntry()
            }
        }
        startHeartbeatLoop(roomCode)
    }

    fun leaveParty() {
        val current = _state.value
        val wasHostPublic = current.isHost && current.isPublic && !current.roomCode.isNullOrBlank()
        val oldCode = current.roomCode
        val existingPublic = current.publicRooms.filterNot { it.roomCode == oldCode }
        disconnectInternal(sendLeave = true)
        if (wasHostPublic && oldCode != null) {
            removePublicDirectoryEntry(oldCode)
        }
        _state.value = WatchPartyUiState(
            localUserId = localUserId,
            publicRooms = existingPublic
        )
    }

    fun clearUnreadChat() {
        _state.update { it.copy(unreadChatCount = 0) }
    }

    fun setOnlyHostCanControl(enabled: Boolean) {
        val current = _state.value
        if (!current.isInParty || !current.isHost) return
        _state.update { it.copy(onlyHostCanControl = enabled) }
        sendPacket(
            basePacket(type = "POLICY", roomCode = current.roomCode!!).copy(
                onlyHostCanControl = enabled,
                shareMyStream = current.shareMyStream
            )
        )
    }

    fun setShareMyStream(enabled: Boolean, activeStream: WatchPartySharedStream?) {
        val current = _state.value
        if (!current.isInParty || !current.isHost) return
        _state.update {
            it.copy(
                shareMyStream = enabled,
                sharedStream = if (enabled) activeStream else null
            )
        }
        sendPacket(
            basePacket(type = "STREAM", roomCode = current.roomCode!!).copy(
                shareMyStream = enabled,
                sharedStream = if (enabled) activeStream else null
            )
        )
        if (current.isPublic) {
            publishPublicDirectoryEntry()
        }
    }

    fun broadcastPlaybackState(
        isPlaying: Boolean,
        positionMs: Long,
        playbackSpeed: Float = 1.0f,
        force: Boolean = false
    ) {
        val current = _state.value
        val roomCode = current.roomCode ?: return
        if (!current.canControlPlayback) return
        val now = System.currentTimeMillis()
        if (!force && now - lastSyncedSentAtMs < 450L) return
        lastSyncedSentAtMs = now

        sendPacket(
            basePacket(type = "SYNC", roomCode = roomCode).copy(
                isPlaying = isPlaying,
                positionMs = positionMs.coerceAtLeast(0L),
                playbackSpeed = playbackSpeed,
                sentAtEpochMs = now
            )
        )
    }

    fun sendChatMessage(rawText: String) {
        val clean = rawText.trim()
        val roomCode = _state.value.roomCode ?: return
        if (clean.isEmpty()) return

        val msgId = "m_${UUID.randomUUID().toString().take(10)}"
        val now = System.currentTimeMillis()
        val localMsg = WatchPartyChatMessage(
            id = msgId,
            senderId = localUserId,
            senderName = localProfile.name.ifBlank { "You" },
            senderAvatarUrl = localProfile.avatarUrl,
            senderColorHex = localProfile.avatarColorHex,
            text = clean,
            timestampMs = now
        )
        _state.update { cur ->
            if (cur.messages.any { it.id == msgId }) cur
            else cur.copy(messages = (cur.messages + localMsg).takeLast(120))
        }
        sendPacket(
            basePacket(type = "CHAT", roomCode = roomCode).copy(
                messageId = msgId,
                chatText = clean,
                sentAtEpochMs = now
            )
        )
    }

    private fun openSocket(roomCode: String, onOpenConnected: () -> Unit) {
        val wsUrl = buildWebSocketUrl(roomCode)
        val request = Request.Builder().url(wsUrl).build()

        activeWebSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _state.update {
                    it.copy(
                        connectionStatus = WatchPartyConnectionStatus.CONNECTED,
                        statusMessage = null
                    )
                }
                onOpenConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingRawText(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val activeRoom = _state.value.roomCode ?: return
                _state.update {
                    it.copy(
                        connectionStatus = WatchPartyConnectionStatus.RECONNECTING,
                        statusMessage = "Reconnecting..."
                    )
                }
                scheduleReconnect(activeRoom)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (_state.value.roomCode != null) {
                    _state.update { it.copy(connectionStatus = WatchPartyConnectionStatus.DISCONNECTED) }
                }
            }
        })
    }

    private fun scheduleReconnect(roomCode: String) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(2_500L)
            if (_state.value.roomCode == roomCode) {
                openSocket(roomCode) {
                    sendPacket(basePacket(type = "HEARTBEAT", roomCode = roomCode))
                }
            }
        }
    }

    private fun startHeartbeatLoop(roomCode: String) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            var tick = 0
            while (isActive && _state.value.roomCode == roomCode) {
                delay(12_000L)
                tick++
                val now = System.currentTimeMillis()
                sendPacket(basePacket(type = "HEARTBEAT", roomCode = roomCode))
                _state.update { cur ->
                    val fresh = cur.participants.filter { p ->
                        p.userId == localUserId || (now - p.lastSeenEpochMs) < 42_000L
                    }
                    cur.copy(participants = fresh)
                }
                val cur = _state.value
                // Keep public directory fresh with live member count every ~24s
                if (cur.isHost && cur.isPublic && tick % 2 == 0) {
                    publishPublicDirectoryEntry()
                }
            }
        }
    }

    private fun handleIncomingRawText(raw: String) {
        val payloadJson = if (isUsingCustomRelay()) {
            raw
        } else {
            val env = runCatching { json.decodeFromString(NtfyEnvelope.serializer(), raw) }.getOrNull()
                ?: return
            if (env.event != "message" || env.message.isBlank()) return
            env.message
        }

        val packet = runCatching { json.decodeFromString(WirePacket.serializer(), payloadJson) }.getOrNull()
            ?: return
        if (packet.roomCode != _state.value.roomCode) return
        if (packet.senderId == localUserId) return

        val now = System.currentTimeMillis()
        when (packet.type) {
            "JOIN", "HEARTBEAT" -> {
                upsertParticipant(packet, now)
                if (packet.type == "JOIN" && _state.value.isHost) {
                    val cur = _state.value
                    sendPacket(
                        basePacket(type = "HEARTBEAT", roomCode = packet.roomCode).copy(
                            roomName = cur.roomName,
                            isPublic = cur.isPublic,
                            onlyHostCanControl = cur.onlyHostCanControl,
                            shareMyStream = cur.shareMyStream,
                            sharedStream = if (cur.shareMyStream) cur.sharedStream else null
                        )
                    )
                    if (cur.isPublic) {
                        publishPublicDirectoryEntry()
                    }
                }
                applyHostMetaIfPresent(packet)
            }

            "LEAVE" -> {
                _state.update { cur ->
                    cur.copy(participants = cur.participants.filterNot { it.userId == packet.senderId })
                }
                if (_state.value.isHost && _state.value.isPublic) {
                    publishPublicDirectoryEntry()
                }
            }

            "POLICY", "STREAM" -> {
                upsertParticipant(packet, now)
                applyHostMetaIfPresent(packet)
            }

            "SYNC" -> {
                upsertParticipant(packet, now)
                val cur = _state.value
                if (cur.onlyHostCanControl && !packet.isHost) return
                val latencyAdjustMs = if (packet.isPlaying) {
                    (now - packet.sentAtEpochMs).coerceIn(0L, 4_000L)
                } else 0L
                val cmd = WatchPartyPlaybackCommand(
                    nonce = commandNonce.incrementAndGet(),
                    senderId = packet.senderId,
                    isPlaying = packet.isPlaying,
                    positionMs = (packet.positionMs + latencyAdjustMs).coerceAtLeast(0L),
                    playbackSpeed = packet.playbackSpeed.coerceIn(0.5f, 2.5f),
                    sentAtEpochMs = packet.sentAtEpochMs
                )
                _state.update { it.copy(latestPlaybackCommand = cmd) }
            }

            "CHAT" -> {
                upsertParticipant(packet, now)
                val text = packet.chatText?.trim().orEmpty()
                if (text.isEmpty()) return
                val msgId = packet.messageId ?: "m_${packet.senderId}_${packet.sentAtEpochMs}"
                val incoming = WatchPartyChatMessage(
                    id = msgId,
                    senderId = packet.senderId,
                    senderName = packet.senderName,
                    senderAvatarUrl = packet.senderAvatarUrl,
                    senderColorHex = packet.senderColorHex,
                    text = text,
                    timestampMs = packet.sentAtEpochMs
                )
                _state.update { cur ->
                    if (cur.messages.any { it.id == msgId }) cur
                    else cur.copy(
                        messages = (cur.messages + incoming).takeLast(120),
                        unreadChatCount = cur.unreadChatCount + 1
                    )
                }
            }
        }
    }

    private fun upsertParticipant(packet: WirePacket, now: Long) {
        _state.update { cur ->
            val existing = cur.participants.find { it.userId == packet.senderId }
            if (existing == null && cur.participants.size >= cur.maxSeats) return@update cur
            val updated = WatchPartyParticipant(
                userId = packet.senderId,
                displayName = packet.senderName,
                avatarUrl = packet.senderAvatarUrl,
                avatarColorHex = packet.senderColorHex,
                isHost = packet.isHost,
                statusText = "Watching",
                lastSeenEpochMs = now
            )
            val list = cur.participants.filterNot { it.userId == packet.senderId } + updated
            cur.copy(participants = list.sortedByDescending { it.isHost })
        }
    }

    private fun applyHostMetaIfPresent(packet: WirePacket) {
        if (!packet.isHost) return
        _state.update { cur ->
            cur.copy(
                roomName = packet.roomName?.takeIf { it.isNotBlank() } ?: cur.roomName,
                isPublic = packet.isPublic ?: cur.isPublic,
                onlyHostCanControl = packet.onlyHostCanControl ?: cur.onlyHostCanControl,
                shareMyStream = packet.shareMyStream ?: cur.shareMyStream,
                sharedStream = when {
                    packet.shareMyStream == false -> null
                    packet.sharedStream != null -> packet.sharedStream
                    else -> cur.sharedStream
                }
            )
        }
    }

    // --- Live Public Directory Publishing & Fetching ---

    private fun publishPublicDirectoryEntry() {
        val cur = _state.value
        val code = cur.roomCode ?: return
        if (!cur.isPublic || !cur.isHost) return

        val entry = PublicDirectoryAnnouncement(
            action = "UPSERT",
            roomCode = code,
            roomName = cur.roomName.ifBlank { "${localProfile.name.ifBlank { "Guest" }}'s Party" },
            hostName = localProfile.name.ifBlank { "Host" },
            mediaTitle = cur.sharedStream?.title.orEmpty(),
            memberCount = cur.participants.size.coerceAtLeast(1),
            maxSeats = cur.maxSeats,
            isPublic = true,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        scope.launch {
            runCatching {
                val payload = json.encodeToString(PublicDirectoryAnnouncement.serializer(), entry)
                if (isUsingCustomRelay()) {
                    val httpBase = workerHttpBaseUrl() ?: return@runCatching
                    val req = Request.Builder()
                        .url("$httpBase/public-rooms/register")
                        .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                    okHttpClient.newCall(req).execute().close()
                } else {
                    val req = Request.Builder()
                        .url("https://ntfy.sh/$NTFY_PUBLIC_LOBBY_TOPIC")
                        .post(payload.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                        .build()
                    okHttpClient.newCall(req).execute().close()
                }
            }
        }
    }

    private fun removePublicDirectoryEntry(roomCode: String) {
        val entry = PublicDirectoryAnnouncement(
            action = "REMOVE",
            roomCode = roomCode,
            isPublic = false,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        scope.launch {
            runCatching {
                val payload = json.encodeToString(PublicDirectoryAnnouncement.serializer(), entry)
                if (isUsingCustomRelay()) {
                    val httpBase = workerHttpBaseUrl() ?: return@runCatching
                    val req = Request.Builder()
                        .url("$httpBase/public-rooms/unregister")
                        .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                    okHttpClient.newCall(req).execute().close()
                } else {
                    val req = Request.Builder()
                        .url("https://ntfy.sh/$NTFY_PUBLIC_LOBBY_TOPIC")
                        .post(payload.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                        .build()
                    okHttpClient.newCall(req).execute().close()
                }
            }
        }
    }

    private fun fetchPublicRoomsFromWorker(): List<PublicWatchPartyRoom> {
        val httpBase = workerHttpBaseUrl() ?: return emptyList()
        val req = Request.Builder().url("$httpBase/public-rooms").get().build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            return runCatching {
                json.decodeFromString(WorkerPublicRoomsResponse.serializer(), body).rooms
            }.getOrDefault(emptyList())
        }
    }

    private fun fetchPublicRoomsFromNtfyLobby(): List<PublicWatchPartyRoom> {
        val req = Request.Builder()
            .url("https://ntfy.sh/$NTFY_PUBLIC_LOBBY_TOPIC/json?poll=1&since=2m")
            .get()
            .build()
        val now = System.currentTimeMillis()
        val activeMap = LinkedHashMap<String, PublicWatchPartyRoom>()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            body.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@forEach
                val env = runCatching { json.decodeFromString(NtfyEnvelope.serializer(), trimmed) }.getOrNull()
                    ?: return@forEach
                if (env.event != "message" || env.message.isBlank()) return@forEach
                val ann = runCatching {
                    json.decodeFromString(PublicDirectoryAnnouncement.serializer(), env.message)
                }.getOrNull() ?: return@forEach
                val code = sanitizeRoomCode(ann.roomCode)
                if (code.length != 6) return@forEach
                if (ann.action == "REMOVE" || !ann.isPublic) {
                    activeMap.remove(code)
                } else {
                    val ts = if (ann.updatedAtEpochMs > 0L) ann.updatedAtEpochMs else env.time * 1000L
                    if (now - ts <= PUBLIC_ROOM_TTL_MS) {
                        activeMap[code] = PublicWatchPartyRoom(
                            roomCode = code,
                            roomName = ann.roomName.ifBlank { "Public Watch Party" },
                            hostName = ann.hostName.ifBlank { "Host" },
                            mediaTitle = ann.mediaTitle,
                            memberCount = ann.memberCount.coerceIn(1, ann.maxSeats.coerceAtLeast(1)),
                            maxSeats = ann.maxSeats.coerceIn(2, 16),
                            updatedAtEpochMs = ts
                        )
                    }
                }
            }
        }
        return activeMap.values.toList()
    }

    private fun workerHttpBaseUrl(): String? {
        if (!isUsingCustomRelay()) return null
        return when {
            customRelayBaseUrl.startsWith("wss://", ignoreCase = true) ->
                "https://" + customRelayBaseUrl.substring(6)
            customRelayBaseUrl.startsWith("ws://", ignoreCase = true) ->
                "http://" + customRelayBaseUrl.substring(5)
            else -> null
        }
    }

    private fun sendPacket(packet: WirePacket) {
        val encoded = json.encodeToString(WirePacket.serializer(), packet)
        if (isUsingCustomRelay()) {
            activeWebSocket?.send(encoded)
            return
        }
        scope.launch {
            runCatching {
                val url = "https://ntfy.sh/kestrel_wp_${packet.roomCode}"
                val body = encoded.toRequestBody("text/plain; charset=utf-8".toMediaType())
                val req = Request.Builder()
                    .url(url)
                    .post(body)
                    .header("Cache", "no")
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    private fun basePacket(type: String, roomCode: String): WirePacket = WirePacket(
        type = type,
        roomCode = roomCode,
        senderId = localUserId,
        senderName = localProfile.name.ifBlank { "Guest" },
        senderAvatarUrl = localProfile.avatarUrl,
        senderColorHex = localProfile.avatarColorHex,
        isHost = _state.value.isHost,
        roomName = _state.value.roomName.takeIf { it.isNotBlank() },
        isPublic = _state.value.isPublic
    )

    private fun isUsingCustomRelay(): Boolean =
        customRelayBaseUrl.startsWith("ws://", ignoreCase = true) ||
            customRelayBaseUrl.startsWith("wss://", ignoreCase = true)

    private fun buildWebSocketUrl(roomCode: String): String =
        if (isUsingCustomRelay()) {
            "$customRelayBaseUrl/room/$roomCode"
        } else {
            "wss://ntfy.sh/kestrel_wp_$roomCode/ws"
        }

    private fun disconnectInternal(sendLeave: Boolean) {
        val room = _state.value.roomCode
        if (sendLeave && !room.isNullOrBlank()) {
            sendPacket(basePacket(type = "LEAVE", roomCode = room))
        }
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        activeWebSocket?.close(1000, "Leave")
        activeWebSocket = null
    }

    private fun sanitizeRoomCode(raw: String): String =
        raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
}
