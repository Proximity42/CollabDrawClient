package com.example.collabdraw.data.remote

import com.example.collabdraw.BuildConfig
import com.example.collabdraw.data.model.Stroke
import com.example.collabdraw.data.model.StrokePayload
import com.example.collabdraw.data.model.toPayload
import com.example.collabdraw.data.remote.dto.BoardJoinResponse
import com.example.collabdraw.data.remote.dto.BoardObjectDto
import com.example.collabdraw.data.repository.SessionRepository
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class BoardConnectionState {
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTED
}

sealed interface BoardSocketEvent {
    data class Joined(
        val objects: List<BoardObjectDto>,
        val role: String?
    ) : BoardSocketEvent

    data class ObjectAdded(
        val objectDto: BoardObjectDto
    ) : BoardSocketEvent

    data object Cleared : BoardSocketEvent

    data class ConnectionChanged(
        val state: BoardConnectionState
    ) : BoardSocketEvent

    data class Failed(
        val message: String
    ) : BoardSocketEvent
}

@Singleton
class BoardSocketClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val sessionRepository: SessionRepository,
    private val json: Json
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refCounter = AtomicLong(0)
    private val generation = AtomicInteger(0)
    private val reconnectAttempt = AtomicInteger(0)

    private val _events = MutableSharedFlow<BoardSocketEvent>(
        extraBufferCapacity = 128
    )
    val events: SharedFlow<BoardSocketEvent> = _events.asSharedFlow()

    @Volatile
    private var boardId: String? = null

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var joined: Boolean = false

    @Volatile
    private var joinRef: String? = null

    @Volatile
    private var closedByUser: Boolean = false

    private var connectJob: Job? = null
    private var reconnectJob: Job? = null
    private var heartbeatJob: Job? = null

    fun connect(newBoardId: String) {
        connectJob?.cancel()
        reconnectJob?.cancel()
        heartbeatJob?.cancel()

        closedByUser = false
        boardId = newBoardId
        reconnectAttempt.set(0)
        closeCurrentSocket()

        _events.tryEmit(
            BoardSocketEvent.ConnectionChanged(BoardConnectionState.CONNECTING)
        )

        connectJob = scope.launch {
            sessionRepository.restore()

            val token = sessionRepository.token()

            if (token.isNullOrBlank()) {
                _events.tryEmit(
                    BoardSocketEvent.Failed("Нет токена авторизации")
                )
                _events.tryEmit(
                    BoardSocketEvent.ConnectionChanged(BoardConnectionState.DISCONNECTED)
                )
                return@launch
            }

            openSocket(newBoardId, token)
        }
    }

    fun disconnect() {
        closedByUser = true
        boardId = null
        connectJob?.cancel()
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        closeCurrentSocket()

        _events.tryEmit(
            BoardSocketEvent.ConnectionChanged(BoardConnectionState.DISCONNECTED)
        )
    }

    fun sendStroke(stroke: Stroke): Boolean {
        val currentSocket = socket ?: return false
        val currentJoinRef = joinRef ?: return false
        val currentTopic = topic() ?: return false

        if (!joined || closedByUser) return false

        val payload =
            buildJsonObject {
                put("object_id", stroke.id)
                put("kind", "stroke")
                put("z_index", stroke.zIndex)
                put(
                    "payload",
                    json.encodeToJsonElement(
                        StrokePayload.serializer(),
                        stroke.toPayload()
                    )
                )
            }

        val message =
            buildJsonArray {
                add(currentJoinRef)
                add(nextRef())
                add(currentTopic)
                add("new_stroke")
                add(payload)
            }

        return currentSocket.send(message.toString())
    }

    fun sendClear(): Boolean {
        val currentSocket = socket ?: return false
        val currentJoinRef = joinRef ?: return false
        val currentTopic = topic() ?: return false

        if (!joined || closedByUser) return false

        val message =
            buildJsonArray {
                add(currentJoinRef)
                add(nextRef())
                add(currentTopic)
                add("clear")
                add(buildJsonObject { })
            }

        return currentSocket.send(message.toString())
    }

    private fun openSocket(currentBoardId: String, token: String) {
        val currentGeneration = generation.incrementAndGet()
        val request =
            Request.Builder()
                .url(socketUrl(token))
                .build()

        val listener =
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (currentGeneration != generation.get()) {
                        webSocket.close(1000, "stale connection")
                        return
                    }

                    socket = webSocket
                    sendJoin(webSocket, currentBoardId)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (currentGeneration != generation.get()) return
                    handleMessage(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    handleDisconnect(currentGeneration)
                }

                override fun onFailure(
                    webSocket: WebSocket,
                    t: Throwable,
                    response: Response?
                ) {
                    handleDisconnect(currentGeneration)
                }
            }

        val newSocket = okHttpClient.newWebSocket(request, listener)

        if (currentGeneration != generation.get()) {
            newSocket.close(1000, "stale connection")
        } else {
            socket = newSocket
        }
    }

    private fun sendJoin(webSocket: WebSocket, currentBoardId: String) {
        val ref = nextRef()
        joinRef = ref

        val message =
            buildJsonArray {
                add(ref)
                add(ref)
                add("board:$currentBoardId")
                add("phx_join")
                add(buildJsonObject { })
            }

        webSocket.send(message.toString())
    }

    private fun handleMessage(text: String) {
        val message =
            runCatching { json.parseToJsonElement(text).jsonArray }.getOrNull()
                ?: return

        val ref = message.getOrNull(1)?.jsonPrimitive?.contentOrNull
        val event = message.getOrNull(3)?.jsonPrimitive?.contentOrNull ?: return
        val payload = message.getOrNull(4)?.jsonObject ?: return

        when (event) {
            "phx_reply" -> {
                if (ref != null && ref == joinRef) {
                    handleJoinReply(payload)
                }
            }

            "object_added" -> {
                val objectJson = payload["object"] ?: return

                val objectDto =
                    runCatching {
                        json.decodeFromJsonElement(
                            BoardObjectDto.serializer(),
                            objectJson
                        )
                    }.getOrNull() ?: return

                _events.tryEmit(BoardSocketEvent.ObjectAdded(objectDto))
            }

            "board_cleared" -> {
                _events.tryEmit(BoardSocketEvent.Cleared)
            }

            "phx_error", "phx_close" -> {
                handleDisconnect(generation.get())
            }
        }
    }

    private fun handleJoinReply(payload: kotlinx.serialization.json.JsonObject) {
        val status = payload["status"]?.jsonPrimitive?.contentOrNull

        if (status != "ok") {
            val reason =
                payload["response"]
                    ?.jsonObject
                    ?.get("reason")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?: "join_failed"

            joined = false
            closedByUser = true
            heartbeatJob?.cancel()
            _events.tryEmit(
                BoardSocketEvent.Failed("Не удалось подключиться: $reason")
            )
            _events.tryEmit(
                BoardSocketEvent.ConnectionChanged(BoardConnectionState.DISCONNECTED)
            )
            socket?.close(1000, "join failed")
            return
        }

        val responseJson = payload["response"]?.jsonObject ?: return

        val response =
            runCatching {
                json.decodeFromJsonElement(
                    BoardJoinResponse.serializer(),
                    responseJson
                )
            }.getOrNull() ?: return

        joined = true
        reconnectAttempt.set(0)
        _events.tryEmit(
            BoardSocketEvent.Joined(
                objects = response.objects,
                role = response.role
            )
        )
        _events.tryEmit(
            BoardSocketEvent.ConnectionChanged(BoardConnectionState.CONNECTED)
        )
        startHeartbeat(generation.get())
    }

    private fun startHeartbeat(currentGeneration: Int) {
        heartbeatJob?.cancel()

        heartbeatJob = scope.launch {
            while (isActive) {
                delay(25_000)

                if (currentGeneration != generation.get() || !joined) {
                    break
                }

                val currentSocket = socket ?: break
                val message =
                    buildJsonArray {
                        add(JsonNull)
                        add(nextRef())
                        add("phoenix")
                        add("heartbeat")
                        add(buildJsonObject { })
                    }

                currentSocket.send(message.toString())
            }
        }
    }

    private fun handleDisconnect(currentGeneration: Int) {
        if (currentGeneration != generation.get() || closedByUser) return

        joined = false
        heartbeatJob?.cancel()
        socket = null
        _events.tryEmit(
            BoardSocketEvent.ConnectionChanged(BoardConnectionState.RECONNECTING)
        )
        scheduleReconnect()
    }

    private fun scheduleReconnect() {
        if (closedByUser || boardId == null || reconnectJob?.isActive == true) {
            return
        }

        val attempt = reconnectAttempt.getAndIncrement()
        val exponent = min(attempt, 4)
        val delayMs = min(1_000L shl exponent, 15_000L)

        reconnectJob = scope.launch {
            delay(delayMs)

            if (closedByUser) return@launch

            val currentBoardId = boardId ?: return@launch
            sessionRepository.restore()
            val token = sessionRepository.token()

            if (token.isNullOrBlank()) {
                _events.tryEmit(
                    BoardSocketEvent.Failed("Нет токена авторизации")
                )
                _events.tryEmit(
                    BoardSocketEvent.ConnectionChanged(BoardConnectionState.DISCONNECTED)
                )
                return@launch
            }

            _events.tryEmit(
                BoardSocketEvent.ConnectionChanged(BoardConnectionState.RECONNECTING)
            )
            openSocket(currentBoardId, token)
        }
    }

    private fun closeCurrentSocket() {
        generation.incrementAndGet()
        joined = false
        joinRef = null
        socket?.close(1000, "closed")
        socket = null
    }

    private fun topic(): String? =
        boardId?.let { "board:$it" }

    private fun nextRef(): String =
        refCounter.incrementAndGet().toString()

    private fun socketUrl(token: String): String {
        val base = BuildConfig.API_BASE_URL.trimEnd('/')

        val webSocketBase =
            when {
                base.startsWith("https://") ->
                    "wss://${base.removePrefix("https://")}"

                base.startsWith("http://") ->
                    "ws://${base.removePrefix("http://")}"

                else -> base
            }

        val encodedToken = URLEncoder.encode(token, "UTF-8")
        return "$webSocketBase/socket/websocket?vsn=2.0.0&token=$encodedToken"
    }
}
