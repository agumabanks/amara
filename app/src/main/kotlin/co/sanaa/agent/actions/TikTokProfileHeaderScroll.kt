package co.sanaa.agent.actions

/** A selected profile may retain its previous scroll position. */
internal object TikTokProfileHeaderScroll {
    fun permitted(selectedProfile: Boolean, uniqueHeader: Boolean, headerVisible: Boolean,
        headerAboveViewport: Boolean, ownerControlSeen: Boolean, unsafeSurface: Boolean): Boolean =
        selectedProfile && uniqueHeader && !headerVisible && headerAboveViewport && ownerControlSeen && !unsafeSurface
    /** A scrolled profile can recycle every handle node. These observed own-profile
     * controls permit only a read-only scroll; account identity must still be read. */
    fun recycledGesture(frame:TikTokSoundSelection.Frame):Swipe? {
        if(frame.packageName!="com.zhiliaoapp.musically")return null
        val nodes=frame.nodes.filter(frame::usable)
        fun label(n:TikTokSoundSelection.Node)=n.text.ifBlank { n.description }.trim()
        if(nodes.any { it.editable || label(it) in setOf("Back","Cancel","Discard","Save draft") } ||
            co.sanaa.agent.core.ProtectedScreenClassifier.classify(nodes.map(::label))!=null ||
            PostingAccountWarning.reason(nodes.map(::label))!=null)return null
        val profile=nodes.singleOrNull { it.id in TikTokProfileTab.OBSERVED_IDS && label(it)=="Profile" && it.selected && it.clickable } ?: return null
        val videos=nodes.singleOrNull { label(it)=="Videos" } ?: return null
        val privateVideos=nodes.singleOrNull { label(it)=="Private videos" } ?: return null
        if(nodes.count { label(it)=="Profile menu" }!=1 || videos.bounds.top>=profile.bounds.top ||
            privateVideos.bounds.top>=profile.bounds.top)return null
        val top=maxOf(videos.bounds.bottom,privateVideos.bounds.bottom)
        return gesture(Bounds(frame.bounds.left,top,frame.bounds.right,profile.bounds.top),
            Bounds(frame.bounds.left,frame.bounds.top,frame.bounds.right,frame.bounds.bottom),profile.bounds.top)
    }
    enum class Recovery { NONE, ANCESTOR, PANEL }
    /** Hidden retained header nodes must not suppress the independently proven
     * own-profile panel recovery. This authorizes navigation, never identity. */
    fun recovery(selectedProfile:Boolean, uniqueHeader:Boolean, headerVisible:Boolean,
        headerAboveViewport:Boolean, ownerControlSeen:Boolean, unsafeSurface:Boolean,
        frame:TikTokSoundSelection.Frame?):Recovery {
        if (permitted(selectedProfile,uniqueHeader,headerVisible,headerAboveViewport,ownerControlSeen,unsafeSurface))
            return Recovery.ANCESTOR
        if (selectedProfile && uniqueHeader && !headerVisible && !unsafeSurface &&
            frame != null && recycledGesture(frame) != null) return Recovery.PANEL
        return Recovery.NONE
    }
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)
    data class Swipe(val x: Float, val startY: Float, val endY: Float)
    fun gesture(viewport: Bounds, window: Bounds, profileTabTop: Int): Swipe? {
        if (viewport.left < window.left || viewport.right > window.right || viewport.top < window.top ||
            viewport.bottom > window.bottom || viewport.right-viewport.left < 200) return null
        val bottom=minOf(viewport.bottom,profileTabTop)
        val height=bottom-viewport.top
        if (height<400 || profileTabTop<=window.top || profileTabTop>window.bottom) return null
        val x=(viewport.left+viewport.right)/2f
        return Swipe(x,viewport.top+height*0.30f,viewport.top+height*0.85f)
    }
}
