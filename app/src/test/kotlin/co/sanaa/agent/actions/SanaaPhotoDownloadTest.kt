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
}
