package co.sanaa.agent.actions

import java.io.File

/** Retain the newest capture per preparation label and every delivery or policy capture. */
internal object ObsoleteScreenCaptures {
    private const val RETENTION_MS = 7 * 86_400_000L
    private val filename = Regex("""(\d{13})_(local_text|tiktok_(?:story_)?composer_[a-f0-9]{12}|tiktok_import_timeout)\.png""")

    data class Reclaimed(val bytes: Long, val count: Int)

    fun reclaim(root: File, now: Long, neededBytes: Long = Long.MAX_VALUE): Reclaimed {
        val directory = File(root.canonicalFile, "evidence/screenshots")
        if (!directory.isDirectory || directory.canonicalFile != directory) return Reclaimed(0, 0)
        val captures = directory.listFiles().orEmpty().mapNotNull { file ->
            val match = filename.matchEntire(file.name) ?: return@mapNotNull null
            if (file.canonicalFile != file || !file.isFile) return@mapNotNull null
            val (timestamp, label) = match.destructured
            Capture(file, timestamp.toLong(), label)
        }
        val newest = captures.groupingBy { it.label }.fold(0L) { latest, capture ->
            maxOf(latest, capture.createdAt)
        }
        val cutoff = now - RETENTION_MS
        var freed = 0L
        var count = 0
        for (capture in captures.sortedBy { it.createdAt }) {
            if (freed >= neededBytes) break
            if (capture.createdAt > cutoff || capture.file.lastModified() !in 1..cutoff) continue
            if (capture.label != "local_text" && capture.createdAt == newest[capture.label]) continue
            val bytes = capture.file.length()
            if (capture.file.delete()) {
                freed += bytes
                count++
            }
        }
        return Reclaimed(freed, count)
    }

    private data class Capture(val file: File, val createdAt: Long, val label: String)
}
