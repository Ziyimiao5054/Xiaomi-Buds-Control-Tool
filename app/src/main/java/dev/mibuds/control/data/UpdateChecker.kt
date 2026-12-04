package dev.mibuds.control.data

import android.content.Context
import android.content.pm.PackageManager
import dev.mibuds.control.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** 一次 GitHub Release 的可见信息。 */
data class ReleaseInfo(
    /** 版本字段取 Release 标题。 */
    val title: String,
    val publishedAt: Instant,
    /** Release 介绍，作为更新内容显示。 */
    val body: String,
    val htmlUrl: String,
    /** 优先给出 arm64 安装包直链；没有附件时为 null。 */
    val apkUrl: String?,
)

/**
 * 从 GitHub Release 检查更新。
 *
 * 判定依据是 Release 的**上传时间**与已安装 APK 的更新时间：发布晚于安装才算有新版本，
 * 同时排除标题与当前版本相同的情况（重传同一个版本不弹窗）。
 */
object UpdateChecker {

    private const val API = "https://api.github.com/repos/Ziyimiao5054/Xiaomi-Buds-Control-Tool/releases/latest"
    private const val TIMEOUT_MS = 8_000

    suspend fun latestRelease(): ReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MiBudsControl")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        }.onFailure { AppLog.w("UpdateChecker", "release fetch failed: ${it.message}") }
            .getOrNull()
            ?.let(::parse)
    }

    /** 解析 GitHub 返回的 JSON；字段缺失或格式异常时返回 null，不影响应用运行。 */
    fun parse(json: String): ReleaseInfo? = runCatching {
        val root = JSONObject(json)
        val tag = root.optString("tag_name").ifBlank { "未知版本" }
        val title = root.optString("name").ifBlank { tag }
        val published = root.optString("published_at").ifBlank { root.optString("created_at") }
        val url = root.optString("html_url")
        val apk = root.optJSONArray("assets")?.let { assets ->
            (0 until assets.length())
                .mapNotNull { assets.optJSONObject(it) }
                .firstOrNull { it.optString("name").contains("arm64") && it.optString("name").endsWith(".apk") }
                ?.optString("browser_download_url")
                ?.takeIf { it.isNotBlank() }
        }
        ReleaseInfo(
            title = title,
            publishedAt = Instant.parse(published),
            body = root.optString("body").trim(),
            htmlUrl = url,
            apkUrl = apk,
        )
    }.getOrNull()

    /**
     * 是否提示更新：发布晚于安装时间，且标题不是当前版本，且此前没有忽略过这个发布时间。
     */
    fun shouldNotify(
        release: ReleaseInfo,
        installedAtMillis: Long,
        currentVersion: String,
        dismissedAtMillis: Long,
    ): Boolean {
        if (release.title.equals(currentVersion, ignoreCase = true)) return false
        if (release.publishedAt.toEpochMilli() <= installedAtMillis) return false
        if (release.publishedAt.toEpochMilli() <= dismissedAtMillis) return false
        return true
    }

    fun installedAt(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
    }.getOrDefault(0L)

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

    /** 已忽略（「稍后」）的发布时间。 */
    fun dismissedAt(context: Context): Long = context.applicationContext
        .getSharedPreferences("update_check", Context.MODE_PRIVATE)
        .getLong("dismissed_published_at", 0L)

    fun dismiss(context: Context, release: ReleaseInfo) {
        context.applicationContext
            .getSharedPreferences("update_check", Context.MODE_PRIVATE)
            .edit()
            .putLong("dismissed_published_at", release.publishedAt.toEpochMilli())
            .apply()
    }
}
