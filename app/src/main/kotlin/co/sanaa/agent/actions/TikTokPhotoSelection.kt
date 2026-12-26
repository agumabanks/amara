package co.sanaa.agent.actions

/** Only try images attached to the same signed Soko listing. */
object TikTokPhotoSelection {
    // Signed URLs are case-sensitive. Hash the exact bytes before the preference
    // store normalizes keys. Neither the URL nor its query is persisted.
    internal fun missingKey(url:String) = "missing-photo:" + BoundTikTokMedia.sha256(url.trim().toByteArray())

    internal fun knownMissing(primary:String, gallery:List<String>, remembered:(String)->Boolean?) =
        (listOf(primary)+gallery).map(String::trim).filter(String::isNotEmpty).distinct().take(3)
            .any { remembered(missingKey(it)) == false }

    /** Exact-order layouts cannot fill a broken slot from a later gallery angle. */
    internal fun requiredSlots(primary:String, gallery:List<String>, full:Boolean=false):List<String> =
        if(full) gallery.ifEmpty { listOf(primary) }
        else (listOf(primary)+gallery).filter(String::isNotBlank).distinct().take(3)

    class InsufficientPhotos(val required: Int, val decoded: Int, cause: Exception?) :
        IllegalStateException("This Soko listing needs $required usable photos; decoded $decoded", cause)

    fun <T> decode(primary: String, gallery: List<String>, limit: Int, minimum: Int = 1, decoder: (String) -> T): List<T> {
        require(minimum in 1..limit)
        val images = mutableListOf<T>()
        var lastFailure: Exception? = null
        for (url in (listOf(primary) + gallery).filter(String::isNotBlank).distinct()) {
            if (images.size >= limit) break
            try {
                images += decoder(url)
            } catch (error: Exception) {
                if (error is InterruptedException || error is java.util.concurrent.CancellationException) throw error
                lastFailure = error
            }
        }
        if (images.size < minimum) throw InsufficientPhotos(minimum, images.size, lastFailure)
        return images
    }
}
