package co.sanaa.agent.actions

import java.io.File

/** One device-sized allowance across publication stores, with space reserved for Android and other apps. */
object AdaptiveMediaStorage {
    const val MIB = 1024L * 1024
    const val GIB = 1024L * MIB
    val stores = setOf("tiktok-bound-media", "tiktok-bound-video", "youtube-bound-video", "whatsapp-bound-media", "amara-creative-library")
    data class Budget(val totalAllowance: Long, val storeAllowance: Long, val reserve: Long, val availableForWrite: Long)
    fun budget(total: Long, free: Long, retained: Long): Budget {
        require(total >= 0 && free >= 0 && retained >= 0)
        val reserve = maxOf(GIB, (total / 20).coerceAtMost(4 * GIB))
        val allowance = (total / 25).coerceAtMost(8 * GIB)
        val headroom = (free - reserve).coerceAtLeast(0)
        return Budget(allowance, allowance, reserve,
            minOf(headroom, (allowance - retained).coerceAtLeast(0)))
    }
    fun used(root: File): Long = stores.sumOf { name -> File(root,name).listFiles()?.sumOf { it.length() } ?: 0L }
    fun read(directory: File): Budget {
        val root = directory.parentFile ?: directory
        return budget(root.totalSpace, root.usableSpace, used(root))
    }
    fun limit(directory: File): Long = if(directory.name in stores) read(directory).storeAllowance else BoundTikTokMedia.LIMIT_BYTES
    fun canWrite(directory: File, bytes: Long): Boolean = if(directory.name in stores) read(directory).availableForWrite >= bytes else directory.usableSpace >= bytes + GIB
}
