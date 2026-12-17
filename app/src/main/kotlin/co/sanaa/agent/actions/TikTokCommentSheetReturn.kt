package co.sanaa.agent.actions

import co.sanaa.agent.core.ProtectedScreenClassifier

/** The captured comments reader covers the Profile tab. Close it only with an empty editor. */
internal object TikTokCommentSheetReturn {
    private const val PACKAGE = TikTokSoundSelection.PACKAGE
    const val FEED_EDITOR_ID = "$PACKAGE:id/el7"
    val EDITOR_IDS=setOf("$PACKAGE:id/lf3","$PACKAGE:id/lho","$PACKAGE:id/lg4")
    fun isOwnerGridContainer(id: String?, className: String?, clickable: Boolean, hasEditor: Boolean): Boolean =
        id == "$PACKAGE:id/lg4" && className == "android.widget.FrameLayout" && !clickable && !hasEditor

    private data class Layout(val panel:String,val header:String,val creatorWrapper:String,val footer:String,
        val caption:String,val count:String,val editor:String,val close:String,val closeDescription:String="")
    private val layouts=listOf(Layout("zd6","zd3","n6m","zcs","ejj","zcw","lf3","zcr"),
        Layout("zjl","zji","n98","zj8","ekf","zjb","lho","zj7"),
        Layout("zgw","zgt","n75","zgi","ekd","zgm","lg4","zgh","Close"))
    private fun creatorBelongs(frame: TikTokSoundSelection.Frame, node: TikTokSoundSelection.Node,
        header: TikTokSoundSelection.Node, layout:Layout): Boolean {
        if (node.parent == header.path) return true
        val wrapper = frame.parent(node) ?: return false
        return wrapper.id == "$PACKAGE:id/${layout.creatorWrapper}" && wrapper.parent == header.path &&
            frame.usable(wrapper) && header.bounds.contains(wrapper.bounds) && wrapper.bounds.contains(node.bounds)
    }
    private fun editorBelongs(frame: TikTokSoundSelection.Frame, node: TikTokSoundSelection.Node,
        panel: TikTokSoundSelection.Node, layout:Layout): Boolean {
        if (node.parent == panel.path) return true
        // The freshly captured long-caption reader uses exactly this footer.
        val inner = frame.parent(node) ?: return false
        val footer = frame.parent(inner) ?: return false
        return inner.id.isBlank() && inner.className == "android.view.ViewGroup" &&
            footer.id == "$PACKAGE:id/${layout.footer}" && footer.parent == panel.path &&
            frame.usable(inner) && frame.usable(footer) && panel.bounds.contains(footer.bounds) &&
            footer.bounds.contains(inner.bounds) && inner.bounds.contains(node.bounds)
    }
    private fun feedCommentsClose(
        frame: TikTokSoundSelection.Frame,
        visible: List<TikTokSoundSelection.Node>,
        placeholderShown: Boolean,
    ): TikTokSoundSelection.Node? {
        val editor = visible.singleOrNull { it.editable }?.takeIf {
            it.id == FEED_EDITOR_ID && it.className == "android.widget.EditText" &&
                frame.usable(it) && it.clickable && placeholderShown && it.text == "Add comment..."
        } ?: return null
        val count = visible.singleOrNull {
            it.id == "$PACKAGE:id/wqo" && frame.usable(it) &&
                commentsCount.matches(it.text.replace(formattingCharacters, "").trim())
        } ?: return null
        val close = visible.singleOrNull { it.id == "$PACKAGE:id/btm" }?.takeIf {
            frame.usable(it) && it.clickable && it.className == "android.widget.ImageView" &&
                it.text.isBlank() && it.description == "Close"
        } ?: return null
        val header = visible.singleOrNull {
            it.id == "$PACKAGE:id/ens" && frame.usable(it) && frame.inside(close, it) && frame.inside(count, it) &&
                it.bounds.contains(close.bounds) && it.bounds.contains(count.bounds)
        } ?: return null
        val panel = visible.singleOrNull {
            it.id == "$PACKAGE:id/od1" && frame.usable(it) && frame.inside(header, it) && frame.inside(editor, it) &&
                it.bounds.contains(header.bounds) && it.bounds.contains(editor.bounds)
        } ?: return null
        return close.takeIf {
            header.bounds.bottom < editor.bounds.top && close.bounds.left > count.bounds.right &&
                close.bounds.left >= panel.bounds.left + (panel.bounds.right - panel.bounds.left) * 3 / 4
        }
    }

