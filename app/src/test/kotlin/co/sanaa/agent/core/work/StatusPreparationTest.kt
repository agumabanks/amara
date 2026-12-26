package co.sanaa.agent.core.work

import co.sanaa.agent.actions.CataloguePhotoHttpError
import co.sanaa.agent.actions.TikTokPhotoSelection
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StatusPreparationTest {
    @Test fun transientGalleryFailureAllowsOneMoreRender() = runBlocking {
        var calls = 0
        val result = StatusPreparation.prepare({ true }) {
            if (++calls == 1) throw TikTokPhotoSelection.InsufficientPhotos(3, 2, SocketTimeoutException())
            "pinned"
        }
        assertEquals("pinned", result)
        assertEquals(2, calls)
    }

    @Test fun noRetryAfterOwnershipChangesOrPersistentFailure() = runBlocking {
        for (allowed in listOf(false, true)) {
            var calls = 0
            val error = CataloguePhotoHttpError(503)
            val result = runCatching { StatusPreparation.prepare<Unit>({ allowed }) { calls++; throw error } }
            assertSame(error, result.exceptionOrNull())
            assertEquals(if (allowed) 2 else 1, calls)
        }
    }

    @Test fun cancellationMissingPhotoAndValidationNeverRetry() = runBlocking {
        for (error in listOf(CancellationException(), CataloguePhotoHttpError(404),
            CataloguePhotoHttpError(429), IllegalArgumentException("private URL"))) {
            var calls = 0
            val result = runCatching { StatusPreparation.prepare<Unit>({ true }) { calls++; throw error } }
            assertSame(error, result.exceptionOrNull())
            assertEquals(1, calls)
        }
    }
}
