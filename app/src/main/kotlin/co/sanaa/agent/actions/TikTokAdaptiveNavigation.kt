package co.sanaa.agent.actions

/** Semantic recovery is limited to public navigation. Every use rebuilds the proof;
 * a learned ID is never sufficient authority to click or publish. */
internal object TikTokAdaptiveNavigation {
    private const val PKG = TikTokSoundSelection.PACKAGE
    enum class Role { HOME, PROFILE, SEARCH }
    private fun label(n: TikTokSoundSelection.Node) = n.text.ifBlank { n.description }.trim()
    private fun safe(frame: TikTokSoundSelection.Frame): Boolean = frame.packageName == PKG && frame.windowId >= 0 &&
        frame.bounds.valid && frame.nodes.none { n -> n.visible && (n.editable ||
            label(n).lowercase() in setOf("post", "next", "send", "save draft", "discard", "your story", "log in", "sign in") ||
            PostingAccountWarning.reason(listOf(label(n))) != null ||
            co.sanaa.agent.core.ProtectedScreenClassifier.classify(listOf(label(n))) != null) }

    private fun tabs(frame: TikTokSoundSelection.Frame): Map<String,TikTokSoundSelection.Node>? {
        if (!safe(frame)) return null
        val labels = listOf("Home", "Friends", "Create", "Inbox", "Profile")
        val aliases = mapOf("Friends" to setOf("Friends", "Shop", "Discover"),
            "Create" to setOf("Create", "Create a video"))
        val nodes = frame.nodes.filter(frame::usable)
        val height = frame.bounds.bottom-frame.bounds.top
        val tabs = labels.map { wanted -> nodes.singleOrNull { n -> label(n) in (aliases[wanted] ?: setOf(wanted)) && n.clickable &&
            n.bounds.top >= frame.bounds.top+height*3/4 &&
            n.id.startsWith("$PKG:id/") && n.parent != null &&
            n.className in setOf("android.widget.FrameLayout", "android.widget.Button") } ?: return null }
        val parent = tabs.map { it.parent }.distinct().singleOrNull() ?: return null
        val container = nodes.singleOrNull { it.path == parent } ?: return null
        if (tabs.any { !container.bounds.contains(it.bounds) || it.bounds.top < frame.bounds.top+height*3/4 } ||
            tabs.map { it.bounds.top }.distinct().size != 1 || tabs.map { it.bounds.bottom }.distinct().size != 1 ||
            tabs.zipWithNext().any { (a,b) -> a.bounds.right != b.bounds.left } ||
            tabs.first().bounds.left != container.bounds.left || tabs.last().bounds.right != container.bounds.right ||
            container.bounds.bottom != tabs.first().bounds.bottom || container.bounds.top != tabs.first().bounds.top ||
            container.bounds.right-container.bounds.left < (frame.bounds.right-frame.bounds.left)*2/3 ||
            kotlin.math.abs((container.bounds.left-frame.bounds.left)-(frame.bounds.right-container.bounds.right)) > 2 ||
            tabs.filter { it.selected }.size != 1 || tabs[2].selected) return null
        return labels.zip(tabs).toMap()
    }

    /** TPS450M can keep Profile highlighted over the public For You feed.
     * This permits one Home refresh. Search requires separate evidence. */
    fun staleTabletHome(frame:TikTokSoundSelection.Frame):TikTokSoundSelection.Node? {
        if(!safe(frame))return null
        val nodes=frame.nodes.filter(frame::usable)
        fun tab(id:String,name:String)=nodes.singleOrNull { it.id=="$PKG:id/$id" &&
            it.clickable && label(it)==name && it.className=="android.widget.FrameLayout" }
        val home=tab("osc","Home") ?: return null
        val profile=tab("ose","Profile") ?: return null
        val friends=tab("osb","Friends") ?: return null
        val view=frame.bounds
        if(home.selected || !profile.selected || friends.selected || home.parent==null ||
            friends.parent!=home.parent || profile.parent!=home.parent ||
            home.bounds.top<view.top+(view.bottom-view.top)*3/4 || home.bounds.left!=view.left ||
            profile.bounds.right!=view.right || home.bounds.right!=friends.bounds.left ||
            friends.bounds.right>=profile.bounds.left ||
            listOf(friends,profile).any { it.bounds.top!=home.bounds.top || it.bounds.bottom!=home.bounds.bottom })
            return null
        val header=nodes.singleOrNull { it.id=="$PKG:id/v2v" && it.bounds.left==view.left &&
            it.bounds.right==view.right && it.bounds.bottom<=view.top+(view.bottom-view.top)/6 } ?: return null
        val icon=nodes.singleOrNull { it.id=="$PKG:id/kfv" } ?: return null
        if(!icon.clickable || label(icon).isNotBlank() || icon.parent!=header.path ||
            icon.className!="android.widget.ImageView" || !header.bounds.contains(icon.bounds) ||
            icon.bounds.left<view.left+(view.right-view.left)*3/4)return null
        fun heading(name:String)=nodes.singleOrNull { it.id=="android:id/text1" && it.text==name &&
            frame.inside(it,header) && header.bounds.contains(it.bounds) }
        val feed=heading("For You") ?: return null
        val following=heading("Following") ?: return null
        if(!feed.selected || following.selected || following.bounds.right>feed.bounds.left ||
            feed.bounds.right>icon.bounds.left || nodes.any { label(it) in
                setOf("Profile menu","Edit profile","Business Suite","Followers") })return null
        return home
    }

