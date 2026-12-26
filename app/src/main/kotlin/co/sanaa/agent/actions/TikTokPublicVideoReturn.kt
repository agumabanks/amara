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
        val backId=when(editor.id) { "$P:id/ejs"->"bs4";"$P:id/eko"->"bsd";"$P:id/snj"->"bsj";"$P:id/el7"->"btm";"$P:id/erj"->"c09";"$P:id/es8"->"c27";"$P:id/g4y"->"ddr";else->return null }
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
        if(editor.id=="$P:id/g4y") {
            // OPPO 48.2.4 search viewer. A matching string alone is never a draft check.
            if(!placeholderShown || frame.nodes.count {it.visible && it.editable}!=1 ||
                frame.parent(editor)?.takeIf(frame::usable)?.id!="$P:id/g4w" || editor.bounds.top<video.bounds.bottom ||
                nodes.any { it.className.endsWith("Dialog") || it.description in setOf("Send","Discard") ||
                    it.text in setOf("Send","Discard","Post","Next") })return null
            val box=frame.parent(query)?.takeIf { it.id=="$P:id/pop" } ?: return null
            val bar=frame.parent(box)?.takeIf { it.id=="$P:id/pon" && search.parent==it.path } ?: return null
            val header=frame.parent(bar)?.takeIf { it.id=="$P:id/kk8" && it.bounds.contains(bar.bounds) } ?: return null
            if(!listOf(header,bar,box).all(frame::usable) || !bar.bounds.contains(search.bounds) || !box.bounds.contains(query.bounds) ||
                header.bounds.bottom>frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)/5)return null
            return nodes.singleOrNull { it.id=="$P:id/$backId" && it.description=="Back" && it.clickable &&
                it.className=="android.widget.ImageView" && it.parent==header.path &&
                it.bounds.right==bar.bounds.left && header.bounds.contains(it.bounds) }
        }
        if(editor.id=="$P:id/el7" || editor.id=="$P:id/erj" || editor.id=="$P:id/es8") {
            // This ID also exists in a separate native composer. Only the
            // observed full-video search header can authorize leaving this one.
            val queryBox=frame.parent(query) ?: return null
            val searchBox=frame.parent(queryBox) ?: return null
            val header=frame.parent(searchBox) ?: return null
            if (editor.id == "$P:id/es8") {
                // TPS450M search viewer. The captured header icon is unlabelled.
                // Match only the complete viewer and the exact left-hand icon.
                val footer=frame.parent(editor) ?: return null
                val comments=nodes.singleOrNull { it.id=="$P:id/exn" } ?: return null
                if(!placeholderShown || editor.clickable || editor.text!="Add comment..." ||
                    nodes.any { it.id=="$P:id/eut" || it.id=="$P:id/i8a" } ||
                    frame.nodes.count { it.visible && it.editable }!=1 ||
                    frame.nodes.any { it.visible && (it.text in setOf("Discard","Post","Save draft","Next") ||
                        it.description in setOf("Post","Next","Send","Discard")) } ||
                    header.id!="$P:id/j8x" || searchBox.id!="$P:id/ocz" || queryBox.id!="$P:id/od1" ||
                    !frame.usable(searchBox) || !frame.usable(queryBox) || !queryBox.clickable || !search.clickable ||
                    !video.clickable || !frame.usable(footer) || footer.id!="$P:id/es6" ||
                    !footer.bounds.contains(editor.bounds) || footer.bounds.bottom!=video.bounds.bottom ||
                    !comments.clickable || !TikTokCommentEntryChoice.observedCommentButton(
                        comments.id,comments.className,comments.description) ||
                    !video.bounds.contains(comments.bounds) || comments.bounds.bottom>footer.bounds.top ||
                    comments.bounds.left<video.bounds.left+(video.bounds.right-video.bounds.left)*3/4)return null
            }
            if (editor.id == "$P:id/erj") {
                // 48.0.4 reuses erj on a comments sheet. Only a public video with
                // the observed search header and a proven empty footer can go back.
                val viewer = frame.parent(header) ?: return null
                val footer = frame.parent(editor) ?: return null
                if (!placeholderShown || !editor.clickable || editor.text != "Add comment..." ||
                    frame.nodes.count { it.visible && it.editable } != 1 ||
                    frame.nodes.any { it.visible && it.id in setOf("$P:id/eu5", "$P:id/ofm") } ||
                    viewer.id != "$P:id/v5x" || !frame.usable(viewer) ||
                    header.id != "$P:id/j87" || searchBox.id != "$P:id/ocp" || queryBox.id != "$P:id/ocr" ||
                    !frame.usable(queryBox) || !frame.usable(searchBox) || !frame.usable(footer) ||
                    !frame.inside(video, viewer) || !frame.inside(footer, viewer) ||
                    footer.id != "$P:id/erh" || !footer.bounds.contains(editor.bounds) ||
                    footer.bounds.top < video.bounds.bottom || !search.clickable) return null
            }
            if(search.parent!=searchBox.path || !frame.usable(header) ||
                !header.bounds.contains(query.bounds) || !header.bounds.contains(search.bounds) ||
                header.bounds.bottom>=video.bounds.top+(video.bounds.bottom-video.bounds.top)/4)return null
            if(editor.id=="$P:id/es8") {
                val icon=nodes.singleOrNull { it.id=="$P:id/c27" } ?: return null
                return icon.takeIf { it.parent==header.path && it.className=="android.widget.ImageView" &&
                    it.clickable && it.text.isBlank() && it.description.isBlank() &&
                    header.bounds.contains(it.bounds) && it.bounds.top==header.bounds.top &&
                    it.bounds.bottom==header.bounds.bottom && it.bounds.right==searchBox.bounds.left &&
                    it.bounds.right<=query.bounds.left && it.bounds.right<=header.bounds.left+
                        (header.bounds.right-header.bounds.left)/6 && searchBox.bounds.contains(search.bounds) &&
                    searchBox.bounds.contains(queryBox.bounds) && queryBox.bounds.contains(query.bounds) }
            }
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
