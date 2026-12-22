package com.obsremote.phone

import android.graphics.Bitmap
import kotlinx.coroutines.async

/** What the phone screens need from a video mixer: OBS (Obs.kt) or vMix (Vmix.kt). */
interface Mixer {
    /** "obs" or "vmix" */
    val kind: String
    val alive: Boolean

    /** Sound levels (name to peak dB), many times a second while subscribe(true). */
    var onMeters: ((List<Pair<String, Double>>) -> Unit)?

    suspend fun connect()
    fun close()
    fun subscribe(meters: Boolean)

    /** Scenes (OBS) or inputs (vMix), with what is in Program and Preview. */
    suspend fun scenes(): SceneList
    suspend fun setProgram(scene: String)
    suspend fun setPreview(scene: String)
    /** Preview goes live with the mixer's own transition. */
    suspend fun transition()
    suspend fun setStudioMode(on: Boolean)
    /** vMix overlay button 1-4 on an input: in if it is off, out if it is on. */
    suspend fun toggleOverlay(channel: Int, scene: String) {}
    suspend fun screenshot(scene: String, width: Int, quality: Int): Bitmap?

    suspend fun stream(): StreamInfo
    /** Where the stream goes now, or null when the mixer cannot tell (vMix). */
    suspend fun streamTarget(): StreamTarget? = null
    /** Set the stream key, and the server address when not blank. */
    suspend fun setStreamTarget(server: String, key: String)
    suspend fun startStream()
    suspend fun stopStream()

    /** Muted? and fader level in dB. */
    suspend fun audioState(input: String): Pair<Boolean, Double>

    /** vMix: the input's Audio button (all its sound), and its M button (send it to Master = the stream). */
    suspend fun setInputAudio(scene: String, on: Boolean) {}
    suspend fun setInputMaster(scene: String, on: Boolean) {}
    suspend fun masterAudioOn() {}
    /** Why no sound goes out of Master: "muted", "volume", "inputs" (all off), "silent"; null = fine or unknown. */
    fun masterProblem(): String? = null

    // ---- listening on the phone (Listen.kt) ----
    /** A word key when listening cannot work yet, else null. */
    suspend fun listenProblem(): String? = null
    /** The helper is waiting for the sound: start sending it. */
    suspend fun listenStarted() {}
    suspend fun listenEnded() {}

    // ---- Program on a screen ----
    suspend fun monitors(): List<Monitor>
    /** Program full screen on a display, or in a window when monitor is -1. */
    suspend fun programProjector(monitor: Int)
    /** True when the mixer can close what programProjector opened. */
    suspend fun hasHelper(): Boolean
    suspend fun closeProjectors()
    /** The size the mixer draws its picture at. */
    suspend fun canvas(): Pair<Int, Int>
}

/** An input's sound in vMix: does it have any, is its Audio button on, does it go to Master. */
data class Sound(val has: Boolean, val on: Boolean, val master: Boolean)

/** Stream destination: service name (OBS's list, e.g. "YouTube - RTMPS"; blank = custom), server, key. */
data class StreamTarget(val service: String, val server: String, val key: String)

/** A mixer found on the Wi-Fi. */
data class Found(val kind: String, val host: String, val port: Int)

object Mixers {
    fun create(kind: String, host: String, port: Int, user: String, password: String): Mixer =
        if (kind == "vmix") Vmix(host, port, user, password) else Obs(host, port, password)

    fun defaultPort(kind: String) = if (kind == "vmix") Vmix.DEFAULT_PORT else Obs.DEFAULT_PORT
}

/** What to connect to (remembered between app starts). */
data class Target(val kind: String, val host: String, val port: Int, val user: String, val password: String)

/** True when something answers on host:port. */
suspend fun portOpen(host: String, port: Int): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    try {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, port), 800) }
        true
    } catch (_: Exception) {
        false
    }
}

/** OBS (port 4455) and vMix (port 8088) on the phone's Wi-Fi. */
suspend fun searchAll(): List<Found> = kotlinx.coroutines.coroutineScope {
    val obs = async { Obs.search(Obs.DEFAULT_PORT).map { Found("obs", it, Obs.DEFAULT_PORT) } }
    val vmix = async {
        Obs.search(Vmix.DEFAULT_PORT).filter { Vmix.isVmix(it) }.map { Found("vmix", it, Vmix.DEFAULT_PORT) }
    }
    obs.await() + vmix.await()
}