    private fun publicVideoControls(f:TikTokSoundSelection.Frame):List<TikTokSoundSelection.Node>? {
        val home=staleTabletHome(f) ?: return null
        val nodes=f.nodes.filter(f::usable)
        val button=nodes.singleOrNull { it.id=="$PKG:id/exn" && it.clickable &&
            TikTokCommentEntryChoice.observedCommentButton(it.id,it.className,it.description) } ?: return null
        val caption=nodes.singleOrNull { it.id=="$PKG:id/desc" && it.text.isNotBlank() } ?: return null
        val icon=nodes.singleOrNull { it.id=="$PKG:id/kfv" } ?: return null
        if(caption.bounds.bottom>home.bounds.top || button.bounds.bottom>home.bounds.top ||
            button.bounds.left<icon.bounds.left-(icon.bounds.right-icon.bounds.left) ||
            caption.bounds.top<icon.bounds.bottom || button.bounds.top<icon.bounds.bottom)return null
        return listOf(home,button,caption,icon)
    }

    fun profileOverPublicVideo(frame:TikTokSoundSelection.Frame)=publicVideoControls(frame)!=null

    /** The TPS can keep the Profile highlight after a Home refresh.
     * Permit only the global Search icon when two observations still show
     * the same public video, native comments button and For You header. */
    fun refreshedFeedSearch(before:TikTokSoundSelection.Frame,after:TikTokSoundSelection.Frame):TikTokSoundSelection.Node? {
        if(!before.sameWindow(after))return null
        val first=publicVideoControls(before) ?: return null
        return first.last().takeIf { publicVideoControls(after)==first }
    }

    fun target(frame: TikTokSoundSelection.Frame?, role: Role): TikTokSoundSelection.Node? {
        if (frame == null) return null
        val tabs = tabs(frame) ?: return null
        return when (role) {
            Role.HOME -> tabs["Home"]
            Role.PROFILE -> tabs["Profile"]
            Role.SEARCH -> {
                if (tabs["Home"]?.selected != true) return null
                val height = frame.bounds.bottom-frame.bounds.top
                frame.nodes.filter(frame::usable).singleOrNull { n -> label(n) == "Search" && n.clickable &&
                    n.id.startsWith("$PKG:id/") && n.className in setOf("android.widget.ImageView", "android.widget.FrameLayout", "android.widget.Button") &&
                    n.bounds.left >= frame.bounds.left+(frame.bounds.right-frame.bounds.left)/2 &&
                    n.bounds.bottom <= frame.bounds.top+height/6 }
            }
        }
    }

    // A verified profile read can leave Profile selected briefly over an OPPO
    // feed. This grants extra observations only, never a click on a stale tab.
    fun settlingPhoneFeed(frame: TikTokSoundSelection.Frame): Boolean {
        val nav = tabs(frame) ?: return false
        if (nav["Home"]?.id != "$PKG:id/q3z" || nav["Profile"]?.id != "$PKG:id/q41" ||
            nav["Profile"]?.selected != true) return false
        val visible = frame.nodes.filter { it.visible }
        if (visible.any { it.packageName != PKG || it.windowId != frame.windowId ||
                it.className.endsWith("Dialog") || label(it) in setOf("Profile menu", "Business Suite", "Edit profile") })
            return false
        val icon = visible.singleOrNull { it.id == "$PKG:id/ls6" } ?: return false
        val view = frame.bounds
        return frame.usable(icon) && icon.clickable && label(icon) == "Search" &&
            icon.className == "android.widget.ImageView" &&
            icon.bounds.left >= view.left+(view.right-view.left)*3/4 &&
            icon.bounds.bottom <= view.top+(view.bottom-view.top)/6 &&
            visible.count { frame.usable(it) && it.selected && label(it) == "For You" &&
                it.bounds.right <= icon.bounds.left && it.bounds.bottom <= view.top+(view.bottom-view.top)/6 } == 1
    }

