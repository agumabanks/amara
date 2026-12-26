package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing

/** Captured own-Story reader has visual artwork, a timestamp and Viewers, but no handle/caption. */
internal object TikTokOwnStorySurface {
    private const val PKG = TikTokSoundSelection.PACKAGE
    private fun usable(frame: TikTokSoundSelection.Frame): List<TikTokSoundSelection.Node> =
        frame.nodes.filter(frame::usable)
    // Refresh the observation cache only. Never reopen the composer or tap a slide here.
    fun refreshMissingViewer(misses:Int,opened:Boolean) =
        misses==3 || (!opened && (misses==6 || misses==9))

    private val blocked = setOf("next", "post", "your story", "add sound", "discard", "send", "log in",
        "sign in", "save draft", "retry", "upload failed", "posting failed", "story could not be posted")
    private fun unsafe(frame: TikTokSoundSelection.Frame): Boolean = frame.nodes.any { node ->
        node.visible && (node.editable || node.packageName != PKG || node.windowId != frame.windowId ||
            node.className.endsWith("Dialog") || listOf(node.text,node.description).any {
                it.trim().lowercase() in blocked || PostingAccountWarning.reason(listOf(it)) != null
            })
    }

    fun isOwnViewer(frame: TikTokSoundSelection.Frame?): Boolean {
        if (frame?.packageName != PKG || frame.windowId < 0 || unsafe(frame)) return false
        val nodes = usable(frame)
        return nodes.count { it.id == "$PKG:id/tv_viewer_count" &&
                (it.text.trim() == "Viewers" || Regex("[0-9][0-9,.]* viewers?",RegexOption.IGNORE_CASE).matches(it.text.trim())) } == 1 &&
            nodes.count { it.id == "$PKG:id/tv_post_time" && it.text.isNotBlank() } == 1 &&
            nodes.count { it.id == "$PKG:id/title" && it.text.isNotBlank() } == 1
    }

    fun sameArtworkObservation(before:TikTokSoundSelection.Frame, after:TikTokSoundSelection.Frame):Boolean {
        if (!before.sameWindow(after) || !isOwnViewer(before) || !isOwnViewer(after)) return false
        return listOf("title", "tv_post_time").all { id ->
            val original = usable(before).single { it.id == "$PKG:id/$id" && it.text.isNotBlank() }
            val current = usable(after).single { it.id == "$PKG:id/$id" && it.text.isNotBlank() }
            original.path == current.path && original.bounds == current.bounds && original.text == current.text
        }
    }
    private val accountPattern = Regex("@[A-Za-z0-9._-]{2,100}")
    private val ringLabels = setOf("storyringhas_unconsumed_story_true", "storyringhas_consumed_story_true")
    private val legacyPhotos = setOf("$PKG:id/bni", "$PKG:id/bnr", "$PKG:id/bpn")
    private fun button(n: TikTokSoundSelection.Node) = n.clickable && n.className == "android.widget.Button"

    /** Only the three earlier photo layouts support positional opening. Current profiles
     * need the native image action, never a click on the profile or its Create control. */
    data class RingRead(
        val status: String,
        val point: Pair<Int, Int>? = null,
        val image: TikTokSoundSelection.Node? = null,
        val photo: TikTokSoundSelection.Node? = null,
        val create: TikTokSoundSelection.Node? = null,
        val handle: TikTokSoundSelection.Node? = null,
        val headerLayer: TikTokSoundSelection.Node? = null,
    ) {
        val ready get() = status == "image" || status == "legacy"
    }

    /** Resource names changed on 48.2.4. Bind the complete selected Profile,
     * header statistics and owner controls even when the compact IDs rotate. */
    private fun currentHeader(frame: TikTokSoundSelection.Frame, nodes: List<TikTokSoundSelection.Node>,
                              handle: TikTokSoundSelection.Node, photo: TikTokSoundSelection.Node): Boolean {
        if (!button(photo) || !button(handle) || !photo.id.startsWith("$PKG:id/") ||
            TikTokAdaptiveNavigation.ownerHandle(frame) != handle) return false
        val menu = nodes.singleOrNull { it.description == "Profile menu" } ?: return false
        if (!button(menu) || menu.bounds.bottom > handle.bounds.top ||
            photo.bounds.bottom > frame.bounds.top + (frame.bounds.bottom-frame.bounds.top)/2) return false
        if (photo.id == "$PKG:id/d_v" && handle.bounds.right <= photo.bounds.left) {
            val suite = nodes.singleOrNull { it.text.trim() == "Business Suite" } ?: return false
            return handle.id == "$PKG:id/umb" && suite.id == "$PKG:id/c7p" &&
                suite.bounds.top >= photo.bounds.bottom &&
                TikTokAdaptiveNavigation.target(frame,TikTokAdaptiveNavigation.Role.PROFILE)?.id == "$PKG:id/q41"
        }
        // Compact tablet profile: the owner handle is centered below the photo.
        val center = (handle.bounds.left + handle.bounds.right)/2
        return photo.bounds.bottom <= handle.bounds.top && center in photo.bounds.left until photo.bounds.right &&
            nodes.singleOrNull { it.text.trim() == "Edit" }?.let(::button) == true
    }

