package co.sanaa.agent.actions

/** Observed 47.7.3 expanded photo reader. Empty footer and complete post metadata
 * establish reading context; a typed comment is never treated as empty input. */
internal object TikTokPublicPhotoReader {
    private const val P=TikTokSoundSelection.PACKAGE
    data class Proof(val creator:String,val caption:String,val comments:List<String>,val back:TikTokSoundSelection.Node?,
        val commentsControl:TikTokSoundSelection.Node?=null)
    fun commentsButton(frame:TikTokSoundSelection.Frame?,placeholderShown:Boolean):TikTokSoundSelection.Node? {
        return read(frame,placeholderShown)?.commentsControl
    }
    fun read(frame:TikTokSoundSelection.Frame?,placeholderShown:Boolean,allowDisabledMetadata:Boolean=false,
        inactiveEditorsProvenEmpty:Boolean=false):Proof? {
        if(frame?.packageName!=P || frame.windowId<0)return null
        val observed=frame.nodes.filter {it.visible && it.packageName==P && it.windowId==frame.windowId && frame.bounds.contains(it.bounds)}
        // Foreground reading uses live enabled controls. A pre-bound original
        // window may separately supply disabled metadata, never a navigation grant.
        val enabled=observed.filter {it.enabled}
        val metadataOnly=enabled.none {it.editable} && allowDisabledMetadata
        val inactiveEditors=observed.filter {it.editable && !it.enabled}
        if(!metadataOnly && inactiveEditors.isNotEmpty() &&
            (!inactiveEditorsProvenEmpty || inactiveEditors.size!=1 || inactiveEditors.any {
                it.id!="$P:id/el7" || it.className!="android.widget.EditText" ||
                    !(it.text.isBlank() || it.text=="Add comment...")}))return null
        val nodes=if(metadataOnly)observed else enabled
        fun one(id:String)=nodes.singleOrNull {it.id=="$P:id/$id"}
        val editor=nodes.singleOrNull {it.editable} ?: return null
        if(editor.id!="$P:id/ss6" || editor.className!="android.widget.EditText" ||
            !(editor.text.isBlank() || editor.text=="Add comment..." && placeholderShown))return null
        val header=one("k4r") ?: return null
        val creator=one("k4z")?.takeIf {it.className=="android.widget.Button" && it.text.isNotBlank() && frame.inside(it,header)} ?: return null
        val body=one("ssx")?.takeIf {it.className=="android.widget.TextView" && it.bounds.top>=header.bounds.bottom} ?: return null
        val caption=body.text.trim().takeIf {it.length in 8..2200 && !it.endsWith("…") && !it.endsWith("...") &&
            !it.endsWith("…more",true) && !it.endsWith("...more",true)} ?: return null
        val share=one("ssc")?.takeIf {it.description=="Share" && it.bounds.top>=body.bounds.bottom} ?: return null
        val comments=one("sry")?.takeIf {it.description=="Comments" && it.bounds.top>=body.bounds.bottom} ?: return null
        if(editor.bounds.top<body.bounds.bottom || share.bounds.top<editor.bounds.top-10 || comments.bounds.right>=share.bounds.left)return null
        val back=one("btw")?.takeIf {it.className=="android.widget.ImageView" && frame.inside(it,header) &&
            it.bounds.right<=creator.bounds.left && header.bounds.contains(it.bounds)} ?: return null
        val labels=observed.flatMap {listOf(it.text,it.description)}
        if(PostingAccountWarning.reason(labels)!=null || co.sanaa.agent.core.ProtectedScreenClassifier.classify(labels)!=null)return null
        return Proof(creator.text.trim(),caption,nodes.filter {it.id=="$P:id/f6n"}.map {it.text.trim()}
            .filter(String::isNotBlank).take(8),back.takeIf {!metadataOnly && it.enabled && it.clickable},
            comments.takeIf {!metadataOnly && it.enabled && it.clickable && it.className=="android.widget.ImageView"})
    }
}

/** The native composer is a separate window. This proves its staged text and
 * exact footer, while the caller independently rechecks the original post window. */
