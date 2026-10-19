package co.sanaa.agent.actions

/** Only permits read-only Back from the observed public Search header. */
internal object TikTokSearchNavigation {
    data class Field(val id: String, val text: String, val description: String,
                     val focused: Boolean, val packageName: String, val windowId: Int,
                     val bounds: TikTokSoundSelection.Bounds)

    private val headers=mapOf("hu0" to "bs5", "hvg" to "bse", "hvp" to "bsa")
    fun isQueryId(id:String)=id in headers.keys.map { "${TikTokSoundSelection.PACKAGE}:id/$it" }
    private fun backId(queryId:String)=headers[queryId.substringAfter(":id/")]?.let { "${TikTokSoundSelection.PACKAGE}:id/$it" }

    fun back(frame: TikTokSoundSelection.Frame?, fields: List<Field>, allowEmptyQuery:Boolean=false): TikTokSoundSelection.Node? =
        if (holdReason(frame, fields,allowEmptyQuery) != null) null else frame!!.nodes.filter(frame::usable)
            .singleOrNull { it.id == backId(fields.single().id) && it.clickable }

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
        return frame.nodes.filter(frame::usable).singleOrNull { isQueryId(it.id) && it.editable }
    }

    fun holdReason(frame: TikTokSoundSelection.Frame?, fields: List<Field>, allowEmptyQuery: Boolean = false): String? {
        if(frame?.packageName!=TikTokSoundSelection.PACKAGE || frame.windowId<0) return "search_frame_unavailable"
        if(fields.size!=1) return "search_input_ambiguous"
        val nodes=frame.nodes.filter(frame::usable)
        val field=fields.single()
        val search=nodes.singleOrNull { isQueryId(it.id) && it.editable }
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
        val buttons=nodes.filter { it.id=="${frame.packageName}:id/tv_search_textview" &&
            it.text.trim().equals("Search",true) && it.clickable }
        if(buttons.size>1) return "search_button_ambiguous"
        val button=buttons.singleOrNull()
        val back=nodes.singleOrNull { it.id==backId(search.id) && it.clickable }
            ?: return "search_back_unavailable"
        if(search.id.endsWith(":id/hvg") || search.id.endsWith(":id/hvp")) {
            // OPPO 47.1.4 landing and results captured on 8 October. Results
            // retain the same query/back ancestry and replace submit with tabs.
            if(back.className!="android.widget.ImageView" || button!=null && button.className!="android.widget.Button")
                return "search_47_header_incomplete"
            val header=frame.parent(search)?.parent ?: return "search_47_header_unbound"
            if(frame.parent(back)?.parent!=header || button!=null && frame.parent(button)?.parent!=header)
                return "search_47_header_unbound"
        }
        val headerBottom=frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)/4
        if(search.bounds.bottom>headerBottom || back.bounds.bottom>headerBottom || back.bounds.right>search.bounds.left ||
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
