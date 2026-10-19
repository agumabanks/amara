package co.sanaa.agent.actions

/** Ignore inactive bars, badges and IME roots. Active system dialogs remain authoritative. */
internal object ForegroundWindowPolicy {
    enum class Kind { APPLICATION, SYSTEM, INPUT_METHOD, OVERLAY, OTHER }
    data class Window(val id:Int,val kind:Kind,val focused:Boolean,val active:Boolean)
    fun select(rawId:Int?,windows:List<Window>):Int? {
        val raw=windows.singleOrNull { it.id==rawId }
        if(raw?.kind==Kind.SYSTEM && (raw.active || raw.focused)) return raw.id
        val systems=windows.filter { it.kind==Kind.SYSTEM && (it.active || it.focused) }
        if(systems.size>1)return null
        systems.singleOrNull()?.let { return it.id }
        if(raw?.kind==Kind.APPLICATION && raw.focused)return raw.id
        val apps=windows.filter { it.kind==Kind.APPLICATION && it.focused }
        if(apps.size>1)return null
        return apps.singleOrNull()?.id ?: rawId
    }
}
