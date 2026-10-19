package co.sanaa.agent.core.work

/** Catalogue/order reads may need a bounded Terminal session refresh on screen.
 * Admit that screen lease BEFORE execution, including legacy persisted queue rows. */
object MarketWorkRequirements {
    fun normalize(item: WorkItem): WorkItem = if (item.kind == WorkKind.MARKET_ANALYSIS)
        item.copy(requires = item.requires + Capability.SCREEN + Capability.NETWORK,
            estimatedScreenSeconds = maxOf(30, item.estimatedScreenSeconds)) else item
}
