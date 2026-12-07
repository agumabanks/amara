package co.sanaa.agent.core.promote

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream

/** Preview and upload share one portrait renderer. The movie viewport is also sent to Cards. */
class OfferDesigner(private val context: Context, private val recipe: Map<*, *>) {
    private val colors = listOf(
        listOf("#102D29", "#FFF6DF", "#DFEF91"), listOf("#F7EBDD", "#361E32", "#A63648"),
        listOf("#202A49", "#FFF3F4", "#FDBF9E"), listOf("#EBF1FA", "#182D44", "#27625C"),
        listOf("#352822", "#FFF1DB", "#FBB75E")
    )
    private val index = (recipe["design"] as? Int ?: 0).also { require(it in 0..19) }
    private val family = index % 5
    val movieY = listOf(0, 144, 280, 56, 216)[family] * 2
    private val palette = colors[(family + index / 5) % colors.size].map { Color.parseColor(it) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private fun image(raw: String): Bitmap {
        val uri = Uri.parse(raw)
        require(uri.scheme == "content") { "Choose your media again." }
        val resolver = context.contentResolver
        if (resolver.getType(uri)?.startsWith("video/") == true) {
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(context, uri)
                val width = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val height = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                require(width > 0 && height > 0 && width.toLong()*height <= 24_000_000)
                val scale = minOf(1f, 900f/maxOf(width,height))
                return (if (Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(0,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (width*scale).toInt().coerceAtLeast(1), (height*scale).toInt().coerceAtLeast(1))
                    else reader.getFrameAtTime(0)) ?: error("Choose a readable MP4.")
            } finally { reader.release() }
        }
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val size = info.size
            require(size.width.toLong()*size.height in 1..24_000_000L) { "Choose an image up to 24 megapixels." }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(((maxOf(size.width,size.height)+899)/900).coerceAtLeast(1))
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
        require(opts.outWidth > 0 && opts.outHeight > 0 && opts.outWidth.toLong()*opts.outHeight <= 24_000_000L) { "Choose a readable image up to 24 megapixels." }
        opts.inJustDecodeBounds = false
        opts.inSampleSize = Integer.highestOneBit((maxOf(opts.outWidth,opts.outHeight)/900).coerceAtLeast(1))
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: error("Choose a readable image.")
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull()
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
        }
        if (matrix.isIdentity) return bitmap
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } finally {
            bitmap.recycle()
        }
    }

    private fun photo(canvas: Canvas, uri: String, box: RectF, contain: Boolean = false) {
        val bitmap = image(uri)
        try {
            val sx = box.width()/bitmap.width
            val sy = box.height()/bitmap.height
            val scale = if (contain) minOf(sx,sy) else maxOf(sx,sy)
            val w = bitmap.width*scale/2
            val h = bitmap.height*scale/2
            canvas.save()
            canvas.clipRect(box)
            paint.color = Color.WHITE
            canvas.drawBitmap(bitmap,null,RectF(box.centerX()-w,box.centerY()-h,box.centerX()+w,box.centerY()+h),paint)
            canvas.restore()
        } finally { bitmap.recycle() }
    }

    fun render(): ByteArray {
        val sources = (recipe["sources"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        require(sources.size in 1..5)
        val output = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            canvas.scale(2f,2f)
            canvas.drawColor(palette[0])
            val top = movieY / 2f
            photo(canvas,sources.first(),RectF(0f,top,360f,top+280))
            // Use the larger remaining band for copy. The other band can carry secondary photos.
            val above = top > 180
            val start = if (above) 0f else top+280
            val end = if (above) top else 640f
            val logo = recipe["logo"] as? String
            val spare = if (above) 360-top else top
            val brandY = if (spare >= 48) {
                if (above) top+280+(spare-34)/2 else (spare-34)/2
            } else start+14
            var y = start+20
            val extras = sources.drop(1)
            if (logo != null || extras.isNotEmpty()) {
                logo?.let { photo(canvas,it,RectF(16f,brandY,76f,brandY+34),true) }
                extras.forEachIndexed { i, uri ->
                    val x = 340f-(extras.size-i)*54
                    photo(canvas,uri,RectF(x,brandY,x+50,brandY+34))
                }
                if (spare < 48) y += 42
            }
            val align = when (recipe["align"]) {
                "center" -> Layout.Alignment.ALIGN_CENTER
                "right" -> Layout.Alignment.ALIGN_OPPOSITE
                else -> Layout.Alignment.ALIGN_NORMAL
            }
            fun block(value: String, size: Float, color: Int, lines: Int, bold: Boolean, limit: Float) {
                if (value.isBlank()) return
                val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(if (family == 1 || family == 4) "serif" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
                    this.color = color
                    textSize = size
                }
                fun layout() = StaticLayout.Builder.obtain(value,0,value.length,tp,324).setAlignment(align)
                    .setIncludePad(false).build()
                var text = layout()
                while ((text.lineCount > lines || text.height > limit) && tp.textSize > 8) { tp.textSize -= 1; text = layout() }
                canvas.save()
                canvas.translate(18f,y)
                canvas.clipRect(0f,0f,324f,limit)
                text.draw(canvas)
                canvas.restore()
                y += minOf(text.height.toFloat(),limit)+5
            }
            paint.color = palette[2]
            canvas.drawRect(18f,y,54f,y+3,paint)
            y += 13
            val available = end-y-12
            block(recipe["title"].toString(),34f,palette[1],3,true,available*.46f)
            val price = (recipe["price"] as? String).orEmpty().trim()
            if (price.isNotEmpty() && price.length <= 22) {
                paint.textSize = 17f
                paint.typeface = Typeface.DEFAULT_BOLD
                val width = paint.measureText(price) + 24f
                val x = when (align) {
                    Layout.Alignment.ALIGN_CENTER -> (360f-width)/2
                    Layout.Alignment.ALIGN_OPPOSITE -> 342f-width
                    else -> 18f
                }
                paint.color = palette[2]
                canvas.drawRoundRect(RectF(x,y,x+width,y+27),13f,13f,paint)
                paint.color = palette[0]
                canvas.drawText(price,x+12,y+19,paint)
                y += 33
            } else block(price,22f,palette[2],2,true,available*.20f)
            block(recipe["description"] as? String ?: "",16f,palette[1],6,false,(end-y-8).coerceAtLeast(0f))
            return ByteArrayOutputStream().use { out ->
                output.compress(Bitmap.CompressFormat.JPEG, 89,out)
                out.toByteArray()
            }
        } finally { output.recycle() }
    }
}