    private val leadingComments = Regex("""Comments\s+([0-9]+(?:[.,\s][0-9]+)*[KMB]?)""", RegexOption.IGNORE_CASE)
    private fun commentCount(label: String): Boolean {
        val normalized = label.replace(formattingCharacters, "").replace(' ', ' ').replace(' ', ' ').trim()
        return leadingComments.matches(normalized) || TikTokCommentEntryChoice.visibleCommentCount(normalized)
    }

    /** 48.0.4 keeps the native editor beside a separate, explicitly labelled comments panel. */
    private fun currentCommentsClose(frame:TikTokSoundSelection.Frame, placeholderShown:Boolean):TikTokSoundSelection.Node? {
        if (frame.nodes.count { it.visible && it.editable } != 1) return null
        val nodes = frame.nodes.filter(frame::usable)
        val editor = nodes.singleOrNull { it.editable }?.takeIf {
            it.id == "$PACKAGE:id/erj" && it.className == "android.widget.EditText" &&
                (it.text.isBlank() || it.text == "Add comment..." && placeholderShown)
        } ?: return null
        val header = nodes.singleOrNull { it.id == "$PACKAGE:id/eu5" } ?: return null
        val wrapper = frame.parent(header)
        val panel = nodes.filter { it.id == "$PACKAGE:id/ofm" }.singleOrNull {
            val insidePanel = frame.inside(header, it) && it.bounds.contains(header.bounds) &&
                (header.parent == it.path || wrapper?.let { parent ->
                    parent.id == "$PACKAGE:id/eu6" && parent.parent == it.path &&
                        frame.usable(parent) && parent.bounds.contains(header.bounds)
                } == true)
            // Some trees keep the header wrapper when the body becomes its sibling.
            val sibling = when {
                header.parent != null && header.parent == it.parent -> header
                wrapper != null && wrapper.parent != null && wrapper.parent == it.parent &&
                    wrapper.id == "$PACKAGE:id/eu6" && frame.usable(wrapper) &&
                    wrapper.bounds.contains(header.bounds) -> wrapper
                else -> null
            }
            val abovePanel = sibling != null && sibling.bounds.bottom <= it.bounds.top &&
                it.bounds.left <= sibling.bounds.left && it.bounds.right >= sibling.bounds.right
            insidePanel || abovePanel
        } ?: return null
        val count = nodes.singleOrNull { frame.inside(it, header) &&
            commentCount(it.text) } ?: return null
        val close = nodes.singleOrNull { it.id == "$PACKAGE:id/c09" && it.description == "Close" }
            ?.takeIf { it.text.isBlank() && it.className == "android.widget.ImageView" && it.clickable }
            ?: return null
        val container = frame.parent(close)?.takeIf { frame.usable(it) && it.bounds.contains(close.bounds) }
            ?: return null
        val inHeader = (container.path == header.path || container.parent == header.path) &&
            frame.inside(container, header) && frame.inside(close, header) &&
            header.bounds.contains(container.bounds) && editor.clickable
        // OPPO renders a non-interactive placeholder at the bottom of the sheet.
        // Its Close button lives in a sibling overlay attached to the same host.
        val host = frame.parent(panel)
        val boundOverlay = host != null && host.id == "$PACKAGE:id/is3" && frame.usable(host) &&
            host.bounds.contains(panel.bounds) && host.bounds.contains(container.bounds) &&
            container.id == "$PACKAGE:id/eqg" && container.className == "android.widget.RelativeLayout" &&
            container.parent == host.path && frame.inside(close, container) &&
            container.bounds.left == header.bounds.left &&
            frame.inside(header, panel) && frame.inside(editor, panel) && panel.bounds.contains(editor.bounds) &&
            !editor.clickable && placeholderShown && editor.text == "Add comment..." &&
            frame.parent(editor)?.id == "$PACKAGE:id/erh"
        // The OPPO can insert a summary strip above the count while the overlay
        // remains anchored at the top of the original sheet. The nested body is
        // separate from the header and contains the passive editor.
        val insetOverlay = boundOverlay && panel.bounds == host.bounds &&
            container.bounds.top == panel.bounds.top && container.bounds.bottom <= header.bounds.bottom &&
            close.bounds.top < header.bounds.top && header.bounds.top - panel.bounds.top in
                1..(header.bounds.bottom - header.bounds.top) &&
            wrapper?.id == "$PACKAGE:id/eu6" && wrapper.parent == panel.path &&
            header.bounds.left == panel.bounds.left && header.bounds.right == panel.bounds.right &&
            nodes.singleOrNull { it.id == "$PACKAGE:id/ofm" && it.path != panel.path }?.let { body ->
                frame.inside(body,panel) && frame.inside(editor,body) && body.bounds.contains(editor.bounds) &&
                    body.bounds.top == header.bounds.bottom && panel.bounds.contains(body.bounds) &&
                    frame.parent(body)?.id == "$PACKAGE:id/is3"
            } == true
        val inHeaderBounds = (inHeader || boundOverlay && container.bounds.top == header.bounds.top) &&
            header.bounds.contains(close.bounds)
        return close.takeIf { (inHeaderBounds || insetOverlay) &&
            header.bounds.contains(count.bounds) && close.bounds.left > count.bounds.right &&
            close.bounds.left >= panel.bounds.left + (panel.bounds.right-panel.bounds.left)*3/4 &&
            editor.bounds.top >= header.bounds.bottom }
    }

