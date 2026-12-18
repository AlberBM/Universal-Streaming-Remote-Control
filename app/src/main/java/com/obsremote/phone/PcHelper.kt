package com.obsremote.phone

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The Stream Control PC helper (pc-helper/vmix/vmix-picture-helper.ps1, port 8098, version 5+):
 * besides vMix pictures it can open OBS or vMix on its PC, so the phone can start them.
 */
object PcHelper {
    /** One PC running the helper. installed/open: kind ("obs", "vmix") to true/false. */
    data class Pc(val host: String, val name: String, val installed: Set<String>, val open: Set<String>)

    private val http = OkHttpClient.Builder()
        .connectTimeout(800, TimeUnit.MILLISECONDS).readTimeout(3000, TimeUnit.MILLISECONDS).build()

    private suspend fun get(host: String, path: String): String? = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url("http://$host:${Vmix.HELPER_PORT}$path").build()).execute().use { r ->
                if (r.isSuccessful) r.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** What this PC has, or null when no helper 5+ answers there. */
    suspend fun pc(host: String): Pc? {
        val text = get(host, "/apps") ?: return null
        var name = host
        val installed = mutableSetOf<String>()
        val open = mutableSetOf<String>()
        for (line in text.lines()) {
            val p = line.trim().split('|')
            if (p.size == 2 && p[0] == "pc") name = p[1]
            if (p.size == 3 && (p[0] == "obs" || p[0] == "vmix")) {
                if (p[1] == "1") installed += p[0]
                if (p[2] == "1") open += p[0]
            }
        }
        if (installed.isEmpty()) return null
        return Pc(host, name, installed, open)
    }

    /** Helpers on the phone's Wi-Fi, one per PC (a PC on cable and Wi-Fi answers twice). */
    suspend fun search(prefer: String): List<Pc> = coroutineScope {
        val all = Obs.search(Vmix.HELPER_PORT).map { async { pc(it) } }.awaitAll().filterNotNull()
        all.groupBy { it.name }.values.map { same -> same.firstOrNull { it.host == prefer } ?: same.first() }
    }

    /**
     * OBS's WebSocket port and password, read by the helper (version 7+) from OBS's own settings on
     * that PC, so nobody has to type the password or scan the QR code. Null when no helper answers.
     */
    suspend fun obs(host: String): Pair<Int, String>? {
        val text = get(host, "/obs") ?: return null
        val port = text.substringBefore('|').trim().toIntOrNull() ?: return null
        return port to text.substringAfter('|', "")
    }

    private val asked = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val slow = OkHttpClient.Builder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    /**
     * Helpers from version 8 update themselves from the Stream Control GitHub releases when asked.
     * Asked once per app start for each PC; returns the new version when it is updating, else null.
     */
    suspend fun keepUpdated(host: String): String? {
        if (!asked.add(host)) return null
        val v = get(host, "/ping")?.trim()?.substringAfterLast(' ')?.toIntOrNull() ?: return null
        if (v < 8) return null
        return withContext(Dispatchers.IO) {
            try {
                slow.newCall(Request.Builder().url("http://$host:${Vmix.HELPER_PORT}/update").build()).execute().use { r ->
                    val t = r.body?.string()?.trim() ?: ""
                    if (r.isSuccessful && t.startsWith("updating")) t.substringAfter(' ') else null
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    /** Ask the PC to open OBS or vMix. True when it is opening (or already open). */
    suspend fun open(host: String, kind: String): Boolean = get(host, "/open?app=$kind") != null
}
