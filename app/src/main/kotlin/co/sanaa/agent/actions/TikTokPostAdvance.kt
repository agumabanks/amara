package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** Video animations, carousel pages and changing counters do not prove a new post. */
internal object TikTokPostAdvance {
    data class Identity(val creator:String,val caption:String)
    private fun caption(value:String)=ContentHashing.normalize(value)
        .replace(Regex("(?:(?:\\.\\.\\.|…)\\s*|\\s+)(?:more|less)$"),"").trim().trimEnd('.','…').trim()
    fun changed(before:Identity?,after:Identity?):Boolean {
        if(before==null || after==null) return false
        val bc=ContentHashing.normalize(before.creator);val ac=ContentHashing.normalize(after.creator)
        val bt=caption(before.caption);val at=caption(after.caption)
        if(bc.isBlank() || ac.isBlank() || bt.isBlank() || at.isBlank()) return false
        if(bc!=ac) return true
        if(bt==at) return false
        // A shortened/expanded caption is not another post by the same creator.
        if(minOf(bt.length,at.length)>=12 && (bt.startsWith(at) || at.startsWith(bt))) return false
        return true
    }
}

internal class TikTokDiscoveryTracker {
    private val seen=mutableSetOf<String>()
    private val visited=mutableSetOf<String>()
    val visitedCaptions:Set<String> get()=visited
    fun rememberCaptions(full:String,preview:String?) {
        listOfNotNull(full,preview).map(ContentHashing::normalize).filter(String::isNotBlank).forEach(visited::add)
    }
    val count get()=seen.size
    fun observe(key:String)=key.isNotBlank() && seen.add(key)
}
