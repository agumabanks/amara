package co.sanaa.agent.core.promote

/** Same bounded hero slots are used by preview and the movie compositor. */
object OfferStudioGeometry {
    fun frameFamily(aspect: String, family: Int, arrangement: String, count: Int): Int {
        if (count < 2 || arrangement != "collage") return family
        // Splitting a narrow product column again leaves portrait photos too small to recognise.
        val hero = OfferLayout.create(aspect, family).hero
        return if (hero.w * 3 < hero.h * 2) 4 else family
    }

    fun boxes(hero:OfferBox,arrangement:String,count:Int):List<OfferBox> {
        require(count in 1..5 && arrangement in setOf("single","collage","pip"))
        if(count==1 || arrangement=="single")return listOf(hero)
        val n=minOf(count,4);val gap=8
        if(arrangement=="pip") {
            val w=((hero.w*.38).toInt()/4*4).coerceAtLeast(32);val h=((hero.h*.38).toInt()/4*4).coerceAtLeast(32)
            return listOf(hero,OfferBox(hero.x+hero.w-w-12,hero.y+hero.h-h-12,w,h))
        }
        val left=(hero.w-gap)/2/4*4;val right=hero.w-gap-left
        if(n==2)return listOf(OfferBox(hero.x,hero.y,left,hero.h),OfferBox(hero.x+left+gap,hero.y,right,hero.h))
        val top=(hero.h-gap)/2/4*4;val bottom=hero.h-gap-top
        if(n==3)return listOf(OfferBox(hero.x,hero.y,left,hero.h),OfferBox(hero.x+left+gap,hero.y,right,top),OfferBox(hero.x+left+gap,hero.y+top+gap,right,bottom))
        return listOf(OfferBox(hero.x,hero.y,left,top),OfferBox(hero.x+left+gap,hero.y,right,top),
            OfferBox(hero.x,hero.y+top+gap,left,bottom),OfferBox(hero.x+left+gap,hero.y+top+gap,right,bottom))
    }
}
