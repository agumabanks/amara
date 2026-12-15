package co.sanaa.agent.actions

/** Select an observed clickable tab, never its non-clickable text child. */
internal object TikTokProfileTab {
    val OBSERVED_IDS = setOf("com.zhiliaoapp.musically:id/oms", "com.zhiliaoapp.musically:id/onj", "com.zhiliaoapp.musically:id/opj", "com.zhiliaoapp.musically:id/onx", "com.zhiliaoapp.musically:id/oph", "com.zhiliaoapp.musically:id/osg", "com.zhiliaoapp.musically:id/ose", "com.zhiliaoapp.musically:id/q41")
    data class Control(val id: String, val label: String, val visible: Boolean, val enabled: Boolean,
        val clickable: Boolean, val inWindow: Boolean)
    fun index(controls: List<Control>): Int? {
        val candidates = controls.indices.filter { i ->
            val c = controls[i]
            c.label.equals("Profile", true) && c.visible && c.enabled && c.clickable && c.inWindow
        }
        val observed = candidates.filter { controls[it].id in OBSERVED_IDS }
        return if (observed.isNotEmpty()) observed.singleOrNull() else candidates.singleOrNull()
    }
}
