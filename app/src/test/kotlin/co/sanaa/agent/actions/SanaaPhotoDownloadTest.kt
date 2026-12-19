package co.sanaa.agent.actions

import androidx.test.core.app.ApplicationProvider
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class SanaaPhotoDownloadTest {
    @Test fun anInspectedDetailCannotBeReusedWhenTheOriginalPhotoBytesChange() {
        val source=AdStudioPreview.samplePhoto()
        val server=MockWebServer()
        server.start()
        try {
            val actions=AccessibilityActions(ApplicationProvider.getApplicationContext())
            val url=server.url("/catalogue.jpg").toString()
            server.enqueue(MockResponse().setBody(Buffer().write(source)))
            assertThrows(IllegalArgumentException::class.java) {actions.normalizedPhotoBytes(url,5,"0".repeat(64))}
            server.enqueue(MockResponse().setBody(Buffer().write(source)))
            val checked=actions.normalizedPhotoBytes(url,5,BoundTikTokMedia.sha256(source))
            assertTrue(checked.isNotEmpty());assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }

    @Test fun missingStudioViewAfterSuccessfulCandidateStopsBeforeBindingAndDoesNotBlockCorrectedUrl() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.getSharedPreferences("catalogue_media_availability",0).edit().clear().commit()
        val actions=AccessibilityActions(context)
        val server=MockWebServer()
        server.start()
        try {
            val photo=AdStudioPreview.samplePhoto()
            fun ok() = MockResponse().setBody(Buffer().write(photo))
            val primary=server.url("/hero.jpg").toString()
            val missing=server.url("/detail.jpg?sig=Ab").toString()
            val repaired=server.url("/detail.jpg?sig=ab").toString()
            val candidate=co.sanaa.agent.modules.AmaraAdSpec("Business cards","500/=",null,"Shop",
                listOf(primary),template="editorial",offeringType="SERVICE")
            val full=candidate.copy(template="pure-space",gallery=listOf(primary,missing))
            val checks=CataloguePhotoChecks()
            server.enqueue(ok())
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(ok())
            kotlinx.coroutines.runBlocking {
                assertTrue(actions.catalogueAdPhotosReady(primary,candidate,checks))
                assertFalse(actions.catalogueAdPhotosReady(primary,full,checks,"fixture"))
                assertEquals(2,server.requestCount)
                assertFalse(actions.catalogueAdPhotosReady(primary,full,CataloguePhotoChecks(),"later-slot"))
                assertEquals(2,server.requestCount)
                assertTrue(actions.catalogueAdPhotosReady(primary,full.copy(gallery=listOf(primary,repaired)),checks,"fresh"))
                assertEquals(3,server.requestCount)
            }
            assertEquals("/hero.jpg",server.takeRequest().path)
            assertEquals("/detail.jpg?sig=Ab",server.takeRequest().path)
            assertEquals("/detail.jpg?sig=ab",server.takeRequest().path)
        } finally {server.shutdown()}
    }
}