    private val commentsCount = Regex("[0-9,]+ comments?", RegexOption.IGNORE_CASE)
    private val formattingCharacters = Regex("\\p{Cf}")

    /** TPS exposes two c27 icons at once. The top left one belongs to the
     * underlying video. Only the labelled one beside this count can close the reader. */
    const val TABLET_EDITOR = "$PACKAGE:id/es8"
    /** A retained, non-empty tablet editor needs owner review. Never close or
     * focus the sheet based on this classification. */
    fun retainedDraft(frame:TikTokSoundSelection.Frame, hint:Boolean):Boolean {
        if(hint || frame.packageName!=PACKAGE || frame.windowId<0)return false
        val editor=frame.nodes.singleOrNull { it.visible && it.editable } ?: return false
        if(!frame.usable(editor) || editor.id!=TABLET_EDITOR || editor.className!="android.widget.EditText" ||
            editor.text.isBlank() || editor.text=="Add comment..." || frame.parent(editor)?.id!="$PACKAGE:id/es6")return false
        return frame.nodes.any { frame.usable(it) && it.id=="$PACKAGE:id/eut" && it.bounds.bottom<=editor.bounds.top }
    }
    private fun tabletClose(frame:TikTokSoundSelection.Frame, hint:Boolean):TikTokSoundSelection.Node? {
        val visible=frame.nodes.filter { it.visible }
        if(!hint || visible.any { it.className.endsWith("Dialog") || it.description.startsWith("Reply to") ||
                it.id=="$PACKAGE:id/i8a" || listOf(it.text,it.description).any { label ->
                    label.trim() in setOf("Discard","Post","Next","Save draft","Send") } })return null
        val editor=visible.singleOrNull { it.editable }?.takeIf { frame.usable(it) && it.id==TABLET_EDITOR &&
            it.className=="android.widget.EditText" && it.text=="Add comment..." } ?: return null
        fun parent(node:TikTokSoundSelection.Node,id:String)=frame.parent(node)?.takeIf {
            it.id=="$PACKAGE:id/$id" && frame.usable(it) && it.bounds.contains(node.bounds) }
        val footer=parent(editor,"es6") ?: return null
        val count=visible.singleOrNull { it.id=="$PACKAGE:id/wtx" }?.takeIf { frame.usable(it) &&
            it.className=="android.widget.TextView" && (commentCount(it.text) ||
                // TPS shows a bare title on a zero-response video. Only the exact
                // tablet hierarchy and matching Close control below can admit it.
                (!it.clickable && it.text.trim()=="Comments")) } ?: return null
        val header=parent(parent(count,"wty") ?: return null,"eut") ?: return null
        val panel=parent(parent(header,"euu") ?: return null,"ofq") ?: return null
        if(!frame.inside(footer,panel) || !panel.bounds.contains(footer.bounds) ||
            footer.bounds.top<header.bounds.bottom || panel.bounds.top<=frame.bounds.top)return null
        val close=visible.singleOrNull { it.id=="$PACKAGE:id/c27" && it.description=="Close" }
            ?.takeIf { frame.usable(it) && it.className=="android.widget.ImageView" &&
                it.clickable && it.text.isBlank() } ?: return null
        return close.takeIf { parent(parent(it,"er3") ?: return null,"eut")==header &&
            it.bounds.left>count.bounds.right && it.bounds.left>=header.bounds.left+
                (header.bounds.right-header.bounds.left)*3/4 }
    }

