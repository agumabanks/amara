package co.sanaa.agent.actions

import co.sanaa.agent.modules.AmaraAdSpec
import java.io.File

/** Reusable artwork is separate from each publication's immutable evidence binding. */
object AmaraCreativeLibrary {
    fun prepare(root: File, imageUrl: String, ad: AmaraAdSpec, storeLimitBytes: Long = -1L,
        reclaimPublicationSpace: (Long) -> Long = { 0L }, render: () -> ByteArray): File {
        val revision = (if (ad.youtubeLinkFree) co.sanaa.agent.core.shorts.YouTubeLinkPolicy.ARTWORK_REVISION else "") +
            (if(ad.aspect=="square" && (!co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template) || ad.promotion!=null)) co.sanaa.agent.modules.AdTemplateRegistry.SQUARE_REVISION else "") +
            (if(ad.aspect=="portrait" && !co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template)) co.sanaa.agent.modules.AdTemplateRegistry.PORTRAIT_REVISION else "") +
            (if (co.sanaa.agent.modules.AdTemplateRegistry.isSanaa(ad.template)) co.sanaa.agent.modules.AdTemplateRegistry.SANAA_REVISION else "") +
            (co.sanaa.agent.modules.ProductAdTemplate.forArtwork(ad)?.let {
                if (co.sanaa.agent.modules.ProductAdTemplate.current(ad) == null) "product-motion-v6"
                else co.sanaa.agent.modules.ProductAdTemplate.REVISION
            }.orEmpty())
        val key = BoundTikTokMedia.sha256((imageUrl + ad.toJson().toString() + revision).toByteArray())
        val reused=File(root,BoundTikTokMedia.sha256(key.toByteArray())+".binding").exists()
        val started=android.os.SystemClock.elapsedRealtime()
        val file = try {
            BoundTikTokMedia.prepare(root, key, extension = if (ad.format == "photo") "jpg" else "mp4",
                maxBytes = 40 * 1024 * 1024, storeLimitBytes = storeLimitBytes,
                reclaimSpace = { directory, needed ->
                    val cacheBytes = ReusableCreativeCache.reclaim(directory, needed)
                    if (cacheBytes >= needed) cacheBytes else
                        cacheBytes + reclaimPublicationSpace(needed - cacheBytes)
                },
                download = render)
        } catch (_: BoundTikTokMedia.MediaStoreFullException) {
            throw BoundTikTokMedia.MediaStoreFullException("Media allowance full after safe cleanup; no publication attempted")
        }
        file.setLastModified(System.currentTimeMillis())
        android.util.Log.i("AmaraCreativeLibrary","format=${ad.format}; reused=$reused; elapsed_ms=${android.os.SystemClock.elapsedRealtime()-started}; media=${file.name}")
        return file
    }
}
