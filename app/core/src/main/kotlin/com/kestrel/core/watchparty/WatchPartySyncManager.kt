// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.watchparty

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
import kotlinx.serialization.encodeToString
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
    val message: String = ""
)

/**
 * Real-time multi-device Watch Party synchronization and chat manager.
 *
 * Works immediately out-of-the-box across different networks using OkHttp WebSockets +
 * HTTP JSON pub/sub (ntfy.sh deterministic room topic) with zero API keys required,
 * OR connects to your own GitHub-deployed WebSocket relay URL configured in Settings.
 */
@Singleton
class WatchPartySyncManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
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
        currentStream: WatchPartySharedStream? = null,
        initialPositionMs: Long = 0L,
        initialPlaying: Boolean = false
    ): String {
        val code = generateRoomCode()
        connectToRoom(
            rawCode = code,
            profile = profile,
            asHost = true,
            initialStream = currentStream,
            initialPositionMs = initialPositionMs,
            initialPlaying = initialPlaying
        )
        return code
    }

    fun joinParty(
        rawCode: String,
        profile: UserProfile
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
            initialStream = null,
            initialPositionMs = 0L,
            initialPlaying = false
        )
        return true
    }

    private fun connectToRoom(
        rawCode: String,
        profile: UserProfile,
        asHost: Boolean,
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

        _state.value = WatchPartyUiState(
            roomCode = roomCode,
            localUserId = localUserId,
            isHost = asHost,
            connectionStatus = WatchPartyConnectionStatus.CONNECTING,
            statusMessage = if (asHost) "Party room created" else "Joining party $roomCode...",
            participants = listOf(selfParticipant),
            sharedStream = initialStream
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
                    isPlaying = initialPlaying,
                    positionMs = initialPositionMs,
                    onlyHostCanControl = if (asHost) _state.value.onlyHostCanControl else null,
                    shareMyStream = if (asHost) _state.value.shareMyStream else null,
                    sharedStream = if (asHost && _state.value.shareMyStream) initialStream else null
                )
            )
        }
        startHeartbeatLoop(roomCode)
    }

    fun leaveParty() {
        disconnectInternal(sendLeave = true)
        _state.value = WatchPartyUiState(localUserId = localUserId)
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
            while (isActive && _state.value.roomCode == roomCode) {
                delay(12_000L)
                val now = System.currentTimeMillis()
                sendPacket(basePacket(type = "HEARTBEAT", roomCode = roomCode))
                _state.update { cur ->
                    val fresh = cur.participants.filter { p ->
                        p.userId == localUserId || (now - p.lastSeenEpochMs) < 42_000L
                    }
                    cur.copy(participants = fresh)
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
                // If we are host and someone just joined, reply with our presence + policy + shared stream
                if (packet.type == "JOIN" && _state.value.isHost) {
                    val cur = _state.value
                    sendPacket(
                        basePacket(type = "HEARTBEAT", roomCode = packet.roomCode).copy(
                            onlyHostCanControl = cur.onlyHostCanControl,
                            shareMyStream = cur.shareMyStream,
                            sharedStream = if (cur.shareMyStream) cur.sharedStream else null
                        )
                    )
                }
                applyHostMetaIfPresent(packet)
            }

            "LEAVE" -> {
                _state.update { cur ->
                    cur.copy(participants = cur.participants.filterNot { it.userId == packet.senderId })
                }
            }

            "POLICY", "STREAM" -> {
                upsertParticipant(packet, now)
                applyHostMetaIfPresent(packet)
            }

            "SYNC" -> {
                upsertParticipant(packet, now)
                val cur = _state.value
                // Respect host-only lock: ignore non-host commands when lock is active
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

    private fun sendPacket(packet: WirePacket) {
        val encoded = json.encodeToString(WirePacket.serializer(), packet)
        if (isUsingCustomRelay()) {
            activeWebSocket?.send(encoded)
            return
        }
        // Publish over HTTP POST to ntfy.sh room topic (delivered instantly to all WebSocket subscribers)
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
        isHost = _state.value.isHost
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
