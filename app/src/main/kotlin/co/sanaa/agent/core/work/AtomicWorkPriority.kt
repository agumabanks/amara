package co.sanaa.agent.core.work

/** Selecting optional screen work must not hide the publication it is yielding to. */
internal object AtomicWorkPriority {
    fun yieldsToPublication(item:WorkItem,imminent:Boolean, publicationAdmissible:Boolean=true):Boolean = imminent && publicationAdmissible && Capability.SCREEN in item.requires &&
        item.kind!=WorkKind.WA_REPLY_INBOUND && !co.sanaa.agent.core.CreativeQualityHold.isAd(item)
}
