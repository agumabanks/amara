package co.sanaa.agent.actions
/** Android resolver is preparation only; choosing a destination never publishes. */
internal object InstagramChooserPolicy {
    fun resolver(packageName:String)=packageName in setOf("android","com.android.intentresolver","com.android.internal.app")
    fun destination(labels:List<String>,reel:Boolean):Boolean {
        val text=labels.map(String::trim).filter(String::isNotBlank).toSet()
        val destination=if(reel)"Reels" else "Feed"
        return "Instagram" in text && destination in text &&
            text.none { it in setOf("Messages","Stories",if(reel)"Feed" else "Reels") }
    }
}
