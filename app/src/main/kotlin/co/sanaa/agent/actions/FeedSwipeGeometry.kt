package co.sanaa.agent.actions

/** Never use oversized or off-screen accessibility content coordinates for a gesture. */
internal object FeedSwipeGeometry {
    data class Path(val x:Float,val startY:Float,val endY:Float)
    fun plan(left:Int,top:Int,right:Int,bottom:Int,screenWidth:Int,screenHeight:Int):Path? {
        if(screenWidth<=0 || screenHeight<=0) return null
        val l=left.coerceAtLeast(0);val t=top.coerceAtLeast(0)
        val r=right.coerceAtMost(screenWidth);val b=bottom.coerceAtMost(screenHeight)
        if(r-l<100 || b-t<200) return null
        return Path(l+(r-l)*0.5f,t+(b-t)*0.70f,t+(b-t)*0.25f)
    }
}
