package co.sanaa.agent.actions

/** The tablet's highlighted tab can be stale while the actual feed is visible.
 * Confirm the feed structure; never infer a ready post from a tab highlight alone. */
internal object TikTokFeedReadiness {
    fun ready(homeTabPresent:Boolean,homeSelected:Boolean,ownerHeaderPresent:Boolean,
        avatarPresent:Boolean,feedHeadingPresent:Boolean,globalSearchPresent:Boolean,
        uniqueCaptionPresent:Boolean,uniqueCreatorPresent:Boolean):Boolean {
        if(!homeTabPresent || ownerHeaderPresent) return false
        if(homeSelected && avatarPresent) return true
        // A coherent captionless feed may navigate to Search or seek once.
        // readPost still requires a complete caption before any model/send work.
        return feedHeadingPresent && globalSearchPresent && uniqueCreatorPresent &&
            (uniqueCaptionPresent || avatarPresent)
    }
    /** Read-only seek admission; does not make an unreadable item valid comment context. */
    fun canSkipUnreadable(feedReady:Boolean,avatarPresent:Boolean,ownerHeaderPresent:Boolean,
        readablePostPresent:Boolean,warningPresent:Boolean):Boolean =
        feedReady && avatarPresent && !ownerHeaderPresent && !readablePostPresent && !warningPresent

}
