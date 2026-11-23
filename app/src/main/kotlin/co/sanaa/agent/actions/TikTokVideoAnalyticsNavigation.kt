package co.sanaa.agent.actions

/** OPPO's video analytics Activity can render without exposing any readable labels. */
internal object TikTokVideoAnalyticsNavigation {
    fun isUnreadableAnalytics(frame: TikTokSoundSelection.Frame): Boolean {
        if (frame.packageName != TikTokSoundSelection.PACKAGE || frame.windowId < 0) return false
        val nodes = frame.nodes.filter(frame::usable)
        if (nodes.any { it.editable || it.text.isNotBlank() || it.description.isNotBlank() }) return false
        fun control(id: String, role: String) = nodes.singleOrNull {
            it.id == "${frame.packageName}:id/$id" && it.className == role && !it.clickable
        }
        val spark = control("xju", "android.widget.FrameLayout") ?: return false
        val toolbar = control("x_fold_toolbar", "android.view.ViewGroup") ?: return false
        val header = control("ba4", "android.widget.LinearLayout") ?: return false
        val stats = control("efl", "android.widget.FrameLayout") ?: return false
        if (!frame.inside(toolbar, spark) || !frame.inside(header, spark) || !frame.inside(stats, header)) return false
        val icons = nodes.filter { it.className == "android.widget.ImageView" && frame.inside(it, stats) }
        return toolbar.bounds.top == spark.bounds.top && toolbar.bounds.bottom < header.bounds.bottom &&
            icons.groupBy { it.bounds.top to it.bounds.bottom }.values.any { row ->
                row.size == 5 && row.map { it.bounds.left }.distinct().size == 5
            }
    }
}
