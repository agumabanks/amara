package co.sanaa.agent.actions

/** Only permits read-only Back from the observed public Search header. */
internal object TikTokSearchNavigation {
    data class Field(val id: String, val text: String, val description: String,
                     val focused: Boolean, val packageName: String, val windowId: Int,
                     val bounds: TikTokSoundSelection.Bounds)

    private val headers=mapOf("hu0" to "bs5", "hvg" to "bse", "hvp" to "bsa", "hx4" to "btv", "hy0" to "btn", "i2t" to "c0_", "i3_" to "c28", "jen" to "dds")
    fun isQueryId(id:String)=id in headers.keys.map { "${TikTokSoundSelection.PACKAGE}:id/$it" }
    private fun backId(queryId:String)=headers[queryId.substringAfter(":id/")]?.let { "${TikTokSoundSelection.PACKAGE}:id/$it" }

    /** Future resource IDs may change. A labelled Back plus a complete public
     * Search header permits navigation only; it never grants account identity. */
    private fun query(frame:TikTokSoundSelection.Frame):TikTokSoundSelection.Node? {
        val nodes=frame.nodes.filter(frame::usable)
        val editors=nodes.filter {it.editable};val editor=editors.singleOrNull() ?: return null
        if(isQueryId(editor.id))return editor
        val submit=nodes.singleOrNull {it.id=="${frame.packageName}:id/tv_search_textview" &&
            it.text.trim()=="Search" && it.clickable && it.className=="android.widget.Button"} ?: return null
        val back=nodes.singleOrNull {it.clickable && it.description.trim() in setOf("Back","Go back","Navigate up") &&
            it.className=="android.widget.ImageView" && it.id.startsWith("${frame.packageName}:id/")} ?: return null
        val header=frame.parent(editor)?.parent ?: return null
        if(frame.parent(back)?.parent!=header || frame.parent(submit)?.parent!=header)return null
        return editor.takeIf {separateBackTarget(frame, back, it) && it.bounds.right<=submit.bounds.left &&
            listOf(back,it,submit).all {n->n.bounds.bottom<=frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)/4}}
    }
    private fun boundBack(frame:TikTokSoundSelection.Frame,search:TikTokSoundSelection.Node):TikTokSoundSelection.Node? {
        val nodes=frame.nodes.filter(frame::usable)
        val observed=backId(search.id)
        return if(observed!=null)nodes.singleOrNull {it.id==observed && it.clickable}
            else nodes.singleOrNull {it.clickable && it.description.trim() in setOf("Back","Go back","Navigate up") &&
                it.className=="android.widget.ImageView" && it.id.startsWith("${frame.packageName}:id/")}
    }
    private fun separateBackTarget(frame: TikTokSoundSelection.Frame,
        back: TikTokSoundSelection.Node, search: TikTokSoundSelection.Node): Boolean {
        val overlap = back.bounds.right - search.bounds.left
        if (overlap <= 0) return true
        val labelled = back.description.trim() in setOf("Back", "Go back", "Navigate up")
        val observed = back.id == backId(search.id)
        return (labelled || observed) &&
            overlap <= (frame.bounds.right - frame.bounds.left) / 50 &&
            (back.bounds.left + back.bounds.right) / 2 < search.bounds.left &&
            back.bounds.right < (search.bounds.left + search.bounds.right) / 2
    }

    fun publicSearch(frame:TikTokSoundSelection.Frame?):Boolean {
        if(frame==null)return false
        val fields=frame.nodes.filter {it.visible && it.editable}.map {
            Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds)}
        return back(frame,fields,allowEmptyQuery=true)!=null
    }

    fun back(frame: TikTokSoundSelection.Frame?, fields: List<Field>, allowEmptyQuery:Boolean=false): TikTokSoundSelection.Node? =
        if (holdReason(frame, fields,allowEmptyQuery) != null) null else query(frame!!)?.let {boundBack(frame,it)}

    /** Back from results can return to a different query landing screen first. */
    fun changedPublicQuery(before:List<Field>,after:TikTokSoundSelection.Frame?,fields:List<Field>):Boolean =
        before.singleOrNull()?.text != fields.singleOrNull()?.text && before.size==1 && fields.size==1 &&
            back(after,fields,allowEmptyQuery=true)!=null

    fun canLeave(frame: TikTokSoundSelection.Frame?, fields: List<Field>): Boolean = holdReason(frame,fields)==null

    fun queryInput(frame: TikTokSoundSelection.Frame?, fields: List<Field>): TikTokSoundSelection.Node? {
        if (holdReason(frame, fields, allowEmptyQuery = true) != null) return null
        if (frame!!.nodes.filter(frame::usable).count {
                it.id == "${frame.packageName}:id/tv_search_textview" && it.text.equals("Search", true) && it.clickable
            } != 1) return null
        return query(frame)
    }

    fun holdReason(frame: TikTokSoundSelection.Frame?, fields: List<Field>, allowEmptyQuery: Boolean = false): String? {
        if(frame?.packageName!=TikTokSoundSelection.PACKAGE || frame.windowId<0) return "search_frame_unavailable"
        if(fields.size!=1) return "search_input_ambiguous"
        val nodes=frame.nodes.filter(frame::usable)
        val field=fields.single()
        val search=query(frame)
            ?: return "search_query_unavailable"
        if(field.id!=search.id || (!allowEmptyQuery && field.text.isBlank()) || field.text!=search.text ||
            field.description!=search.description || field.packageName!=frame.packageName ||
            field.windowId!=frame.windowId || field.bounds!=search.bounds || !search.clickable ||
            !search.className.endsWith("EditText")) return "search_query_changed"
        // Focus belongs to this public query, not a publication draft. Back may
        // dismiss its keyboard before leaving; it never clears or submits text.
        if(frame.nodes.any { it.visible && it.editable && it.path!=search.path }) return "additional_input_visible"
        if(nodes.any { it.text.trim() in setOf("Post","Next","Your Story","Save draft","Discard","Send") ||
            it.description.trim() in setOf("Post","Next","Your Story","Send") }) return "publication_control_visible"
        // The 48.2.4 landing page can show a disabled Search label until text
        // is entered. It permits Back only, never text entry or submission.
        val landing=search.id.endsWith(":id/jen") && allowEmptyQuery
        val buttons=nodes.filter { it.id=="${frame.packageName}:id/tv_search_textview" &&
            it.text.trim().equals("Search",true) && (it.clickable || landing) }
        if(buttons.size>1) return "search_button_ambiguous"
        val button=buttons.singleOrNull()
        val back=boundBack(frame,search)
            ?: return "search_back_unavailable"
        if(search.id.endsWith(":id/hvg") || search.id.endsWith(":id/hvp") || search.id.endsWith(":id/hx4") ||
            search.id.endsWith(":id/hy0") || search.id.endsWith(":id/i2t") ||
            search.id.endsWith(":id/i3_") || search.id.endsWith(":id/jen") || !isQueryId(search.id)) {
            // OPPO 47.1.4 landing and results captured on 8 October. Results
            // retain the same query/back ancestry and replace submit with tabs.
            if(back.className!="android.widget.ImageView" || button!=null && button.className!="android.widget.Button" &&
                !(landing && !button.clickable && button.className=="android.widget.TextView"))
                return "search_47_header_incomplete"
            val header=frame.parent(search)?.parent ?: return "search_47_header_unbound"
            if(frame.parent(back)?.parent!=header || button!=null && frame.parent(button)?.parent!=header)
                return "search_47_header_unbound"
        }
        val headerBottom=frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)/4
        // Current OPPO 47.7.3 exposes a nine-pixel overlap between the Back
        // hit rectangle and the Search field. Their centres and shared header
        // remain separate. Admit only this bounded observed pair, not a body
        // editor or an arbitrary overlapping control.
        if(search.bounds.bottom>headerBottom || back.bounds.bottom>headerBottom ||
            !separateBackTarget(frame, back, search) ||
            back.bounds.top>=search.bounds.bottom || back.bounds.bottom<=search.bounds.top) return "search_header_mismatch"
        if(button!=null) {
            if(button.bounds.bottom>headerBottom || search.bounds.right>button.bounds.left ||
                button.bounds.top>=search.bounds.bottom || button.bounds.bottom<=search.bounds.top) return "search_header_mismatch"
        } else {
            // On the captured results layout the submit button is replaced by
            // these three distinct public-search tabs below the same header.
            for(tab in listOf("Top","Videos","Users")) {
                // Results can contain another "Users" section below the grid.
                // Bind the public tab to the header region, not that body label.
                nodes.singleOrNull { it.text.trim()==tab && it.bounds.top>=search.bounds.bottom &&
                    it.bounds.bottom<=headerBottom } ?: return "search_results_header_incomplete"
            }
        }
        return null
    }
}
