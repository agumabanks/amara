package co.sanaa.agent.actions
/** A radio page must be observed before the configured audience may be selected. */
internal object ShortsAudienceNavigationPolicy {
    fun choice(madeForKids:Boolean)=if(madeForKids) "Yes, it's made for kids" else "No, it's not made for kids"
    fun choiceReady(labels:List<String>,madeForKids:Boolean):Boolean =
        !ShortsDispatchGuards.onDetailsScreen(labels) && PostingAccountWarning.reason(labels)==null &&
            choice(madeForKids) in labels &&
            ("Select audience" in labels || "Audience" in labels || choice(!madeForKids) in labels)
}