    /** OPPO 48.2.4 exposes an empty full-width header hit region beside the
     * profile body. Only this exact structure supports a native ring action.
     * It must never supply coordinates or grant any publication authority. */
    private fun phoneHeaderLayer(frame: TikTokSoundSelection.Frame, layer: TikTokSoundSelection.Node,
                                 photo: TikTokSoundSelection.Node, handle: TikTokSoundSelection.Node): Boolean {
        val host = frame.parent(layer) ?: return false
        val profile = frame.parent(host) ?: return false
        val photoHost = frame.parent(photo) ?: return false
        val view = frame.bounds
        val b = layer.bounds
        fun blank(n: TikTokSoundSelection.Node) = frame.usable(n) &&
            n.className == "android.widget.FrameLayout" && n.text.isBlank() && n.description.isBlank() &&
            n.clickLabel.isBlank() && !n.checkable && !n.checked && !n.selected
        if (!blank(layer) || layer.id.isNotEmpty() || !blank(host) || host.clickable ||
            host.id != "$PKG:id/deq" || host.bounds != b || layer.path != host.path + "/0" ||
            frame.visible(host.id).size != 1 || frame.nodes.any { it.visible &&
                frame.inside(it,host) && it != host && it != layer }) return false
        if (!frame.usable(profile) || profile.id != "$PKG:id/uqj" ||
            profile.className != "android.widget.RelativeLayout" || profile.bounds != view ||
            !frame.inside(photo,profile) || !frame.inside(handle,profile) ||
            frame.inside(photo,host) || frame.inside(handle,host)) return false
        return photo.id == "$PKG:id/d_v" && handle.id == "$PKG:id/umb" &&
            handle.bounds.right <= photo.bounds.left && photoHost.id == "$PKG:id/d9w" &&
            frame.usable(photoHost) && photoHost.bounds.contains(photo.bounds) &&
            b.top == view.top && b.left == view.left && b.right == view.right &&
            b.contains(photoHost.bounds) && b.contains(handle.bounds) &&
            b.bottom <= photo.bounds.bottom + (photo.bounds.bottom - photo.bounds.top) / 3
    }

