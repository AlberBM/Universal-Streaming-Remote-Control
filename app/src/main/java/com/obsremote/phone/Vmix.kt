package com.obsremote.phone

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Xml
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * A connection to vMix's Web API (port 8088, Settings > Web Controller).
 * vMix cannot send pictures, so they come from the small PC helper
 * (pc-helper/vmix/vmix-picture-helper.ps1, port 8098) when it is running.
 */
class Vmix(val host: String, val port: Int, private val user: String, private val password: String) : Mixer {
    override val kind = "vmix"

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var meterJob: Job? = null

    @Volatile override var alive = false
        private set
    @Volatile override var onMeters: ((List<Pair<String, Double>>) -> Unit)? = null

    /** Is the picture helper answering on the vMix PC? */
    @Volatile var pictures = false
        private set

    private class Input(val key: String, val number: Int, val title: String, val type: String,
                        val audio: Boolean, val muted: Boolean, val master: Boolean, val volume: Double,
                        val meter1: Double, val meter2: Double)

    private class State(val inputs: List<Input>, val preview: Int, val active: Int,
                        val streaming: Boolean, val fullscreen: Boolean,
                        val masterMuted: Boolean, val masterVolume: Double, val master1: Double, val master2: Double,
                        val overlays: Map<Int, Int>)   // overlay channel -> input number on it

    @Volatile private var last: State? = null
    @Volatile private var names: Map<String, Input> = emptyMap()     // shown name -> input
    @Volatile private var streamSince = 0L
    @Volatile private var soundAt = 0L          // when Master last had sound (above -60 dB)

