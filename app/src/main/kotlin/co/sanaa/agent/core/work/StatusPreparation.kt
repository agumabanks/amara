package co.sanaa.agent.core.work

import co.sanaa.agent.actions.BoundTikTokMedia
import co.sanaa.agent.actions.CataloguePhotoHttpError
import co.sanaa.agent.actions.TikTokPhotoSelection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Applies only to reversible preparation of the same pinned Status, never the editor or Send. */
internal object StatusPreparation {
    enum class Problem(val description: String) {
        NETWORK("Status photo download interrupted"),
        MISSING("Status catalogue photo unavailable"),
        GALLERY("Insufficient usable photos for this Status design"),
        STORAGE("Status media storage reserve reached"),
        REVIEW("Status artwork validation failed"),
        RENDER("Status media rendering failed")
    }

    fun problem(error: Exception): Problem {
        val cause = if (error is TikTokPhotoSelection.InsufficientPhotos) error.cause else error
        return when (cause) {
            is SocketException, is SocketTimeoutException, is UnknownHostException -> Problem.NETWORK
            is CataloguePhotoHttpError -> if (cause.code in setOf(408, 500, 502, 503, 504))
                Problem.NETWORK else Problem.MISSING
            is BoundTikTokMedia.MediaStoreFullException -> Problem.STORAGE
            is IllegalArgumentException -> Problem.REVIEW
            else -> if (error is TikTokPhotoSelection.InsufficientPhotos) Problem.GALLERY else Problem.RENDER
        }
    }

    suspend fun <T> prepare(canRetry: () -> Boolean, render: () -> T): T {
        try {
            return render()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (problem(failure) != Problem.NETWORK) throw failure
            delay(750)
            if (!canRetry()) throw failure
        }
        return render()
    }
}