    fun inspectRing(frame: TikTokSoundSelection.Frame?, account: String): RingRead {
        if (frame?.packageName != PKG || frame.windowId < 0 || !frame.bounds.valid) return RingRead("window")
        if (unsafe(frame)) return RingRead("unsafe_surface")
        val nodes = usable(frame)
        val selectedProfile = TikTokAdaptiveNavigation.target(frame,TikTokAdaptiveNavigation.Role.PROFILE)?.selected == true ||
            nodes.count { it.id in TikTokProfileTab.OBSERVED_IDS && it.selected && it.clickable &&
                it.text.ifBlank { it.description }.trim() == "Profile" } == 1
        if (!selectedProfile) return RingRead("profile_tab")
        val handle = nodes.singleOrNull { accountPattern.matches(it.text.trim()) }
            ?.takeIf { it.text.trim().equals(account,true) } ?: return RingRead("account")
        val visible = frame.nodes.filter { it.visible }
        val photo = visible.singleOrNull { it.description == "Profile photo" }
            ?.takeIf(frame::usable) ?: return RingRead("photo")
        val knownHeader = when (photo.id) {
            "$PKG:id/bw8" -> button(photo) && handle.id == "$PKG:id/taw" &&
                handle.bounds.right <= photo.bounds.left &&
                nodes.count { it.id == "$PKG:id/aqz" && it.text.trim() == "Business Suite" } == 1
            "$PKG:id/by_" -> button(photo) && button(handle) && handle.id == "$PKG:id/tgm" &&
                nodes.count { button(it) && it.description == "Profile menu" } == 1 &&
                nodes.count { button(it) && it.text == "Edit" } == 1
            in legacyPhotos -> nodes.any { it.text.trim() == "Business Suite" || it.description == "Edit profile" }
            else -> currentHeader(frame,nodes,handle,photo)
        }
        if (!knownHeader) return RingRead("owner_header")
        val create = visible.singleOrNull { it.description == "Create a Story" }
            ?.takeIf { frame.usable(it) && button(it) && photo.bounds.contains(it.bounds) }
            ?: return RingRead("create_boundary")
        val images = visible.filter { it.description in ringLabels }
        if (images.isEmpty()) return RingRead("not_attached")
        val image = images.singleOrNull()?.takeIf { frame.usable(it) && it.className == "android.widget.ImageView" &&
            it.text.isBlank() && photo.bounds.contains(it.bounds) } ?: return RingRead("ambiguous_image")
        val legacy = photo.id in legacyPhotos
        val original = photo.bounds.left + (photo.bounds.right-photo.bounds.left)/8 to
            photo.bounds.top + (photo.bounds.bottom-photo.bounds.top)*2/3
        // Native ImageView actions do not use a coordinate tap. The phone
        // can inset the image beyond the old photo-relative sample point.
        // Check a clear region within the image, never route around an overlay.
        val inset = !image.bounds.contains(original.first,original.second)
        val point = if (!legacy && inset && image.clickable &&
            image.bounds.right-image.bounds.left >= (photo.bounds.right-photo.bounds.left)/2 &&
            image.bounds.bottom-image.bounds.top >= (photo.bounds.bottom-photo.bounds.top)/2)
            image.bounds.left + (image.bounds.right-image.bounds.left)/4 to
                image.bounds.top + (image.bounds.bottom-image.bounds.top)/2
        else original
        if (!image.bounds.contains(point.first,point.second) || create.bounds.contains(point.first,point.second) ||
            create.bounds.contains(original.first,original.second)) return RingRead("overlap")
        if (!legacy && (!image.clickable || image.parent != photo.path || !frame.inside(image,photo) ||
                create.parent != photo.path || !frame.inside(create,photo)))
            return RingRead("image_action",point.takeIf { photo.id in setOf("$PKG:id/bw8","$PKG:id/by_") })
        val covers = visible.filter { it.clickable && it != image && !frame.inside(image,it) &&
            (it.bounds.contains(point.first,point.second) || it.bounds.contains(original.first,original.second)) }
        if (covers.isNotEmpty()) {
            val layer = covers.singleOrNull() ?: return RingRead("overlap")
            if (legacy || !phoneHeaderLayer(frame,layer,photo,handle)) return RingRead("overlap")
            return RingRead("image", null, image, photo, create, handle, layer)
        }
        return RingRead(if (legacy) "legacy" else "image",point,image,photo,create,handle)
    }

    /** Geometry only on older fixtures. A live open requires RingRead.ready. */
    fun openPoint(frame: TikTokSoundSelection.Frame?, account: String) = inspectRing(frame,account).point

    fun phoneRing(frame: TikTokSoundSelection.Frame, account: String): TikTokSoundSelection.Node? =
        inspectRing(frame,account).takeIf { it.status == "image" }?.image
    /** An older Story may finish before the newest upload attaches to the ring.
     * Permit one more read only on the same account's already open profile. */
    fun recheckDelay(accountAge:Long,dispatchAge:Long):Long =
        minOf(10_000L,45_000L-dispatchAge,55_000L-accountAge).coerceAtLeast(1_000L)

    /** After repeated missing proof, allow late uploads more time before the
     * one read-only ring recheck. Keep time for fresh account and artwork proof. */
    fun delayedRecheck(accountAge:Long,dispatchAge:Long):Long =
        minOf(22_000L,60_000L-dispatchAge,48_000L-accountAge).coerceAtLeast(1_000L)

    fun canRecheckRing(frame:TikTokSoundSelection.Frame?,account:String,viewerOpened:Boolean,
        sawFresh:Boolean,reopened:Boolean,advances:Int,accountAge:Long,dispatchAge:Long):Boolean =
        viewerOpened && !sawFresh && !reopened && advances in 1..23 &&
            accountAge in 0L..50_000L && dispatchAge in 0L..110_000L && inspectRing(frame,account).ready

