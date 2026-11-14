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
        val backId=when(editor.id) { "$P:id/ejs"->"bs4";"$P:id/eko"->"bsd";"$P:id/snj"->"bsj";"$P:id/el7"->"btm";else->return null }
        if(editor.className!="android.widget.EditText" ||
            !(editor.text.isBlank() || editor.text=="Add comment..." && placeholderShown)) return null
        if(editor.id=="$P:id/snj") {
            // Captured complete public text-post viewer; never a typed comment.
            val creator=nodes.singleOrNull { it.id=="$P:id/k3j" && it.text.isNotBlank() } ?: return null
            val caption=nodes.singleOrNull { it.id=="$P:id/soa" && it.text.length in 8..2200 } ?: return null
            val header=nodes.singleOrNull { it.id=="$P:id/thl" && frame.inside(creator,it) } ?: return null
            if(caption.bounds.top<=header.bounds.bottom || editor.bounds.top<caption.bounds.bottom ||
                nodes.count { it.id=="$P:id/u_m" && it.text=="Follow" && frame.inside(it,header) }!=1) return null
            return nodes.singleOrNull { it.id=="$P:id/$backId" && it.parent==header.path && it.clickable &&
                it.className=="android.widget.ImageView" && it.text.isBlank() && it.description.isBlank() &&
                it.bounds.right<=creator.bounds.left && header.bounds.contains(it.bounds) }
        }
        val video=nodes.singleOrNull { it.id=="$P:id/long_press_layout" && it.description=="Video" } ?: return null
        val query=nodes.singleOrNull { it.id=="$P:id/tv_search_sug_word" && it.text.isNotBlank() } ?: return null
        val search=nodes.singleOrNull { it.id=="$P:id/tv_bar_search" && it.text=="Search" } ?: return null
        if(editor.bounds.top<video.bounds.top+(video.bounds.bottom-video.bounds.top)*3/4 ||
            query.bounds.bottom>=editor.bounds.top || search.bounds.bottom>=editor.bounds.top) return null
        if(editor.id=="$P:id/el7") {
            // This ID also exists in a separate native composer. Only the
            // observed full-video search header can authorize leaving this one.
            val queryBox=frame.parent(query) ?: return null
            val searchBox=frame.parent(queryBox) ?: return null
            val header=frame.parent(searchBox) ?: return null
            if(search.parent!=searchBox.path || !frame.usable(header) ||
                !header.bounds.contains(query.bounds) || !header.bounds.contains(search.bounds) ||
                header.bounds.bottom>=video.bounds.top+(video.bounds.bottom-video.bounds.top)/4)return null
            return nodes.singleOrNull {it.id=="$P:id/$backId" && it.parent==header.path &&
                it.description=="Back" && it.clickable && it.className=="android.widget.ImageView" &&
                header.bounds.contains(it.bounds) && it.bounds.right<=query.bounds.left &&
                it.bounds.top<=query.bounds.bottom && it.bounds.bottom>=query.bounds.top}
        }
        return nodes.singleOrNull { it.id=="$P:id/$backId" && it.description=="Back" && it.clickable &&
            it.className=="android.widget.ImageView" && it.bounds.right<=query.bounds.left &&
            it.bounds.top<=query.bounds.bottom && it.bounds.bottom>=query.bounds.top }
    }
}
