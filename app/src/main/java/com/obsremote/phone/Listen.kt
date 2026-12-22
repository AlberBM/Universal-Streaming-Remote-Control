package com.obsremote.phone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/**
 * Plays the PC's program sound on the phone and checks its level. The PC helper (version 9+)
 * sends it as an endless WAV, not compressed: what vMix plays, or the stream's audio track of OBS.
 */
class Listener(private val scope: CoroutineScope, context: Context) {
    /** "" = off, "starting", "playing", or why it stopped (a word key starting with "listen_err"). */
    var state by mutableStateOf("")
        private set
    /** "", "good", "none", "quiet", "loud", "left" or "right": how the last seconds sounded. */
    var verdict by mutableStateOf("")
        private set
    var left by mutableStateOf(-100.0)
        private set
    var right by mutableStateOf(-100.0)
        private set
    val on get() = state == "starting" || state == "playing"

    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus = AudioManager.OnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop() }
    private var job: Job? = null
    @Volatile private var socket: Socket? = null

    fun stop() {
        job?.cancel()
        job = null
        val s = socket
        socket = null
        scope.launch(Dispatchers.IO) { try { s?.close() } catch (_: Exception) {} }
        clear("")
    }

    private fun clear(newState: String) {
        state = newState
        verdict = ""
        left = -100.0
        right = -100.0
        @Suppress("DEPRECATION") am.abandonAudioFocus(focus)
    }

    fun start(mixer: Mixer, host: String) {
        stop()
        state = "starting"
        @Suppress("DEPRECATION")
        am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        val me = scope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val mine = this
            val why = try {
                mixer.listenProblem() ?: run { play(mixer, host, mine); "listen_err_lost" }
            } catch (e: Problem) {
                e.word
            } catch (_: Exception) {
                if (state == "playing") "listen_err_lost" else "listen_err_helper"
            }
            // stopped by the person: nothing to say
            if (mine.isActive) launch(Dispatchers.Main) { socket = null; clear(why) }
        }
        job = me
        me.start()
    }

    private class Problem(val word: String) : IOException(word)

    private fun play(mixer: Mixer, host: String, run: CoroutineScope) {
        val s = Socket()
        socket = s
        var track: AudioTrack? = null
        try {
            s.connect(InetSocketAddress(host, Vmix.HELPER_PORT), 2500)
            s.soTimeout = 9000
            s.getOutputStream().write("GET /listen?app=${mixer.kind} HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
            val inp = DataInputStream(s.getInputStream())
            fun line(): String {
                val b = StringBuilder()
                while (true) { val c = inp.read(); if (c < 0) throw IOException("closed"); if (c == 10) break; if (c != 13) b.append(c.toChar()) }
                return b.toString()
            }
            val code = line().split(' ').getOrNull(1)?.toIntOrNull() ?: 0
            while (line().isNotEmpty()) { /* headers */ }
            if (code != 200) {
                val text = try { inp.readBytes().decodeToString() } catch (_: Exception) { "" }
                throw Problem(when {
                    text.contains("not open") -> "listen_err_vmix"
                    text.contains("busy") -> "listen_err_busy"
                    text.contains("no sound") -> "listen_err_device"
                    else -> "listen_err_old"        // helper 8 and older do not know /listen
                })
            }
            // OBS starts sending when asked (its script connects to the helper)
            runBlocking { mixer.listenStarted() }

            // WAV header: "RIFF" size "WAVE", then chunks until "data"
            fun le(n: Int): Int { var v = 0; for (i in 0 until n) v = v or (inp.readUnsignedByte() shl (8 * i)); return v }
            fun tag(): String { val b = ByteArray(4); inp.readFully(b); return String(b, Charsets.US_ASCII) }
            if (tag() != "RIFF") throw IOException("no sound")
            le(4); tag()
            var ch = 2; var rate = 48000
            while (true) {
                val t = tag(); val size = le(4)
                if (t == "data") break
                if (size !in 0..100000) throw IOException("bad header")
                if (t == "fmt ") {
                    le(2); ch = le(2); rate = le(4); le(4); le(2); le(2)
                    for (i in 16 until size) inp.read()
                } else for (i in 0 until size) inp.read()
            }
            if (ch !in 1..8 || rate !in 8000..192000) throw IOException("bad sound")

            val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val out = AudioTrack(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                max(minBuf, rate * 4 / 4), AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE)
            track = out
            out.play()
            if (run.isActive) state = "playing"

            val frames = rate / 20                          // 50 ms at a time
            val raw = ByteArray(frames * ch * 2)
            val pcm = ShortArray(frames * 2)
            val check = LevelCheck()
            while (run.isActive) {
                // Wi-Fi paused and sound piled up: skip ahead so it stays live
                val waiting = inp.available()
                if (waiting > rate * ch) {
                    var skip = (waiting - rate * ch / 5) / (ch * 2) * (ch * 2)
                    while (skip > 0) { val n = inp.skipBytes(skip); if (n <= 0) break; skip -= n }
                }
                inp.readFully(raw)
                for (f in 0 until frames) {
                    val i = f * ch * 2
                    val l = (raw[i].toInt() and 0xFF) or (raw[i + 1].toInt() shl 8)
                    val r = if (ch == 1) l else (raw[i + 2].toInt() and 0xFF) or (raw[i + 3].toInt() shl 8)
                    pcm[f * 2] = l.toShort()
                    pcm[f * 2 + 1] = r.toShort()
                }
                check.add(pcm)
                if (run.isActive) {
                    left = max(check.lastLeft, left - 2.0)
                    right = max(check.lastRight, right - 2.0)
                    verdict = check.verdict()
                }
                if (out.write(pcm, 0, pcm.size) < 0) throw IOException("speaker")
            }
        } finally {
            try { track?.pause(); track?.flush(); track?.release() } catch (_: Exception) {}
            try { s.close() } catch (_: Exception) {}
            try { runBlocking { mixer.listenEnded() } } catch (_: Exception) {}
        }
    }
}

/** Looks at the last 5 seconds: silent, too quiet, distorted, or only on one side. */
class LevelCheck {
    private class Block(val l: Int, val r: Int, val clips: Int)
    private val blocks = ArrayDeque<Block>()
    var lastLeft = -100.0; private set
    var lastRight = -100.0; private set

    /** 50 ms of stereo samples. */
    fun add(pcm: ShortArray) {
        var l = 0; var r = 0; var clips = 0
        val run = IntArray(2)
        for (i in pcm.indices) {
            val v = abs(pcm[i].toInt())
            val side = i and 1
            if (side == 0) { if (v > l) l = v } else if (v > r) r = v
            // cut-off tops: several samples in a row at the very maximum
            if (v >= 32700) { if (++run[side] == 3) clips++ } else run[side] = 0
        }
        lastLeft = db(l); lastRight = db(r)
        blocks.addLast(Block(l, r, clips))
        while (blocks.size > 100) blocks.removeFirst()
    }

    fun verdict(): String {
        if (blocks.size < 40) return ""                     // listen for 2 seconds first
        val l = db(blocks.maxOf { it.l }); val r = db(blocks.maxOf { it.r })
        val top = max(l, r)
        return when {
            top < -60 -> "none"
            blocks.count { it.clips > 0 } >= 5 -> "loud"
            top > -45 && l - r > 30 -> "left"
            top > -45 && r - l > 30 -> "right"
            top < -30 -> "quiet"
            else -> "good"
        }
    }

    private fun db(v: Int) = if (v <= 0) -100.0 else 20 * log10(v / 32768.0)
}