    // ---- talking to vMix ---------------------------------------------------------------------
    private fun request(url: String): Request {
        val b = Request.Builder().url(url)
        if (user.isNotEmpty() || password.isNotEmpty()) b.header("Authorization", Credentials.basic(user, password))
        return b.build()
    }

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        http.newCall(request("http://$host:$port$path")).execute().use { r ->
            if (r.code == 401) throw WrongPassword()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body!!.string()
        }
    }

    /** Runs one vMix function, e.g. fn("PreviewInput", "Input" to key). */
    private suspend fun fn(name: String, vararg params: Pair<String, String>) {
        val q = StringBuilder("/api/?Function=").append(name)
        for ((k, v) in params) q.append('&').append(k).append('=').append(java.net.URLEncoder.encode(v, "UTF-8"))
        get(q.toString())
    }

    private suspend fun state(): State {
        val s = try {
            parse(get("/api/"))
        } catch (e: WrongPassword) {
            alive = false; throw e
        } catch (e: Exception) {
            alive = false; throw IOException(e.message ?: "vMix")
        }
        last = s
        val now = System.currentTimeMillis()
        // a pause in speech is normal: Master counts as silent only after a while without any sound
        if (soundAt == 0L || (!s.masterMuted && maxOf(s.master1, s.master2) > 0.001)) soundAt = now
        if (s.streaming && streamSince == 0L) streamSince = System.currentTimeMillis()
        if (!s.streaming) streamSince = 0L
        return s
    }

    override suspend fun connect() {
        state()
        alive = true
        pictures = helperRunning()
    }

    @Volatile private var helperChecked = 0L

    /** Does the picture helper answer on the vMix PC? */
    private suspend fun helperRunning(): Boolean {
        helperChecked = System.currentTimeMillis()
        return try {
            withContext(Dispatchers.IO) {
                http.newBuilder().connectTimeout(1500, TimeUnit.MILLISECONDS).build()
                    .newCall(Request.Builder().url("http://$host:$HELPER_PORT/ping").build()).execute()
                    .use { it.isSuccessful && it.body!!.string().startsWith("obs-remote-vmix-helper") }
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun close() {
        alive = false
        scope.cancel()
        http.dispatcher.executorService.shutdown()
    }

    /** vMix has no meter events: read the levels about 8 times a second while they are shown. */
    override fun subscribe(meters: Boolean) {
        meterJob?.cancel()
        meterJob = null
        if (!meters) return
        meterJob = scope.launch {
            while (isActive && alive) {
                try {
                    val s = state()
                    val list = mutableListOf("Master" to db(maxOf(s.master1, s.master2)))
                    for (i in s.inputs) if (i.audio) list += display(i) to db(maxOf(i.meter1, i.meter2))
                    onMeters?.invoke(list)
                } catch (_: Exception) {
                }
                delay(120)
            }
        }
    }

    // ---- what the phone needs ------------------------------------------------------------
    override suspend fun scenes(): SceneList {
        val s = state()
        val map = LinkedHashMap<String, Input>()
        for (i in s.inputs) map[display(i)] = i
        names = map
        val program = map.entries.firstOrNull { it.value.number == s.active }?.key
        val preview = map.entries.firstOrNull { it.value.number == s.preview }?.key
        val overlays = HashMap<Int, String>()
        for ((ch, number) in s.overlays) if (ch in 1..OVERLAYS)
            map.entries.firstOrNull { it.value.number == number }?.let { overlays[ch] = it.key }
        return SceneList(map.keys.toList(), program, preview, studio = true, overlays = overlays,
            sound = map.mapValues { (_, i) -> Sound(i.audio, i.audio && !i.muted, i.master) })
    }

    // the same buttons as in vMix: Audio (green) on the input, and M in the Audio Mixer
    override suspend fun setInputAudio(scene: String, on: Boolean) = fn(if (on) "AudioOn" else "AudioOff", "Input" to key(scene))
    override suspend fun setInputMaster(scene: String, on: Boolean) =
        fn(if (on) "AudioBusOn" else "AudioBusOff", "Input" to key(scene), "Value" to "M")
    override suspend fun masterAudioOn() = fn("MasterAudioOn")

    override fun masterProblem(): String? {
        val s = last ?: return null
        return when {
            s.masterMuted -> "muted"
            s.masterVolume <= 0.0 -> "volume"
            System.currentTimeMillis() - soundAt < SILENT_MS -> null
            s.inputs.none { it.audio && !it.muted && it.master } -> "inputs"
            else -> "silent"
        }
    }

    /** vMix's own overlay buttons: OverlayInput1..4 bring the input in, or take it out if it is already on. */
    override suspend fun toggleOverlay(channel: Int, scene: String) = fn("OverlayInput$channel", "Input" to key(scene))

    /** vMix input titles can repeat: number them like vMix does ("1 Camera"). */
    private fun display(i: Input): String {
        val same = last?.inputs?.count { it.title == i.title } ?: 1
        return if (same > 1) "${i.number} ${i.title}" else i.title
    }

    private fun key(scene: String): String = names[scene]?.key ?: throw IOException("no input $scene")

    override suspend fun setProgram(scene: String) = fn("CutDirect", "Input" to key(scene))
    override suspend fun setPreview(scene: String) = fn("PreviewInput", "Input" to key(scene))
    /** Same as vMix's first transition button (Fade unless changed in vMix). */
    override suspend fun transition() = fn("Transition1")
    override suspend fun setStudioMode(on: Boolean) {}     // vMix always has a Preview

    override suspend fun screenshot(scene: String, width: Int, quality: Int): Bitmap? {
        if (!pictures) {
            // helper started after we connected? look again every 5 seconds
            if (System.currentTimeMillis() - helperChecked < 5000) return null
            pictures = helperRunning()
            if (!pictures) return null
        }
        val k = key(scene)
        // what is live: vMix's output picture, so overlays (logo, titles) show too
        val live = names[scene]?.number == last?.active
        return try {
            (if (live) snap("output", width) else null) ?: snap(k, width)
        } catch (e: IOException) {
            pictures = helperRunning()   // helper closed: show the "no picture" note again
            null
        }
    }

    /** One picture from the helper; null if it has none (helper 1 does not know "output"). */
    private suspend fun snap(input: String, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url("http://$host:$HELPER_PORT/snap?input=$input&w=$width").build()).execute().use { r ->
            if (!r.isSuccessful) return@use null
            val bytes = r.body!!.bytes()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    override suspend fun stream(): StreamInfo {
        val s = last ?: state()
        val ms = if (s.streaming && streamSince > 0) System.currentTimeMillis() - streamSince else 0L
        val tc = String.format(Locale.US, "%02d:%02d:%02d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60)
        return StreamInfo(s.streaming, false, tc, detailed = false)
    }

    /** vMix's first stream destination ("0,"): server only when typed, then the key. */
    override suspend fun setStreamTarget(server: String, key: String) {
        if (server.isNotBlank()) fn("StreamingSetURL", "Value" to "0,${server.trim()}")
        fn("StreamingSetKey", "Value" to "0,${key.trim()}")
    }

    override suspend fun startStream() = fn("StartStreaming")
    override suspend fun stopStream() = fn("StopStreaming")

    override suspend fun audioState(input: String): Pair<Boolean, Double> {
        val s = last ?: state()
        if (input == "Master") return s.masterMuted to volDb(s.masterVolume)
        val i = names[input] ?: s.inputs.firstOrNull { display(it) == input } ?: return false to 0.0
        return i.muted to volDb(i.volume)
    }

    // ---- Program on a screen: vMix's own Fullscreen output ---------------------------------
    /**
     * The vMix PC's screens, from the picture helper (version 4 and newer), so the phone can
     * choose one. Without it: one entry, vMix's Fullscreen on the screen set in vMix.
     */
    override suspend fun monitors(): List<Monitor> {
        val list = try {
            helperText("/screens")?.lines()?.mapNotNull { l ->
                val f = l.trim().split('|')
                if (f.size < 4) null
                else Monitor(f[0].toIntOrNull() ?: return@mapNotNull null, "Screen ${f[0]}",
                    f[1].toIntOrNull() ?: 0, f[2].toIntOrNull() ?: 0, f[3] == "1")
            }
        } catch (_: Exception) {
            null
        }
        return if (!list.isNullOrEmpty()) list else listOf(Monitor(VMIX_DECIDES, "vMix Fullscreen", 0, 0, false))
    }

    /** On a chosen screen (helper moves it there, full size, always on top), or where vMix puts it. */
    override suspend fun programProjector(monitor: Int) {
        if (monitor == VMIX_DECIDES) return fn("FullscreenOn")
        helperText("/show?screen=$monitor") ?: throw IOException("the vMix picture helper did not answer")
    }

    /** Text from the picture helper, or null when it is not running or does not know the path. */
    private suspend fun helperText(path: String): String? = withContext(Dispatchers.IO) {
        try {
            http.newBuilder().readTimeout(10, TimeUnit.SECONDS).build()
                .newCall(Request.Builder().url("http://$host:$HELPER_PORT$path").build()).execute().use { r ->
                    if (r.isSuccessful) r.body!!.string() else null
                }
        } catch (_: IOException) {
            null
        }
    }
    override suspend fun hasHelper(): Boolean = true            // vMix can turn it off itself
    override suspend fun closeProjectors() = fn("FullscreenOff")
    override suspend fun canvas(): Pair<Int, Int> = 0 to 0       // vMix does not say; no warning

    /** Is vMix's Fullscreen output on now? */
    fun fullscreen(): Boolean = last?.fullscreen == true

    companion object {
        const val DEFAULT_PORT = 8088
        const val HELPER_PORT = 8098
        /** Master without any sound for this long: warn. */
        const val SILENT_MS = 10_000L
        /** Overlay buttons shown on each input, like vMix's 1 2 3 4. */
        const val OVERLAYS = 4
        /** Monitor index meaning "the screen chosen in vMix's settings" (no helper to choose). */
        const val VMIX_DECIDES = -2

        private fun db(level: Double) = if (level > 1e-6) 20 * Math.log10(level) else -100.0

        /** vMix volume 0..100 (100 = 0 dB) to dB, as vMix's own meter scale. */
        private fun volDb(v: Double) = if (v <= 0.0) -100.0 else 20 * Math.log10(Math.pow(v / 100.0, 2.0))

        /** Does this address answer like vMix's Web API? (401 counts: vMix with a password.) */
        suspend fun isVmix(host: String, port: Int = DEFAULT_PORT): Boolean = withContext(Dispatchers.IO) {
            try {
                OkHttpClient.Builder().connectTimeout(800, TimeUnit.MILLISECONDS).readTimeout(1500, TimeUnit.MILLISECONDS)
                    .build().newCall(Request.Builder().url("http://$host:$port/api/").build()).execute().use { r ->
                        r.code == 401 || (r.isSuccessful && r.body!!.string().contains("<vmix>"))
                    }
            } catch (_: Exception) {
                false
            }
        }

        private fun parse(xml: String): State {
            val p = Xml.newPullParser()
            p.setInput(StringReader(xml))
            val inputs = mutableListOf<Input>()
            var preview = 0; var active = 0
            var streaming = false; var fullscreen = false
            var mMuted = false; var mVol = 100.0; var m1 = 0.0; var m2 = 0.0
            var path = ""
            val overlays = HashMap<Int, Int>()
            var overlay = 0
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> {
                        path = p.name
                        fun a(n: String) = p.getAttributeValue(null, n)
                        when (p.name) {
                            "overlay" -> overlay = if (p.depth == 3) a("number")?.toIntOrNull() ?: 0 else 0
                            "input" -> if (p.depth == 3) inputs += Input(
                                a("key") ?: "", a("number")?.toIntOrNull() ?: 0, a("title") ?: "", a("type") ?: "",
                                audio = a("muted") != null, muted = a("muted") == "True",
                                master = a("audiobusses")?.split(',')?.any { it.trim() == "M" } ?: true,
                                volume = a("volume")?.toDoubleOrNull() ?: 100.0,
                                meter1 = a("meterF1")?.toDoubleOrNull() ?: 0.0, meter2 = a("meterF2")?.toDoubleOrNull() ?: 0.0)
                            "master" -> {
                                mMuted = a("muted") == "True"; mVol = a("volume")?.toDoubleOrNull() ?: 100.0
                                m1 = a("meterF1")?.toDoubleOrNull() ?: 0.0; m2 = a("meterF2")?.toDoubleOrNull() ?: 0.0
                            }
                        }
                    }
                    XmlPullParser.TEXT -> if (p.depth == 3 && path == "overlay" && overlay > 0) {
                        p.text.trim().toIntOrNull()?.let { overlays[overlay] = it }
                    } else if (p.depth == 2) when (path) {
                        "preview" -> preview = p.text.trim().toIntOrNull() ?: preview
                        "active" -> active = p.text.trim().toIntOrNull() ?: active
                        "streaming" -> streaming = p.text.trim().equals("True", true)
                        "fullscreen" -> fullscreen = p.text.trim().equals("True", true)
                    }
                    XmlPullParser.END_TAG -> path = ""
                }
            }
            return State(inputs, preview, active, streaming, fullscreen, mMuted, mVol, m1, m2, overlays)
        }
    }
}
