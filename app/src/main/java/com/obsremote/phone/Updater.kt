package com.obsremote.phone

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Updates come from the GitHub repository's latest release:
 *   version.json  {"versionCode": 5, "versionName": "1.4", "notes": "...", "notes_ar": "..."}
 *   OBS-Remote.apk
 */
object Updater {
    private const val BASE = "https://github.com/AlberBM/Universal-Streaming-Remote-Control/releases/latest/download/"
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true).build()

    data class Release(val code: Long, val name: String, val notes: String, val notesAr: String)

    fun installedCode(ctx: Context): Long =
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))

    fun installedName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""

    /** The newest release, or null when there is none or it is not newer than this app. */
    suspend fun check(ctx: Context): Release? = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(BASE + "version.json?t=" + System.currentTimeMillis()).build())
            .execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val o = JSONObject(r.body!!.string())
                val rel = Release(o.getLong("versionCode"), o.optString("versionName"),
                    o.optString("notes"), o.optString("notes_ar", o.optString("notes")))
                if (rel.code > installedCode(ctx)) rel else null
            }
    }

    suspend fun download(ctx: Context, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "OBS-Remote.apk")
        http.newCall(Request.Builder().url(BASE + "OBS-Remote.apk").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body!!
            val total = body.contentLength()
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) progress(done.toFloat() / total)
                    }
                }
            }
        }
        file
    }

    /** True when Android lets this app install updates; otherwise opens that setting. */
    fun mayInstall(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        if (activity.packageManager.canRequestPackageInstalls()) return true
        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + activity.packageName)))
        return false
    }

    fun install(activity: Activity, apk: File) {
        val uri = FileProvider.getUriForFile(activity, activity.packageName + ".updates", apk)
        activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}
