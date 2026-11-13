package co.sanaa.agent.actions

/** Observed 47.7.3 expanded photo reader. Empty footer and complete post metadata
 * establish reading context; a typed comment is never treated as empty input. */
internal object TikTokPublicPhotoReader {
    private const val P=TikTokSoundSelection.PACKAGE
    data class Proof(val creator:String,val caption:String,val comments:List<String>,val back:TikTokSoundSelection.Node?)
    fun read(frame:TikTokSoundSelection.Frame?,placeholderShown:Boolean):Proof? {
        if(frame?.packageName!=P || frame.windowId<0)return null
        // A separate focused composer disables the underlying reader controls.
        // Read its metadata without granting navigation on a disabled Back.
        val nodes=frame.nodes.filter {it.visible && it.packageName==P && it.windowId==frame.windowId && frame.bounds.contains(it.bounds)}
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
        val labels=nodes.flatMap {listOf(it.text,it.description)}
        if(PostingAccountWarning.reason(labels)!=null || co.sanaa.agent.core.ProtectedScreenClassifier.classify(labels)!=null)return null
        return Proof(creator.text.trim(),caption,nodes.filter {it.id=="$P:id/f6n"}.map {it.text.trim()}
            .filter(String::isNotBlank).take(8),back.takeIf {it.enabled && it.clickable})
    }
}

/** The native composer is a separate window. This proves its staged text and
 * exact footer, while the caller independently rechecks the original post window. */
internal object TikTokPhotoCommentComposer {
    private const val P=TikTokSoundSelection.PACKAGE
    fun send(frame:TikTokSoundSelection.Frame?,response:String):TikTokSoundSelection.Node? {
        if(frame?.packageName!=P || response.isBlank())return null
        val nodes=frame.nodes.filter(frame::usable)
        val editor=nodes.singleOrNull {it.editable} ?: return null
        if(editor.id!="$P:id/el7" || editor.className!="android.widget.EditText" || editor.text!=response || !editor.clickable)return null
        val panel=nodes.singleOrNull {it.id=="$P:id/i2u" && frame.inside(editor,it)} ?: return null
        val footer=nodes.singleOrNull {it.id=="$P:id/wq4" && frame.inside(it,panel) && it.bounds.top>=editor.bounds.bottom} ?: return null
        for((id,label) in listOf("m5h" to "Stickers","ly5" to "Mention someone","mp7" to "Microphone"))
            if(nodes.count {it.id=="$P:id/$id" && it.description==label && it.parent==footer.path}!=1)return null
        return nodes.singleOrNull {it.id=="$P:id/d32" && it.className=="android.widget.Button" && it.clickable &&
            it.parent==footer.path && footer.bounds.contains(it.bounds) &&
            it.bounds.left>=footer.bounds.left+(footer.bounds.right-footer.bounds.left)*3/4}
    }
}
