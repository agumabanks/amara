package co.sanaa.agent.actions

import android.util.AtomicFile
import java.io.File

/** Only regenerable artwork; never publication bindings, receipts or shared evidence. */
internal object ReusableCreativeCache {
    fun reclaim(directory: File, neededBytes: Long, olderThan: Long = Long.MAX_VALUE): Long = synchronized(BoundTikTokMedia) {
        require(directory.name == "amara-creative-library") { "Not a reusable artwork cache" }
        val cache = directory.canonicalFile
        require(cache.name == "amara-creative-library" && neededBytes > 0)
        val files = checkNotNull(cache.listFiles()).toList()
        val digestPattern = Regex("[a-f0-9]{64}")
        val bindings = files.filter { it.name.matches(Regex("[a-f0-9]{64}\\.binding")) &&
            it.isFile && it.canonicalFile == it.absoluteFile && it.length() == 64L }
            .mapNotNull { file -> runCatching { file to file.readText(Charsets.US_ASCII) }.getOrNull() }
            .filter { digestPattern.matches(it.second) }
        val artwork = files.filter { it.extension in setOf("jpg", "mp4") &&
            digestPattern.matches(it.nameWithoutExtension) && it.isFile && it.lastModified() <= olderThan && it.canonicalFile == it.absoluteFile }
            .sortedBy { it.lastModified() }
        var reclaimed = 0L
        for (file in artwork) {
            if (reclaimed >= neededBytes) break
            // Remove lookup entries first. A crash can leave reusable orphan bytes,
            // but never a valid binding pointing at missing artwork.
            bindings.filter { it.second == file.nameWithoutExtension }.forEach { AtomicFile(it.first).delete() }
            val size = file.length()
            if (file.delete()) reclaimed += size
        }
        reclaimed
    }
}