internal object TikTokPhotoCommentComposer {
    private const val P=TikTokSoundSelection.PACKAGE
    private data class Layout(val editor:String, val panel:String, val footer:String, val send:String,
                              val controls:List<Pair<String,String>>)
    const val PHONE_EDITOR="$P:id/g4y"
    private val layouts = listOf(
        Layout("g4y","jjo","y4b","elo",listOf("nh2" to "Stickers","n_s" to "Mention someone","o1s" to "Microphone")),
        Layout("el7", "i2u", "wq4", "d32", listOf("m5h" to "Stickers", "ly5" to "Mention someone", "mp7" to "Microphone")),
        Layout("es8", "i8a", "wtb", "", listOf("m61" to "Stickers", "lyo" to "Mention someone", "mpr" to "Microphone")),
        Layout("erj", "i73", "wuo", "d9a", listOf("m5d" to "Stickers", "ly1" to "Mention someone", "mp5" to "Microphone")),
    )
    val editorIds = layouts.map { "$P:id/${it.editor}" }.toSet()
    private fun layout(editor:TikTokSoundSelection.Node) = layouts.singleOrNull { editor.id == "$P:id/${it.editor}" }
    /** The phone screen can retain a disabled-for-input copy of the sheet under
     * the keyboard. Reject any second writable editor, different text or other host. */
    private fun activeEditor(frame: TikTokSoundSelection.Frame): TikTokSoundSelection.Node? {
        val fields = frame.nodes.filter { it.visible && it.editable }
        val active = fields.singleOrNull { it.clickable && frame.usable(it) } ?: return null
        if(active.id==PHONE_EDITOR) {
            // 48.2.4 exposes a disabled input behind the keyboard. Its exact
            // placeholder, Close header and position distinguish it from a draft.
            val panel=frame.nodes.singleOrNull { frame.usable(it) && it.id=="$P:id/jjo" &&
                frame.inside(active,it) && it.bounds.contains(active.bounds) } ?: return null
            val close=frame.nodes.singleOrNull { frame.usable(it) && it.id=="$P:id/ddr" &&
                it.description=="Close" && it.clickable && it.className=="android.widget.ImageView" } ?: return null
            val sheet=frame.parent(close)?.takeIf { it.id=="$P:id/g3s" }?.let(frame::parent) ?: return null
            // OPPO 48.2.4 may remove the underlying editor entirely when the
            // keyboard opens. Require the original comments sheet AND the
            // separate full composer. A missing copy alone proves nothing.
            if(fields.size==1) {
                val count=frame.nodes.singleOrNull { frame.usable(it) && it.id=="$P:id/y4x" &&
                    it.className=="android.widget.TextView" && TikTokCommentEntryChoice.visibleCommentCount(it.text) }
                    ?: return null
                val wrapper=frame.parent(active) ?: return null
                if(!frame.usable(sheet) || sheet.id!="$P:id/k5d" || !frame.inside(count,sheet) ||
                    !sheet.bounds.contains(count.bounds) || !sheet.bounds.contains(close.bounds) ||
                    maxOf(count.bounds.bottom,close.bounds.bottom)>panel.bounds.top ||
                    frame.inside(panel,sheet) || frame.inside(sheet,panel) ||
                    !frame.usable(wrapper) || wrapper.id!="$P:id/g4w" ||
                    !wrapper.bounds.contains(active.bounds) || !panel.bounds.contains(wrapper.bounds) ||
                    frame.nodes.any { it.visible && it.id==active.id && it.path!=active.path })return null
                return active
            }
            val copy=fields.singleOrNull { !it.clickable } ?: return null
            if(fields.size!=2 || !frame.usable(copy) || copy.id!=active.id || copy.text!="Add comment..." ||
                copy.className!="android.widget.EditText" || !frame.usable(sheet) || sheet.id!="$P:id/k5d" ||
                !frame.inside(copy,sheet) || frame.inside(active,sheet) || close.bounds.bottom>active.bounds.top ||
                copy.bounds.top<panel.bounds.bottom || listOf(active,copy).any { frame.parent(it)?.id!="$P:id/g4w" })return null
            return active
        }
        if (fields.size == 1) return active
        val inactive = fields.singleOrNull { !it.clickable } ?: return null
        if (fields.size != 2 || !frame.usable(inactive) || active.id != "$P:id/erj" ||
            inactive.id != active.id || inactive.className != "android.widget.EditText" ||
            inactive.text != "Add comment..." || frame.parent(inactive)?.id != "$P:id/erh") return null
        val composer = frame.nodes.singleOrNull { frame.usable(it) && it.id == "$P:id/i73" &&
            frame.inside(active,it) && it.bounds.contains(active.bounds) } ?: return null
        val sheet = frame.nodes.singleOrNull { frame.usable(it) && it.id == "$P:id/ofm" &&
            frame.inside(inactive,it) && it.bounds.contains(inactive.bounds) &&
            frame.nodes.any { h -> frame.usable(h) && h.id == "$P:id/eu5" && frame.inside(h,it) } } ?: return null
        if (frame.inside(active, sheet) || frame.inside(inactive, composer) ||
            inactive.bounds.top < composer.bounds.bottom) return null
        return active
    }

