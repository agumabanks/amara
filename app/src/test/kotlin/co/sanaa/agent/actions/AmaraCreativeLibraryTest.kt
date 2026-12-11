package co.sanaa.agent.actions

import co.sanaa.agent.modules.AmaraAdSpec
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class AmaraCreativeLibraryTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun revisedSquareAndPortraitArtworkGetsNewCacheKeysAndKeepsBoundPublicationBytes() {
        val library=temp.newFolder();val posts=temp.newFolder()
        val url="https://example.test/catalogue.jpg"
        val ad=AmaraAdSpec("Pencil case","25,000/=","+256700000001","Example shop",
            template="square-editorial",format="photo",aspect="square")
        val promotion=co.sanaa.agent.modules.AdPromotion("sample",35000,25000,"2026-12-10","2026-12-11")
        for(spec in listOf(ad,ad.copy(template="sanaa-discovery",promotion=promotion),ad.copy(template="editorial",aspect="portrait"))) {
            val legacyRevision=if(co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(spec.template))co.sanaa.agent.modules.AdTemplateRegistry.SANAA_REVISION else ""
            val legacyKey=BoundTikTokMedia.sha256((url+spec.toJson().toString()+legacyRevision).toByteArray())
            val legacy=BoundTikTokMedia.prepare(library,legacyKey,extension="jpg",storeLimitBytes=1024) {byteArrayOf(1)}
            val attempted=BoundTikTokMedia.prepare(posts,"existing-attempt-${spec.template}",extension="jpg",storeLimitBytes=1024) {legacy.readBytes()}
            val refreshed=AmaraCreativeLibrary.prepare(library,url,spec,storeLimitBytes=1024) {byteArrayOf(2)}
            assertNotEquals(legacy,refreshed)
            assertArrayEquals(byteArrayOf(1),attempted.readBytes())
            assertEquals(refreshed,AmaraCreativeLibrary.prepare(library,url,spec,storeLimitBytes=1024) {error("Already rendered")})
        }
        for(unchangedSpec in listOf(ad.copy(template="sanaa-discovery"))) {
            val revision=if(co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(unchangedSpec.template))co.sanaa.agent.modules.AdTemplateRegistry.SANAA_REVISION else ""
            val key=BoundTikTokMedia.sha256((url+unchangedSpec.toJson().toString()+revision).toByteArray())
            val unchanged=BoundTikTokMedia.prepare(library,key,extension="jpg",storeLimitBytes=1024) {byteArrayOf(3)}
            assertEquals(unchanged,AmaraCreativeLibrary.prepare(library,url,unchangedSpec,storeLimitBytes=1024) {error("Artwork is unchanged")})
        }
    }

    @Test fun cacheEvictionRegeneratesArtworkWithoutTouchingPublicationEvidence() {
        val parent = temp.newFolder()
        val cache = java.io.File(parent, "amara-creative-library")
        val posts = java.io.File(parent, "tiktok-bound-video")
        val ad = AmaraAdSpec("Date Stamp", "UGX 85,000", null, "Test shop")
        var renders = 0
        fun artwork(spec: AmaraAdSpec) = AmaraCreativeLibrary.prepare(cache, "https://example.test/item", spec,
            storeLimitBytes = 140) { renders++; ByteArray(60) { renders.toByte() } }
        val first = artwork(ad)
        val publication = BoundTikTokMedia.prepare(posts, "uncertain-publication", extension = "mp4", storeLimitBytes = 1024) { first.readBytes() }
        val originalBytes = publication.readBytes()
        artwork(ad.copy(price = "UGX 90,000"))
        assertFalse(first.exists())
        assertArrayEquals(originalBytes, publication.readBytes())
        assertEquals(2, renders)
        artwork(ad)
        assertEquals(3, renders)
        assertTrue(cache.listFiles()!!.sumOf { it.length() } <= 140)
        assertFalse(cache.listFiles()!!.any { it.extension == "reclaimed" })
        assertArrayEquals(originalBytes, publication.readBytes())
    }

    @Test fun periodicCleanupRetainsRecentArtworkAndAllPublicationCopies() {
        val parent = temp.newFolder()
        val cache = java.io.File(parent, "amara-creative-library")
        val posts = java.io.File(parent, "tiktok-bound-video")
        val old = BoundTikTokMedia.prepare(cache, "old-art", storeLimitBytes = 1024) { byteArrayOf(1,2) }
        val recent = BoundTikTokMedia.prepare(cache, "recent-art", storeLimitBytes = 1024) { byteArrayOf(3,4,5) }
        val receipt = BoundTikTokMedia.prepare(posts, "unconfirmed-send", extension="mp4", storeLimitBytes = 1024) { old.readBytes() }
        assertTrue(old.setLastModified(1000L))
        assertTrue(recent.setLastModified(3000L))
        assertEquals(2L, ReusableCreativeCache.reclaim(cache, Long.MAX_VALUE, 2000L))
        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertArrayEquals(byteArrayOf(1,2), receipt.readBytes())
        assertEquals(0L, ReusableCreativeCache.reclaim(cache, Long.MAX_VALUE, 2000L))
    }

    @Test fun cacheCleanupRefusesPublicationStores() {
        val store = temp.newFolder("tiktok-bound-video")
        val file = BoundTikTokMedia.prepare(store, "possible-send", extension = "mp4", storeLimitBytes = 1024) { byteArrayOf(1) }
        assertThrows(IllegalArgumentException::class.java) { ReusableCreativeCache.reclaim(store, 1) }
        assertTrue(file.exists())
    }

    @Test fun separatePostsReuseArtworkAndChangedPricesGetNewFiles() {
        val library=temp.newFolder();val posts=temp.newFolder()
        val ad=AmaraAdSpec("Date Stamp","UGX 85,000",null,"Sanaa Media")
        var renders=0
        fun creative(spec:AmaraAdSpec)=AmaraCreativeLibrary.prepare(library,"https://soko24.co/item.jpg",spec) { renders++;byteArrayOf(renders.toByte()) }
        val first=BoundTikTokMedia.prepare(posts,"post-one",extension="mp4", storeLimitBytes = 1024) { creative(ad).readBytes() }
        val second=BoundTikTokMedia.prepare(posts,"post-two",extension="mp4", storeLimitBytes = 1024) { creative(ad).readBytes() }
        assertEquals(first,second);assertEquals(1,renders)
        assertNotEquals(first.readBytes().toList(),creative(ad.copy(price="UGX 90,000")).readBytes().toList())
        assertEquals(2,renders)
        assertEquals("jpg",creative(ad.copy(format="photo")).extension)
    }

    @Test fun revisedLinkFreeArtworkDoesNotReuseTheOldEndCard() {
        val library = temp.newFolder()
        val url = "https://example.test/catalogue.jpg"
        val ad = AmaraAdSpec("Date Stamp", "UGX 85,000", null, "Example Shop", youtubeLinkFree = true,
            motion = co.sanaa.agent.modules.AmaraMotionPlan(
                "photo-reveal", "Date Stamp", "UGX 85,000", "Check availability.", "price",
            ))
        val legacyKey = BoundTikTokMedia.sha256((url + ad.toJson().toString()).toByteArray())
        val legacy = BoundTikTokMedia.prepare(library, legacyKey, extension = "mp4", storeLimitBytes = 1024) {
            byteArrayOf(1)
        }

        val refreshed = AmaraCreativeLibrary.prepare(library, url, ad, storeLimitBytes = 1024) {
            byteArrayOf(2)
        }
        assertNotEquals(legacy, refreshed)
        assertArrayEquals(byteArrayOf(1), legacy.readBytes())
        assertArrayEquals(byteArrayOf(2), refreshed.readBytes())
        assertEquals(refreshed, AmaraCreativeLibrary.prepare(library, url, ad, storeLimitBytes = 1024) {
            error("Current artwork should be reused")
        })
    }
}
