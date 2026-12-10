package co.sanaa.agent.actions
import co.sanaa.agent.core.ProtectedScreenClassifier
/** Observed search-video viewer. Its empty footer is not a publication draft. */
internal object TikTokPublicVideoReturn {
    private const val P="com.zhiliaoapp.musically"
    fun back(frame:TikTokSoundSelection.Frame?,placeholderShown:Boolean):TikTokSoundSelection.Node? {
        if(frame?.packageName!=P || frame.windowId<0) return null
        val nodes=frame.nodes.filter(frame::usable)
        val labels=nodes.flatMap { listOf(it.text,it.description) }
        if(PostingAccountWarning.reason(labels)!=null || ProtectedScreenClassifier.classify(labels)!=null) return null
        val editor=nodes.singleOrNull { it.editable } ?: return null
        if(editor.id!="$P:id/ejs" || editor.className!="android.widget.EditText" ||
            !(editor.text.isBlank() || editor.text=="Add comment..." && placeholderShown)) return null
        val video=nodes.singleOrNull { it.id=="$P:id/long_press_layout" && it.description=="Video" } ?: return null
        val query=nodes.singleOrNull { it.id=="$P:id/tv_search_sug_word" && it.text.isNotBlank() } ?: return null
        val search=nodes.singleOrNull { it.id=="$P:id/tv_bar_search" && it.text=="Search" } ?: return null
        if(editor.bounds.top<video.bounds.top+(video.bounds.bottom-video.bounds.top)*3/4 ||
            query.bounds.bottom>=editor.bounds.top || search.bounds.bottom>=editor.bounds.top) return null
        return nodes.singleOrNull { it.id=="$P:id/bs4" && it.description=="Back" && it.clickable &&
            it.className=="android.widget.ImageView" && it.bounds.right<=query.bounds.left &&
            it.bounds.top<=query.bounds.bottom && it.bounds.bottom>=query.bounds.top }
    }
}
