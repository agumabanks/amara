package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node

/** Read-only navigation of WhatsApp's Add group status picker. No tile selection. */
internal object GroupStatusPicker {
    private const val P="com.whatsapp"
    private const val ID="$P:id/"
    private fun safe(frame:Frame)=frame.packageName==P && frame.windowId>=0 && frame.nodes.none {
        it.visible && (it.editable || it.description=="Send" || it.className.endsWith("Dialog") ||
            it.id in setOf(ID+"send",ID+"media_composer_layout",ID+"recipient_chips",ID+"entry")) }

    fun navigation(frame:Frame,expected:String,album:Boolean):Node? {
        if(!safe(frame) || expected.isBlank())return null
        val nodes=frame.nodes.filter(frame::usable)
        if(nodes.count { it.text=="Add group status" }!=1)return null
        val grid=nodes.singleOrNull { it.id==ID+"grid" && it.className=="androidx.recyclerview.widget.RecyclerView" }
            ?: return null
        val tiles=nodes.filter { it.id==ID+"media_item_view" }
        if(tiles.size<2 || tiles.any { it.parent!=grid.path ||
                GroupStatusGallery.labelMatches(expected,it.description) })return null
        if(!album)return grid
        val spinner=nodes.singleOrNull { it.id==ID+"gallery_spinner" && it.clickable &&
            it.className=="android.widget.Spinner" } ?: return null
        return spinner.takeIf { nodes.count { n -> n.id==ID+"title" && n.parent==spinner.path &&
            n.text=="Recents" && spinner.bounds.contains(n.bounds) }==1 }
    }

    /** The popup rows are not clickable accessibility nodes. Bind a unique
     * Videos row, list and title twice before using the title's centre. */
    fun videos(frame:Frame):Node? {
        if(!safe(frame))return null
        val nodes=frame.nodes.filter(frame::usable)
        if(nodes.any { it.id==ID+"grid" || it.id==ID+"media_item_view" })return null
        val list=nodes.singleOrNull { it.className=="android.widget.ListView" } ?: return null
        fun title(value:String):Node? {
            val label=nodes.singleOrNull { it.id==ID+"title" && it.text==value } ?: return null
            val content=frame.parent(label)?.takeIf { it.id==ID+"content" && frame.usable(it) &&
                it.bounds.contains(label.bounds) } ?: return null
            val row=frame.parent(content)?.takeIf { it.className=="android.widget.Button" && frame.usable(it) &&
                it.parent==list.path && list.bounds.contains(it.bounds) && it.bounds.contains(content.bounds) } ?: return null
            return label.takeIf { nodes.count { n -> n.id==ID+"title" && frame.inside(n,row) }==1 }
        }
        val recent=title("Recents") ?: return null
        return title("Videos")?.takeIf { it.bounds.top>=recent.bounds.bottom }
    }
}
