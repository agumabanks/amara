package co.sanaa.agent.actions

/** Read the captured complete comments-reader header without interacting with its editor.
 * The navigation guard proves one coherent native layout, exact creator region and empty input. */
internal object TikTokExpandedReaderEvidence {
    data class Content(val creator:String,val caption:String,val comments:List<String>)
    /** An absent observed editor proves this supported reader is absent. Avoid
     * constructing the expensive native frame on every ordinary feed poll.
     * Presence merely permits reading; the existing complete proof still decides. */
    fun readWhenPresent(editorPresent:Boolean, frame:()->TikTokSoundSelection.Frame?, placeholderShown:()->Boolean):Content? {
        if(!editorPresent)return null
        return read(frame(),placeholderShown())
    }
    fun read(frame:TikTokSoundSelection.Frame?,placeholderShown:Boolean):Content? {
        val close=TikTokCommentSheetReturn.close(frame,placeholderShown) ?: return null
        val f=requireNotNull(frame);val panel=f.parent(close) ?: return null
        val header=f.nodes.singleOrNull { f.usable(it) && it.parent==panel.path &&
            it.id in setOf("${f.packageName}:id/zd3","${f.packageName}:id/zji","${f.packageName}:id/zgt") } ?: return null
        val creator=f.nodes.singleOrNull { f.usable(it) && f.inside(it,header) && it.id=="${f.packageName}:id/user_name" }
            ?.text?.trim()?.takeIf{it.isNotBlank()} ?: return null
        val captionId=when(header.id.substringAfter(":id/")) {
            "zd3"->"ejj";"zji"->"ekf";"zgt"->"ekd";else->return null
        }
        val caption=f.nodes.singleOrNull { f.usable(it) && f.inside(it,panel) &&
            it.id=="${f.packageName}:id/$captionId" }
            ?.text?.trim()?.takeIf{it.length in 8..2200 && !it.endsWith("…") && !it.endsWith("...") && !it.endsWith("...more",true) && !it.endsWith("…more",true)} ?: return null
        val comments=f.nodes.filter { f.usable(it) && f.inside(it,panel) &&
            it.id in setOf("${f.packageName}:id/f15","${f.packageName}:id/f41","${f.packageName}:id/f4d","${f.packageName}:id/f4t","${f.packageName}:id/f67","${f.packageName}:id/f62") }
            .map{it.text.trim()}.filter(String::isNotBlank).take(8).map{it.take(240)}
        return Content(creator,caption,comments)
    }
}