    /** A feed may expose anonymous media overlays. They may only be ignored for a
     * labelled public Search control after the same frame and SDK fields agree. */
    fun feedSearch(frame: TikTokSoundSelection.Frame,
                   fields: List<TikTokProfileFeedNavigation.Field>): TikTokSoundSelection.Node? {
        val visible = frame.nodes.filter { it.visible }
        if (visible.any { it.packageName != PKG || it.windowId != frame.windowId ||
                it.className.endsWith("Dialog") || label(it) in setOf("Profile menu", "Business Suite", "Edit profile") })
            return null
        val editors = visible.filter { it.editable }
        if (editors.isNotEmpty() || fields.isNotEmpty()) {
            if (fields.any { it.showingHint || it.text.isNotEmpty() } ||
                !TikTokProfileFeedNavigation.canLeave(frame, fields)) return null
        }
        val clean = if (editors.isEmpty()) frame else frame.copy(nodes = frame.nodes - editors.toSet())
        val search = target(clean, Role.SEARCH) ?: return null
        if (search.id.endsWith("/ls6") && (search.className != "android.widget.ImageView" ||
                target(clean, Role.HOME)?.id != "$PKG:id/q3z")) return null
        if (search.bounds.left < frame.bounds.left + (frame.bounds.right - frame.bounds.left)*3/4 ||
            search.id.endsWith("/tv_bar_search") || search.id.endsWith("/tv_search_textview") ||
            search.id.endsWith("/kfv") || search.editable ||
            visible.none { frame.usable(it) && label(it) == "For You" && it.selected &&
                it.bounds.right <= search.bounds.left && it.bounds.bottom <= frame.bounds.top +
                    (frame.bounds.bottom-frame.bounds.top)/6 }) return null
        return search
    }

    /** OPPO 47.7.3 and 48.2.4 can retain Home selection over a complete own-profile body.
     * This admits only a read-only window refresh, NEVER an account identity. */
    fun inconsistentOwnProfile(frame:TikTokSoundSelection.Frame?):Boolean {
        if(frame==null)return false
        val nav=tabs(frame) ?: return false
        val current=nav["Profile"]?.id=="$PKG:id/q41"
        val expected=if(current) mapOf("Home" to "q3z","Friends" to "q3y","Create" to "q3v","Inbox" to "q40","Profile" to "q41")
            else mapOf("Home" to "opf","Friends" to "ope","Create" to "opb","Inbox" to "opg","Profile" to "oph")
        if(expected.any {(label,id)->nav[label]?.id!="$PKG:id/$id"} ||
            nav["Home"]?.selected!=true || nav["Profile"]?.selected!=false)return false
        val nodes=frame.nodes.filter(frame::usable)
        val height=frame.bounds.bottom-frame.bounds.top
        val menu=nodes.singleOrNull {label(it)=="Profile menu" && it.clickable &&
            it.bounds.left>=frame.bounds.left+(frame.bounds.right-frame.bounds.left)*2/3 &&
            it.bounds.bottom<=frame.bounds.top+height/6} ?: return false
        val name=nodes.singleOrNull {it.id=="$PKG:id/"+(if(current)"uq6" else "tbv") && it.text.isNotBlank()} ?: return false
        val handle=nodes.singleOrNull {it.id=="$PKG:id/"+(if(current)"umb" else "t92") && label(it).matches(Regex("@[A-Za-z0-9._]{2,40}"))} ?: return false
        val stats=listOf("Following","Followers","Likes").map {wanted ->
            nodes.singleOrNull {label(it)==wanted && !it.clickable} ?: return false}
        val suite=nodes.singleOrNull {it.id=="$PKG:id/"+(if(current)"c7p" else "alt") && label(it)=="Business Suite"} ?: return false
        val videos=nodes.singleOrNull {label(it)=="Videos" && it.clickable} ?: return false
        val privateVideos=nodes.singleOrNull {label(it)=="Private videos" && it.clickable} ?: return false
        if(name.bounds.bottom>handle.bounds.top || handle.bounds.bottom>stats.minOf {it.bounds.top} ||
            handle.bounds.bottom>frame.bounds.top+height/3 || menu.bounds.bottom>name.bounds.top ||
            stats.maxOf {it.bounds.bottom}>=suite.bounds.top || suite.bounds.bottom>=videos.bounds.top ||
            videos.bounds.top!=privateVideos.bounds.top || videos.bounds.bottom!=privateVideos.bounds.bottom ||
            videos.bounds.bottom>=nav.getValue("Profile").bounds.top)return false
        return true
    }

    /** Read identity only from the selected own Profile header, above its statistics. */
    fun ownerHandle(frame: TikTokSoundSelection.Frame?): TikTokSoundSelection.Node? {
        if (frame == null || target(frame,Role.PROFILE)?.selected != true) return null
        val nodes = frame.nodes.filter(frame::usable)
        if (!co.sanaa.agent.core.social.TikTokProfileIdentity.hasOwnerControls(nodes.map(::label))) return null
        val stats = listOf("Following", "Followers", "Likes").map { wanted ->
            nodes.singleOrNull { label(it) == wanted && !it.clickable } ?: return null }
        val limit = stats.minOf { it.bounds.top }
        return nodes.singleOrNull { n -> label(n).matches(Regex("@[A-Za-z0-9._]{2,40}")) &&
            n.id.startsWith("$PKG:id/") && !n.editable && n.bounds.bottom <= limit &&
            n.bounds.bottom <= frame.bounds.top+(frame.bounds.bottom-frame.bounds.top)/3 &&
            n.className in setOf("android.widget.Button", "android.widget.TextView") }
    }
}
