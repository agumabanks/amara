package co.sanaa.agent.actions

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import co.sanaa.agent.actions.TikTokSoundSelection.Bounds

/** TPS uses android:id/list twice. Never substitute the directory for a
 * conversation, even during transitions where only the directory is loaded. */
internal object WhatsAppConversationPane {
    const val HOST="com.whatsapp:id/conversation_list_view_host"
    fun select(lists:List<Bounds>,hosts:List<Bounds>,titles:List<Bounds>,directory:List<Bounds>):Bounds? {
        if(hosts.isEmpty())return lists.singleOrNull()?.takeIf { it.valid && directory.isEmpty() }
        val host=hosts.singleOrNull() ?: return null
        val title=titles.singleOrNull() ?: return null
        val left=directory.singleOrNull() ?: return null
        if(lists.size!=2 || !host.contains(left) || lists.count { it==left }!=1 || !title.valid)return null
        return lists.singleOrNull { it.valid && it.left>=host.right && it.top>=title.bottom &&
            it.left<=title.left && it.right>=title.right && it.top<left.bottom && it.bottom>left.top }
    }
    fun list(root:AccessibilityNodeInfo?):AccessibilityNodeInfo? {
        if(root?.packageName?.toString()!="com.whatsapp" || root.windowId<0)return null
        fun visible(parent:AccessibilityNodeInfo,id:String)=parent.findAccessibilityNodeInfosByViewId(id)
            .distinct().filter { it.isVisibleToUser }
        fun box(n:AccessibilityNodeInfo)=Rect().also(n::getBoundsInScreen).let { Bounds(it.left,it.top,it.right,it.bottom) }
        val lists=visible(root,"android:id/list")
        val hosts=visible(root,HOST)
        val titles=visible(root,"com.whatsapp:id/conversation_contact_name")
        val directory=hosts.flatMap { visible(it,"android:id/list") }
        if((lists+hosts+titles+directory).any { it.windowId!=root.windowId || it.packageName!=root.packageName } ||
            directory.any { it !in lists })return null
        val selected=select(lists.map(::box),hosts.map(::box),titles.map(::box),directory.map(::box)) ?: return null
        return lists.singleOrNull { box(it)==selected }
    }
}
