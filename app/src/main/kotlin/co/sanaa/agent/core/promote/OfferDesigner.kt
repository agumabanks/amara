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
    internal fun image(raw: String, atSeconds:Double=0.0, resolution:Int=900): Bitmap {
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
                return (if (Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime((atSeconds*1_000_000).toLong(),
                    MediaMetadataRetriever.OPTION_CLOSEST, resolution, resolution)
                    else reader.getFrameAtTime((atSeconds*1_000_000).toLong())) ?: error("Choose a readable MP4.")
            } finally { reader.release() }
        }
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val size = info.size
            require(size.width.toLong()*size.height in 1..24_000_000L) { "Choose an image up to 24 megapixels." }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(((maxOf(size.width,size.height)+resolution-1)/resolution).coerceAtLeast(1))
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
        require(opts.outWidth > 0 && opts.outHeight > 0 && opts.outWidth.toLong()*opts.outHeight <= 24_000_000L) { "Choose a readable image up to 24 megapixels." }
        opts.inJustDecodeBounds = false
        opts.inSampleSize = Integer.highestOneBit((maxOf(opts.outWidth,opts.outHeight)/resolution).coerceAtLeast(1))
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

    /** Remove only a uniform outer logo canvas; source files are never modified. */
    private fun trimBrandPadding(bitmap:Bitmap):Bitmap {
        val w=bitmap.width;val h=bitmap.height
        val pixels=IntArray(w*h);bitmap.getPixels(pixels,0,w,0,0,w,h)
        val background=pixels[0]
        fun distance(a:Int,b:Int)=kotlin.math.abs(Color.red(a)-Color.red(b))+kotlin.math.abs(Color.green(a)-Color.green(b))+kotlin.math.abs(Color.blue(a)-Color.blue(b))
        val transparent=Color.alpha(background)<32
        if(!transparent && listOf(pixels[w-1],pixels[(h-1)*w],pixels.last()).any {distance(it,background)>48})return bitmap
        var left=w;var right=-1;var top=h;var bottom=-1
        for(y in 0 until h step 2) for(x in 0 until w step 2) {
            val colour=pixels[y*w+x]
            if(Color.alpha(colour)>32 && (transparent || distance(colour,background)>72)) {
                left=minOf(left,x);right=maxOf(right,x);top=minOf(top,y);bottom=maxOf(bottom,y)
            }
        }
        if(right<=left || bottom<=top)return bitmap
        val pad=(maxOf(right-left,bottom-top)*.04f).toInt().coerceAtLeast(2)
        left=(left-pad).coerceAtLeast(0);right=(right+pad+2).coerceAtMost(w)
        top=(top-pad).coerceAtLeast(0);bottom=(bottom+pad+2).coerceAtMost(h)
        return Bitmap.createBitmap(bitmap,left,top,right-left,bottom-top)
    }

    private fun photo(canvas: Canvas, uri: String, box: RectF, contain: Boolean = false, trimBrand:Boolean = false) {
        val original = image(uri)
        val bitmap=if(trimBrand) trimBrandPadding(original) else original
        if(bitmap!==original)original.recycle()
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

    fun render(draftPreview: Boolean = false): ByteArray {
        if (((recipe["layoutVersion"] as? Number)?.toInt() ?: 0) >= 2) return renderComposed(draftPreview = draftPreview)
        return renderLegacy()
    }

    private fun renderLegacy(): ByteArray {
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
            val price = co.sanaa.agent.modules.AdPriceDisplay.format((recipe["price"] as? String).orEmpty().trim())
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
    val heroMatte:String get() = "%06x".format((if(family==1 || family==3) Color.rgb(235,232,224) else palette[0]) and 0xffffff)

    val frameFamily: Int get() = OfferStudioGeometry.frameFamily(
        recipe["aspect"] as? String ?: "portrait", family, recipe["arrangement"] as? String ?: "single",
        (recipe["sources"] as? List<*>)?.size ?: (recipe["assetCount"] as? Number)?.toInt() ?: 1
    )

    val composedLayout: OfferLayout get() = OfferLayout.create(recipe["aspect"] as? String ?: "portrait", frameFamily)

    fun mediaInfo(uri:String,atSeconds:Double=0.0):Map<String,Any> {
        require(atSeconds.isFinite() && atSeconds in 0.0..3600.0)
        val bitmap=image(uri,atSeconds)
        try {
            val bytes=ByteArrayOutputStream().use { out -> bitmap.compress(if(bitmap.hasAlpha())Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,82,out);out.toByteArray() }
            val duration=if(context.contentResolver.getType(Uri.parse(uri))=="video/mp4") {
                val reader=MediaMetadataRetriever()
                try { reader.setDataSource(context,Uri.parse(uri));(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0)/1000.0 }
                finally { reader.release() }
            } else 0.0
            return mapOf("thumbnail" to bytes,"width" to bitmap.width,"height" to bitmap.height,"duration" to duration,"matteColor" to ((Color.parseColor("#$heroMatte").toLong()) and 0xffffffffL),"frameRatio" to composedLayout.hero.w.toDouble()/composedLayout.hero.h)
        } finally { bitmap.recycle() }
    }

    fun renderMotionBase():ByteArray = renderComposed(1)
    fun renderMotionOverlay():ByteArray = renderComposed(2)

    private fun renderComposed(layer: Int = 0, draftPreview: Boolean = false): ByteArray {
        val sources=(recipe["sources"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        require(sources.size in 1..5)
        val layout=composedLayout
        // All layout is in the same design coordinates. Only the editor thumbnail uses fewer pixels.
        val rasterScale = if (draftPreview) 0.75f else 1.5f
        val output = Bitmap.createBitmap(
            (layout.width * rasterScale).toInt(), (layout.height * rasterScale).toInt(), Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output).apply { scale(rasterScale, rasterScale) }
        val heroResolution = if (draftPreview) 800 else 1600
        val tileResolution = if (draftPreview) 600 else 1200
        val ink=palette[1];val accent=palette[2];val background=palette[0]
        fun box(b:OfferBox)=RectF(b.x.toFloat(),b.y.toFloat(),(b.x+b.w).toFloat(),(b.y+b.h).toFloat())
        val orderedEdits=((recipe["layoutVersion"] as? Number)?.toInt() ?: 0)>=3
        val mediaEdits=(recipe["media"] as? List<*>)?.filterIsInstance<Map<*,*>>().orEmpty()
        val settings=(if(orderedEdits)mediaEdits.firstOrNull() else mediaEdits.firstOrNull {it["uri"]==sources.first()}).orEmpty()
        fun number(key:String,default:Float,range:ClosedFloatingPointRange<Float>):Float {
            val n=(settings[key] as? Number)?.toFloat() ?: default
            require(n.isFinite() && n in range) { "Choose valid image framing." };return n
        }
        var source=if(layer==2)Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888) else image(sources.first(),(settings["trimStart"] as? Number)?.toDouble() ?: 0.0,heroResolution)
        try {
            val rotation=(settings["rotate"] as? Number)?.toInt() ?: 0
            require(rotation in listOf(0,90,180,270))
            if(rotation!=0) {
                val rotated=Bitmap.createBitmap(source,0,0,source.width,source.height,Matrix().apply { postRotate(rotation.toFloat()) },true)
                if(rotated!==source)source.recycle();source=rotated
            }
            if(layer!=2)canvas.drawColor(background)
            // Low-detail ambient colour fills the social UI margins; essential content stays central.
            if(layer!=2 && layout.height==1280 && recipe["background"]!="solid") {
                val ambient=Bitmap.createScaledBitmap(source,(source.width*48f/maxOf(source.width,source.height)).toInt().coerceAtLeast(1),
                    (source.height*48f/maxOf(source.width,source.height)).toInt().coerceAtLeast(1),true)
                val scale=maxOf(layout.width.toFloat()/ambient.width,layout.height.toFloat()/ambient.height)
                val aw=ambient.width*scale;val ah=ambient.height*scale
                canvas.drawBitmap(ambient,null,RectF((layout.width-aw)/2,(layout.height-ah)/2,(layout.width+aw)/2,(layout.height+ah)/2),paint)
                ambient.recycle();paint.color=background;paint.alpha=235
                canvas.drawRect(0f,0f,layout.width.toFloat(),layout.height.toFloat(),paint);paint.alpha=255
            }
            val hero=box(layout.hero)
            val arrangement=recipe["arrangement"] as? String ?: "single"
            val slots=OfferStudioGeometry.boxes(layout.hero,arrangement,sources.size)
            val edits=(recipe["media"] as? List<*>)?.filterIsInstance<Map<*,*>>().orEmpty()
            val treatment=recipe["treatment"] as? String ?: "clean"
            require(treatment in setOf("clean","warm","vivid","mono"))
            val colourMatrix=when(treatment) {
                "mono"->ColorMatrix().apply {setSaturation(0f)}
                "warm"->ColorMatrix(floatArrayOf(1.06f,0f,0f,0f,4f, 0f,1f,0f,0f,2f, 0f,0f,.94f,0f,0f, 0f,0f,0f,1f,0f))
                "vivid"->ColorMatrix().apply {setSaturation(1.18f)}
                else->null
            }
            fun drawAsset(assetIndex:Int,area:RectF) {
                val uri=sources[assetIndex]
                val edit=(if(orderedEdits)edits.getOrNull(assetIndex) else edits.firstOrNull {it["uri"]==uri}).orEmpty()
                var bitmap=if(assetIndex==0)source else image(uri,(edit["trimStart"] as? Number)?.toDouble() ?: 0.0,tileResolution)
                if(assetIndex!=0) {
                    val turn=(edit["rotate"] as? Number)?.toInt() ?: 0;require(turn in listOf(0,90,180,270))
                    if(turn!=0) {val rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,Matrix().apply {postRotate(turn.toFloat())},true)
                        if(rotated!==bitmap)bitmap.recycle();bitmap=rotated}
                }
                try {
                    fun v(key:String,default:Float,range:ClosedFloatingPointRange<Float>):Float {
                        val n=(edit[key] as? Number)?.toFloat() ?: default;require(n.isFinite() && n in range);return n
                    }
                    val fit=edit["fit"] as? String ?: "contain";require(fit in setOf("contain","cover"))
                    val scale=(if(fit=="contain")minOf(area.width()/bitmap.width,area.height()/bitmap.height)
                        else maxOf(area.width()/bitmap.width,area.height()/bitmap.height))*v("zoom",1f,1f..2f)
                    val w=bitmap.width*scale;val h=bitmap.height*scale
                    val x=area.left+(area.width()-w)*v("focalX",.5f,0f..1f);val y=area.top+(area.height()-h)*v("focalY",.5f,0f..1f)
                    canvas.save();canvas.clipRect(area);paint.color=Color.parseColor("#$heroMatte");canvas.drawRect(area,paint)
                    paint.colorFilter=colourMatrix?.let(::ColorMatrixColorFilter)
                    canvas.drawBitmap(bitmap,null,RectF(x,y,x+w,y+h),paint)
                    paint.colorFilter=null;canvas.restore()
                } finally {if(assetIndex!=0)bitmap.recycle()}
            }
            for((i,slot) in slots.withIndex()) {
                val isPip=arrangement=="pip" && i==1
                val video=context.contentResolver.getType(Uri.parse(sources[i]))=="video/mp4"
                if(layer==2 && isPip && video) {
                    val border=Path().apply {fillType=Path.FillType.EVEN_ODD
                        addRect(RectF(box(slot)).apply {inset(-4f,-4f)},Path.Direction.CW);addRect(box(slot),Path.Direction.CW)}
                    paint.color=accent;canvas.drawPath(border,paint);continue
                }
                if((layer==1 && isPip) || (layer==2 && !(isPip && !video)))continue
                if(isPip) {paint.color=accent;canvas.drawRect(RectF(box(slot)).apply {inset(-4f,-4f)},paint)}
                drawAsset(i,box(slot))
            }
            if (layer == 1) {
                val encoded = ByteArrayOutputStream()
                for (quality in listOf(94, 86, 76, 64, 50)) {
                    encoded.reset()
                    output.compress(Bitmap.CompressFormat.JPEG, quality, encoded)
                    if (encoded.size() <= 1024 * 1024) return encoded.toByteArray()
                }
                error("Choose a simpler background for this canvas.")
            }
            // Flat editorial framing, matching the everyday ad system's restrained rules.
            if(family==1 || family==3) {
                paint.color=accent;canvas.drawRect(hero.left,hero.bottom+8,hero.left+72,hero.bottom+12,paint)
            }
            val align=when(recipe["align"]) { "center"->Layout.Alignment.ALIGN_CENTER;"right"->Layout.Alignment.ALIGN_OPPOSITE;else->Layout.Alignment.ALIGN_NORMAL }
            fun text(value:String,area:RectF,max:Float,min:Float,lines:Int,color:Int,bold:Boolean):Float {
                if(value.isBlank() || area.height()<min || area.width()<1)return 0f
                val tp=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface=Typeface.create(if(bold)"sans-serif-condensed" else "sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)
                    this.color=color;textSize=max
                }
                fun build()=StaticLayout.Builder.obtain(value,0,value.length,tp,area.width().toInt()).setAlignment(align)
                    .setIncludePad(false).setLineSpacing(2f,1f).setMaxLines(minOf(lines,(area.height()/(tp.fontMetrics.descent-tp.fontMetrics.ascent+2)).toInt().coerceAtLeast(1)))
                    .setEllipsize(android.text.TextUtils.TruncateAt.END).build()
                var result=build()
                while((result.height>area.height() || result.getEllipsisCount(result.lineCount-1)>0) && tp.textSize>min) {tp.textSize-=2;result=build()}
                if(result.height>area.height())return 0f
                canvas.save();canvas.clipRect(area);canvas.translate(area.left,area.top);result.draw(canvas);canvas.restore()
                return minOf(result.height.toFloat(),area.height())
            }
            val copy=box(layout.copy);var yCopy=copy.top
            val logo=recipe["logo"] as? String
            val brand=(recipe["brand"] as? String).orEmpty().trim().take(60)
            if(logo!=null || brand.isNotBlank()) {
                val brandPaint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {textSize=22f;typeface=Typeface.create("sans-serif",Typeface.NORMAL)}
                val logoSpace=if(logo!=null)136f else 0f
                val brandWidth=if(brand.isNotBlank()) minOf(copy.width()-logoSpace,brandPaint.measureText(brand.uppercase())+4) else 0f
                val stripWidth=if(brand.isBlank() && logo!=null)120f else logoSpace+brandWidth
                val bx=when(align) {Layout.Alignment.ALIGN_CENTER->copy.centerX()-stripWidth/2;Layout.Alignment.ALIGN_OPPOSITE->copy.right-stripWidth;else->copy.left}
                if(logo!=null) photo(canvas,logo,RectF(bx,yCopy,bx+120,yCopy+40),true,true)
                if(brand.isNotBlank()) text(brand.uppercase(),RectF(bx+logoSpace,yCopy+6,bx+stripWidth,yCopy+34),22f,18f,1,ink,false)
                yCopy+=50
            }
            val price=co.sanaa.agent.modules.AdPriceDisplay.format((recipe["price"] as? String).orEmpty().trim())
            val separateFooter=layout.footer!=null
            val reserve=(if(price.isNotBlank())60f else 0f)+(if(separateFooter)0f else 56f)
            val titleMax=minOf(copy.height()*.48f,(copy.bottom-yCopy-reserve-12).coerceAtLeast(36f))
            val titleSize=if(copy.width()<400)52f else 66f
            yCopy+=text((recipe["title"] as? String).orEmpty(),RectF(copy.left,yCopy,copy.right,yCopy+titleMax),titleSize,34f,2,ink,true)+16
            if(price.isNotBlank()) {
                val tp=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {color=background;typeface=Typeface.DEFAULT_BOLD;textSize=32f}
                while(tp.measureText(price)>copy.width()-36 && tp.textSize>22)tp.textSize-=1
                require(tp.measureText(price)<=copy.width()-36) {"Shorten the price label; keep full pricing terms in details."}
                val label=price
                val pw=minOf(copy.width(),tp.measureText(label)+36)
                val px=when(align) {Layout.Alignment.ALIGN_CENTER->copy.centerX()-pw/2;Layout.Alignment.ALIGN_OPPOSITE->copy.right-pw;else->copy.left}
                paint.color=accent
                canvas.drawRoundRect(RectF(px,yCopy,px+pw,yCopy+46),10f,10f,paint)
                canvas.drawText(label,px+18,yCopy+32,tp);yCopy+=60
            }
            val footer=layout.footer?.let(::box) ?: RectF(copy.left,yCopy,copy.right,copy.bottom)
            val cta=(recipe["cta"] as? String ?: "Ask for details").trim().take(60)
            val ctaHeight=if(cta.isBlank())0f else 42f
            val description = (recipe["visualDescription"] as? String ?: recipe["description"] as? String).orEmpty().trim()
            val details = if (orderedEdits) PromoteAdPlanner.supportingText(description,
                recipe["title"] as? String, recipe["price"] as? String, recipe["sticker"] as? String) else description
            val detailHeight=text(details,RectF(footer.left,footer.top,footer.right,footer.bottom-ctaHeight-14),28f,24f,if(separateFooter)3 else 2,ink,false)
            val ctaBottom=if(!separateFooter && copy.height()>400) minOf(footer.bottom,footer.top+detailHeight+ctaHeight+32) else footer.bottom
            if(cta.isNotBlank()) {
                paint.color=accent;canvas.drawRect(footer.left,ctaBottom-ctaHeight-10,footer.right,ctaBottom-ctaHeight-8,paint)
                text(cta,RectF(footer.left,ctaBottom-ctaHeight,footer.right,ctaBottom),32f,26f,1,ink,true)
            }
            val sticker=(recipe["sticker"] as? String).orEmpty().trim()
            require(sticker.length<=28)
            if(sticker.isNotBlank()) {
                val left=maxOf(hero.left+12,if(layout.height==1280)48f else 16f)
                val top=maxOf(hero.top+12,if(layout.height==1280)180f else 16f)
                val area=RectF(left,top,minOf(hero.right-12,left+240),top+48)
                if(area.width()>=96) {
                    paint.color=accent;canvas.drawRoundRect(area,12f,12f,paint)
                    text(sticker,RectF(area).apply {inset(12f,8f)},26f,20f,1,background,true)
                }
            }
            return ByteArrayOutputStream().use { out ->
                val format = if (layer == 2) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                output.compress(format, if (draftPreview) 86 else 94, out)
                out.toByteArray()
            }
        } finally {source.recycle();output.recycle()}
    }

}