    /** Only an empty, observed native comment window may be dismissed with Back.
     * This grants neither a Send control nor permission to discard a typed draft. */
    fun canLeaveEmpty(frame:TikTokSoundSelection.Frame?,placeholderShown:Boolean):Boolean {
        if(frame?.packageName!=P || frame.windowId<0)return false
        val nodes=frame.nodes.filter(frame::usable)
        val labels=nodes.flatMap {listOf(it.text,it.description)}
        if(PostingAccountWarning.reason(labels)!=null || co.sanaa.agent.core.ProtectedScreenClassifier.classify(labels)!=null ||
            labels.any {it.trim().lowercase() in setOf("post","next","discard","save draft")})return false
        val editor=activeEditor(frame) ?: return false
        val layout = layout(editor) ?: return false
        if(editor.className!="android.widget.EditText" || !editor.clickable ||
            !(editor.text.isBlank() || editor.text=="Add comment..." && placeholderShown))return false
        val panel=nodes.singleOrNull {it.id=="$P:id/${layout.panel}" && frame.inside(editor,it)} ?: return false
        val footer=nodes.singleOrNull {it.id=="$P:id/${layout.footer}" && frame.inside(it,panel) && it.bounds.top>=editor.bounds.bottom} ?: return false
        if(editor.id==PHONE_EDITOR && (!placeholderShown || !panel.bounds.contains(footer.bounds) ||
            nodes.any { it.className.endsWith("Dialog") || it.description.startsWith("Reply to") || sendLabel(it) } ||
            frame.nodes.count { it.visible && it.windowId==frame.windowId && it.packageName==P && it.id=="$P:id/elo" &&
                it.className=="android.widget.Button" && it.clickable && !it.enabled && it.parent==footer.path &&
                footer.bounds.contains(it.bounds) }!=1))return false
        if(editor.id==TikTokCommentSheetReturn.TABLET_EDITOR &&
            (!placeholderShown || frame.parent(editor)?.id!="$P:id/es6" || !panel.bounds.contains(editor.bounds) ||
                !panel.bounds.contains(footer.bounds) || nodes.any { it.className.endsWith("Dialog") ||
                    it.description.startsWith("Reply to") || sendLabel(it) }))return false
        return layout.controls.all {(id,label)->
            nodes.count {it.id=="$P:id/$id" && it.description==label && it.parent==footer.path}==1}
    }
    private val sendLabels=setOf("Send","Send comment","Post comment")
    private fun sendLabel(node:TikTokSoundSelection.Node) =
        node.description.trim() in sendLabels || node.text.trim() in sendLabels || node.clickLabel.trim() in sendLabels

    fun send(frame:TikTokSoundSelection.Frame?,response:String)=findSend(frame,response,false)

