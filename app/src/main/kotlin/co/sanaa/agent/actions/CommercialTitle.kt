package co.sanaa.agent.actions

import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/** Only artwork titles use this policy. Prices, contacts and catalogue records are untouched. */
internal object CommercialTitle {
    fun fit(value:String, width:Int, maxHeight:Int, maximum:Float, minimum:Float, color:Int,
            alignment:Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, focus:Boolean=false):StaticLayout {
        val clean = value.replace(Regex("\\s+")," ").trim()
        require(clean.isNotEmpty() && width>0 && maxHeight>0)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color=color
            typeface=if(android.os.Build.VERSION.SDK_INT>=28) Typeface.create(Typeface.DEFAULT,900,false)
                else Typeface.create("sans-serif-black",Typeface.NORMAL)
        }
        fun measure(text:String, size:Float):StaticLayout? {
            paint.textSize=size
            if(!(focus && ' ' !in text) && text.split(' ').any {paint.measureText(it)>width-1}) return null
            val l=StaticLayout.Builder.obtain(text,0,text.length,paint,width)
                .setAlignment(alignment).setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build()
            return l.takeIf { it.lineCount<=2 && it.height<=maxHeight &&
                (0 until it.lineCount).all { i -> it.getLineWidth(i)<=width } }
        }
        fun largest(text:String):StaticLayout? {
            var low=minimum.toInt().coerceAtLeast(1)
            var high=maximum.toInt().coerceAtLeast(low)
            var best=0
            while(low<=high) {
                val mid=(low+high)/2
                if(measure(text,mid.toFloat())!=null) { best=mid;low=mid+1 } else high=mid-1
            }
            return if(best==0) null else measure(text,best.toFloat())
        }
        if(focus) {
            // Drop only generic sales padding before reducing the type. Keep model
            // numbers, units, product variants and the original catalogue record.
            measure(clean,maximum)?.let { return it }
            val concise=clean.replace(Regex("(?i)^(?:(?:professional|premium|high[- ]quality|best quality) )+"),"")
                .replace(Regex("(?i) (?:available now|order now|for sale)[.!]?$"),"").trim()
            if(concise!=clean && concise.split(' ').size>=2) largest(concise)?.let { return it }
            return requireNotNull(largest(clean)) { "Supply a shorter display title for this placement" }
        }
        largest(clean)?.let { return it }
        // Keep a complete product name when a long description follows a separator.
        val main=clean.split(Regex(" (?:[-–—|]|\\()"),limit=2).first().trim()
        if(main!=clean && main.contains(' ')) largest(main)?.let { return it }
        // Keep the identifying first and last words. Never split an SKU or invent a claim.
        val words=clean.split(' ')
        for(n in words.size-1 downTo 2) {
            val candidate=words.take(n-1).joinToString(" ")+" … "+words.last()
            if(measure(candidate,minimum)!=null) return requireNotNull(largest(candidate))
        }
        throw IllegalArgumentException("Supply a shorter display title for this placement")
    }
}