    fun close(frame: TikTokSoundSelection.Frame?, placeholderShown: Boolean): TikTokSoundSelection.Node? {
        if (frame?.packageName != PACKAGE || frame.windowId < 0) return null
        val visible = frame.nodes.filter { it.visible }
        val labels = visible.flatMap { listOf(it.text, it.description) }
        if (PostingAccountWarning.reason(labels) != null || ProtectedScreenClassifier.classify(labels) != null) return null
        if (visible.any { it.id==TikTokPhotoCommentComposer.PHONE_EDITOR && it.editable }) {
            if(!placeholderShown || visible.any { it.className.endsWith("Dialog") || it.description.startsWith("Reply to") ||
                    it.id=="$PACKAGE:id/jjo" || it.id=="$PACKAGE:id/elo" ||
                    it.description in setOf("Send","Discard") || it.text in setOf("Send","Post","Next","Discard") })return null
            val editor=visible.singleOrNull { it.editable } ?: return null
            val close=visible.singleOrNull { it.id=="$PACKAGE:id/ddr" } ?: return null
            val header=frame.parent(close) ?: return null
            val sheet=frame.parent(header) ?: return null
            if(!listOf(editor,close,header,sheet).all(frame::usable) || editor.text!="Add comment..." ||
                editor.className!="android.widget.EditText" || frame.parent(editor)?.id!="$PACKAGE:id/g4w" ||
                header.id!="$PACKAGE:id/g3s" || sheet.id!="$PACKAGE:id/k5d" || !frame.inside(editor,sheet) ||
                !sheet.bounds.contains(editor.bounds) || !header.bounds.contains(close.bounds) ||
                !sheet.bounds.contains(header.bounds) || header.bounds.bottom>editor.bounds.top ||
                sheet.bounds.top<=frame.bounds.top)return null
            return close.takeIf { it.clickable && it.className=="android.widget.ImageView" &&
                it.description=="Close" && it.text.isBlank() && it.bounds.left>=sheet.bounds.left+
                    (sheet.bounds.right-sheet.bounds.left)*3/4 }
        }
        if (visible.any { it.id == TABLET_EDITOR && it.editable }) return tabletClose(frame,placeholderShown)
        if (visible.any { it.id == "$PACKAGE:id/erj" && it.editable }) return currentCommentsClose(frame, placeholderShown)
        if (visible.any { it.id == FEED_EDITOR_ID && it.editable }) {
            return feedCommentsClose(frame, visible, placeholderShown)
        }
        val layout=layouts.singleOrNull { candidate -> visible.count{it.id=="$PACKAGE:id/${candidate.panel}"}==1 } ?: return null
        val panel = visible.singleOrNull { it.id == "$PACKAGE:id/${layout.panel}" }?.takeIf(frame::usable) ?: return null
        val header = visible.singleOrNull { it.id == "$PACKAGE:id/${layout.header}" && it.parent == panel.path }
            ?.takeIf { frame.usable(it) && panel.bounds.contains(it.bounds) } ?: return null
        val creator = visible.singleOrNull { it.id == "$PACKAGE:id/user_name" && creatorBelongs(frame, it, header,layout) }
            ?.takeIf { frame.usable(it) && header.bounds.contains(it.bounds) && it.text.isNotBlank() } ?: return null
        if (visible.none { it.id == "$PACKAGE:id/${layout.caption}" && frame.inside(it, panel) && frame.usable(it) &&
                panel.bounds.contains(it.bounds) && it.text.length >= 8 } ||
            visible.none { it.id == "$PACKAGE:id/${layout.count}" && frame.inside(it, panel) && frame.usable(it) &&
                panel.bounds.contains(it.bounds) && Regex("[0-9,]+ comments", RegexOption.IGNORE_CASE)
                    .matches(it.text.replace(Regex("\\p{Cf}"), "").trim()) }) return null
        val editor = visible.singleOrNull { it.editable }?.takeIf {
            it.id == "$PACKAGE:id/${layout.editor}" && editorBelongs(frame, it, panel,layout) && frame.usable(it) && panel.bounds.contains(it.bounds) &&
                (it.text.isBlank() || (it.text == "Add comment..." && placeholderShown))
        } ?: return null
        return visible.singleOrNull { it.id == "$PACKAGE:id/${layout.close}" && it.parent == panel.path }
            ?.takeIf { frame.usable(it) && it.clickable && it.className == "android.widget.ImageView" &&
                it.text.isBlank() && it.description==layout.closeDescription && header.bounds.contains(it.bounds) &&
                it.bounds.left >= panel.bounds.left + (panel.bounds.right - panel.bounds.left) * 3 / 4 &&
                it.bounds.left > creator.bounds.right && editor.bounds.top > header.bounds.bottom }
    }
}
