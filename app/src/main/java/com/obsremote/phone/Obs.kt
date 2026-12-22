package com.obsremote.phone

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class WrongPassword : IOException("password")
class ObsError(val code: Int, msg: String) : IOException(msg)

/** A connection to OBS's own remote control (obs-websocket 5, built into OBS 28 and newer). */
class Obs(val host: String, val port: Int, private val password: String) : Mixer {
    override val kind = "obs"
    private val http = OkHttpClient.Builder()
        .pingInterval(10, TimeUnit.SECONDS)
        .connectTimeout(4, TimeUnit.SECONDS)
        .build()
    private var ws: WebSocket? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val hello = CompletableDeferred<JSONObject>()
    private val identified = CompletableDeferred<Unit>()

    @Volatile
    override var alive = false
        private set

    @Volatile
    override var onMeters: ((List<Pair<String, Double>>) -> Unit)? = null

    override suspend fun connect() {
        val listener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val msg = try { JSONObject(text) } catch (_: Exception) { return }
                val d = msg.optJSONObject("d") ?: JSONObject()
                when (msg.optInt("op", -1)) {
                    0 -> hello.complete(d)
                    2 -> { alive = true; identified.complete(Unit) }
                    7 -> pending.remove(d.optString("requestId"))?.complete(d)
                    5 -> if (d.optString("eventType") == "InputVolumeMeters") onMeters?.let { f ->
                        try { f(meters(d.optJSONObject("eventData") ?: JSONObject())) } catch (_: Exception) {}
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                fail(if (code == 4009) WrongPassword() else IOException("closed $code $reason"))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                fail(if (code == 4009) WrongPassword() else IOException("closed $code"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                fail(IOException(t.message ?: "failed"))
            }
        }
        ws = http.newWebSocket(Request.Builder().url("ws://$host:$port").build(), listener)
        withTimeout(6000) {
            val h = hello.await()
            val ident = JSONObject().put("rpcVersion", 1).put("eventSubscriptions", 0)
            h.optJSONObject("authentication")?.let { a ->
                val secret = b64(sha256(password + a.getString("salt")))
                ident.put("authentication", b64(sha256(secret + a.getString("challenge"))))
            }
            ws?.send(JSONObject().put("op", 1).put("d", ident).toString())
            identified.await()
        }
    }

    private fun fail(e: IOException) {
        alive = false
        hello.completeExceptionally(e)
        identified.completeExceptionally(e)
        pending.values.forEach { it.completeExceptionally(e) }
        pending.clear()
    }

    /** Which events OBS sends (sound meters are many a second, so only while they are shown). */
    override fun subscribe(meters: Boolean) {
        val subs = if (meters) EVENT_METERS else 0
        ws?.send(JSONObject().put("op", 3).put("d", JSONObject().put("eventSubscriptions", subs)).toString())
    }

    override fun close() {
        alive = false
        ws?.close(1000, null)
        http.dispatcher.executorService.shutdown()
    }

    suspend fun call(type: String, data: JSONObject = JSONObject(), timeoutMs: Long = 5000): JSONObject {
        val socket = ws
        if (socket == null || !alive) throw IOException("not connected")
        val id = UUID.randomUUID().toString()
        val slot = CompletableDeferred<JSONObject>()
        pending[id] = slot
        val sent = socket.send(JSONObject().put("op", 6).put("d",
            JSONObject().put("requestType", type).put("requestId", id).put("requestData", data)).toString())
        if (!sent) {
            pending.remove(id)
            throw IOException("not connected")
        }
        val reply = try {
            withTimeout(timeoutMs) { slot.await() }
        } finally {
            pending.remove(id)
        }
        val status = reply.optJSONObject("requestStatus") ?: JSONObject()
        if (!status.optBoolean("result")) {
            throw ObsError(status.optInt("code"), status.optString("comment", type))
        }
        return reply.optJSONObject("responseData") ?: JSONObject()
    }

    // ---- what the phone needs ------------------------------------------------------------
    /** Scenes in the order OBS shows them (top first). */
    override suspend fun scenes(): SceneList {
        val r = call("GetSceneList")
        val arr = r.optJSONArray("scenes")
        val names = mutableListOf<String>()
        if (arr != null) for (i in 0 until arr.length()) names += arr.getJSONObject(i).optString("sceneName")
        names.reverse()            // OBS lists the bottom scene first
        val studio = call("GetStudioModeEnabled").optBoolean("studioModeEnabled")
        return SceneList(
            names, r.optString("currentProgramSceneName").ifEmpty { null },
            if (studio) r.optString("currentPreviewSceneName").ifEmpty { null } else null, studio
        )
    }

    suspend fun streaming(): Boolean = try {
        call("GetStreamStatus").optBoolean("outputActive")
    } catch (_: ObsError) {
        false
    }

    override suspend fun setProgram(scene: String) {
        call("SetCurrentProgramScene", JSONObject().put("sceneName", scene))
    }

    override suspend fun setPreview(scene: String) {
        call("SetCurrentPreviewScene", JSONObject().put("sceneName", scene))
    }

    /** Studio mode: the preview goes live with the transition chosen in OBS. */
    override suspend fun transition() {
        call("TriggerStudioModeTransition")
    }

    override suspend fun setStudioMode(on: Boolean) {
        call("SetStudioModeEnabled", JSONObject().put("studioModeEnabled", on))
    }

    override suspend fun screenshot(scene: String, width: Int, quality: Int): Bitmap? {
        val r = call("GetSourceScreenshot", JSONObject().put("sourceName", scene).put("imageFormat", "jpg")
            .put("imageWidth", width).put("imageCompressionQuality", quality), 6000)
        // decoding a picture takes time: never on the screen's own thread
        return withContext(Dispatchers.Default) {
            val data = r.optString("imageData").substringAfter("base64,", "")
            if (data.isEmpty()) return@withContext null
            val bytes = Base64.decode(data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    override suspend fun stream(): StreamInfo {
        val r = call("GetStreamStatus")
        return StreamInfo(r.optBoolean("outputActive"), r.optBoolean("outputReconnecting"),
            r.optString("outputTimecode", ""), r.optLong("outputBytes"),
            r.optLong("outputSkippedFrames"), r.optLong("outputTotalFrames"))
    }

    /** The PC's screens, as OBS numbers them. */
    override suspend fun monitors(): List<Monitor> {
        val arr = call("GetMonitorList").optJSONArray("monitors") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val m = arr.getJSONObject(i)
            Monitor(m.optInt("monitorIndex", i), m.optString("monitorName", "Display ${i + 1}"),
                m.optInt("monitorWidth"), m.optInt("monitorHeight"),
                m.optInt("monitorPositionX") == 0 && m.optInt("monitorPositionY") == 0)
        }
    }

    /** Program full screen on a display, or in its own window when monitor is -1. */
    override suspend fun programProjector(monitor: Int) {
        val d = JSONObject().put("videoMixType", "OBS_WEBSOCKET_VIDEO_MIX_TYPE_PROGRAM")
        if (monitor >= 0) d.put("monitorIndex", monitor)
        call("OpenVideoMixProjector", d)
    }

    /** True when the PC helper script (pc-helper/obs-remote-projectors.lua) is loaded in OBS. */
    override suspend fun hasHelper(): Boolean {
        val arr = call("GetHotkeyList").optJSONArray("hotkeys") ?: return false
        return (0 until arr.length()).any { arr.optString(it) == HELPER_HOTKEY }
    }

    // Listening: the same script sends the stream's audio track to the PC helper (no monitoring needed)
    override suspend fun listenProblem(): String? {
        val arr = call("GetHotkeyList").optJSONArray("hotkeys")
        val names = (0 until (arr?.length() ?: 0)).map { arr!!.optString(it) }
        return when {
            LISTEN_HOTKEY in names -> null
            HELPER_HOTKEY in names -> "listen_err_script_old"
            else -> "listen_err_script"
        }
    }
    override suspend fun listenStarted() { call("TriggerHotkeyByName", JSONObject().put("hotkeyName", LISTEN_HOTKEY)) }
    override suspend fun listenEnded() { if (alive) call("TriggerHotkeyByName", JSONObject().put("hotkeyName", LISTEN_HOTKEY + "_stop")) }

    /** Closes every projector window; needs the PC helper script. */
    override suspend fun closeProjectors() {
        call("TriggerHotkeyByName", JSONObject().put("hotkeyName", HELPER_HOTKEY))
    }

    /** The size OBS draws its picture at (Settings > Video > Base canvas). */
    override suspend fun canvas(): Pair<Int, Int> {
        val r = call("GetVideoSettings")
        return r.optInt("baseWidth") to r.optInt("baseHeight")
    }

    override suspend fun streamTarget(): StreamTarget {
        val r = call("GetStreamServiceSettings")
        val s = r.optJSONObject("streamServiceSettings") ?: JSONObject()
        val service = if (r.optString("streamServiceType") == "rtmp_common") s.optString("service") else ""
        return StreamTarget(service, s.optString("server"), s.optString("key"))
    }

    /**
     * A service picked in OBS (YouTube, Facebook...) keeps its service and server when only the
     * key changes; a new server address makes it a Custom server.
     */
    override suspend fun setStreamTarget(server: String, key: String) {
        val r = call("GetStreamServiceSettings")
        val type = r.optString("streamServiceType")
        val s = r.optJSONObject("streamServiceSettings") ?: JSONObject()
        val newServer = server.trim()
        val (newType, settings) = if (type == "rtmp_common" && (newServer.isEmpty() || newServer == s.optString("server"))) {
            "rtmp_common" to JSONObject(s.toString()).put("key", key.trim())
        } else {
            "rtmp_custom" to JSONObject().put("server", newServer.ifEmpty { s.optString("server") })
                .put("key", key.trim()).put("use_auth", false)
        }
        call("SetStreamServiceSettings", JSONObject().put("streamServiceType", newType).put("streamServiceSettings", settings))
    }

    override suspend fun startStream() { call("StartStream") }
    override suspend fun stopStream() { call("StopStream") }

    /** Muted? and fader level in dB, for one audio source. */
    override suspend fun audioState(input: String): Pair<Boolean, Double> {
        val muted = call("GetInputMute", JSONObject().put("inputName", input)).optBoolean("inputMuted")
        val db = call("GetInputVolume", JSONObject().put("inputName", input)).optDouble("inputVolumeDb", 0.0)
        return muted to db
    }

    suspend fun setMute(input: String, muted: Boolean) {
        call("SetInputMute", JSONObject().put("inputName", input).put("inputMuted", muted))
    }

    companion object {
        const val DEFAULT_PORT = 4455
        const val EVENT_METERS = 1 shl 16

        /** InputVolumeMeters event -> name to peak level in dB (loudest channel). */
        fun meters(data: JSONObject): List<Pair<String, Double>> {
            val out = mutableListOf<Pair<String, Double>>()
            val arr = data.optJSONArray("inputs") ?: return out
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val levels = o.optJSONArray("inputLevelsMul")
                var peak = 0.0
                if (levels != null) for (c in 0 until levels.length()) {
                    val ch = levels.optJSONArray(c) ?: continue
                    peak = maxOf(peak, ch.optDouble(1, 0.0))     // [magnitude, peak, input peak]
                }
                out += o.optString("inputName") to (if (peak > 1e-6) 20 * Math.log10(peak) else -100.0)
            }
            return out
        }

        private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
        const val HELPER_HOTKEY = "obsremote.close_projectors"
        const val LISTEN_HOTKEY = "obsremote.listen"
        const val HELPER_URL = "github.com/AlberBM/Universal-Streaming-Remote-Control/releases"

        private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

        /** The phone's own Wi-Fi addresses, e.g. 192.168.1.37. */
        fun ownAddresses(): List<Inet4Address> = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
        } catch (_: Exception) {
            emptyList()
        }

        /** Knocks on a port of every address on the phone's network (x.y.z.1 to 254). */
        suspend fun search(port: Int = DEFAULT_PORT): List<String> = withContext(Dispatchers.IO) {
            val bases = ownAddresses().map { it.hostAddress!!.substringBeforeLast('.') }.distinct()
            val gate = Semaphore(64)
            coroutineScope {
                bases.flatMap { base ->
                    (1..254).map { n ->
                        async {
                            gate.withPermit {
                                val ip = "$base.$n"
                                try {
                                    Socket().use { it.connect(InetSocketAddress(ip, port), 400) }
                                    ip
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }

        /** OBS's Connect Info QR code: "obsws://192.168.1.50:4455/password" -> (address, password) */
        fun fromQr(text: String?): Pair<String, String>? {
            val t = text?.trim() ?: return null
            if (!t.startsWith("obsws://", ignoreCase = true)) return null
            val rest = t.substring(8)
            val slash = rest.indexOf('/')
            val address = if (slash < 0) rest else rest.substring(0, slash)
            val password = if (slash < 0) "" else android.net.Uri.decode(rest.substring(slash + 1))   // keeps "+" as it is
            if (split(address) == null) return null
            return address to password
        }

        /** "192.168.1.50" or "192.168.1.50:4455" -> (host, port) */
        fun split(address: String): Pair<String, Int>? {
            val a = address.trim().removePrefix("ws://").removePrefix("obsws://").trimEnd('/')
            if (a.isEmpty()) return null
            val i = a.lastIndexOf(':')
            if (i <= 0) return a to DEFAULT_PORT
            val port = a.substring(i + 1).toIntOrNull() ?: return null
            return a.substring(0, i) to port
        }
    }
}

data class SceneList(
    val names: List<String> = emptyList(),
    val program: String? = null,
    val preview: String? = null,        // OBS's own preview; null when studio mode is off
    val studio: Boolean = false,
    /** vMix overlay channels 1-4: channel to the input on it. null = the mixer has no overlay buttons (OBS). */
    val overlays: Map<Int, String>? = null,
    /** vMix: each input's Audio and M buttons. null = not shown (OBS). */
    val sound: Map<String, Sound>? = null,
)

data class StreamInfo(
    val active: Boolean = false,
    val reconnecting: Boolean = false,
    val timecode: String = "",
    val bytes: Long = 0,
    val skipped: Long = 0,
    val total: Long = 0,
    val detailed: Boolean = true,       // false for vMix: it does not report bitrate or dropped frames
)

data class Monitor(val index: Int, val name: String, val width: Int, val height: Int, val main: Boolean)
