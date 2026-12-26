package co.sanaa.agent.core

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Owner-started, bounded evaluation. No message bodies, names, tokens or credentials. */
class EvaluationJournal(private val context: Context, private val segmentLimitBytes: Long = 32L * 1024 * 1024) {
    init { require(segmentLimitBytes >= 128) }
    private val buildSegment by lazy {
        val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        "amara-release-observation:$installedAt"
    }
    private val prefs get() = context.getSharedPreferences("evaluation_window", Context.MODE_PRIVATE)
    fun start(durationMs: Long = 5 * 3_600_000L): JSONObject = synchronized(lock) {
        val now = System.currentTimeMillis()
        val end = now + durationMs.coerceIn(60_000, 7 * 24 * 3_600_000L)
        var stamp = now
        while (File(context.filesDir, "evaluation-$stamp.jsonl").exists()) stamp++
        val file = File(context.filesDir, "evaluation-$stamp.jsonl")
        check(prefs.edit().putLong("start", now).putLong("end", end).putString("file", file.name).putBoolean("capacity_reached", false).putBoolean("rolling_release", false).commit())
        record("window_started", fields = JSONObject().put("ends_at", end).put("version", co.sanaa.agent.BuildConfig.VERSION_NAME))
        JSONObject().put("start", now).put("end", end).put("file", file.name)
    }
    /** Rolling diagnostics for installed builds, retained across restarts and manual windows. */
    fun startReleaseObservation() = synchronized(lock) {
        val installedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        check(prefs.edit().putBoolean("continuous_observation", true).commit())
        if (prefs.getLong("release_install", -1) != installedAt) {
            // Preserve an active owner observation across an APK update.
            val active = prefs.getLong("end", 0) > System.currentTimeMillis() &&
                prefs.getString("file", null)?.let { File(context.filesDir, it).isFile } == true
            if (!active) start(24 * 3_600_000L)
            else record("release_updated", fields = JSONObject().put("installed_at", installedAt))
            check(prefs.edit().putLong("release_install", installedAt).putBoolean("rolling_release", true).commit())
        }
    }

    fun exportObservation(): File? = synchronized(lock) {
        val name = prefs.getString("file", null) ?: return null
        val source = File(context.filesDir, name)
        if (!source.isFile) return null
        val directory = context.getExternalFilesDir("evaluation") ?: return null
        directory.mkdirs()
        // Export time must not be mistaken for fresh event coverage.
        File(directory, "observation-status.json").writeText(JSONObject()
            .put("exported_at", System.currentTimeMillis())
            .put("version", co.sanaa.agent.BuildConfig.VERSION_NAME)
            .put("active_file", name).put("last_recorded_at", source.lastModified())
            .put("window_start", prefs.getLong("start", 0)).put("window_end", prefs.getLong("end", 0))
            .put("continuous_observation", prefs.getBoolean("continuous_observation", false))
            .put("rolling_release", prefs.getBoolean("rolling_release", false))
            .put("capacity_reached", prefs.getBoolean("capacity_reached", false)).toString())
        context.filesDir.listFiles().orEmpty().filter {
            it.name.matches(Regex("sales-pilot-\\d{4}-\\d{2}-\\d{2}\\.jsonl"))
        }.forEach { it.copyTo(File(directory,it.name),overwrite=true) }
        // Export retained windows too; a fresh active file is not 24h coverage.
        context.filesDir.listFiles().orEmpty().filter {
            it.name.matches(Regex("evaluation-[0-9]+\\.jsonl")) && it != source
        }.forEach { retained ->
            val exported = File(directory, retained.name)
            if (!exported.isFile || exported.length() != retained.length() || exported.lastModified() != retained.lastModified()) {
                retained.copyTo(exported, overwrite = true)
                exported.setLastModified(retained.lastModified())
            }
        }
        source.copyTo(File(directory, name), overwrite = true).also { it.setLastModified(source.lastModified()) }
    }

    /** Proof for repairing legacy session delays; bounded diagnostic file only. */
    fun sessionLimitDeferrals(now: Long = System.currentTimeMillis()): Map<String, Long> = synchronized(lock) {
        val name = prefs.getString("file", null) ?: return@synchronized emptyMap()
        if (!name.matches(Regex("evaluation-[0-9]+\\.jsonl"))) return@synchronized emptyMap()
        val file = File(context.filesDir, name)
        if (!file.isFile || file.length() > 32L * 1024 * 1024) return@synchronized emptyMap()
        runCatching {
            val proofs = mutableMapOf<String, Long>()
            file.useLines { lines -> lines.forEach { line ->
                val row = JSONObject(line)
                val at = row.optLong("at")
                val key = row.optString("key")
                if (key.isNotBlank() && at in (now - 86_400_000L)..now) {
                    if (row.optString("event") in setOf("policy_deferred", "session_budget_deferred", "started", "external_effect", "outcome", "completed")) {
                        proofs.remove(key)
                        if (row.optString("event") == "policy_deferred" &&
                            row.optJSONObject("fields")?.optString("reason") in setOf(
                                "Session external action limit reached (3)", "Session screen time limit reached (15 min)"))
                            proofs[key] = at
                    }
                }
            } }
            proofs.toMap()
        }.getOrDefault(emptyMap())
    }

    fun record(event: String, key: String = "", fields: JSONObject = JSONObject()) {
        synchronized(lock) {
            try {
                val now = System.currentTimeMillis()
                if (now >= prefs.getLong("end", 0)) {
                    if (!prefs.getBoolean("rolling_release", false) &&
                        !prefs.getBoolean("continuous_observation", false)) return
                    start(24 * 3_600_000L)
                    check(prefs.edit().putBoolean("rolling_release", true).commit())
                    val cutoff = now - 7 * 24 * 3_600_000L
                    // Only diagnostic journals; business memory and delivery ledgers are untouched.
                    listOfNotNull(context.filesDir, context.getExternalFilesDir("evaluation")).forEach { directory ->
                        directory.listFiles().orEmpty().filter {
                            it.name.matches(Regex("evaluation-[0-9]+\\.jsonl")) &&
                                (it.name.removePrefix("evaluation-").removeSuffix(".jsonl").toLongOrNull() ?: now) < cutoff
                        }.forEach { it.delete() }
                    }
                }
                var name = prefs.getString("file", null) ?: return
                var file = File(context.filesDir, name)
                if (file.length() >= segmentLimitBytes) {
                    // Keep the original bounded window and every prior segment.
                    // Capacity must never suppress newer activity or delivery evidence.
                    var stamp = maxOf(now, name.removePrefix("evaluation-").removeSuffix(".jsonl").toLongOrNull()?.plus(1) ?: now)
                    while (File(context.filesDir, "evaluation-$stamp.jsonl").exists()) stamp++
                    name = "evaluation-$stamp.jsonl"
                    check(prefs.edit().putString("file",name).putBoolean("capacity_reached",false).commit())
                    file = File(context.filesDir,name)
                    file.appendText(JSONObject().put("at",now).put("event","segment_started")
                        .put("build_segment",buildSegment).put("fields",JSONObject().put("reason","capacity")
                            .put("window_start",prefs.getLong("start",0)).put("window_end",prefs.getLong("end",0))).toString()+"\n")
                }
                val row = JSONObject().put("at", now).put("event", event).put("build_segment", buildSegment).put("fields", fields)
                if (key.isNotBlank()) row.put("key", ContentHashing.hash(key))
                file.appendText(row.toString() + "\n")
            } catch (e: Exception) {
                android.util.Log.e("EvaluationJournal", "Evaluation event persistence failed")
            }
        }
    }
    companion object { private val lock = Any() }
}
