package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node

/** The screenshot and shop check can outlive the editor that supplied the caption or sound. */
internal object TikTokPublishControl {
    data class Binding(val label: Node, val control: Node, val content: Node)

    fun maySetCaption(text: String, hint: String, showingHint: Boolean, caption: String): Boolean =
        caption.isNotBlank() && (text.isEmpty() || text == caption ||
            (showingHint && text == hint && TikTokComposerChecks.isCaptionField("", hint, "", caption)))

    fun bind(frame: Frame, caption: String, storySound: String?): Binding? {
        if (frame.packageName != TikTokSoundSelection.PACKAGE || frame.windowId < 0 || caption.isBlank()) return null
        val visible = frame.nodes.filter { it.visible }
        if (visible.any { it.windowId != frame.windowId || it.packageName != frame.packageName ||
                it.className.endsWith("Dialog") }) return null
        if (PostingAccountWarning.reason(visible.flatMap { listOf(it.text, it.description) }) != null) return null
        fun Node.named(name: String) = text.trim().equals(name, true) || description.trim().equals(name, true)
        val label = visible.singleOrNull { it.named(if (storySound == null) "Post" else "Your Story") }
            ?.takeIf(frame::usable) ?: return null
        val control = frame.action(label) ?: return null
        val content = if (storySound != null) {
            if (label.id != "${TikTokSoundSelection.PACKAGE}:id/tv_quick_publish" ||
                visible.any { it.editable || it.named("Post") } ||
                !TikTokSoundSelection.composerConfirmed(frame, storySound)) return null
            TikTokSoundSelection.composerSound(frame) ?: return null
        } else {
            if (visible.any { it.named("Your Story") }) return null
            visible.singleOrNull { it.editable && it.text == caption }
                ?.takeIf { frame.usable(it) && TikTokComposerChecks.isCaptionField(it.text, "", it.description, caption) }
                ?: return null
        }
        if (frame.inside(content, control) || visible.any { it.path != control.path &&
                frame.inside(it, control) && (it.clickable || it.editable || it.named("Drafts")) }) return null
        return Binding(label, control, content)
    }

    fun recheck(before: Frame, live: Frame, caption: String, storySound: String?): Node? {
        if (!before.sameWindow(live)) return null
        val original = bind(before, caption, storySound) ?: return null
        return original.control.takeIf { bind(live, caption, storySound) == original }
    }

    /** Once ACTION_CLICK is called, a missing acknowledgement cannot prove non-dispatch. */
    fun dispatch(click: () -> Boolean): Boolean {
        check(click()) { "TikTok publication trigger unacknowledged. Review without replay." }
        return true
    }
}
