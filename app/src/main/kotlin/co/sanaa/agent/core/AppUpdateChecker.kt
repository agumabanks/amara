package co.sanaa.agent.core

import android.content.Context
import co.sanaa.agent.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/** Checks the public GitHub release channel used for Amara APK distribution. */
class AppUpdateChecker(context: Context) {
    private val prefs = context.getSharedPreferences("app_update_check", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS).build()

    suspend fun check(): Map<String, Any> = withContext(Dispatchers.IO) {
        val current = BuildConfig.VERSION_NAME
        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/agumabanks/amara/releases?per_page=20")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .build()
            val response = client.newCall(request).execute()
            val body = response.use {
                check(it.isSuccessful) { "Release service returned HTTP ${it.code}" }
                it.body?.string().orEmpty()
            }
            val releases = JSONArray(body)
            val release = (0 until releases.length()).map { releases.getJSONObject(it) }
                .firstOrNull { !it.optBoolean("draft") && !it.optBoolean("prerelease") && it.optString("tag_name").isNotBlank() }
            if (release == null) {
                return@withContext mapOf("status" to "no_release", "currentVersion" to current,
                    "message" to "No stable app release has been published yet.")
            }
            val latest = release.optString("tag_name").removePrefix("v").removePrefix("V")
            val newer = compareVersions(latest, current) > 0
            val assets = release.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", true) }
            val url = apk?.optString("browser_download_url")?.takeIf(String::isNotBlank)
                ?: release.optString("html_url")
            prefs.edit().putLong("checked_at", System.currentTimeMillis())
                .putString("latest_version", latest).putString("release_url", url).apply()
            mapOf("status" to if (newer) "update_available" else "current", "currentVersion" to current,
                "latestVersion" to latest, "updateAvailable" to newer, "releaseUrl" to url,
                "releaseNotes" to release.optString("body").take(1000),
                "message" to if (newer) "Amara $latest is available." else "Amara is up to date.")
        } catch (e: Exception) {
            mapOf("status" to "unavailable", "currentVersion" to current,
                "message" to "Could not check for updates: ${e.message?.take(160) ?: "network unavailable"}.")
        }
    }

    private fun compareVersions(left: String, right: String): Int {
        fun parts(value: String) = Regex("[0-9]+").findAll(value).mapNotNull { it.value.toLongOrNull() }.toList()
        val a = parts(left); val b = parts(right)
        if (a.isEmpty() || b.isEmpty()) return 0
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = (a.getOrElse(i) { 0L }).compareTo(b.getOrElse(i) { 0L })
            if (difference != 0) return difference
        }
        return 0
    }
}
