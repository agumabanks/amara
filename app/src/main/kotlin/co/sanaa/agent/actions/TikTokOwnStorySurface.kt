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

    fun isOwnViewer(frame: TikTokSoundSelection.Frame?): Boolean {
        if (frame?.packageName != PKG) return false
        val nodes = usable(frame)
        return nodes.none { it.editable || it.text.trim() in setOf("Next", "Post", "Your Story", "Add sound") } &&
            nodes.count { it.id == "$PKG:id/tv_viewer_count" &&
                (it.text.trim() == "Viewers" || Regex("[0-9][0-9,.]* viewers?",RegexOption.IGNORE_CASE).matches(it.text.trim())) } == 1 &&
            nodes.count { it.id == "$PKG:id/tv_post_time" && it.text.isNotBlank() } == 1 &&
            nodes.count { it.id == "$PKG:id/title" && it.text.isNotBlank() } == 1
    }

    fun sameArtworkObservation(before:TikTokSoundSelection.Frame, after:TikTokSoundSelection.Frame):Boolean {
        if (!before.sameWindow(after) || !isOwnViewer(before) || !isOwnViewer(after)) return false
        return listOf("title", "tv_post_time").all { id ->
            val original = usable(before).single { it.id == "$PKG:id/$id" && it.text.isNotBlank() }
            val current = usable(after).single { it.id == "$PKG:id/$id" && it.text.isNotBlank() }
            original.path == current.path && original.text == current.text
        }
    }
    /** Left side of the actual profile photo, excluding the Create a Story control and speech bubble. */
    fun openPoint(frame: TikTokSoundSelection.Frame?, account: String): Pair<Int, Int>? {
        if (frame?.packageName != PKG || !account.matches(Regex("@[A-Za-z0-9._-]{2,100}"))) return null
        val nodes = usable(frame)
        if (nodes.any { it.editable }) return null
        val selectedProfile = TikTokAdaptiveNavigation.target(frame,TikTokAdaptiveNavigation.Role.PROFILE)?.selected == true ||
            nodes.count { it.id in TikTokProfileTab.OBSERVED_IDS && it.selected &&
                it.text.ifBlank { it.description }.trim() == "Profile" } == 1
        if (!selectedProfile || nodes.count { it.text.trim().equals(account, true) } != 1) return null
        val photo = nodes.singleOrNull { it.description == "Profile photo" } ?: return null
        when (photo.id) {
            "$PKG:id/bw8" -> {
                // OPPO 48.0.4 shows the business profile photo on the right, with a
                // separate handle on the left. The tab and account checks still apply.
                if (photo.className != "android.widget.Button" || !photo.clickable ||
                    nodes.count { it.id == "$PKG:id/taw" && it.text.equals(account, true) &&
                        it.bounds.right <= photo.bounds.left } != 1 ||
                    nodes.count { it.id == "$PKG:id/aqz" && it.text.trim() == "Business Suite" } != 1) return null
            }
            "$PKG:id/by_" -> {
                // 48.1.4 compact header. A generic Edit label alone is insufficient.
                fun button(n: TikTokSoundSelection.Node) = n.clickable && n.className == "android.widget.Button"
                if (!button(photo) || nodes.count { button(it) && it.description == "Profile menu" } != 1 ||
                    nodes.count { button(it) && it.text == "Edit" } != 1 ||
                    nodes.count { button(it) && it.id == "$PKG:id/tgm" && it.text.equals(account, true) } != 1)
                    return null
            }
            "$PKG:id/bni", "$PKG:id/bnr", "$PKG:id/bpn" ->
                if (nodes.none { it.text.trim() == "Business Suite" || it.description == "Edit profile" }) return null
            else -> return null
        }
        val create = nodes.singleOrNull { it.description == "Create a Story" } ?: return null
        if (!photo.bounds.contains(create.bounds)) return null
        if (nodes.none { it.description in setOf("storyringhas_unconsumed_story_true", "storyringhas_consumed_story_true") &&
                    photo.bounds.contains(it.bounds) }) return null
        val point = photo.bounds.left + (photo.bounds.right-photo.bounds.left)/8 to
            photo.bounds.top + (photo.bounds.bottom-photo.bounds.top)*2/3
        if (!photo.bounds.contains(point.first,point.second) || create.bounds.contains(point.first,point.second)) return null
        return point
    }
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
            accountAge in 0L..50_000L && dispatchAge in 0L..110_000L && openPoint(frame,account)!=null

    /** On the phone profile, the actual Story ring is a distinct clickable image.
     * Its profile container also includes the Create action. Never click the parent. */
    fun phoneRing(frame: TikTokSoundSelection.Frame, account: String): TikTokSoundSelection.Node? {
        val point = openPoint(frame, account) ?: return null
        val nodes = usable(frame)
        val photo = nodes.singleOrNull { it.id == "$PKG:id/bw8" && it.description == "Profile photo" } ?: return null
        return nodes.singleOrNull { it.description in setOf("storyringhas_unconsumed_story_true", "storyringhas_consumed_story_true") }
            ?.takeIf { it.parent == photo.path && frame.inside(it, photo) && it.className == "android.widget.ImageView" &&
                it.clickable && it.text.isBlank() && photo.bounds.contains(it.bounds) && it.bounds.contains(point.first, point.second) }
    }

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
        if(nodes.any { it.path!=media.path && frame.inside(it,media) && it.clickable && it.bounds.contains(point.first,point.second) }) return null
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
                it <= 59 && kotlin.math.abs((now-attemptedAt)/1000-it) <= 10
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
        if (!freshSlide(frame, attemptedAt, now)) return false
        return matchesArtwork(artworkText,headline,price,brand)
    }
    fun matchesArtwork(artworkText:List<String>,headline:String,price:String,brand:String):Boolean {
        if(listOf(headline,price,brand).any { ContentHashing.normalize(it).isBlank() }) return false
        val observed=ContentHashing.normalize(artworkText.joinToString(" "))
        fun exactPhrase(value:String)=Regex("(?<![\\p{L}\\p{N}])"+Regex.escape(ContentHashing.normalize(value))+"(?![\\p{L}\\p{N}])")
            .containsMatchIn(observed)
        val rendered = co.sanaa.agent.modules.AdPriceDisplay.format(price)
        return exactPhrase(headline) && (exactPhrase(price) || exactPhrase(rendered)) && exactPhrase(brand)
    }
}
