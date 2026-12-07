package co.sanaa.agent.actions

import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest

/** Freeze exact normalized bytes before sharing; retries never re-download a mutable URL. */
object BoundTikTokMedia {
    // Fallback for reusable/non-publication caches; publication stores use a shared device-sized budget.
    const val LIMIT_BYTES = 512L * 1024 * 1024

    /** Store is at capacity even after automatic reclaim offered everything provably terminal. */
    class MediaStoreFullException(message: String) : IllegalStateException(message)

    private fun hex(bytes: ByteArray): String {
        val digits="0123456789abcdef"
        return CharArray(bytes.size*2).also { out -> bytes.forEachIndexed { i,b ->
            val value=b.toInt() and 255;out[i*2]=digits[value ushr 4];out[i*2+1]=digits[value and 15]
        } }.concatToString()
    }
    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    /** Hash retained videos in bounded memory, preserving their exact byte identity. */
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return hex(digest.digest())
    }

    @Synchronized
    fun prepare(directory: File, bindingKey: String, extension: String = "jpg", maxBytes: Int = 15 * 1024 * 1024, storeLimitBytes: Long = -1L, reclaimSpace: (store: File, neededBytes: Long) -> Long = { _, _ -> 0L }, download: () -> ByteArray): File {
        require(bindingKey.isNotBlank())
        require((extension in setOf("jpg", "mp4") || (directory.name == "whatsapp-bound-media" && extension in setOf("png", "webp"))) && maxBytes in 1..40 * 1024 * 1024)
        require(storeLimitBytes == -1L || storeLimitBytes in 1..LIMIT_BYTES) { "Invalid explicit media store capacity" }
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create TikTok media store" }
        val bindingHash = sha256(bindingKey.toByteArray())
        val retirementStores = if (directory.name in setOf("tiktok-bound-media", "tiktok-bound-video")) {
            listOf(File(directory.parentFile, "tiktok-bound-media"), File(directory.parentFile, "tiktok-bound-video"))
        } else listOf(directory)
        check(retirementStores.none { store ->
            listOf(".reclaimed", ".reclaimed.bak", ".reclaimed.new").any { File(store, bindingHash + it).exists() }
        }) {
            "Bound TikTok media was reclaimed by owner; this binding cannot be reused"
        }
        val manifest = AtomicFile(File(directory, "$bindingHash.binding"))
        if (manifest.baseFile.exists() || File(directory, "$bindingHash.binding.bak").exists()) {
            val digest = manifest.openRead().use { it.readBytes().toString(Charsets.US_ASCII) }
            check(digest.matches(Regex("[a-f0-9]{64}"))) { "Invalid TikTok media binding" }
            val image = File(directory, "$digest.$extension")
            check(image.isFile && image.length() in 1..maxBytes.toLong()) { "Bound TikTok media missing" }
            check(sha256(image) == digest) { "Bound TikTok media changed; review required" }
            return image
        }
        check(!File(directory, "$bindingHash.binding.new").exists()) { "Incomplete TikTok media binding" }
        val bytes = download()
        check(bytes.size in 1..maxBytes) { "TikTok media exceeds limit" }
        val digest = sha256(bytes)
        val image = File(directory, "$digest.$extension")
        if (!image.exists()) {
            // Give the caller one bounded chance to free provably-terminal evidence
            // before refusing the write; the FS is re-read, never the hook's report.
            fun hasRoom(): Boolean {
                val limit = if(storeLimitBytes == -1L) AdaptiveMediaStorage.limit(directory) else storeLimitBytes
                return storeBytes(directory) + bytes.size <= limit &&
                    (storeLimitBytes != -1L || AdaptiveMediaStorage.canWrite(directory, bytes.size.toLong()))
            }
            if (!hasRoom()) {
                val limit = if(storeLimitBytes == -1L) AdaptiveMediaStorage.limit(directory) else storeLimitBytes
                val shortage = if(storeLimitBytes == -1L && directory.name in AdaptiveMediaStorage.stores)
                    bytes.size - AdaptiveMediaStorage.read(directory).availableForWrite else 0L
                val needed = maxOf(bytes.size.toLong(), storeBytes(directory) + bytes.size - limit, shortage)
                reclaimSpace(directory, needed)
            }
            if (!hasRoom()) {
                throw MediaStoreFullException("Phone storage reserve reached after safe automatic cleanup; retained unconfirmed publications are protected")
            }
            write(AtomicFile(image), bytes)
        }
        check(sha256(image) == digest) { "TikTok media integrity check failed" }
        write(manifest, digest.toByteArray(Charsets.US_ASCII))
        return image
    }

    @Synchronized
    internal fun reclaim(directory: File, file: File, bindingHashes: List<String>, digest: String): Boolean {
        check(Thread.holdsLock(this))
        bindingHashes.forEach { hash ->
            check(File(directory, "$hash.binding").readText(Charsets.US_ASCII) == digest)
            write(AtomicFile(File(directory, "$hash.reclaimed")), digest.toByteArray(Charsets.US_ASCII))
        }
        return file.delete()
    }

    private fun storeBytes(directory: File): Long =
        checkNotNull(directory.listFiles()) { "Cannot inspect TikTok media store" }.sumOf { it.length() }

    private fun write(file: AtomicFile, bytes: ByteArray) {
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (error: Throwable) { file.failWrite(stream); throw error }
    }
}
