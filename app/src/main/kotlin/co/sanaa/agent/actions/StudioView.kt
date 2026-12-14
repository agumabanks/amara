package co.sanaa.agent.actions

/** These two reviewed photographs contain other items. Their captions describe
 * the composition only and make no promises about included accessories. */
internal object StudioView {
    private val context = mapOf(
        "47e54a0f20b61ee09c446e2e1ac08a4a057556f487ccbd981a214413bb91be67" to "Size comparison",
        "7b69249a7871eafd6355e98b4de90b0cd86de77e30d580ae6e41529505681eb3" to "Styling example"
    )
    fun key(url:String)=url.substringBefore('?').substringAfterLast('-').removeSuffix(".jpg").takeIf(context::containsKey)
    fun label(url:String)=context[key(url)]
}
