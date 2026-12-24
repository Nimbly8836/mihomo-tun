package com.mihomotun.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class ReleaseUpdateInfo(
    val latestTag: String,
    val currentVersion: String,
    val hasUpdate: Boolean,
    val title: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
    val moduleZipUrl: String
)

object AppUpdater {
    private const val LATEST_API = "https://api.github.com/repos/Nimbly8836/mihomo-tun/releases/latest"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkLatestRelease(currentVersion: String): ReleaseUpdateInfo = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(LATEST_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MihomoTun-Android/$currentVersion")
            .get()
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("GitHub API HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        parseLatestRelease(body, currentVersion)
    }

    fun parseLatestRelease(json: String, currentVersion: String): ReleaseUpdateInfo {
        val obj = JSONObject(json)
        val tag = obj.optString("tag_name", "").trim()
        val title = obj.optString("name", tag).ifBlank { tag }
        val notes = obj.optString("body", "").trim()
        val htmlUrl = obj.optString("html_url", "https://github.com/Nimbly8836/mihomo-tun/releases/latest")

        var apkUrl = ""
        var apkName = ""
        var apkSize = 0L
        var zipUrl = ""

        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val url = a.optString("browser_download_url", "")
                val size = a.optLong("size", 0L)
                if (name.endsWith(".apk", ignoreCase = true) && (apkUrl.isEmpty() || name.contains("v"))) {
                    apkUrl = url
                    apkName = name
                    apkSize = size
                } else if (name.endsWith(".zip", ignoreCase = true) && (zipUrl.isEmpty() || name.contains("v"))) {
                    zipUrl = url
                }
            }
        }

        return ReleaseUpdateInfo(
            latestTag = tag,
            currentVersion = currentVersion,
            hasUpdate = isNewerVersion(tag, currentVersion),
            title = title,
            notes = notes,
            releaseUrl = htmlUrl,
            apkUrl = apkUrl,
            apkName = apkName,
            apkSize = apkSize,
            moduleZipUrl = zipUrl
        )
    }

    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        val a = parseVersionParts(latestTag)
        val b = parseVersionParts(currentVersion)
        if (a.isEmpty() || b.isEmpty()) return false
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val va = a.getOrElse(i) { 0 }
            val vb = b.getOrElse(i) { 0 }
            if (va != vb) return va > vb
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split(".").mapNotNull { it.toIntOrNull() }
    }

    suspend fun downloadApk(
        context: Context,
        url: String,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "mihomo-tun-update.apk")
        val tmp = File(dir, "mihomo-tun-update.apk.part")
        if (tmp.exists()) tmp.delete()

        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("下载失败 (HTTP ${resp.code})")
            val body = resp.body ?: error("响应内容为空")
            val total = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var copied = 0L
                    var lastEmit = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        copied += n
                        if (total > 0L) {
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 80L || copied >= total) {
                                lastEmit = now
                                onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    output.flush()
                }
            }
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) error("保存安装包失败")
        onProgress(1f)
        target
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
