package co.sanaa.agent.actions

/** Only try images attached to the same signed Soko listing. */
object TikTokPhotoSelection {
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