    /** Read the next already-published own Story through its observed media panel.
     * Opening the avatar starts at the oldest item, not necessarily this dispatch. */
    fun nextPoint(frame: TikTokSoundSelection.Frame?): Pair<Int,Int>? {
        if (!isOwnViewer(frame)) return null
        val nodes=usable(frame!!)
        val media=nodes.singleOrNull { it.id=="$PKG:id/long_press_layout" &&
            it.className=="android.view.View" && it.clickable &&
            it.bounds.right-it.bounds.left>=300 && it.bounds.bottom-it.bounds.top>=500 } ?: return null
        val point=media.bounds.left+(media.bounds.right-media.bounds.left)*5/6 to
            media.bounds.top+(media.bounds.bottom-media.bounds.top)/2
        if(frame.nodes.any { it.visible && !frame.inside(media,it) && it.clickable && it.bounds.contains(point.first,point.second) }) return null
        return point
    }
    /** Ignore older retained slides before doing expensive local OCR. Unknown
     * labels never serve as age evidence, even if the artwork looks identical. */
    fun freshSlide(frame: TikTokSoundSelection.Frame?, attemptedAt: Long, now: Long): Boolean {
        return slideAge(frame,attemptedAt,now)=="fresh"
    }
    fun slideAge(frame:TikTokSoundSelection.Frame?,attemptedAt:Long,now:Long):String {
        if (!isOwnViewer(frame) || attemptedAt <= 0 || now - attemptedAt !in 0..120_000) return "outside_window"
        val age = usable(frame!!).single { it.id == "$PKG:id/tv_post_time" && it.text.isNotBlank() }
            .text.replace(Regex("[\\p{Cf}]"),"").replace(Regex("[\\s\\p{Z}]+")," ")
            .trim().removePrefix("·").trim().lowercase()
        val fresh=age == "just now" || (age in setOf("1m ago", "1 min ago", "1 minute ago") && now-attemptedAt >= 60_000) ||
            Regex("([0-9]{1,2}) ?(?:s|secs?|seconds?) ago").matchEntire(age)?.groupValues?.get(1)?.toLongOrNull()?.let {
                it <= 59 && (now-attemptedAt)/1000-it in 0..10
            } == true
        return when {
            fresh -> "fresh"
            Regex("[0-9]+ *(s|m|h|d|seconds?|minutes?|hours?|days?) ago").matches(age) -> "outside_attempt"
            else -> "unknown_label"
        }
    }

    fun matches(frame: TikTokSoundSelection.Frame?, artworkText: List<String>, headline: String, price: String,
                brand: String, expectedAccount: String, observedAccount: String, accountObservedAt: Long,
                attemptedAt: Long, now: Long): Boolean {
        if (!isOwnViewer(frame) || expectedAccount.isBlank() ||
            !expectedAccount.equals(observedAccount,true) || now-accountObservedAt !in 0..60_000 ||
            attemptedAt<=0 || now-attemptedAt !in 0..120_000 ||
            listOf(headline,price,brand).any(String::isBlank)) return false
        if (accountObservedAt < attemptedAt || !freshSlide(frame, attemptedAt, now)) return false
        val title = usable(frame!!).single { it.id == "$PKG:id/title" && it.text.isNotBlank() }.text.trim()
        if (title.startsWith("@") && !title.equals(expectedAccount,true)) return false
        return matchesArtwork(artworkText,headline,price,brand)
    }
    fun matchesArtwork(artworkText:List<String>,headline:String,price:String,brand:String):Boolean {
        if(listOf(headline,price,brand).any { ContentHashing.normalize(it).isBlank() }) return false
        val observed=ContentHashing.normalize(artworkText.joinToString(" "))
        fun exactPhrase(value:String, amount:Boolean=false):Boolean {
            // A word boundary at a thousands separator can turn 65,000,000 into 65,000.
            val left = if (amount) """(?<!\p{N}[,.])""" else ""
            val right = if (amount) """(?![,.]\p{N})""" else ""
            val phrase = Regex.escape(ContentHashing.normalize(value))
            return Regex("""$left(?<![\p{L}\p{N}])$phrase(?![\p{L}\p{N}])$right""").containsMatchIn(observed)
        }
        val rendered = co.sanaa.agent.modules.AdPriceDisplay.format(price)
        return exactPhrase(headline) && (exactPhrase(price,true) || exactPhrase(rendered,true)) && exactPhrase(brand)
    }
}