    private fun findSend(frame:TikTokSoundSelection.Frame?,response:String,boundStrict:Boolean):TikTokSoundSelection.Node? {
        if(frame?.packageName!=P || response.isBlank())return null
        val nodes=frame.nodes.filter(frame::usable)
        val editor=activeEditor(frame) ?: return null
        val layout = layout(editor) ?: return null
        if(editor.className!="android.widget.EditText" || editor.text!=response || !editor.clickable)return null
        val panel=nodes.singleOrNull {it.id=="$P:id/${layout.panel}" && frame.inside(editor,it)} ?: return null
        val footer=nodes.singleOrNull {it.id=="$P:id/${layout.footer}" && frame.inside(it,panel) && it.bounds.top>=editor.bounds.bottom} ?: return null
        for((id,label) in layout.controls) {
            // Some keyboards replace the microphone with Send after staging. This
            // variant is valid only after the complete empty footer was bound.
            if(boundStrict && editor.id==TikTokCommentSheetReturn.TABLET_EDITOR && label=="Microphone" &&
                frame.nodes.none { it.visible && (it.id=="$P:id/$id" || it.description==label) })continue
            if(nodes.count {it.id=="$P:id/$id" && it.description==label && it.parent==footer.path}!=1)return null
        }
        // No guessed obfuscated Send ID. The tablet must expose a unique
        // labelled native button in the same composer after staging.
        if(editor.id==TikTokCommentSheetReturn.TABLET_EDITOR || editor.id==PHONE_EDITOR) {
            if(editor.id==PHONE_EDITOR && !boundStrict)return null
            val wrapper=if(editor.id==PHONE_EDITOR)"g4w" else "es6"
            if(frame.parent(editor)?.id!="$P:id/$wrapper" || !panel.bounds.contains(editor.bounds) ||
                !panel.bounds.contains(footer.bounds) || nodes.any { it.className.endsWith("Dialog") ||
                    it.description.startsWith("Reply to") || it.text in setOf("Discard","Next","Post","Save draft") })return null
            return frame.nodes.singleOrNull { it.visible && sendLabel(it) }?.takeIf {
                frame.usable(it) && (editor.id!=PHONE_EDITOR || it.id=="$P:id/elo") &&
                    listOf(it.text,it.description,it.clickLabel).all { label ->
                    label.isBlank() || label.trim() in sendLabels } &&
                    it.id.startsWith("$P:id/") && it.id.length>P.length+4 && it.className=="android.widget.Button" &&
                    it.clickable && it.parent==footer.path && footer.bounds.contains(it.bounds) &&
                    it.bounds.left>=footer.bounds.left+(footer.bounds.right-footer.bounds.left)*3/4 }
        }
        return nodes.singleOrNull {it.id=="$P:id/${layout.send}" && it.className=="android.widget.Button" && it.clickable &&
            it.parent==footer.path && footer.bounds.contains(it.bounds) &&
            it.bounds.left>=footer.bounds.left+(footer.bounds.right-footer.bounds.left)*3/4}
    }

    fun boundSend(before:TikTokSoundSelection.Frame, after:TikTokSoundSelection.Frame,
                  response:String):TikTokSoundSelection.Node? {
        if (!before.sameWindow(after) || !canLeaveEmpty(before, true)) return null
        val original = activeEditor(before) ?: return null
        val staged = activeEditor(after) ?: return null
        if (original.id != staged.id || original.path != staged.path || original.parent != staged.parent) return null
        val strict=original.id==TikTokCommentSheetReturn.TABLET_EDITOR || original.id==PHONE_EDITOR
        if(original.id==PHONE_EDITOR) {
            if(before.nodes.count { it.visible && it.editable } != after.nodes.count { it.visible && it.editable })return null
            if(before.nodes.count { it.visible && it.editable }==1) {
                for(id in listOf("y4x","ddr","jjo","g4w","y4b")) {
                    val anchor=before.nodes.singleOrNull { before.usable(it) && it.id=="$P:id/$id" } ?: return null
                    if(after.nodes.singleOrNull { after.usable(it) && it.id==anchor.id }!=anchor)return null
                }
            }
            val control=before.nodes.singleOrNull { it.visible && it.id=="$P:id/elo" } ?: return null
            if(after.nodes.singleOrNull { it.visible && it.id==control.id }?.path!=control.path)return null
        }
        if(strict) {
            val labels=after.nodes.filter { it.visible }.flatMap {listOf(it.text,it.description)}
            if(PostingAccountWarning.reason(labels)!=null ||
                co.sanaa.agent.core.ProtectedScreenClassifier.classify(labels)!=null)return null
        }
        return findSend(after, response, strict)
    }
}
