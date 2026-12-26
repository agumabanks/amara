package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.StudioCatalogue

/** Never zip surviving photos with a different set of URLs. In particular,
 * reviewed outlines are coordinates in the verified file at that exact slot. */
internal object StudioGallery {
    fun load(primary:String, ad:AmaraAdSpec, read:(String)->ByteArray):List<ByteArray> {
        val urls=ad.gallery.ifEmpty { listOf(primary) }
        require(urls.first()==primary && urls.size in 1..StudioCatalogue.MAX_SHOTS && urls.distinct()==urls) {
            "The gallery changed. Refresh this creative."
        }
        var total=0L
        return urls.map { url ->
            val bytes=read(url)
            val context=StudioView.key(url)
            require(context==null || BoundTikTokMedia.sha256(bytes)==context) { "Context photograph changed." }
            total+=bytes.size
            require(total<=48L*1024*1024) { "Use smaller source photographs for this gallery." }
            bytes
        }
    }

    /** Budget decoded pixels across the whole reel. Reviewed 720px catalogue
     * views stay at native resolution. Preview and export sample identically. */
    fun decode(encoded:List<ByteArray>, active:()->Unit={}):List<Bitmap> {
        require(encoded.size in 1..StudioCatalogue.MAX_SHOTS)
        val output=mutableListOf<Bitmap>()
        val target=when(encoded.size) {
            in 1..4 -> 1440
            in 5..9 -> 1100
            else -> 960
        }
        try {
            for(bytes in encoded) {
                active()
                val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                opts.inSampleSize=TikTokImageSizing.sampleSize(opts.outWidth,opts.outHeight)
                val major=maxOf(opts.outWidth,opts.outHeight)
                while(major/opts.inSampleSize>=target*2) opts.inSampleSize*=2
                opts.inJustDecodeBounds=false
                val photo=requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts))
                val size=maxOf(photo.width,photo.height)
                if(size<=target) output+=photo
                else try {
                    output+=Bitmap.createScaledBitmap(photo,maxOf(1,photo.width*target/size),maxOf(1,photo.height*target/size),true)
                } finally { photo.recycle() }
            }
            return output
        } catch(e:Throwable) {
            output.forEach(Bitmap::recycle)
            throw e
        }
    }
}
