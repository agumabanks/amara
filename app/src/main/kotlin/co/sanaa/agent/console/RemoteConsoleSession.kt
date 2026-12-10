package co.sanaa.agent.console

import android.content.Context
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.SecureConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * TeamViewer-style live console: a device-originated WebSocket to Cards' relay.
 * Binary frames (JPEG) flow device → admin; JSON input flows admin → device.
 *
 * Safety boundaries:
 *  - Requires config sync, owner power, AND an independent console opt-in.
 *  - The device code and lease come from the backend on every config poll; a
 *    release stops capture within one poll. No code is cached across sessions.
 *  - Every input passes AccessibilityActions' credential-surface guard.
 *  - Frames are memory-only; captureConsoleFrame() writes nothing to disk.
 */
class RemoteConsoleSession(
    private val context: Context,
    private val config: SecureConfig,
    private val actions: AccessibilityActions,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var captureJob: Job? = null
    @Volatile private var leaseExpiresAt: Long = 0L
    @Volatile private var activeCode: String? = null

    val isRunning: Boolean get() = socket != null

    /** Called from the config-poll path. Applies the backend's authoritative lease. */
    fun applyLease(state: JSONObject) {
        val enabled = state.optBoolean("console_enabled", false)
        val code = state.optString("device_code").takeIf { it.matches(Regex("[a-f0-9]{24}")) }
        val relay = state.optString("relay_url").takeIf { it.startsWith("wss://") || it.startsWith("ws://") }
        // Carbon emits ISO-8601 with an explicit offset (e.g. +00:00), which
        // Instant.parse() rejects; OffsetDateTime handles both that form and Z.
        val expires = runCatching {
            java.time.OffsetDateTime.parse(state.optString("lease_expires_at")).toInstant().toEpochMilli()
        }.getOrElse {
            runCatching { java.time.Instant.parse(state.optString("lease_expires_at")).toEpochMilli() }.getOrDefault(0L)
        }
        leaseExpiresAt = expires
        if (!enabled || code == null || relay == null || !config.consoleOptIn ||
            !config.configSyncEnabled || !config.ownerAllowsWork() || config.agentToken.isBlank()) {
            stop("lease revoked or consent off")
            return
        }
        if (socket != null && code == activeCode && expires > System.currentTimeMillis()) return
        stop("rotating session")
        activeCode = code
        connect("$relay?device=${config.deviceId}&code=$code")
    }

    private fun connect(url: String) {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer ${config.agentToken}")
            .build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                android.util.Log.i(TAG, "Console socket open")
                startCapture(webSocket)
            }
            override fun onMessage(webSocket: WebSocket, text: String) = handleInput(text)
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = stop("closed: $reason")
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = stop("failed: ${t.message}")
        })
    }

    private fun startCapture(ws: WebSocket) {
        captureJob?.cancel()
        captureJob = scope.launch {
            var delayMs = 600L
            while (isActive && socket == ws && leaseStillLive()) {
                val frame = runCatching { actions.captureConsoleFrame() }.getOrNull()
                if (frame == null) {
                    delayMs = (delayMs * 2).coerceAtMost(2000L)
                } else {
                    delayMs = 600L
                    runCatching {
                        val buffer = okio.Buffer().apply { write(frame) }
                        ws.send(buffer.readByteString())
                    }.onFailure { stop("frame send failed"); return@launch }
                }
                delay(delayMs)
            }
            stop("lease expired")
        }
    }

    private fun leaseStillLive(): Boolean =
        leaseExpiresAt > System.currentTimeMillis() && config.consoleOptIn &&
            config.configSyncEnabled && config.ownerAllowsWork()

    /** Admin→device JSON. No arbitrary code; only the typed action catalogue. */
    private fun handleInput(text: String) {
        val message = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (message.optString("type")) {
            "ping" -> socket?.send(JSONObject().put("type", "pong").toString())
            "input" -> {
                val applied = when (message.optString("action")) {
                    "tap" -> actions.consoleTap(message.optDouble("x", -1.0).toFloat(), message.optDouble("y", -1.0).toFloat())
                    "swipe" -> actions.consoleSwipe(
                        message.optDouble("x1", -1.0).toFloat(), message.optDouble("y1", -1.0).toFloat(),
                        message.optDouble("x2", -1.0).toFloat(), message.optDouble("y2", -1.0).toFloat(),
                        message.optLong("duration", 280L))
                    "back", "home", "recents" -> actions.consoleGlobalAction(message.optString("action"))
                    "volume_up", "volume_down" -> adjustVolume(message.optString("action") == "volume_up")
                    else -> false
                }
                socket?.send(JSONObject().put("type", "input-result").put("action", message.optString("action"))
                    .put("applied", applied).toString())
            }
            "release" -> stop("admin released")
        }
    }

    private fun adjustVolume(up: Boolean): Boolean {
        if (actions.isOwnerCredentialSurface()) return false
        return runCatching {
            val manager = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
            val direction = if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER
            manager.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, direction, 0)
            true
        }.getOrDefault(false)
    }

    fun stop(reason: String) {
        captureJob?.cancel(); captureJob = null
        socket?.close(1000, reason.take(100)); socket = null
        activeCode = null
        leaseExpiresAt = 0L
        android.util.Log.i(TAG, "Console stopped: $reason")
    }

    companion object { private const val TAG = "AmaraConsole" }
}
