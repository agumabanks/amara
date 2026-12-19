package co.sanaa.agent.actions

/** Text alone cannot distinguish an actual draft from a comment placeholder. */
internal object TikTokCommentHint {
    fun shown(showingHint:Boolean,hint:String?,text:String?):Boolean =
        showingHint && (hint ?: text)=="Add comment..." &&
            (text.isNullOrEmpty() || text=="Add comment...")
}
